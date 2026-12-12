package com.example.expensecalculator.assistant

import com.example.expensecalculator.data.Analytics
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.DefaultCategories
import com.example.expensecalculator.data.PAYMENT_METHODS
import com.example.expensecalculator.data.Transaction
import com.example.expensecalculator.data.TxType
import com.example.expensecalculator.util.formatMoney
import com.example.expensecalculator.util.label
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** What a tool can see: the open book, its entries and who is asking. */
class ToolContext(
    val book: Book,
    val txs: List<Transaction>,
    val myUid: String?,
    val today: LocalDate,
) {
    fun money(v: Double) = formatMoney(v, book.currency)
}

/**
 * A tool's answer. [text] is complete plain English, shown as-is when there is no model.
 * [data] is the same facts for the model to phrase. [draft] is an entry for the user to confirm.
 */
data class ToolResult(
    val text: String,
    val data: Map<String, Any?> = emptyMap(),
    val draft: DraftEntry? = null,
    val failed: Boolean = false,
)

data class ToolParamSpec(val name: String, val type: String, val description: String, val required: Boolean = false)

data class ToolSpec(val name: String, val description: String, val params: List<ToolParamSpec>)

/**
 * The only way the assistant reads or proposes data. Every number comes from [Analytics],
 * never from the model, so answers match the rest of the app exactly.
 */
object AssistantTools {

    val specs = listOf(
        ToolSpec(
            "spending", "Totals spent and earned in a month, optionally for one category, with the top categories.",
            listOf(
                ToolParamSpec("month", "string", "The user's words: \"this month\", \"last month\", \"november\", or \"2026-11\". Default: this month."),
                ToolParamSpec("category", "string", "A category name or word like \"food\". Leave out for all categories."),
            ),
        ),
        ToolSpec(
            "budgetStatus", "The monthly budget and per-category budgets: how much is used and left.",
            listOf(ToolParamSpec("month", "string", "Which month. Default: this month.")),
        ),
        ToolSpec("balances", "In a split book: who owes whom and the payments that settle everyone up.", emptyList()),
        ToolSpec(
            "findEntries", "Finds individual entries, newest first.",
            listOf(
                ToolParamSpec("text", "string", "Words to match in the title or note."),
                ToolParamSpec("category", "string", "A category name or word."),
                ToolParamSpec("month", "string", "Which month."),
                ToolParamSpec("minAmount", "number", "Only entries of at least this amount."),
                ToolParamSpec("largest", "boolean", "Sort by amount, largest first, instead of by date."),
                ToolParamSpec("type", "string", "\"expense\", \"income\" or \"all\". Default all, but expenses when largest is true."),
                ToolParamSpec("limit", "number", "How many to return, 1–10. Default 5."),
            ),
        ),
        ToolSpec(
            "trend", "Spending for each of the last few months. Use it for averages, for comparing months, and for whether spending is going up or down.",
            listOf(
                ToolParamSpec("months", "number", "How many months, 2–12. Default 6."),
                ToolParamSpec("category", "string", "Only this category."),
            ),
        ),
        ToolSpec(
            "draftEntry", "Prepares a new expense or income for the user to check and save. Never saves by itself.",
            listOf(
                ToolParamSpec("amount", "number", "The amount, a plain number.", required = true),
                ToolParamSpec("title", "string", "Short title, e.g. \"Lunch\"."),
                ToolParamSpec("category", "string", "A category from the list."),
                ToolParamSpec("type", "string", "\"expense\" or \"income\". Default expense."),
                ToolParamSpec("paymentMethod", "string", "One of: ${PAYMENT_METHODS.joinToString()}."),
                ToolParamSpec("date", "string", "The user's own words for the day, copied exactly (\"yesterday\", \"monday\", \"2 days ago\", \"5 dec\"). Don't calculate dates. Leave out for today."),
                ToolParamSpec("paidBy", "string", "Split books: the member's name who paid. Default: me."),
            ),
        ),
    )

