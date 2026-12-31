package com.example.expensecalculator.assistant

import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.Category
import com.example.expensecalculator.data.PAYMENT_METHODS
import com.example.expensecalculator.data.TxType
import com.example.expensecalculator.util.asciiDigits
import com.example.expensecalculator.util.plainNumber
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** An entry the assistant proposes. The user always confirms it in the normal Add form. */
data class DraftEntry(
    val type: TxType,
    val amount: Double,
    val title: String,
    val categoryId: String,
    val paymentMethod: String,
    val date: LocalDate,
    /** Who paid, for split books. Null means "me". */
    val paidBy: String? = null,
)

/**
 * Turns loose words ("food", "bkash", "yesterday", "last month") into the app's own values.
 * Shared by the no-model parser and by the model's answers, so both resolve words the same way.
 */
object Resolve {

    /** Extra words people use for each built-in category. Category names and ids match too. */
    private val KEYWORDS: Map<String, List<String>> = mapOf(
        "food" to listOf("food", "lunch", "dinner", "breakfast", "restaurant", "cafe", "coffee", "tea", "snack", "snacks",
            "pizza", "burger", "biryani", "meal", "eat", "eating", "foodpanda", "takeaway"),
        "groceries" to listOf("grocery", "groceries", "bazar", "bazaar", "market", "supermarket", "vegetables", "veg",
            "rice", "fish", "meat", "chicken", "milk", "eggs", "fruit", "fruits", "chaldal", "shwapno"),
        "transport" to listOf("transport", "uber", "pathao", "rickshaw", "cng", "bus", "taxi", "cab", "fuel", "petrol",
            "diesel", "octane", "ride", "train", "metro", "parking", "toll"),
        "bills" to listOf("bill", "bills", "electricity", "electric", "gas", "water", "internet", "wifi", "broadband",
            "phone", "mobile", "recharge", "utility", "utilities", "dish"),
        "rent" to listOf("rent", "house", "flat", "apartment", "maintenance", "repair", "furniture"),
        "shopping" to listOf("shopping", "clothes", "clothing", "shoes", "shirt", "dress", "daraz", "amazon", "electronics",
            "gadget", "shop"),
        "health" to listOf("health", "medicine", "medicines", "doctor", "pharmacy", "hospital", "clinic", "test", "dentist",
            "gym"),
        "education" to listOf("education", "school", "tuition", "college", "university", "course", "books", "book", "fees",
            "exam"),
        "entertainment" to listOf("entertainment", "movie", "movies", "cinema", "netflix", "spotify", "game", "games",
            "concert", "youtube"),
        "travel" to listOf("travel", "trip", "hotel", "flight", "airline", "tour", "resort", "visa", "ticket",
            "cox's bazar", "coxs bazar", "sylhet", "bandarban", "sajek", "saint martin", "kuakata"),
        "kids" to listOf("kids", "kid", "child", "children", "baby", "toys", "toy", "diaper", "diapers"),
        "gifts" to listOf("gift", "gifts", "donation", "charity", "zakat", "sadaqah", "present"),
        "personal" to listOf("personal", "salon", "haircut", "parlour", "parlor", "cosmetics", "spa", "grooming"),
        "salary" to listOf("salary", "paycheck", "wage", "wages", "payroll"),
        "business" to listOf("business", "sale", "sales", "client", "freelance", "invoice", "profit"),
        "investment" to listOf("investment", "dividend", "interest", "stocks", "shares", "fdr", "savings"),
        "gift_in" to listOf("gift received", "received gift", "eid salami", "salami"),
    )

    private val INCOME_WORDS = listOf(
        "salary", "income", "received", "receive", "got paid", "earned", "earn", "credited", "refund", "bonus",
        "dividend", "interest", "freelance", "invoice paid", "sold",
    )

    /** Lower case, single spaces, and digits of any script as ASCII digits. */
    fun normalize(text: String): String = asciiDigits(text).lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()

    /** \p{M} keeps Bangla vowel signs attached to their letters. */
    fun words(text: String): List<String> = normalize(text).split(Regex("[^\\p{L}\\p{M}\\p{N}_]+")).filter { it.isNotBlank() }

