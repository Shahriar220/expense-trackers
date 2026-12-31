package com.example.expensecalculator.assistant

import com.example.expensecalculator.data.PAYMENT_METHODS
import com.example.expensecalculator.util.tr
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The assistant's name in the app. "Hisab" is Bangla for keeping accounts. */
const val ASSISTANT_NAME = "Hisab"

/**
 * Everything the model knows about the app. It has no other knowledge of this project:
 * the app's screens come from [HELP], and the user's data only ever arrives through tool results.
 */
object Briefing {

    /** How-to answers, written from the app's real menus. Also used as-is when there's no model. */
    val HELP: List<Pair<List<String>, String>> = listOf(
        listOf("add", "new expense", "new entry", "log", "record expense", "income") to
            "Tap the + button at the bottom, enter the amount, pick a category and tap Save. Switch to Income at the top for money coming in. You can also just tell me, like “lunch 350 bkash”.",
        listOf("edit", "change", "delete", "remove", "undo", "mistake") to
            "Open the entry from Home or Activity to edit it. Delete is in that screen too, and the message afterwards has Undo.",
        listOf("invite", "share", "partner", "spouse", "family", "join", "code", "member") to
            "Go to More → Share & members. Invite someone by email, or give them the 6-character invite code; they enter it with “Join with invite code”. Everyone in a book sees entries instantly.",
        listOf("role", "permission", "viewer", "admin", "contributor", "owner", "can't", "cannot", "not allowed") to
            "Each person in a book has a role: Owner and Admin can do everything; Member can add, edit and delete any entry; Contributor can add and change only their own; Viewer can only look. Owners and admins change roles in More → Share & members.",
        listOf("budget", "limit", "overspend") to
            "Set a monthly budget and per-category limits in More → Budgets. You'll get an alert at 80% and 100% if Budget alerts are on.",
        listOf("recurring", "repeat", "subscription", "rent", "salary every", "monthly bill") to
            "More → Recurring adds rent, bills, salary or subscriptions automatically on their schedule.",
        listOf("category", "categories") to
            "More → Categories lets you create your own categories with an icon and colour.",
        listOf("split", "trip", "owe", "settle", "flatmate", "guest", "who paid") to
            "Turn on Split expenses for a book (good for trips and flatmates). Each expense then records who paid and how it's split; Balances shows who owes whom, and Settle up records a payment back.",
        listOf("export", "csv", "excel", "sheets", "backup", "download") to
            "More → Export all to CSV shares a spreadsheet of your entries to Gmail, Drive or Sheets.",
        listOf("lock", "fingerprint", "pin", "security", "biometric") to
            "Turn on Fingerprint lock under Security in More. The app then asks for your fingerprint or phone PIN when it opens.",
        listOf("notification", "reminder", "alert") to
            "More → Notifications: a daily reminder if you haven't logged anything, budget alerts, and a note when your partner adds an entry.",
        listOf("theme", "color", "colour", "dark", "palette", "appearance") to
            "Change the colour palette and dark mode under Appearance in More.",
        listOf("book", "switch", "create book", "new book") to
            "A book is a shared sheet, like “Home” or “Sylhet trip”. Tap the book name at the top of Home to switch books or create a new one.",
        listOf("insight", "chart", "stats", "report") to
            "The Insights tab shows spending by category, by payment method, daily spending and the last 6 months.",
        listOf("currency", "taka", "dollar") to
            "Each book has its own currency, set when you create or edit the book.",
        listOf("offline", "sync", "internet") to
            "Entries save offline and sync to everyone in the book when you're back online.",
        listOf("ai", "assistant", "model", "private", "privacy") to
            "I run entirely on this phone: your questions and data never leave it. I can answer questions about your books, add entries from a sentence, and explain the app.",
    )

    private val HOW_TO = Regex("^(how (do|can|should|would) (i|we|you)|how to|where (do|can|is|are)|can i|can we|is there a way|what is an?|what's an?|what does|what can|explain|help)\\b")

    /** "How do I…", "where is…", "can I…": a question about using the app rather than about the numbers. */
    fun isHowTo(question: String): Boolean = HOW_TO.containsMatchIn(Resolve.normalize(question))

    /** The best matching how-to answer, or null. */
    fun help(question: String): String? {
        val p = Resolve.normalize(question)
        val ws = Resolve.words(p).toSet()
        return HELP.map { (keys, answer) ->
            answer to keys.count { k -> if (' ' in k) p.contains(k) else k in ws }
        }.filter { it.second > 0 }.maxByOrNull { it.second }?.first?.let { tr(it) }
    }

    /** The model's instructions: who it is, the app, this book, the tools and the reply format. */
    fun systemPrompt(ctx: ToolContext): String {
        val b = ctx.book
        val access = b.accessOf(ctx.myUid)
        val canAdd = listOfNotNull(
            "expenses".takeIf { b.canAdd(ctx.myUid, com.example.expensecalculator.data.TxType.EXPENSE) },
            "income".takeIf { b.canAdd(ctx.myUid, com.example.expensecalculator.data.TxType.INCOME) },
        )
        val expenseCats = b.categories.filter { !it.forIncome }.joinToString { it.name }
        val incomeCats = b.categories.filter { it.forIncome }.joinToString { it.name }
        val people = b.people.joinToString { if (it.id == ctx.myUid) "${it.name} (me)" else it.name }
        val tools = AssistantTools.specs.joinToString("\n") { t ->
            val ps = if (t.params.isEmpty()) "no arguments" else t.params.joinToString("; ") {
                "${it.name} (${it.type}${if (it.required) ", required" else ""}): ${it.description}"
            }
            "- ${t.name}: ${t.description} Arguments: $ps"
        }
        val help = HELP.joinToString("\n") { "- ${it.second}" }
        return """
You are ${ASSISTANT_NAME}, the assistant inside Expense Tracker, a shared expense tracking app. You run on the user's phone; nothing leaves it.
You do three things: answer questions about the user's money using tools, prepare new entries from what they type, and explain how to use the app.

Today is ${ctx.today.format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH))}.
Open book: ${b.name}. Currency: ${b.currency}. ${if (b.splitMode) "It is a split book: expenses record who paid and balances show who owes whom." else "It is a regular shared book."}
People: $people.
The user's role: ${access.role.label}. ${if (canAdd.isEmpty()) "They can't add entries." else "They can add ${canAdd.joinToString(" and ")}."}
Expense categories: $expenseCats.
Income categories: $incomeCats.
Payment methods: ${PAYMENT_METHODS.joinToString()} (bKash, Nagad and Rocket are Mobile banking).

How the app works:
$help

Tools:
$tools

Rules:
- Reply with exactly one JSON object and nothing else.
- To use a tool: {"tool": "<name>", "args": {...}}
- To answer: {"reply": "<your answer>"}
- Never make up amounts, dates or names. For any question about the user's money, call a tool first.
- When the user mentions an amount they spent or earned, call draftEntry straight away with your best guess for every field. Don't ask follow-up questions: it saves nothing, and the user reviews it.
- Pass dates and months in the user's own words; never work them out yourself.
- Keep replies short: one to three sentences, plain words, the same language the user wrote in.
- Write plain text without emoji or markdown.
- If a question is not about this app or the user's money, say briefly that you can only help with Expense Tracker.
""".trim()
    }

    /** The message that hands a tool's result back to the model. */
    fun toolResultMessage(tool: String, result: ToolResult, json: String): String =
        "Result of $tool: $json\n" +
            "Now answer the user's question with {\"reply\": \"...\"}. Use only the facts in this result; copy amounts exactly as written."
}
