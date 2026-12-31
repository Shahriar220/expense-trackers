package com.example.expensecalculator.assistant

import com.example.expensecalculator.data.DefaultCategories
import com.example.expensecalculator.data.PAYMENT_METHODS
import com.example.expensecalculator.data.TxType
import com.example.expensecalculator.util.Language
import com.example.expensecalculator.util.asciiDigits
import com.example.expensecalculator.util.tr
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import java.time.YearMonth

/** One line of a chat with the model. */
data class Turn(val fromUser: Boolean, val text: String)

/** Any text model that continues a chat. LiteRT-LM on the phone; a scripted fake in tests. */
interface LlmEngine {
    suspend fun generate(system: String, turns: List<Turn>): String
}

/** What the assistant says back. [draft] opens the Add form pre-filled; nothing is saved without the user. */
data class AssistantReply(
    val text: String,
    val draft: DraftEntry? = null,
    /** The tool that produced the facts, for tests and the "how I got this" hint. */
    val tool: String? = null,
    /** The arguments that tool was called with. */
    val toolArgs: Map<String, Any?> = emptyMap(),
    /** False when the answer came from the built-in rules instead of the model. */
    val byModel: Boolean = false,
)

/**
 * Runs one question. The built-in rules go first: when they understand the message (an entry like
 * "lunch 350 bkash", or a common question), their answer is instant and exact. Everything else goes to
 * the model, which picks a tool; the app computes the answer and the model phrases it. If the model
 * fails, the rules answer as best they can.
 *
 * Rules first because testing showed small on-device models are slower and less accurate than the rules
 * on the messages the rules understand, and that their wrong answers look just as confident.
 */