    /** Finds a category by id, name or keyword, limited to [type]'s categories when given. */
    fun category(book: Book, phrase: String?, type: TxType? = null): Category? {
        if (phrase.isNullOrBlank()) return null
        val p = normalize(phrase)
        val pool = book.categories.filter { type == null || type == TxType.SETTLEMENT || it.forIncome == (type == TxType.INCOME) }
        pool.firstOrNull { it.id == p || normalize(it.name) == p || normalize(it.label) == p }?.let { return it }
        pool.firstOrNull { normalize(it.name).startsWith(p) || p.startsWith(normalize(it.name)) }?.let { return it }
        val ws = words(p).toSet()
        // Custom categories by any word of their name, e.g. "Petrol" for "Car & Petrol".
        pool.filter { it.custom }.firstOrNull { c -> words(c.name).any { it.length > 2 && it in ws } }?.let { return it }
        // The category with the most keyword hits wins; a phrase ("cox's bazar") outweighs a word ("bazar").
        val folded = QuickWords.fold(p)
        val foldedWords = words(folded)
        KEYWORDS.mapNotNull { (id, keys) ->
            val c = pool.firstOrNull { it.id == id } ?: return@mapNotNull null
            val score = keys.sumOf { k -> if (' ' in k) (if (p.contains(k)) 2 else 0) else (if (k in ws) 1 else 0) } +
                QuickWords.categories[id].orEmpty().sumOf { k -> QuickWords.match(folded, foldedWords, k) }
            (c to score).takeIf { score > 0 }
        }.maxByOrNull { it.second }?.let { return it.first }
        // A plural or near form of a category name word ("medicine" vs "Health" won't match, "shoe" vs "shoes" will).
        return pool.firstOrNull { c -> words(c.name).any { w -> w.length > 3 && ws.any { it.length > 3 && (w.startsWith(it) || it.startsWith(w)) } } }
    }

    fun looksLikeIncome(text: String): Boolean {
        val p = normalize(text)
        return INCOME_WORDS.any { w -> Regex("\\b${Regex.escape(w)}\\b").containsMatchIn(p) } || QuickWords.says(p, QuickWords.income)
    }

    /** Maps bKash, Nagad, card, bank transfer… onto the app's payment methods. */
    fun paymentMethod(phrase: String?): String? {
        if (phrase.isNullOrBlank()) return null
        val p = normalize(phrase)
        PAYMENT_METHODS.firstOrNull { it.lowercase() == p }?.let { return it }
        return when {
            listOf("bkash", "nagad", "rocket", "upay", "mobile banking", "mobile money", "mfs").any { p.contains(it) } -> "Mobile banking"
            listOf("card", "visa", "mastercard", "amex", "debit", "credit").any { Regex("\\b$it\\b").containsMatchIn(p) } -> "Card"
            listOf("bank", "transfer", "cheque", "check", "npsb", "beftn").any { Regex("\\b$it\\b").containsMatchIn(p) } -> "Bank"
            Regex("\\bcash\\b").containsMatchIn(p) -> "Cash"
            else -> QuickWords.payments.entries.firstOrNull { QuickWords.says(p, it.value) }?.key
        }
    }

    /** Finds a member or guest by (part of) their name; "me"/"i" is [myUid]. */
    fun person(book: Book, phrase: String?, myUid: String?): String? {
        if (phrase.isNullOrBlank()) return null
        val p = normalize(phrase)
        if (p in setOf("me", "i", "myself", "my", "mine", "you")) return myUid
        val people = book.people
        people.firstOrNull { normalize(it.name) == p }?.let { return it.id }
        return people.firstOrNull { pp -> words(pp.name).any { it == p || (p.length > 2 && it.startsWith(p)) } }?.id
    }

