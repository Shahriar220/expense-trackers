package com.example.expensecalculator.assistant

import com.example.expensecalculator.data.Access
import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.Member
import com.example.expensecalculator.data.Role
import com.example.expensecalculator.data.SplitType
import com.example.expensecalculator.data.Transaction
import com.example.expensecalculator.data.TxType
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.time.LocalDate

/** The test set in `assistant-eval.json`, two sample books, and the scoring. */
object EvalSet {

    val today: LocalDate = LocalDate.of(2026, 12, 12)

    private val people = mapOf("a" to Member("a", "Ahmed", "", null), "b" to Member("b", "Bina", "", null))

    val home = Book(
        id = "home", name = "Home", emoji = "🏠", currency = "BDT", ownerId = "a",
        memberIds = listOf("a", "b"), members = people, invitedEmails = emptyList(), inviteCode = "ABC123",
        monthlyBudget = 40000.0, categoryBudgets = mapOf("food" to 8000.0, "groceries" to 10000.0),
        customCategories = emptyList(), roles = mapOf("b" to Access.of(Role.MEMBER)),
    )

    val trip = home.copy(
        id = "trip", name = "Sylhet trip", emoji = "🌿", monthlyBudget = 0.0, categoryBudgets = emptyMap(),
        splitMode = true, guests = mapOf("g_rahim" to "Rahim"),
    )

    private var n = 0
    private fun tx(
        date: String, amount: Double, cat: String, title: String = "", type: TxType = TxType.EXPENSE,
        by: String = "a", pay: String = "Cash",
    ) = Transaction(
        "t${n++}", type, amount, title, cat, "", pay, LocalDate.parse(date), by, by, "", n.toLong(), null,
        SplitType.EQUAL, emptyMap(),
    )

    val homeTxs = listOf(
        tx("2026-09-01", 85000.0, "salary", "Salary", TxType.INCOME, pay = "Bank"),
        tx("2026-09-03", 25000.0, "rent", "Rent", pay = "Bank"),
        tx("2026-09-10", 7200.0, "groceries", "Monthly bazar"),
        tx("2026-09-18", 3100.0, "food", "Dinner out", by = "b"),
        tx("2026-10-01", 85000.0, "salary", "Salary", TxType.INCOME, pay = "Bank"),
        tx("2026-10-03", 25000.0, "rent", "Rent", pay = "Bank"),
        tx("2026-10-09", 8400.0, "groceries", "Monthly bazar"),
        tx("2026-10-15", 1100.0, "entertainment", "Netflix", pay = "Mobile banking"),
        tx("2026-10-21", 2600.0, "transport", "Uber rides"),
        tx("2026-11-01", 85000.0, "salary", "Salary", TxType.INCOME, pay = "Bank"),
        tx("2026-11-03", 25000.0, "rent", "Rent", pay = "Bank"),
        tx("2026-11-08", 9900.0, "groceries", "Monthly bazar", by = "b"),
        tx("2026-11-12", 4200.0, "food", "Birthday dinner"),
        tx("2026-11-15", 1100.0, "entertainment", "Netflix", pay = "Mobile banking"),
        tx("2026-11-20", 3400.0, "transport", "Fuel", pay = "Card"),
        tx("2026-11-27", 2400.0, "bills", "Electricity", pay = "Bank"),
        tx("2026-12-01", 85000.0, "salary", "Salary", TxType.INCOME, pay = "Bank"),
        tx("2026-12-03", 25000.0, "rent", "Rent", pay = "Bank"),
        tx("2026-12-05", 6100.0, "groceries", "Monthly bazar", by = "b"),
        tx("2026-12-07", 5300.0, "food", "Lunches"),
        tx("2026-12-09", 3800.0, "shopping", "Winter jacket", pay = "Card"),
        tx("2026-12-10", 1100.0, "entertainment", "Netflix", pay = "Mobile banking"),
        tx("2026-12-11", 950.0, "transport", "Pathao"),
    )