class Assistant(
    private val engine: LlmEngine?,
    /** [Mode.MODEL_ONLY] is only for measuring a model on its own. */
    private val mode: Mode = Mode.RULES_FIRST,
) {
    enum class Mode {
        /** The rules answer what they understand; the model gets the rest. */
        RULES_FIRST,
        /** The model answers; explicit details in the user's words (a date, "bkash") correct its drafts; rules if it fails. */
        MODEL_FIRST,
        /** For measuring a model on its own. */
        MODEL_ONLY,
    }


    private val gson = Gson()

    suspend fun ask(question: String, history: List<Turn>, ctx: ToolContext): AssistantReply {
        val q = question.trim()
        if (q.isEmpty()) return AssistantReply(tr("Ask me about your spending, or tell me what you spent."))
        if (engine == null) return rules(q, ctx)
        if (mode == Mode.RULES_FIRST) confident(q, ctx)?.let { return it }
        val answer = try {
            withModel(q, history, ctx)
        } catch (e: Exception) {
            if (mode == Mode.MODEL_ONLY) throw e
            null
        }
        return answer ?: if (mode != Mode.MODEL_ONLY) rules(q, ctx) else AssistantReply("(no usable answer from the model)")
    }

    // --- with the model ---------------------------------------------------------------------------

    private suspend fun withModel(q: String, history: List<Turn>, ctx: ToolContext): AssistantReply? {
        val engine = engine ?: return null
        val system = Language.inEnglish { Briefing.systemPrompt(ctx) }
        val turns = history.takeLast(MAX_HISTORY).toMutableList()
        turns += Turn(true, q)
        var lastTool: String? = null
        var lastArgs: Map<String, Any?> = emptyMap()
        // The model reads the result in English; people see it in their language.
        var lastResult: ToolResult? = null
        var lastFacts: ToolResult? = null
        repeat(MAX_STEPS) {
            val raw = engine.generate(system, turns)
            val msg = parse(raw)
            when {
                msg?.tool != null -> {
                    val result = AssistantTools.run(msg.tool, msg.args, ctx)
                    // A draft or a refusal needs no rewording: show it with the form.
                    if (msg.tool == "draftEntry" && result.draft != null && mode != Mode.MODEL_ONLY) {
                        val fixed = correctDraft(result.draft, q, ctx)
                        val r = if (fixed == result.draft) result else AssistantTools.run("draftEntry", draftArgs(fixed, ctx), ctx)
                        return AssistantReply(r.text, r.draft, msg.tool, msg.args, byModel = true)
                    }
                    if (msg.tool == "draftEntry" || result.failed) {
                        return AssistantReply(result.text, result.draft, msg.tool, msg.args, byModel = true)
                    }
                    val facts = Language.inEnglish { AssistantTools.run(msg.tool, msg.args, ctx) }
                    lastTool = msg.tool; lastArgs = msg.args; lastResult = result; lastFacts = facts
                    turns += Turn(false, raw.trim())
                    turns += Turn(true, Briefing.toolResultMessage(msg.tool, facts, gson.toJson(facts.data)))
                }
                msg?.reply != null -> {
                    val result = lastResult
                    if (result == null) {
                        // Answered without looking anything up. Fine for app help; for a money question, use the rules.
                        if (!Briefing.isHowTo(q) && (RuleRouter.route(q, ctx) != null || QuickEntry.parse(q, ctx.book, ctx.myUid, ctx.today) != null)) return null
                        return AssistantReply(msg.reply, byModel = true)
                    }
                    // Every number in the reply must come from the tool's result; otherwise show the result itself.
                    return if (Grounding.ok(msg.reply, lastFacts?.text + " " + gson.toJson(lastFacts?.data)))
                        AssistantReply(msg.reply, tool = lastTool, toolArgs = lastArgs, byModel = true)
                    else AssistantReply(result.text, tool = lastTool, toolArgs = lastArgs, byModel = false)
                }
                else -> return lastResult?.let { AssistantReply(it.text, tool = lastTool, toolArgs = lastArgs) }
            }
        }
        return lastResult?.let { AssistantReply(it.text, tool = lastTool, toolArgs = lastArgs) }
    }

    private data class ModelMessage(val tool: String?, val args: Map<String, Any?>, val reply: String?)

    /** Reads the model's JSON, forgiving code fences, extra text around it, and plain-text answers. */
    private fun parse(raw: String): ModelMessage? {
        val text = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return text.takeIf { it.isNotBlank() }?.let { ModelMessage(null, emptyMap(), it) }
        val obj: JsonObject = try {
            JsonParser.parseString(text.substring(start, end + 1)).asJsonObject
        } catch (e: Exception) {
            return loose(text)
        }
        loose(obj)?.let { return it }
        // Accept {"tool": "x", "args": {}} and the nested {"tool": {"name": "x", "args": {}}} some models prefer.
        val call: JsonObject = obj.get("tool")?.takeIf { it.isJsonObject }?.asJsonObject ?: obj
        val tool = obj.get("tool")?.takeIf { it.isJsonPrimitive }?.asString
            ?: call.get("name")?.takeIf { it.isJsonPrimitive && (call.has("args") || call.has("arguments") || call !== obj) }?.asString
        val argsEl = call.get("args") ?: call.get("arguments") ?: call.get("parameters")
        val args: Map<String, Any?> = when {
            argsEl == null || argsEl.isJsonNull -> emptyMap()
            argsEl.isJsonObject -> gson.fromJson(argsEl, object : TypeToken<Map<String, Any?>>() {}.type)
            argsEl.isJsonPrimitive -> runCatching {
                gson.fromJson<Map<String, Any?>>(argsEl.asString, object : TypeToken<Map<String, Any?>>() {}.type)
            }.getOrDefault(emptyMap())
            else -> emptyMap()
        }
        val reply = (obj.get("reply") ?: obj.get("answer") ?: obj.get("response"))?.takeIf { it.isJsonPrimitive }?.asString
        if (tool == null && reply == null) return null
        return ModelMessage(tool?.let(AssistantTools::canonicalName), args, reply)
    }

    /**
     * Other shapes models use for a tool call: {"tool_call": ["balances"]}, {"tool_calls": [{"tool_name": ...}]},
     * {"function": {...}}, or broken JSON that still names a tool. Returns null when there's no call to find.
     */
    private fun loose(obj: JsonObject): ModelMessage? {
        val call = listOf("tool_call", "tool_calls", "function", "function_call").firstNotNullOfOrNull { obj.get(it) } ?: return null
        val first = if (call.isJsonArray) call.asJsonArray.firstOrNull() else call
        val name = when {
            first == null -> null
            first.isJsonPrimitive -> first.asString
            first.isJsonObject -> first.asJsonObject.let { o ->
                listOf("name", "tool_name", "tool").firstNotNullOfOrNull { k -> o.get(k)?.takeIf { it.isJsonPrimitive }?.asString }
            }
            else -> null
        } ?: return null
        val argsObj = (first?.takeIf { it.isJsonObject }?.asJsonObject?.get("args") ?: obj.get("args"))
            ?.takeIf { it.isJsonObject }
        val args: Map<String, Any?> = argsObj?.let { gson.fromJson(it, object : TypeToken<Map<String, Any?>>() {}.type) } ?: emptyMap()
        return ModelMessage(AssistantTools.canonicalName(name), args, null)
    }

    private fun loose(text: String): ModelMessage? {
        // Broken JSON: take a quoted tool name if there is exactly one.
        val names = AssistantTools.specs.map { it.name }.filter { n ->
            Regex("\"${n.replace(Regex("(?<=[a-z])(?=[A-Z])"), "_?")}\"", RegexOption.IGNORE_CASE).containsMatchIn(text)
        }
        return names.singleOrNull()?.let { ModelMessage(it, emptyMap(), null) }
    }

    // --- without the model ------------------------------------------------------------------------

    /**
     * An entry or a recognised question, answered by the rules; null when the model should try.
     * Keywords only count in something phrased as a question: "spent twelve hundred on cake" mentions
     * "spent" but is an entry, which the rules can't read without digits.
     */
    private fun confident(q: String, ctx: ToolContext): AssistantReply? {
        if (Briefing.isHowTo(q)) return null // the model explains the app better than canned text
        QuickEntry.parse(q, ctx.book, ctx.myUid, ctx.today)?.let { return rules(q, ctx) }
        if (QuickEntry.looksLikeQuestion(q) && RuleRouter.route(q, ctx) != null) return rules(q, ctx)
        return null
    }

    /**
     * The model reads intent well but slips on details it has to work out: weekdays ("monday"), relative
     * dates, which method bKash is. Where the user's own words state one plainly, the rules' reading wins.
     */
    private fun correctDraft(d: DraftEntry, q: String, ctx: ToolContext): DraftEntry {
        val rules = QuickEntry.parse(q, ctx.book, ctx.myUid, ctx.today)
        val generic = setOf(DefaultCategories.other.id, DefaultCategories.income.last().id)
        return d.copy(
            // Models miscopy digits ("3,200" → 32000); typed digits are taken from the text. Words ("twelve hundred") stay the model's.
            amount = Resolve.amount(q) ?: d.amount,
            date = Resolve.date(q, ctx.today)?.takeIf { !it.isAfter(ctx.today) } ?: d.date,
            // "Other" is a model's shrug when no method was mentioned; the form's default is Cash.
            paymentMethod = Resolve.paymentMethod(q) ?: d.paymentMethod.takeIf { it != "Other" } ?: PAYMENT_METHODS.first(),
            categoryId = if (d.categoryId in generic && rules != null && rules.categoryId !in generic && rules.type == d.type)
                rules.categoryId else d.categoryId,
            paidBy = d.paidBy ?: rules?.paidBy,
        )
    }

    private fun draftArgs(d: DraftEntry, ctx: ToolContext) = mapOf(
        "amount" to d.amount, "title" to d.title, "category" to d.categoryId, "type" to d.type.key,
        "paymentMethod" to d.paymentMethod, "date" to d.date.toString(),
        "paidBy" to d.paidBy?.let { ctx.book.memberName(it) },
    )

    private fun rules(q: String, ctx: ToolContext): AssistantReply {
        if (Briefing.isHowTo(q)) Briefing.help(q)?.let { return AssistantReply(it) }
        QuickEntry.parse(q, ctx.book, ctx.myUid, ctx.today)?.let { d ->
            val args = draftArgs(d, ctx)
            val r = AssistantTools.run("draftEntry", args, ctx)
            return AssistantReply(r.text, r.draft, "draftEntry", args)
        }
        RuleRouter.route(q, ctx)?.let { (tool, args) ->
            return AssistantReply(AssistantTools.run(tool, args, ctx).text, tool = tool, toolArgs = args)
        }
        Briefing.help(q)?.let { return AssistantReply(it) }
        return AssistantReply(
            tr("I can tell you what you spent (“food this month?”), check budgets, show who owes whom, find entries, or add one if you type it like “lunch 350 bkash”."),
        )
    }

    companion object {
        const val MAX_STEPS = 3
        const val MAX_HISTORY = 6
    }
}

