package com.example.expensecalculator.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.expensecalculator.container
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.TxType
import com.example.expensecalculator.data.displayNameOrEmail
import com.example.expensecalculator.util.formatMoney
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.concurrent.TimeUnit
import com.example.expensecalculator.util.tr
import com.example.expensecalculator.util.trn

object WorkScheduler {
    fun scheduleSync(context: Context) {
        val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork("sync", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun scheduleReminder(context: Context, enabled: Boolean, hour: Int, minute: Int) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork("reminder"); return
        }
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(hour, minute)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val req = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork("reminder", ExistingPeriodicWorkPolicy.UPDATE, req)
    }
}

/**
 * Runs every ~15 minutes in the background (no server needed):
 *  - posts due recurring transactions
 *  - notifies about transactions other members added
 *  - fires budget alerts
 */
class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext.container
        if (!c.firebaseReady) return Result.success()
        val user = c.auth.currentUser ?: return Result.success()
        val settings = c.settings.current()
        return try {
            val books = FirebaseFirestore.getInstance().collection("books")
                .whereArrayContains("memberIds", user.uid).get().await().documents.map(Book::from)
            for (book in books) {
                val posted = c.transactions.processDueRules(book.id, user.uid, user.displayNameOrEmail)
                if (posted.isNotEmpty() && settings.notifyRecurring) {
                    NotificationHelper.show(
                        applicationContext, NotificationHelper.CH_RECURRING, ("rec" + book.id).hashCode(),
                        tr("Recurring added to {0}", book.name), posted.joinToString(", "), book.id,
                    )
                }
                notifyNewFromOthers(book, user.uid, settings.notifyNewTransactions && !settings.serverPush)
                val month = YearMonth.now()
                val monthTxs = c.transactions.getRange(book.id, month.atDay(1), month.plusMonths(1).atDay(1))
                BudgetAlerts.check(applicationContext, c.settings, book, monthTxs)
            }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    private suspend fun notifyNewFromOthers(book: Book, myUid: String, enabled: Boolean) {
        val c = applicationContext.container
        val now = System.currentTimeMillis()
        val since = c.settings.lastCheck(book.id)
        c.settings.setLastCheck(book.id, now)
        if (since == null || !enabled) return
        val fresh = c.transactions.getCreatedSince(book.id, since).filter { it.createdBy != myUid }
        if (fresh.isEmpty()) return
        val title: String
        val text: String
        if (fresh.size == 1) {
            val t = fresh.first()
            val who = t.createdByName.ifBlank { book.memberName(t.createdBy) }
            val amount = formatMoney(t.amount, book.currency)
            title = when (t.type) {
                TxType.INCOME -> tr("{0} added income {1}", who, amount)
                TxType.EXPENSE -> tr("{0} spent {1}", who, amount)
                TxType.SETTLEMENT -> tr("{0} recorded a payment of {1}", who, amount)
            }
            text = "${t.title.ifBlank { book.category(t.categoryId).label }} · ${book.emoji} ${book.name}"
        } else {
            title = trn("{0} new transaction in {1}", "{0} new transactions in {1}", fresh.size, book.name)
            text = fresh.take(5).joinToString("\n") {
                "${it.createdByName}: ${it.title.ifBlank { book.category(it.categoryId).label }} " +
                    formatMoney(it.amount, book.currency)
            }
        }
        NotificationHelper.show(
            applicationContext, NotificationHelper.CH_ACTIVITY, ("new" + book.id).hashCode(), title, text, book.id
        )
    }
}

/** Daily nudge, skipped if the user already logged something today. */
class ReminderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext.container
        if (!c.firebaseReady) return Result.success()
        val user = c.auth.currentUser ?: return Result.success()
        if (!c.settings.current().dailyReminder) return Result.success()
        val bookId = c.settings.current().currentBookId
        val loggedToday = runCatching {
            bookId != null && c.transactions.getRange(bookId, LocalDate.now(), LocalDate.now().plusDays(1))
                .any { it.createdBy == user.uid }
        }.getOrDefault(false)
        if (!loggedToday) {
            NotificationHelper.show(
                applicationContext, NotificationHelper.CH_REMINDER, 4242,
                tr("Log today's expenses"), tr("Takes 10 seconds — keep your shared book up to date."),
                bookId, openAdd = true,
            )
        }
        return Result.success()
    }
}