    /** "draft_Entry", "DraftEntry", "draft entry" → "draftEntry". Small models vary the spelling. */
    fun canonicalName(name: String): String {
        val key = name.lowercase().filter { it.isLetter() }
        return specs.firstOrNull { it.name.lowercase() == key }?.name ?: name
    }

    fun run(name: String, args: Map<String, Any?>, ctx: ToolContext): ToolResult = try {
        when (canonicalName(name)) {
            "spending" -> spending(args, ctx)
            "budgetStatus" -> budgetStatus(args, ctx)
            "balances" -> balances(ctx)
            "findEntries" -> findEntries(args, ctx)
            "trend" -> trend(args, ctx)
            "draftEntry" -> draftEntry(args, ctx)
            else -> ToolResult("I don't have a tool called “$name”.", failed = true)
        }
    } catch (e: IllegalArgumentException) {
        ToolResult("${e.message}. Try a month name like “November”.", failed = true)
    } catch (e: Exception) {
        ToolResult("That didn't work: ${e.message ?: e.javaClass.simpleName}.", failed = true)
    }

    // --- argument helpers -------------------------------------------------------------------------

    private fun Map<String, Any?>.str(key: String): String? = (this[key] as? String)?.trim()
        ?.takeIf { it.isNotEmpty() && it.lowercase() !in setOf("null", "all", "any", "everything", "none") }
        ?: (this[key] as? Number)?.toString()

    private fun Map<String, Any?>.num(key: String): Double? = when (val v = this[key]) {
        is Number -> v.toDouble()
        is String -> Resolve.amount(v)
        else -> null
    }

    private fun Map<String, Any?>.bool(key: String): Boolean = when (val v = this[key]) {
        is Boolean -> v
        is String -> v.equals("true", ignoreCase = true)
        else -> false
    }

    /** The month asked about. A month that can't be read is an error, never quietly "this month". */
    private fun month(args: Map<String, Any?>, ctx: ToolContext): YearMonth {
        val w = args.str("month") ?: return YearMonth.from(ctx.today)
        return Resolve.month(w, ctx.today)
            ?: throw IllegalArgumentException("I can only look at one month here, and I couldn't tell which month “$w” is")
    }

    private fun Double.round2() = (this * 100).roundToLong() / 100.0

    // --- tools ------------------------------------------------------------------------------------

    private fun spending(args: Map<String, Any?>, ctx: ToolContext): ToolResult {
        val m = month(args, ctx)
        val monthTxs = Analytics.inMonth(ctx.txs, m)
        val catWord = args.str("category")
        if (catWord != null) {
            val cat = Resolve.category(ctx.book, catWord)
                ?: return ToolResult("There's no category like “$catWord” in ${ctx.book.name}.", failed = true)
            val list = monthTxs.filter { it.categoryId == cat.id && it.type != TxType.SETTLEMENT }
            val total = list.sumOf { it.amount }
            val verb = if (cat.forIncome) "earned from" else "spent on"
            val budget = ctx.book.categoryBudgets[cat.id]
            val budgetText = budget?.let { " Its budget is ${ctx.money(it)}, so ${ctx.money(abs(it - total))} ${if (total <= it) "is left" else "over"}." } ?: ""
            return ToolResult(
                "You $verb ${cat.name} ${ctx.money(total)} in ${m.label()} across ${list.size} ${plural(list.size, "entry", "entries")}.$budgetText",
                mapOf(
                    "month" to m.label(), "category" to cat.name, "total" to ctx.money(total), "entries" to list.size,
                    "budget" to budget?.let(ctx::money),
                ),
            )
        }
        val s = Analytics.summary(monthTxs)
        val top = Analytics.byCategory(ctx.book, monthTxs).take(3)
        val topText = if (top.isEmpty()) "" else " Biggest: " + top.joinToString(", ") { "${it.category.name} ${ctx.money(it.amount)}" } + "."
        return ToolResult(
            "In ${m.label()} you spent ${ctx.money(s.expense)} and earned ${ctx.money(s.income)}, " +
                "so the balance is ${ctx.money(s.balance)}.$topText",
            mapOf(
                "month" to m.label(), "spent" to ctx.money(s.expense), "earned" to ctx.money(s.income),
                "balance" to ctx.money(s.balance),
                "topCategories" to top.map { mapOf("category" to it.category.name, "amount" to ctx.money(it.amount), "share" to "${(it.share * 100).toInt()}%") },
            ),
        )
    }

