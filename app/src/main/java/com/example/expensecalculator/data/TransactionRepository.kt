package com.example.expensecalculator.data

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.time.LocalDate

class TransactionRepository(private val db: FirebaseFirestore) {

    private fun txs(bookId: String) =
        db.collection("books").document(bookId).collection("transactions")

    private fun rules(bookId: String) =
        db.collection("books").document(bookId).collection("recurring")

    /** Live list of transactions dated in [from, toExclusive). Works offline too. */
    fun observeRange(bookId: String, from: LocalDate, toExclusive: LocalDate): Flow<List<Transaction>> =
        callbackFlow {
            val reg = txs(bookId)
                .whereGreaterThanOrEqualTo("date", from.toTimestamp())
                .whereLessThan("date", toExclusive.toTimestamp())
                .orderBy("date", Query.Direction.DESCENDING)
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        trySend(emptyList()); return@addSnapshotListener
                    }
                    trySend(
                        snap?.documents.orEmpty().map(Transaction::from)
                            .sortedWith(compareByDescending<Transaction> { it.date }
                                .thenByDescending { it.createdAtMillis })
                    )
                }
            awaitClose { reg.remove() }
        }

    /** Every transaction in the book, live — split books need all-time balances. */
    fun observeAll(bookId: String): Flow<List<Transaction>> = callbackFlow {
        val reg = txs(bookId).addSnapshotListener { snap, err ->
            if (err != null) {
                trySend(emptyList()); return@addSnapshotListener
            }
            trySend(
                snap?.documents.orEmpty().map(Transaction::from)
                    .sortedWith(compareByDescending<Transaction> { it.date }.thenByDescending { it.createdAtMillis })
            )
        }
        awaitClose { reg.remove() }
    }

    suspend fun getRange(bookId: String, from: LocalDate, toExclusive: LocalDate): List<Transaction> =
        txs(bookId)
            .whereGreaterThanOrEqualTo("date", from.toTimestamp())
            .whereLessThan("date", toExclusive.toTimestamp())
            .get().await().documents.map(Transaction::from)

    suspend fun getAll(bookId: String): List<Transaction> =
        txs(bookId).orderBy("date", Query.Direction.DESCENDING).get().await()
            .documents.map(Transaction::from)

    /** Transactions created after [sinceMillis] — used for "new expense" notifications. */
    suspend fun getCreatedSince(bookId: String, sinceMillis: Long): List<Transaction> =
        txs(bookId)
            .whereGreaterThan("createdAt", com.google.firebase.Timestamp(java.util.Date(sinceMillis)))
            .get().await().documents.map(Transaction::from)

    /** Saves without waiting for the server so it works offline; Firestore syncs later. */
    /** Returns the transaction's id (a new one when [tx] has none). */
    fun save(bookId: String, tx: Transaction, editorUid: String): String {
        val data = tx.toMap().toMutableMap()
        data["updatedAt"] = FieldValue.serverTimestamp()
        data["updatedBy"] = editorUid
        return if (tx.id.isBlank()) {
            data["createdAt"] = FieldValue.serverTimestamp()
            val ref = txs(bookId).document()
            ref.set(data)
            ref.id
        } else {
            txs(bookId).document(tx.id).update(data)
            tx.id
        }
    }

    fun delete(bookId: String, txId: String) {
        txs(bookId).document(txId).delete()
    }

    fun restore(bookId: String, tx: Transaction) {
        val data = tx.toMap().toMutableMap()
        data["createdAt"] = com.google.firebase.Timestamp(java.util.Date(tx.createdAtMillis))
        data["updatedAt"] = FieldValue.serverTimestamp()
        txs(bookId).document(tx.id).set(data)
    }

    // ---- Recurring rules ----

    fun observeRules(bookId: String): Flow<List<RecurringRule>> = callbackFlow {
        val reg = rules(bookId).addSnapshotListener { snap, err ->
            if (err != null) {
                trySend(emptyList()); return@addSnapshotListener
            }
            trySend(snap?.documents.orEmpty().map(RecurringRule::from).sortedBy { it.nextDate })
        }
        awaitClose { reg.remove() }
    }

    fun saveRule(bookId: String, rule: RecurringRule) {
        if (rule.id.isBlank()) rules(bookId).add(rule.toMap())
        else rules(bookId).document(rule.id).set(rule.toMap())
    }

    fun deleteRule(bookId: String, ruleId: String) {
        rules(bookId).document(ruleId).delete()
    }

    /**
     * Creates transactions for every recurring rule that is due. Each rule is processed
     * inside a Firestore transaction so two family members' phones never double-post.
     * Returns the titles that were posted.
     */
    suspend fun processDueRules(bookId: String, uid: String, userName: String): List<String> {
        val today = LocalDate.now()
        val due = rules(bookId).whereEqualTo("active", true).get().await().documents
            .map(RecurringRule::from).filter { !it.nextDate.isAfter(today) }
        val posted = mutableListOf<String>()
        for (rule in due) {
            runCatching {
                val ruleRef = rules(bookId).document(rule.id)
                db.runTransaction { t ->
                    val fresh = RecurringRule.from(t.get(ruleRef))
                    var next = fresh.nextDate
                    var count = 0
                    while (!next.isAfter(today) && count < 60) {
                        val tx = Transaction(
                            id = "", type = fresh.type, amount = fresh.amount, title = fresh.title,
                            categoryId = fresh.categoryId, note = "Auto-added (${fresh.frequency.label.lowercase()})",
                            paymentMethod = fresh.paymentMethod, date = next, paidBy = fresh.createdBy,
                            createdBy = uid, createdByName = userName, createdAtMillis = 0,
                            recurringId = fresh.id,
                        )
                        val data = tx.toMap().toMutableMap()
                        data["createdAt"] = FieldValue.serverTimestamp()
                        data["updatedAt"] = FieldValue.serverTimestamp()
                        data["updatedBy"] = uid
                        t.set(txs(bookId).document(), data)
                        next = fresh.frequency.next(next)
                        count++
                    }
                    if (count > 0) t.update(ruleRef, "nextDate", next.toTimestamp())
                    count
                }.await().let { if (it > 0) posted += rule.title }
            }
        }
        return posted
    }
}
