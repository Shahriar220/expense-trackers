package com.example.expensecalculator.data

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** Tasks live at books/{bookId}/tasks, so everyone in the book shares the same list. */
class TaskRepository(private val db: FirebaseFirestore) {

    private fun tasks(bookId: String) =
        db.collection("books").document(bookId).collection("tasks")

    /** Every task in the book, live. Lists are small, so filtering happens on the phone. */
    fun observe(bookId: String): Flow<List<WorkTask>> = callbackFlow {
        val reg = tasks(bookId).addSnapshotListener { snap, err ->
            if (err != null) {
                trySend(emptyList()); return@addSnapshotListener
            }
            trySend(snap?.documents.orEmpty().map(WorkTask::from))
        }
        awaitClose { reg.remove() }
    }

    /** Saves without waiting for the server so it works offline. Returns the task's id. */
    fun save(bookId: String, task: WorkTask, editorUid: String): String {
        val data = task.toMap().toMutableMap()
        data["updatedAt"] = FieldValue.serverTimestamp()
        data["updatedBy"] = editorUid
        return if (task.id.isBlank()) {
            data["createdAt"] = FieldValue.serverTimestamp()
            val ref = tasks(bookId).document()
            ref.set(data)
            ref.id
        } else {
            tasks(bookId).document(task.id).update(data)
            task.id
        }
    }

    /** Only the status fields, so an assignee with a view-only role may tick off their own task. */
    fun setStatus(bookId: String, task: WorkTask, status: TaskStatus, completedAt: java.time.LocalDate?, editorUid: String) {
        tasks(bookId).document(task.id).update(
            mapOf(
                "status" to status.key,
                "completedAt" to completedAt?.toTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
                "updatedBy" to editorUid,
            )
        )
    }

    fun delete(bookId: String, taskId: String) {
        tasks(bookId).document(taskId).delete()
    }

    fun restore(bookId: String, task: WorkTask) {
        val data = task.toMap().toMutableMap()
        data["createdAt"] = com.google.firebase.Timestamp(java.util.Date(task.createdAtMillis))
        data["updatedAt"] = FieldValue.serverTimestamp()
        tasks(bookId).document(task.id).set(data)
    }
}