    private fun budgetStatus(args: Map<String, Any?>, ctx: ToolContext): ToolResult {
        val m = month(args, ctx)
        val monthTxs = Analytics.inMonth(ctx.txs, m)
        val overall = Analytics.budgetStatus(ctx.book, monthTxs)
        val cats = Analytics.categoryBudgetStatus(ctx.book, monthTxs)
        if (overall.budget <= 0 && cats.isEmpty()) {
            return ToolResult(
                "${ctx.book.name} has no budget yet. You spent ${ctx.money(overall.spent)} in ${m.label()}. " +
                    "You can set one in More → Budgets.",
                mapOf("month" to m.label(), "budget" to null, "spent" to ctx.money(overall.spent)),
            )
        }
        val projected = Analytics.projectedSpend(monthTxs, m, ctx.today)
        val parts = mutableListOf<String>()
        if (overall.budget > 0) {
            parts += if (overall.remaining >= 0) "You've used ${ctx.money(overall.spent)} of ${ctx.money(overall.budget)} " +
                "(${(overall.ratio * 100).toInt()}%) in ${m.label()}, so ${ctx.money(overall.remaining)} is left."
            else "You're ${ctx.money(-overall.remaining)} over the ${ctx.money(overall.budget)} budget for ${m.label()}."
            if (projected != null && projected > overall.budget && overall.remaining >= 0) {
                parts += "At this pace you'd reach about ${ctx.money(projected)} by month end."
            }
        }
        val over = cats.filter { it.second.remaining < 0 }
        if (over.isNotEmpty()) parts += "Over budget: " + over.joinToString(", ") { "${it.first.name} by ${ctx.money(-it.second.remaining)}" } + "."
        val close = cats.filter { it.second.remaining >= 0 && it.second.ratio >= 0.8f }
        if (close.isNotEmpty()) parts += "Close to the limit: " + close.joinToString(", ") { "${it.first.name} (${(it.second.ratio * 100).toInt()}%)" } + "."
        return ToolResult(
            parts.joinToString(" "),
            mapOf(
                "month" to m.label(),
                "budget" to overall.budget.takeIf { it > 0 }?.let(ctx::money),
                "spent" to ctx.money(overall.spent),
                "left" to overall.budget.takeIf { it > 0 }?.let { ctx.money(overall.remaining) },
                "projectedMonthEnd" to projected?.let(ctx::money),
                "categories" to cats.map {
                    mapOf("category" to it.first.name, "budget" to ctx.money(it.second.budget), "spent" to ctx.money(it.second.spent), "used" to "${(it.second.ratio * 100).toInt()}%")
                },
            ),
        )
    }

    private fun balances(ctx: ToolContext): ToolResult {
        if (!ctx.book.splitMode) {
            return ToolResult("${ctx.book.name} isn't a split book, so nobody owes anyone here. Turn on splitting in the book's settings to track who paid.")
        }
        val balances = Analytics.balances(ctx.book, ctx.txs)
        val plan = Analytics.settlements(balances)
        val name = { id: String -> if (id == ctx.myUid) "you" else ctx.book.memberName(id) }
        val mine = balances.firstOrNull { it.id == ctx.myUid }?.net ?: 0.0
        val me = when {
            mine > 0.005 -> "The group owes you ${ctx.money(mine)}."
            mine < -0.005 -> "You owe ${ctx.money(-mine)}."
            else -> "You're settled up."
        }
        val planText = if (plan.isEmpty()) " Everyone is settled up."
        else " To settle: " + plan.joinToString("; ") { "${name(it.fromUid).replaceFirstChar(Char::uppercase)} pays ${name(it.toUid)} ${ctx.money(it.amount)}" } + "."
        return ToolResult(
            me + planText,
            mapOf(
                "you" to mine.round2(),
                "balances" to balances.map { mapOf("name" to name(it.id), "net" to ctx.money(it.net)) },
                "settleUp" to plan.map { mapOf("from" to name(it.fromUid), "to" to name(it.toUid), "amount" to ctx.money(it.amount)) },
            ),
        )
    }

