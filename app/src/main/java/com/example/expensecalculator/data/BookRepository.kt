package com.example.expensecalculator.data

import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import com.example.expensecalculator.util.tr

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
                "roles" to emptyMap<String, Any>(),
                "inviteRoles" to emptyMap<String, Any>(),
                "codeAccess" to Access.DEFAULT.toMap(),
                "guests" to emptyMap<String, String>(),
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
        batch.set(codes.document(code), mapOf("bookId" to ref.id, "createdBy" to user.uid, "access" to Access.DEFAULT.toMap()))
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

    /** Invites an email address; they join with [access] when they accept. */
    suspend fun inviteEmail(bookId: String, email: String, access: Access) {
        val e = email.trim().lowercase()
        books.document(bookId).update(
            FieldPath.of("inviteRoles", emailKey(e)), access.toMap(),
            "invitedEmails", FieldValue.arrayUnion(e),
        ).await()
    }

    suspend fun setInviteAccess(bookId: String, email: String, access: Access) {
        books.document(bookId).update(FieldPath.of("inviteRoles", emailKey(email)), access.toMap()).await()
    }

    suspend fun cancelInvite(bookId: String, email: String) {
        books.document(bookId).update(
            "invitedEmails", FieldValue.arrayRemove(email),
            FieldPath.of("inviteRoles", emailKey(email)), FieldValue.delete(),
        ).await()
    }

    suspend fun regenerateCode(book: Book) {
        val code = newCode()
        val batch = db.batch()
        batch.set(codes.document(code), mapOf("bookId" to book.id, "createdBy" to book.ownerId, "access" to book.codeAccess.toMap()))
        batch.update(books.document(book.id), "inviteCode", code)
        if (book.inviteCode.isNotBlank()) batch.delete(codes.document(book.inviteCode))
        batch.commit().await()
    }

    /** The role people get when they join with the invite code. */
    suspend fun setCodeAccess(book: Book, access: Access) {
        val batch = db.batch()
        batch.update(books.document(book.id), "codeAccess", access.toMap())
        if (book.inviteCode.isNotBlank()) {
            batch.set(codes.document(book.inviteCode), mapOf("bookId" to book.id, "access" to access.toMap()), SetOptions.merge())
        }
        batch.commit().await()
    }

    suspend fun setMemberAccess(bookId: String, uid: String, access: Access) {
        books.document(bookId).update("roles.$uid", access.toMap()).await()
    }

    /** Joins a book using the 6 character code a member shared. Returns the book id. */
    suspend fun joinWithCode(user: FirebaseUser, rawCode: String): String {
        val code = rawCode.trim().uppercase()
        val codeDoc = codes.document(code).get().await()
        val bookId = codeDoc.getString("bookId")
            ?: throw IllegalArgumentException(tr("That invite code doesn't exist. Check it and try again."))
        // The role comes from the code; rules check it matches, so nobody can pick their own.
        val access = (codeDoc.get("access") as? Map<*, *>) ?: Access.DEFAULT.toMap()
        books.document(bookId).update(
            mapOf(
                "memberIds" to FieldValue.arrayUnion(user.uid),
                "members.${user.uid}" to memberMap(user),
                "roles.${user.uid}" to access,
                // Rules check this matches the book's current code and the caller's uid.
                "lastJoin" to mapOf("uid" to user.uid, "code" to code),
            )
        ).await()
        return bookId
    }

    suspend fun acceptInvite(user: FirebaseUser, book: Book) {
        books.document(book.id).update(
            mapOf(
                "memberIds" to FieldValue.arrayUnion(user.uid),
                "members.${user.uid}" to memberMap(user),
                "roles.${user.uid}" to book.inviteAccess(user.email ?: "").toMap(),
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
                "roles.$uid" to FieldValue.delete(),
            )
        ).await()
    }

    /** Deletes the book, its transactions, recurring rules and invite code (owner only). */
    suspend fun deleteBook(book: Book) {
        val ref = books.document(book.id)
        for (sub in listOf("transactions", "recurring", "tasks")) {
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
