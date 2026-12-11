package com.example.expensecalculator.data

import java.time.LocalDate
import java.time.YearMonth

data class MonthSummary(
    val income: Double,
    val expense: Double,
) {
    val balance get() = income - expense
}

data class CategoryTotal(val category: Category, val amount: Double, val share: Float, val count: Int)

data class MemberShare(
    val uid: String,
    val name: String,
    val paid: Double,
    val fairShare: Double,
) {
    /** Positive: others owe this member. Negative: this member owes. */
    val balance get() = paid - fairShare
}

/** A person's position in a split book. */
data class PersonBalance(
    val id: String,
    val name: String,
    val isGuest: Boolean,
    /** Total they paid for group expenses. */
    val paid: Double,
    /** Their part of group expenses. */
    val share: Double,
    /** Settle-up payments they made / received. */
    val sent: Double,
    val received: Double,
) {
    /** Positive: the group owes them. Negative: they owe the group. */
    val net get() = Math.round((paid - share + sent - received) * 100.0) / 100.0
}

data class Settlement(val fromUid: String, val toUid: String, val amount: Double)

data class BudgetStatus(val budget: Double, val spent: Double) {
    val ratio: Float get() = if (budget <= 0) 0f else (spent / budget).toFloat()
    val remaining get() = budget - spent
}

object Analytics {

    fun summary(txs: List<Transaction>) = MonthSummary(
        income = txs.filter { it.type == TxType.INCOME }.sumOf { it.amount },
        expense = txs.filter { it.type == TxType.EXPENSE }.sumOf { it.amount },
    )

    fun inMonth(txs: List<Transaction>, month: YearMonth) =
        txs.filter { YearMonth.from(it.date) == month }

    fun byCategory(book: Book, txs: List<Transaction>, type: TxType = TxType.EXPENSE): List<CategoryTotal> {
        val filtered = txs.filter { it.type == type }
        val total = filtered.sumOf { it.amount }
        return filtered.groupBy { it.categoryId }
            .map { (id, list) ->
                val sum = list.sumOf { it.amount }
                CategoryTotal(book.category(id), sum, if (total > 0) (sum / total).toFloat() else 0f, list.size)
            }
            .sortedByDescending { it.amount }
    }

    /** Expense totals for each of the [count] months ending at [end]. */
    fun monthlyTrend(txs: List<Transaction>, end: YearMonth, count: Int): List<Pair<YearMonth, MonthSummary>> =
        (count - 1 downTo 0).map { back ->
            val m = end.minusMonths(back.toLong())
            m to summary(inMonth(txs, m))
        }

    fun dailyExpenses(txs: List<Transaction>, month: YearMonth): List<Double> {
        val byDay = txs.filter { it.type == TxType.EXPENSE && YearMonth.from(it.date) == month }
            .groupBy { it.date.dayOfMonth }
        return (1..month.lengthOfMonth()).map { d -> byDay[d]?.sumOf { it.amount } ?: 0.0 }
    }

    // ------------------------------------------------------------ Splitting

    private fun round2(v: Double) = Math.round(v * 100.0) / 100.0

    /**
     * How much of [tx] each person owes, in money. Splits with no entries fall back to
     * "equally among [everyone]". Equal splits hand out leftover paisa/cents one at a time
     * so the parts always add up to the exact amount.
     */
    fun shareOf(tx: Transaction, everyone: List<String>): Map<String, Double> {
        if (tx.type != TxType.EXPENSE) return emptyMap()
        val splits = tx.splits.filterValues { it > 0 }
        return when {
            splits.isEmpty() || tx.splitType == SplitType.EQUAL -> {
                // Sorted so the leftover cent lands on the same person on every device (web sorts too).
                val ids = splits.keys.sorted().ifEmpty { everyone }
                if (ids.isEmpty()) return emptyMap()
                val cents = Math.round(tx.amount * 100)
                val base = cents / ids.size
                val extra = (cents % ids.size).toInt()
                ids.mapIndexed { i, id -> id to (base + if (i < extra) 1 else 0) / 100.0 }.toMap()
            }
            tx.splitType == SplitType.EXACT -> splits
            else -> { // SHARES
                val total = splits.values.sum()
                splits.mapValues { (_, w) -> round2(tx.amount * w / total) }
            }
        }
    }