    private val MONTHS: Map<String, Month> = Month.entries.flatMap { m ->
        listOf(
            m.getDisplayName(TextStyle.FULL, Locale.ENGLISH).lowercase() to m,
            m.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).lowercase() to m,
        )
    }.toMap() + ("sept" to Month.SEPTEMBER)

    /** "this month", "last month", "november", "nov 2025", "2026-11" → a month. */
    fun month(phrase: String?, today: LocalDate): YearMonth? {
        if (phrase.isNullOrBlank()) return null
        val p = normalize(phrase)
        val now = YearMonth.from(today)
        Regex("^(\\d{4})-(\\d{1,2})$").find(p)?.let { m ->
            return runCatching { YearMonth.of(m.groupValues[1].toInt(), m.groupValues[2].toInt()) }.getOrNull()
        }
        when {
            p in setOf("this", "this month", "current", "current month", "now", "month") -> return now
            p in setOf("last", "last month", "previous month", "prev month") -> return now.minusMonths(1)
        }
        Regex("(\\d+) months? ago").find(p)?.let { return now.minusMonths(it.groupValues[1].toLong()) }
        val ws = words(p)
        val month = ws.firstNotNullOfOrNull { MONTHS[it] } ?: return null
        val year = ws.firstNotNullOfOrNull { w -> w.toIntOrNull()?.takeIf { it in 2000..2100 } }
        // A bare month name means its most recent occurrence: "november" in December 2026 is November 2026.
        val ym = YearMonth.of(year ?: today.year, month)
        return if (year == null && ym.isAfter(now)) ym.minusYears(1) else ym
    }

    /** "today", "yesterday", "on monday", "5 dec", "dec 5", "5/12", "2026-12-05" → a date (never in the future). */
    fun date(phrase: String?, today: LocalDate): LocalDate? {
        if (phrase.isNullOrBlank()) return null
        val p = normalize(phrase)
        Regex("\\b(\\d{4})-(\\d{1,2})-(\\d{1,2})\\b").find(p)?.let { m ->
            return runCatching { LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }.getOrNull()
        }
        when {
            p.contains("day before yesterday") -> return today.minusDays(2)
            QuickWords.says(p, QuickWords.dayBeforeYesterday) -> return today.minusDays(2)
            Regex("\\byesterday\\b").containsMatchIn(p) || QuickWords.says(p, QuickWords.yesterday) -> return today.minusDays(1)
            Regex("\\b(today|tonight|this morning|now)\\b").containsMatchIn(p) || QuickWords.says(p, QuickWords.today) -> return today
        }
        Regex("(\\d+) days? ago").find(p)?.let { return today.minusDays(it.groupValues[1].toLong()) }
        DayOfWeek.entries.forEach { d ->
            val name = d.getDisplayName(TextStyle.FULL, Locale.ENGLISH).lowercase()
            val short = d.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).lowercase()
            if (Regex("\\b($name|$short)\\b").containsMatchIn(p)) {
                var x = today
                if (p.contains("last $name") || p.contains("last $short")) x = x.minusDays(1)
                while (x.dayOfWeek != d) x = x.minusDays(1)
                return x
            }
        }
        // "5 dec", "dec 5", "5th december"
        val ws = words(p)
        val mi = ws.indexOfFirst { it in MONTHS }
        if (mi >= 0) {
            val month = MONTHS.getValue(ws[mi])
            val day = (ws.getOrNull(mi - 1) ?: "").removeSuffix("st").removeSuffix("nd").removeSuffix("rd").removeSuffix("th").toIntOrNull()
                ?: (ws.getOrNull(mi + 1) ?: "").removeSuffix("st").removeSuffix("nd").removeSuffix("rd").removeSuffix("th").toIntOrNull()
            if (day != null) {
                val d = runCatching { LocalDate.of(today.year, month, day) }.getOrNull() ?: return null
                return if (d.isAfter(today)) d.minusYears(1) else d
            }
        }
        // "5/12" is day/month, the way dates are written in Bangladesh.
        Regex("\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?\\b").find(p)?.let { m ->
            val y = m.groupValues[3].toIntOrNull()?.let { if (it < 100) 2000 + it else it } ?: today.year
            val d = runCatching { LocalDate.of(y, m.groupValues[2].toInt(), m.groupValues[1].toInt()) }.getOrNull() ?: return null
            return if (d.isAfter(today) && m.groupValues[3].isEmpty()) d.minusYears(1) else d
        }
        return null
    }

    private val MULTIPLIERS: Map<String, Double> by lazy {
        mapOf("k" to 1e3, "thousand" to 1e3, "lakh" to 1e5, "lac" to 1e5, "lakhs" to 1e5, "m" to 1e6, "million" to 1e6) +
            QuickWords.thousand.associateWith { 1e3 } + QuickWords.lakh.associateWith { 1e5 }
    }

    private val AMOUNT by lazy {
        // Longest first, so "lakhs" isn't read as "lakh" and a stray s.
        fun either(words: Collection<String>) = words.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        val currency = either(QuickWords.currency + listOf("tk", "taka", "bdt"))
        Regex("(\\d[\\d,]*(?:\\.\\d+)?)\\s*(${either(MULTIPLIERS.keys)})?\\s?(?:$currency)?(?![\\p{L}\\p{M}\\p{N}_])")
    }

    /** The first amount in the text: "1,200", "1200tk", "৳ 350.50", "1.5k", "2 lakh". */
    fun amount(text: String): Double? {
        val p = QuickWords.fold(text).replace("৳", " ").replace("$", " ")
        // Skip numbers that are clearly dates: 2026-12-05, 5/12, "5 dec", "dec 5".
        val withoutDates = p.replace(Regex("\\b\\d{4}-\\d{1,2}(-\\d{1,2})?\\b"), " ")
            .replace(Regex("\\b\\d{1,2}/\\d{1,2}(/\\d{2,4})?\\b"), " ")
            .replace(Regex("\\b\\d{1,2}(st|nd|rd|th)?\\s+(${MONTHS.keys.joinToString("|")})\\b"), " ")
            .replace(Regex("\\b(${MONTHS.keys.joinToString("|")})\\s+\\d{1,2}(st|nd|rd|th)?\\b"), " ")
            .replace(Regex("\\b\\d+ (days?|months?) ago\\b"), " ")
        val m = AMOUNT.find(withoutDates) ?: return null
        val base = plainNumber(m.groupValues[1]).toDoubleOrNull() ?: return null
        return (base * (MULTIPLIERS[m.groupValues[2]] ?: 1.0)).takeIf { it > 0 }
    }
}
