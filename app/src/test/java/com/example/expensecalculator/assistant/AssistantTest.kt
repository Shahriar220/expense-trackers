package com.example.expensecalculator.assistant

import com.example.expensecalculator.data.Access
import com.example.expensecalculator.data.Role
import com.example.expensecalculator.data.TxType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class AssistantTest {

    private val today = EvalSet.today

    /** A model that replies with the next scripted line and records what it was sent. */
    private class ScriptedEngine(vararg lines: String) : LlmEngine {
        private val queue = ArrayDeque(lines.toList())
        val seen = mutableListOf<List<Turn>>()
        override suspend fun generate(system: String, turns: List<Turn>): String {
            seen += turns.toList()
            return queue.removeFirstOrNull() ?: error("no more scripted replies")
        }
    }

    private fun ask(engine: LlmEngine?, q: String, book: String = "home", uid: String = "a") =
        runBlocking { Assistant(engine).ask(q, emptyList(), EvalSet.context(book, uid)) }

    // --- the test set, answered by the no-model rules ----------------------------------------------

    @Test fun rulesOnTheTestSet() {
        val results = EvalSet.cases.map { c -> c to EvalSet.check(c, ask(null, c.q, c.book)) }
        val byKind = results.groupBy { it.first.kind }
        val report = buildString {
            appendLine("No-model rules on ${results.size} cases:")
            byKind.forEach { (kind, rs) -> appendLine("  $kind: ${rs.count { it.second == null }}/${rs.size}") }
            results.filter { it.second != null }.forEach { (c, why) -> appendLine("  ✗ “${c.q}” — $why") }
        }
        println(report)
        val drafts = byKind.getValue("draft")
        assertTrue("Quick entry should get at least 90% right.\n$report", drafts.count { it.second == null } >= drafts.size * 0.9)
        assertTrue("Help answers must all pass.\n$report", byKind.getValue("help").all { it.second == null })
        assertTrue("Overall at least 80%.\n$report", results.count { it.second == null } >= results.size * 0.8)
    }

    // --- tools compute the right numbers ------------------------------------------------------------

    @Test fun spendingByCategoryAndMonth() {
        val r = AssistantTools.run("spending", mapOf("month" to "november", "category" to "food"), EvalSet.context("home"))
        assertEquals("BDT", EvalSet.home.currency)
        assertTrue(r.text, r.text.contains("4,200"))
        assertTrue(r.text, r.text.contains("November 2026"))
        assertTrue(r.text, r.text.contains("8,000")) // the food budget
    }

    @Test fun budgetOverAndPerCategory() {
        // December: 25000 + 6100 + 5300 + 3800 + 1100 + 950 = 42,250 against a 40,000 budget.
        val r = AssistantTools.run("budgetStatus", emptyMap(), EvalSet.context("home"))
        assertTrue(r.text, r.text.contains("2,250 over"))
    }

    @Test fun splitBalancesAndSettleUp() {
        // 14,700 shared by three: Ahmed paid 10,500 (+5,600), Bina 2,400 (−2,500), Rahim 1,800 (−3,100).
        val r = AssistantTools.run("balances", emptyMap(), EvalSet.context("trip"))
        assertTrue(r.text, r.text.contains("The group owes you ৳5,600") || r.text.contains("5,600"))
        assertTrue(r.text, r.text.contains("Rahim pays you") && r.text.contains("3,100"))
        assertTrue(r.text, r.text.contains("Bina pays you") && r.text.contains("2,500"))
    }

    @Test fun findLargestAndTrend() {
        val big = AssistantTools.run("findEntries", mapOf("largest" to true, "limit" to 2, "month" to "this month"), EvalSet.context("home"))
        assertTrue(big.text, big.text.lines()[1].contains("Rent"))
        val trend = AssistantTools.run("trend", mapOf("months" to 3), EvalSet.context("home"))
        // Oct 37,100 · Nov 46,000 · Dec so far 42,250.
        assertTrue(trend.text, trend.text.contains("Highest: Nov (৳46,000)"))
        assertTrue(trend.text, trend.text.contains("lowest: Oct (৳37,100)"))
    }

    @Test fun unknownToolAndBadArgumentsFailSoftly() {
        assertTrue(AssistantTools.run("deleteEverything", emptyMap(), EvalSet.context("home")).failed)
        assertTrue(AssistantTools.run("draftEntry", mapOf("amount" to "lots"), EvalSet.context("home")).failed)
        assertTrue(AssistantTools.run("spending", mapOf("category" to "zzz"), EvalSet.context("home")).failed)
    }

    // --- roles ---------------------------------------------------------------------------------------

    @Test fun viewersCannotDraftEntries() {
        val viewerBook = EvalSet.home.copy(roles = mapOf("b" to Access.of(Role.VIEWER)))
        val ctx = ToolContext(viewerBook, EvalSet.homeTxs, "b", today)
        val r = runBlocking { Assistant(null).ask("lunch 350", emptyList(), ctx) }
        assertNull(r.draft)
        assertTrue(r.text, r.text.contains("Viewer"))
        // Questions still work for viewers.
        assertNotNull(runBlocking { Assistant(null).ask("how much did I spend this month?", emptyList(), ctx) }.tool)
    }

    // --- the model path, with a scripted model -------------------------------------------------------

    @Test fun modelCallsToolThenPhrasesTheResult() {
        val engine = ScriptedEngine(
            """{"tool": "spending", "args": {"month": "november", "category": "food"}}""",
            """{"reply": "You spent ৳4,200 on food in November."}""",
        )
        val r = ask(engine, "food in nov?")
        assertEquals("You spent ৳4,200 on food in November.", r.text)
        assertTrue(r.byModel)
        assertEquals("spending", r.tool)
        // The second call carried the tool result back to the model.
        assertTrue(engine.seen[1].last().text.startsWith("Result of spending"))
    }

    @Test fun madeUpNumbersAreReplacedByTheToolText() {
        val engine = ScriptedEngine(
            """{"tool": "spending", "args": {"month": "november", "category": "food"}}""",
            """{"reply": "You spent ৳9,999 on food."}""",
        )
        val r = ask(engine, "food in nov?")
        assertFalse(r.text.contains("9,999"))
        assertTrue(r.text, r.text.contains("4,200"))
    }

    @Test fun modelDraftGoesStraightToTheForm() {
        val engine = ScriptedEngine("""```json
{"tool":"draftEntry","args":{"amount":350,"title":"lunch","category":"food","paymentMethod":"bkash","date":"yesterday"}}
```""")
        val r = runBlocking {
            Assistant(engine, Assistant.Mode.MODEL_ONLY).ask("had lunch for 350 on bkash yesterday", emptyList(), EvalSet.context("home"))
        }
        val d = r.draft!!
        assertEquals(350.0, d.amount, 0.0)
        assertEquals("food", d.categoryId)
        assertEquals("Mobile banking", d.paymentMethod)
        assertEquals(today.minusDays(1), d.date)
        assertEquals(1, engine.seen.size) // no second model call
    }

    @Test fun misspelledToolNamesAndMiscopiedAmountsAreFixed() {
        val engine = ScriptedEngine("""{"tool": {"name": "draft_Entry", "args": {"amount": 32000, "category": "Shopping", "date": "5 dec"}}}""")
        val r = runBlocking {
            Assistant(engine, Assistant.Mode.MODEL_FIRST).ask("bought shoes 3,200 on 5 dec", emptyList(), EvalSet.context("home"))
        }
        assertEquals(3200.0, r.draft!!.amount, 0.0)
        assertEquals(LocalDate.of(2026, 12, 5), r.draft!!.date)
        assertEquals("shopping", r.draft!!.categoryId)
    }

    @Test fun otherToolCallShapesAreUnderstood() {
        listOf(
            """{"tool_call": ["balances"], "args": {}}""",
            """{"tool_calls": [{"tool_name": "balances", "args": {}}], "response": "x"}""",
            """{"tool_call": ["balances"], "args": {}}, {"reply": "checking"}""",
        ).forEach { line ->
            val engine = ScriptedEngine(line, """{"reply": "Bina pays you ৳2,500."}""")
            val r = runBlocking { Assistant(engine, Assistant.Mode.MODEL_ONLY).ask("who still has to pay?", emptyList(), EvalSet.context("trip")) }
            assertEquals(line, "balances", r.tool)
        }
    }

    @Test fun anUnreadableMonthIsAnErrorNotThisMonth() {
        val r = AssistantTools.run("spending", mapOf("month" to "last 6 months", "category" to "transport"), EvalSet.context("home"))
        assertTrue(r.failed)
        assertTrue(r.text, r.text.contains("last 6 months"))
    }

    @Test fun garbageFromTheModelFallsBackToRules() {
        val r = ask(ScriptedEngine("{not json at all"), "uber 220 bkash")
        assertEquals("transport", r.draft?.categoryId)
        assertFalse(r.byModel)
    }

    @Test fun moneyAnswerWithoutAToolIsNotTrusted() {
        val r = ask(ScriptedEngine("""{"reply": "You spent about ৳1,000 this month."}"""), "how much did I spend this month?")
        assertEquals("spending", r.tool)
        assertFalse(r.text.contains("1,000"))
    }

    @Test fun helpAnswersFromTheModelAreKept() {
        val r = ask(ScriptedEngine("""{"reply": "Open More → Share & members and send an invite."}"""), "how do I invite my wife?")
        assertTrue(r.byModel)
        assertTrue(r.text.contains("Share & members"))
    }

    @Test fun modelErrorsFallBackToRules() {
        val failing = object : LlmEngine {
            override suspend fun generate(system: String, turns: List<Turn>): String = error("out of memory")
        }
        assertTrue(ask(failing, "how do I set a budget?").text.contains("More → Budgets"))
    }

    @Test fun rulesAnswerFirstWithoutCallingTheModel() {
        val engine = ScriptedEngine()
        assertEquals("transport", ask(engine, "uber 220 bkash").draft?.categoryId)
        assertEquals("budgetStatus", ask(engine, "am I over budget?").tool)
        assertTrue(engine.seen.isEmpty())
    }

    @Test fun rulesOnTheHeldOutSet() {
        // For information: how the rules do on phrasings they weren't tuned on. Not a pass/fail bar.
        val results = EvalSet.hard.map { c -> c to EvalSet.check(c, ask(null, c.q, c.book)) }
        println("No-model rules on the held-out set: ${results.count { it.second == null }}/${results.size}")
        results.filter { it.second != null }.forEach { (c, why) -> println("  ✗ “${c.q}” — $why") }
    }

    @Test fun systemPromptDescribesTheBookAndRole() {
        val p = Briefing.systemPrompt(EvalSet.context("trip", uid = "b"))
        assertTrue(p.contains("Sylhet trip"))
        assertTrue(p.contains("split book"))
        assertTrue(p.contains("Bina (me)"))
        assertTrue(p.contains("Rahim"))
        assertTrue(p.contains("Saturday 12 December 2026"))
        AssistantTools.specs.forEach { assertTrue(it.name, p.contains("- ${it.name}:")) }
    }

    // --- word resolvers ------------------------------------------------------------------------------

    @Test fun resolvesDatesMonthsAndAmounts() {
        assertEquals(LocalDate.of(2026, 12, 7), Resolve.date("on monday", today))
        assertEquals(LocalDate.of(2026, 12, 5), Resolve.date("5 dec", today))
        assertEquals(LocalDate.of(2026, 1, 3), Resolve.date("2026-01-03", today))
        assertEquals(LocalDate.of(2025, 12, 20), Resolve.date("20 dec", today)) // not in the future
        assertEquals(YearMonth.of(2026, 11), Resolve.month("last month", today))
        assertEquals(YearMonth.of(2026, 11), Resolve.month("November", today))
        assertEquals(YearMonth.of(2025, 12), Resolve.month("dec 2025", today))
        assertEquals(1500.0, Resolve.amount("dinner 1.5k")!!, 0.0)
        assertEquals(200000.0, Resolve.amount("2 lakh")!!, 0.0)
        assertEquals(350.0, Resolve.amount("৩৫০ টাকা")!!, 0.0)
        assertEquals(800.0, Resolve.amount("on 5 dec movie 800")!!, 0.0)
        assertEquals(1200.0, Resolve.amount("fuel 1200tk")!!, 0.0)
        assertEquals(350.0, Resolve.amount("৩৫০টাকা")!!, 0.0)
        assertEquals(300.0, Resolve.amount("5kg rice 300")!!, 0.0)
        assertEquals("Mobile banking", Resolve.paymentMethod("paid with bKash"))
        assertNull(Resolve.paymentMethod("nothing"))
        assertEquals(TxType.INCOME, QuickEntry.parse("salary 85000", EvalSet.home, "a", today)?.type)
        assertNull(QuickEntry.parse("did I spend more than 5000?", EvalSet.home, "a", today))
    }

    @Test fun spokenSentencesFillADraft() {
        val lunch = QuickEntry.parse("I spent 350 taka on lunch yesterday.", EvalSet.home, "a", today)!!
        assertEquals("Lunch", lunch.title)
        assertEquals("food", lunch.categoryId)
        assertEquals(today.minusDays(1), lunch.date)
        assertEquals("রিকশা ভাড়া", QuickEntry.parse("রিকশা ভাড়া ৫০ টাকা", EvalSet.home, "a", today)!!.title)
    }

    @Test fun emojiAreRemovedBeforeReachingTheModel() {
        // The native runtime aborts the process on 4-byte characters; Bangla and ৳ must survive.
        assertEquals("Home ৳350 বাজার", LiteRtEngine.safe("🏠 Home ৳350 বাজার"))
        assertEquals("plain", LiteRtEngine.safe("plain"))
    }

    @Test fun groundingAcceptsOnlyKnownNumbers() {
        assertTrue(Grounding.ok("You spent ৳4,200 across 3 entries.", "total ৳4,200"))
        assertFalse(Grounding.ok("You spent ৳4,250.", "total ৳4,200"))
        assertTrue(Grounding.ok("In 2026 you spent 4200.", "4,200"))
    }
}