    /**
     * Everyone's position in a split book across [txs] (pass all-time transactions):
     * what they paid, their share of the expenses, and payments sent/received to settle up.
     */
    fun balances(book: Book, txs: List<Transaction>): List<PersonBalance> {
        val everyone = book.peopleIds
        val paid = mutableMapOf<String, Double>()
        val share = mutableMapOf<String, Double>()
        val sent = mutableMapOf<String, Double>()
        val received = mutableMapOf<String, Double>()
        for (tx in txs) when (tx.type) {
            TxType.EXPENSE -> {
                paid.merge(tx.paidBy, tx.amount, Double::plus)
                shareOf(tx, everyone).forEach { (id, v) -> share.merge(id, v, Double::plus) }
            }
            TxType.SETTLEMENT -> {
                val to = tx.settledTo ?: continue
                sent.merge(tx.paidBy, tx.amount, Double::plus)
                received.merge(to, tx.amount, Double::plus)
            }
            TxType.INCOME -> Unit
        }
        // Include people who have left but still appear in old expenses.
        val ids = (everyone + paid.keys + share.keys + sent.keys + received.keys).distinct()
        return ids.map { id ->
            PersonBalance(
                id = id, name = book.memberName(id), isGuest = book.guests.containsKey(id),
                paid = round2(paid[id] ?: 0.0), share = round2(share[id] ?: 0.0),
                sent = round2(sent[id] ?: 0.0), received = round2(received[id] ?: 0.0),
            )
        }
    }

    /**
     * Who paid what for shared expenses this period. Respects each expense's split;
     * old expenses without one are split equally among all members.
     */
    fun memberShares(book: Book, txs: List<Transaction>): List<MemberShare> {
        if (book.memberIds.isEmpty()) return emptyList()
        return balances(book, txs.filter { it.type == TxType.EXPENSE })
            .filter { it.id in book.memberIds || it.paid > 0 || it.share > 0 }
            .map { MemberShare(it.id, it.name, it.paid, it.share) }
            .sortedByDescending { it.paid }
    }

    @JvmName("settlementsForShares")
    fun settlements(shares: List<MemberShare>): List<Settlement> =
        settle(shares.associate { it.uid to it.balance })

    @JvmName("settlementsForBalances")
    fun settlements(balances: List<PersonBalance>): List<Settlement> =
        settle(balances.associate { it.id to it.net })

    /**
     * Fewest practical payments that bring every balance to zero: the person who owes the
     * most pays the person owed the most, repeatedly.
     */
    fun settle(nets: Map<String, Double>): List<Settlement> {
        val debtors = nets.filterValues { it < -0.009 }.map { it.key to -it.value }
            .sortedByDescending { it.second }.toMutableList()
        val creditors = nets.filterValues { it > 0.009 }.map { it.key to it.value }
            .sortedByDescending { it.second }.toMutableList()
        val result = mutableListOf<Settlement>()
        while (debtors.isNotEmpty() && creditors.isNotEmpty()) {
            val (d, owe) = debtors.first()
            val (c, due) = creditors.first()
            val pay = round2(minOf(owe, due))
            if (pay >= 0.01) result += Settlement(d, c, pay)
            debtors[0] = d to owe - pay
            creditors[0] = c to due - pay
            if (debtors[0].second < 0.01) debtors.removeAt(0)
            if (creditors[0].second < 0.01) creditors.removeAt(0)
            debtors.sortByDescending { it.second }
            creditors.sortByDescending { it.second }
        }
        return result
    }

    fun budgetStatus(book: Book, monthTxs: List<Transaction>): BudgetStatus =
        BudgetStatus(book.monthlyBudget, summary(monthTxs).expense)

    fun categoryBudgetStatus(book: Book, monthTxs: List<Transaction>): List<Pair<Category, BudgetStatus>> {
        val spent = monthTxs.filter { it.type == TxType.EXPENSE }
            .groupBy { it.categoryId }.mapValues { (_, l) -> l.sumOf { it.amount } }
        return book.categoryBudgets.map { (id, b) -> book.category(id) to BudgetStatus(b, spent[id] ?: 0.0) }
            .sortedByDescending { it.second.ratio }
    }

    /** Average daily spend so far this month projected to month end. */
    fun projectedSpend(monthTxs: List<Transaction>, month: YearMonth, today: LocalDate = LocalDate.now()): Double? {
        if (YearMonth.from(today) != month) return null
        val spent = summary(monthTxs).expense
        return spent / today.dayOfMonth * month.lengthOfMonth()
    }
}