    val tripTxs = listOf(
        tx("2026-12-05", 9000.0, "travel", "Hotel", by = "a", pay = "Card"),
        tx("2026-12-05", 2400.0, "food", "Dinner", by = "b"),
        tx("2026-12-06", 1800.0, "transport", "Microbus", by = "g_rahim"),
        tx("2026-12-06", 1500.0, "food", "Tea garden lunch", by = "a"),
    )

    fun context(book: String, uid: String = "a") = when (book) {
        "trip" -> ToolContext(trip, tripTxs, uid, today)
        else -> ToolContext(home, homeTxs, uid, today)
    }

    data class Case(val book: String, val q: String, val kind: String, val expect: JsonObject?, val help: String?)

    /** The main set (the rules were tuned on it). */
    val cases: List<Case> by lazy { load("assistant-eval.json") }

    /** Held-out phrasings the rules were not tuned on. */
    val hard: List<Case> by lazy { load("assistant-eval-hard.json") }

    fun load(file: String): List<Case> {
        val text = javaClass.classLoader!!.getResourceAsStream(file)!!.bufferedReader().readText()
        return JsonParser.parseString(text).asJsonObject.getAsJsonArray("cases").map { el ->
            val o = el.asJsonObject
            val kind = listOf("draft", "tool", "help", "none").first { o.has(it) }
            Case(
                book = o.get("book").asString, q = o.get("q").asString, kind = kind,
                expect = o.get(kind)?.takeIf { it.isJsonObject }?.asJsonObject,
                help = o.get("help")?.asString,
            )
        }
    }

    /** Null when [reply] passes [case]; otherwise what went wrong. */
    fun check(case: Case, reply: AssistantReply): String? {
        val ctx = context(case.book)
        return when (case.kind) {
            "draft" -> {
                val d = reply.draft ?: return "no draft (said: ${reply.text.take(80)})"
                val e = case.expect!!
                val wrong = buildList {
                    e.get("type")?.asString?.let { if (d.type.key != it) add("type ${d.type.key}") }
                    e.get("amount")?.asDouble?.let { if (kotlin.math.abs(d.amount - it) > 0.001) add("amount ${d.amount}") }
                    e.get("categoryId")?.asString?.let { if (d.categoryId != it) add("category ${d.categoryId}") }
                    e.get("paymentMethod")?.asString?.let { if (d.paymentMethod != it) add("payment ${d.paymentMethod}") }
                    e.get("date")?.asString?.let { if (d.date.toString() != it) add("date ${d.date}") }
                    e.get("paidBy")?.asString?.let { if (d.paidBy != it) add("paidBy ${d.paidBy}") }
                }
                wrong.takeIf { it.isNotEmpty() }?.joinToString()
            }
            "tool" -> {
                val e = case.expect!!
                val name = e.get("name").asString
                if (reply.tool != name) return "tool ${reply.tool} (said: ${reply.text.take(60)})"
                val a = reply.toolArgs
                val wrong = e.getAsJsonObject("args").entrySet().mapNotNull { (k, v) ->
                    val got = a[k]
                    val ok = when (k) {
                        "month" -> Resolve.month(got?.toString(), today)?.toString() == v.asString
                        "category" -> Resolve.category(ctx.book, got?.toString())?.id == v.asString
                        "months" -> (got as? Number)?.toInt() == v.asInt || got?.toString()?.toDoubleOrNull()?.toInt() == v.asInt
                        "largest" -> got == true || got?.toString() == "true"
                        "text" -> got?.toString()?.lowercase()?.contains(v.asString) == true
                        else -> got?.toString() == v.asString
                    }
                    if (ok) null else "$k=$got"
                }
                wrong.takeIf { it.isNotEmpty() }?.joinToString()
            }
            "help" -> when {
                reply.draft != null || reply.tool != null -> "used ${reply.tool ?: "a draft"} instead of help"
                !reply.text.replace("->", "→").contains(case.help!!) -> "help didn't mention “${case.help}”: ${reply.text.take(80)}"
                else -> null
            }
            else -> if (reply.draft != null || reply.tool != null) "should have declined, used ${reply.tool}" else null
        }
    }
}
