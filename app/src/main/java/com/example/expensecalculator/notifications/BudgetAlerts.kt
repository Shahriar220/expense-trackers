package com.example.expensecalculator.notifications

import android.content.Context
import com.example.expensecalculator.data.Analytics
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.SettingsRepository
import com.example.expensecalculator.data.Transaction
import com.example.expensecalculator.util.formatMoney
import java.time.YearMonth
import com.example.expensecalculator.util.tr

/** Fires a notification once per month when a budget passes 80% and again at 100%. */
object BudgetAlerts {

    suspend fun check(context: Context, settings: SettingsRepository, book: Book, monthTxs: List<Transaction>) {
        if (!settings.current().notifyBudget) return
        val month = YearMonth.now()
        val overall = Analytics.budgetStatus(book, monthTxs)
        if (overall.budget > 0) {
            maybeAlert(context, settings, book, "all", "Monthly budget", overall.ratio, overall.spent, overall.budget, month)
        }
        Analytics.categoryBudgetStatus(book, monthTxs).forEach { (cat, st) ->
            maybeAlert(context, settings, book, cat.id, cat.label, st.ratio, st.spent, st.budget, month)
        }
    }

    private suspend fun maybeAlert(
        context: Context, settings: SettingsRepository, book: Book, key: String, label: String,
        ratio: Float, spent: Double, budget: Double, month: YearMonth,
    ) {
        val level = when {
            ratio >= 1f -> 100
            ratio >= 0.8f -> 80
            else -> return
        }
        if (!settings.markAlertOnce("${book.id}|$key|$month|$level")) return
        val title = if (level == 100) tr("Over budget: {0}", label) else tr("{0} is at {1}%", label, (ratio * 100).toInt())
        val text = tr("{0}: spent {1} of {2} this month.", "${book.emoji} ${book.name}", formatMoney(spent, book.currency), formatMoney(budget, book.currency))
        NotificationHelper.show(
            context, NotificationHelper.CH_BUDGET, ("budget" + book.id + key).hashCode(), title, text, book.id
        )
    }
}