/** Picks a tool for a question with keywords. Used when there's no model, and to spot money questions. */
object RuleRouter {

    fun route(q: String, ctx: ToolContext): Pair<String, Map<String, Any?>>? {
        val p = Resolve.normalize(q).replace(Regex("\\b(this|the|my|our|current) books?\\b"), " ")
        val ws = Resolve.words(p).toSet()
        fun has(vararg k: String) = k.any { if (' ' in it) p.contains(it) else it in ws }
        val month = monthIn(p, ctx)
        // Generic words ("income", "spending") must not pick a category like "Other income".
        val catText = Resolve.words(p).filter { it !in GENERIC }.joinToString(" ")
        val cat = Resolve.category(ctx.book, catText)?.takeIf { catText.isNotBlank() }
        val args = buildMap<String, Any?> {
            month?.let { put("month", it.toString()) }
            cat?.let { put("category", it.name) }
        }
        return when {
            has("owe", "owes", "owed", "settle", "settled", "balance", "balances", "who paid") && ctx.book.splitMode ->
                "balances" to emptyMap()
            has("owe", "owes", "settle", "settle up") -> "balances" to emptyMap()
            has("budget", "budgets", "left to spend", "over budget", "limit") -> "budgetStatus" to args.filterKeys { it == "month" }
            has("trend", "compare", "average", "each month", "per month", "every month", "last few months", "months", "going up",
                "going down", "increasing", "decreasing", "rising", "over time", "lately") && !has("months ago") ->
                "trend" to buildMap {
                    Regex("(\\d+) months").find(p)?.let { put("months", it.groupValues[1].toInt()) }
                    cat?.let { put("category", it.name) }
                }
            has("biggest", "largest", "highest", "most expensive", "recent", "latest", "last entries", "show entries", "list", "find", "entries", "transactions") ->
                "findEntries" to buildMap {
                    putAll(args)
                    if (has("expense", "expenses", "spent", "spending", "purchases")) put("type", "expense")
                    // "find the netflix payments" → text "netflix"
                    Regex("\\b(find|search for|search|look for)\\b(.*)").find(p)?.groupValues?.get(2)?.let { rest ->
                        Resolve.words(rest).filter { it !in GENERIC && it !in LIST_WORDS && it.toIntOrNull() == null }
                            .joinToString(" ").takeIf { it.isNotBlank() }?.let { put("text", it); remove("category") }
                    }
                    if (has("biggest", "largest", "highest", "most expensive")) put("largest", true)
                    Regex("\\b(\\d{1,2})\\b").find(p)?.let { put("limit", it.groupValues[1].toInt()) }
                }
            has("spend", "spent", "spending", "expense", "expenses", "cost", "earn", "earned", "income", "how much", "total", "summary",
                "money go", "money went", "where did") ->
                "spending" to args
            else -> null
        }
    }