    private fun findEntries(args: Map<String, Any?>, ctx: ToolContext): ToolResult {
        val type = args.str("type")?.lowercase() ?: if (args.bool("largest")) "expense" else "all"
        var list = ctx.txs.filter {
            when (type) {
                "income" -> it.type == TxType.INCOME
                "expense", "expenses" -> it.type == TxType.EXPENSE
                else -> it.type != TxType.SETTLEMENT
            }
        }
        val described = mutableListOf<String>()
        if (args.str("month") != null) {
            val m = month(args, ctx)
            list = Analytics.inMonth(list, m); described += "in ${m.label()}"
        }
        args.str("category")?.let { w ->
            val cat = Resolve.category(ctx.book, w) ?: return ToolResult("There's no category like “$w”.", failed = true)
            list = list.filter { it.categoryId == cat.id }; described += "in ${cat.name}"
        }
        args.str("text")?.let { w ->
            val q = Resolve.normalize(w)
            list = list.filter { Resolve.normalize(it.title).contains(q) || Resolve.normalize(it.note).contains(q) }
            described += "matching “$w”"
        }
        args.num("minAmount")?.let { min -> list = list.filter { it.amount >= min }; described += "of at least ${ctx.money(min)}" }
        val limit = (args.num("limit")?.toInt() ?: 5).coerceIn(1, 10)
        val sorted = if (args.bool("largest")) list.sortedByDescending { it.amount }
        else list.sortedWith(compareByDescending<Transaction> { it.date }.thenByDescending { it.createdAtMillis })
        val shown = sorted.take(limit)
        val what = described.joinToString(" ").let { if (it.isEmpty()) "" else " $it" }
        val noun = when (type) { "income" -> "income entries"; "expense", "expenses" -> "expenses"; else -> "entries" }
        if (shown.isEmpty()) return ToolResult("I found no $noun$what.", mapOf("count" to 0))
        val lines = shown.joinToString("\n") { tx ->
            "• ${tx.date.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))} — ${tx.title.ifBlank { ctx.book.category(tx.categoryId).name }}: " +
                (if (tx.type == TxType.INCOME) "+" else "") + ctx.money(tx.amount)
        }
        return ToolResult(
            "${list.size} ${if (list.size == 1) noun.removeSuffix("s").replace("entrie", "entry") else noun}$what" + (if (list.size > shown.size) ", the ${if (args.bool("largest")) "largest" else "latest"} ${shown.size}:" else ":") + "\n$lines",
            mapOf(
                "count" to list.size,
                "entries" to shown.map {
                    mapOf(
                        "date" to it.date.toString(), "title" to it.title, "category" to ctx.book.category(it.categoryId).name,
                        "amount" to ctx.money(it.amount), "type" to it.type.key, "by" to ctx.book.memberName(it.paidBy),
                    )
                },
            ),
        )
    }

