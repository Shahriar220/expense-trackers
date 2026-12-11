package com.example.expensecalculator.data

import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom

/** Books are the shared "sheets". Members are listed in `memberIds`; everyone in it can read/write. */
class BookRepository(private val db: FirebaseFirestore) {

    private val books = db.collection("books")
    private val codes = db.collection("inviteCodes")

    fun observeMyBooks(uid: String): Flow<List<Book>> = callbackFlow {
        val reg = books.whereArrayContains("memberIds", uid).addSnapshotListener { snap, err ->
            if (err != null) {
                close(err); return@addSnapshotListener
            }
            trySend(snap?.documents.orEmpty().map(Book::from).sortedBy { it.name.lowercase() })
        }
        awaitClose { reg.remove() }
    }

    /** Books that someone shared with this email address but the user hasn't joined yet. */
    fun observeInvites(email: String): Flow<List<Book>> = callbackFlow {
        val reg = books.whereArrayContains("invitedEmails", email.lowercase())
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    trySend(emptyList()); return@addSnapshotListener
                }
                trySend(snap?.documents.orEmpty().map(Book::from))
            }
        awaitClose { reg.remove() }
    }

    suspend fun createBook(user: FirebaseUser, name: String, emoji: String, currency: String, splitMode: Boolean = false): String {
        val ref = books.document()
        val code = newCode()
        val batch = db.batch()
        batch.set(
            ref,
            mapOf(
                "name" to name.trim(),
                "emoji" to emoji,
                "currency" to currency,
                "ownerId" to user.uid,
                "memberIds" to listOf(user.uid),
                "members" to mapOf(user.uid to memberMap(user)),
                "invitedEmails" to emptyList<String>(),
                "inviteCode" to code,
                "monthlyBudget" to 0.0,
                "categoryBudgets" to emptyMap<String, Double>(),
                "customCategories" to emptyList<Any>(),
                "splitMode" to splitMode,
                "guests" to emptyMap<String, String>(),
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.set(codes.document(code), mapOf("bookId" to ref.id, "createdBy" to user.uid))
        batch.commit().await()
        return ref.id
    }

    suspend fun updateBook(bookId: String, fields: Map<String, Any?>) {
        books.document(bookId).update(fields).await()
    }

    suspend fun setCategoryBudget(bookId: String, categoryId: String, amount: Double?) {
        books.document(bookId).update(
            "categoryBudgets.$categoryId",
            amount?.takeIf { it > 0 } ?: FieldValue.delete(),
        ).await()
    }

    suspend fun saveCustomCategories(bookId: String, list: List<Category>) {
        books.document(bookId).update("customCategories", list.map { it.toMap() }).await()
    }

    suspend fun inviteEmail(bookId: String, email: String) {
        books.document(bookId)
            .update("invitedEmails", FieldValue.arrayUnion(email.trim().lowercase())).await()
    }

    suspend fun cancelInvite(bookId: String, email: String) {
        books.document(bookId).update("invitedEmails", FieldValue.arrayRemove(email)).await()
    }

    suspend fun regenerateCode(book: Book) {
        val code = newCode()
        val batch = db.batch()
        batch.set(codes.document(code), mapOf("bookId" to book.id, "createdBy" to book.ownerId))
        batch.update(books.document(book.id), "inviteCode", code)
        if (book.inviteCode.isNotBlank()) batch.delete(codes.document(book.inviteCode))
        batch.commit().await()
    }

    /** Joins a book using the 6 character code a member shared. Returns the book id. */
    suspend fun joinWithCode(user: FirebaseUser, rawCode: String): String {
        val code = rawCode.trim().uppercase()
        val codeDoc = codes.document(code).get().await()
        val bookId = codeDoc.getString("bookId")
            ?: throw IllegalArgumentException("That invite code doesn't exist. Check it and try again.")
        books.document(bookId).update(
            mapOf(
                "memberIds" to FieldValue.arrayUnion(user.uid),
                "members.${user.uid}" to memberMap(user),
                // Rules check this matches the book's current code and the caller's uid.
                "lastJoin" to mapOf("uid" to user.uid, "code" to code),
            )
        ).await()
        return bookId
    }

    suspend fun acceptInvite(user: FirebaseUser, bookId: String) {
        books.document(bookId).update(
            mapOf(
                "memberIds" to FieldValue.arrayUnion(user.uid),
                "members.${user.uid}" to memberMap(user),
                "invitedEmails" to FieldValue.arrayRemove(user.email?.lowercase()),
            )
        ).await()
    }

    suspend fun declineInvite(user: FirebaseUser, bookId: String) {
        books.document(bookId)
            .update("invitedEmails", FieldValue.arrayRemove(user.email?.lowercase())).await()
    }

    suspend fun removeMember(bookId: String, uid: String) {
        books.document(bookId).update(
            mapOf(
                "memberIds" to FieldValue.arrayRemove(uid),
                "members.$uid" to FieldValue.delete(),
            )
        ).await()
    }

    /** Deletes the book, its transactions, recurring rules and invite code (owner only). */
    suspend fun deleteBook(book: Book) {
        val ref = books.document(book.id)
        for (sub in listOf("transactions", "recurring")) {
            while (true) {
                val page = ref.collection(sub).limit(400).get().await()
                if (page.isEmpty) break
                val batch = db.batch()
                page.documents.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
        }
        val batch = db.batch()
        if (book.inviteCode.isNotBlank()) batch.delete(codes.document(book.inviteCode))
        batch.delete(ref)
        batch.commit().await()
    }

    private fun memberMap(user: FirebaseUser) = mapOf(
        "name" to user.displayNameOrEmail,
        "email" to (user.email ?: "").lowercase(),
        "photoUrl" to user.photoUrl?.toString(),
    )

    private fun newCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val rnd = SecureRandom()
        return (1..6).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
    }
}
