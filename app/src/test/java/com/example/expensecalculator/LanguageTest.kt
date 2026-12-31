package com.example.expensecalculator

import com.example.expensecalculator.assistant.Assistant
import com.example.expensecalculator.assistant.EvalSet
import com.example.expensecalculator.assistant.Grounding
import com.example.expensecalculator.assistant.LlmEngine
import com.example.expensecalculator.assistant.QuickEntry
import com.example.expensecalculator.assistant.Resolve
import com.example.expensecalculator.assistant.Turn
import com.example.expensecalculator.data.DefaultCategories
import com.example.expensecalculator.data.Role
import com.example.expensecalculator.util.Lang
import com.example.expensecalculator.util.Language
import com.example.expensecalculator.util.formatMoney
import com.example.expensecalculator.util.fullLabel
import com.example.expensecalculator.util.parseAmount
import com.example.expensecalculator.util.tr
import com.example.expensecalculator.util.trn
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The web app's i18n.test.ts checks that every text of both apps is translated. */
class LanguageTest {

    @After fun backToEnglish() = Language.set(Lang.EN)

    private fun strip(s: String) = s.filter { it !in "\u2066\u2068\u2069" }

    @Test fun textsFollowTheLanguage() {
        assertEquals("Save", tr("Save"))
        Lang.entries.filter { it != Lang.EN }.forEach { l ->
            Language.set(l)
            assertNotEquals(l.name, "Save", tr("Save"))
            assertNotEquals(l.name, "Groceries", DefaultCategories.expense[1].label)
            assertNotEquals(l.name, "Viewer", Role.VIEWER.label)
            assertEquals("Groceries", DefaultCategories.expense[1].name)
            assertEquals("Save", Language.inEnglish { tr("Save") })
            assertEquals("A text nobody translated", tr("A text nobody translated"))
        }
    }

    @Test fun pluralsUseTheLanguagesOwnForms() {
        fun tasks(n: Int) = trn("{0} task", "{0} tasks", n)
        assertEquals("1 task", tasks(1))
        assertEquals("0 tasks", tasks(0))
        assertEquals(listOf("zero", "one", "two", "few", "many", "other", "few"), listOf(0, 1, 2, 3, 11, 100, 103).map { Language.pluralForm(Lang.AR, it) })
        assertEquals("one", Language.pluralForm(Lang.HI, 0))
        assertEquals("other", Language.pluralForm(Lang.ES, 0))
        Language.set(Lang.AR)
        assertEquals(4, listOf(1, 2, 3, 11).map { tasks(it).filterNot(Char::isDigit) }.toSet().size)
    }

    @Test fun numbersAndDates() {
        Language.set(Lang.BN)
        assertEquals("৳১,২৫০.৫", formatMoney(1250.5, "BDT"))
        assertTrue(LocalDate.of(2026, 12, 5).fullLabel().endsWith("২০২৬"))
        Language.set(Lang.AR)
        assertEquals("\u2066-৳1,250.5\u2069", formatMoney(-1250.5, "BDT"))
        Language.set(Lang.ES)
        assertEquals("$1,250.5", formatMoney(1250.5, "USD"))
        assertEquals(350.0, parseAmount("৩৫০")!!, 0.0)
        assertEquals(350.5, parseAmount("٣٥٠٫٥")!!, 0.0)
        assertEquals(1250.0, parseAmount("1,250")!!, 0.0)
        assertEquals(12.5, parseAmount("12,50")!!, 0.0)
    }

    // --- entries in each language, whatever language the app is in ----------------------------------

    private fun entry(text: String, amount: Double, category: String, payment: String = "Cash", daysAgo: Long = 0) {
        val d = QuickEntry.parse(text, EvalSet.home, "a", EvalSet.today)
        assertEquals(text, listOf(amount, category, payment, EvalSet.today.minusDays(daysAgo)), d?.let { listOf(it.amount, it.categoryId, it.paymentMethod, it.date) })
    }

    @Test fun entriesInEveryLanguage() {
        entry("দুপুরের খাবার ৩৫০ বিকাশ", 350.0, "food", "Mobile banking")
        entry("গতকাল বাজারে ২ হাজার টাকা খরচ করেছি", 2000.0, "groceries", daysAgo = 1)
        entry("بقالة ٣٥٠ ريال أمس بالبطاقة", 350.0, "groceries", "Card", daysAgo = 1)
        entry("दवाई ४५० रुपये कार्ड", 450.0, "health", "Card")
        entry("کل پیٹرول ۵۰۰ روپے", 500.0, "transport", daysAgo = 1)
        entry("ayer cena 12,50 euros tarjeta", 12.5, "food", "Card", daysAgo = 1)
        entry("alquiler 8 mil", 8000.0, "rent")
        entry("বেতন ৮৫০০০", 85000.0, "salary")
        assertNull(QuickEntry.parse("এই মাসে কত খরচ হয়েছে ৫০০?", EvalSet.home, "a", EvalSet.today))
        assertEquals("রিকশা ভাড়া", QuickEntry.parse("রিকশা ভাড়া ৫০ টাকা", EvalSet.home, "a", EvalSet.today)!!.title)
        assertEquals(1500.0, Resolve.amount("١٫٥ ألف")!!, 0.0)
    }

    // --- the assistant answers in the app's language -------------------------------------------------

    @Test fun answersAreTranslatedButTheModelReadsEnglish() {
        val seen = mutableListOf<String>()
        val replies = ArrayDeque(listOf("""{"tool": "spending", "args": {"month": "november", "category": "food"}}""", """{"reply": "নভেম্বরে খাবারে ৳৪,২০০ খরচ হয়েছে।"}"""))
        val engine = object : LlmEngine {
            override suspend fun generate(system: String, turns: List<Turn>): String {
                seen += system; seen += turns.last().text
                return replies.removeFirst()
            }
        }
        Language.set(Lang.BN)
        val r = runBlocking { Assistant(engine).ask("নভেম্বরে খাবার?", emptyList(), EvalSet.context("home")) }
        assertEquals("নভেম্বরে খাবারে ৳৪,২০০ খরচ হয়েছে।", r.text)
        assertTrue(r.byModel)
        assertTrue(seen[3], seen[3].contains("৳4,200") && seen[3].contains("Dining"))
        val rules = runBlocking { Assistant(null).ask("how much did I spend on food in november?", emptyList(), EvalSet.context("home")) }
        assertTrue(rules.text, rules.text.contains("৪,২০০"))
        assertTrue(Grounding.ok("৳৪,২০০", "4,200"))
        assertTrue(strip(rules.text).none { it in 'a'..'z' })
    }
}