    private fun trend(args: Map<String, Any?>, ctx: ToolContext): ToolResult {
        val n = (args.num("months")?.toInt() ?: 6).coerceIn(2, 12)
        val catWord = args.str("category")
        val cat = catWord?.let { Resolve.category(ctx.book, it) ?: return ToolResult("There's no category like “$it”.", failed = true) }
        val txs = if (cat == null) ctx.txs else ctx.txs.filter { it.categoryId == cat.id }
        val rows = Analytics.monthlyTrend(txs, YearMonth.from(ctx.today), n)
        val spent = rows.map { it.second.expense }
        val avg = spent.average()
        val (hiM, hi) = rows.maxBy { it.second.expense }.let { it.first to it.second.expense }
        val (loM, lo) = rows.minBy { it.second.expense }.let { it.first to it.second.expense }
        val last = rows.last()
        val prev = rows[rows.size - 2]
        val change = if (prev.second.expense > 0) ((last.second.expense - prev.second.expense) / prev.second.expense * 100).toInt() else null
        val label = { m: YearMonth -> m.format(java.time.format.DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)) }
        val what = cat?.let { " on ${it.name}" } ?: ""
        return ToolResult(
            "Over the last $n months you spent an average of ${ctx.money(avg)} a month$what. " +
                "Highest: ${label(hiM)} (${ctx.money(hi)}); lowest: ${label(loM)} (${ctx.money(lo)}). " +
                (change?.let { "${label(last.first)} so far is ${if (it >= 0) "up" else "down"} ${abs(it)}% on ${label(prev.first)}." } ?: ""),
            mapOf(
                "category" to cat?.name,
                "average" to ctx.money(avg),
                "months" to rows.map { mapOf("month" to it.first.label(), "spent" to ctx.money(it.second.expense), "earned" to ctx.money(it.second.income)) },
                "changeVsPreviousMonth" to change?.let { "$it%" },
            ),
        )
    }

    private fun draftEntry(args: Map<String, Any?>, ctx: ToolContext): ToolResult {
        val amount = args.num("amount")?.takeIf { it > 0 && it < 1e12 }
            ?: return ToolResult("How much was it? I need an amount to add an entry.", failed = true)
        val type = when (args.str("type")?.lowercase()) {
            "income" -> TxType.INCOME
            else -> TxType.EXPENSE
        }
        if (!ctx.book.canAdd(ctx.myUid, type)) {
            return ToolResult(
                "Your role (${ctx.book.accessOf(ctx.myUid).role.label}) can't add ${if (type == TxType.INCOME) "income" else "expenses"} in ${ctx.book.name}. Ask an admin.",
                failed = true,
            )
        }
        val title = args.str("title")
        // A vague category ("Income", "Other") yields to a specific one from the title ("Dividend" → Investment).
        val generic = setOf(DefaultCategories.other.id, DefaultCategories.income.last().id)
        val cat = Resolve.category(ctx.book, args.str("category"), type)?.takeIf { it.id !in generic }
            ?: Resolve.category(ctx.book, title, type)
            ?: Resolve.category(ctx.book, args.str("category"), type)
            ?: if (type == TxType.INCOME) DefaultCategories.income.last() else DefaultCategories.other
        val date = Resolve.date(args.str("date"), ctx.today)?.takeIf { !it.isAfter(ctx.today) } ?: ctx.today
        val payment = Resolve.paymentMethod(args.str("paymentMethod")) ?: PAYMENT_METHODS.first()
        val paidBy = if (ctx.book.splitMode) Resolve.person(ctx.book, args.str("paidBy"), ctx.myUid) else null
        val draft = DraftEntry(type, amount, title?.replaceFirstChar { it.titlecase(Locale.ROOT) } ?: cat.name, cat.id, payment, date, paidBy)
        return ToolResult(
            "Ready to add: ${draft.title}, ${ctx.money(amount)} in ${cat.name}, ${payment}, " +
                "${if (date == ctx.today) "today" else date.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))}" +
                (paidBy?.let { ", paid by ${if (it == ctx.myUid) "you" else ctx.book.memberName(it)}" } ?: "") + ". Check it and tap Save.",
            mapOf("amount" to ctx.money(amount), "title" to draft.title, "category" to cat.name, "date" to date.toString(), "paymentMethod" to payment),
            draft = draft,
        )
    }

    private fun plural(n: Int, one: String, many: String) = if (n == 1) one else many
}