    private val LIST_WORDS = setOf(
        "the", "my", "our", "all", "a", "an", "of", "for", "payments", "payment", "entry", "entries", "transactions", "expenses",
        "anything", "with", "about", "find", "search", "show", "me",
    )

    private val GENERIC = setOf(
        "income", "other", "expense", "expenses", "spend", "spent", "spending", "earn", "earned", "total", "money",
        "month", "months", "entries", "entry", "transactions", "biggest", "largest", "how", "much", "did", "i", "we",
    )

    /** A month named in the question, if any. "May" only counts with "in" or a year in front of or after it. */
    fun monthIn(p: String, ctx: ToolContext): YearMonth? {
        Regex("\\b(last|previous|this|current) month\\b").find(p)?.let { return Resolve.month(it.value, ctx.today) }
        Regex("\\b(\\d+) months? ago\\b").find(p)?.let { return Resolve.month(it.value, ctx.today) }
        Regex("\\b\\d{4}-\\d{1,2}\\b").find(p)?.let { return Resolve.month(it.value, ctx.today) }
        val ws = Resolve.words(p)
        ws.forEachIndexed { i, w ->
            if (w == "may" && ws.getOrNull(i - 1) !in setOf("in", "of", "for", "during") && ws.getOrNull(i + 1)?.toIntOrNull() == null) return@forEachIndexed
            if (w == "sat" || w == "sun") return@forEachIndexed
            val phrase = listOfNotNull(w, ws.getOrNull(i + 1)?.takeIf { it.toIntOrNull() in 2000..2100 }).joinToString(" ")
            Resolve.month(phrase, ctx.today)?.let { return it }
        }
        return null
    }
}

/** Checks that every amount in the model's reply appears in the tool result it was given. */
object Grounding {

    private val NUMBER = Regex("\\d[\\d,]*(?:\\.\\d+)?")

    fun ok(reply: String, source: String): Boolean {
        val known = NUMBER.findAll(source).map { norm(it.value) }.toSet()
        return NUMBER.findAll(asciiDigits(reply)).all { m ->
            val n = norm(m.value)
            // Small counts and years read naturally ("3 entries", "2026") and are low-risk.
            n in known || (n.toDoubleOrNull()?.let { it <= 31 || it in 1990.0..2100.0 } ?: false)
        }
    }

    private fun norm(s: String): String {
        val d = s.replace(",", "").toDoubleOrNull() ?: return s
        return if (d % 1.0 == 0.0) d.toLong().toString() else d.toString()
    }
}
