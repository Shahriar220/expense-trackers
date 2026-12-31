package com.example.expensecalculator.assistant

import com.example.expensecalculator.data.Book
import com.example.expensecalculator.data.DefaultCategories
import com.example.expensecalculator.data.PAYMENT_METHODS
import com.example.expensecalculator.data.TxType
import java.time.LocalDate
import java.util.Locale

/**
 * The no-model fallback: turns "lunch 350 bkash yesterday" into a [DraftEntry] with plain rules.
 * Works offline on every phone, and is what runs before the model has been downloaded.
 */
object QuickEntry {

    private val QUESTION_START = Regex(
        "^(how|what|what's|whats|when|which|who|whom|why|where|did|do|does|is|are|was|were|can|could|should|show|list|compare|tell|give|find|am|have|has)\\b"
    )

    /** Words that describe the entry but aren't its title. */
    private val FILLER = setOf(
        "spent", "spend", "paid", "pay", "bought", "buy", "for", "on", "with", "via", "by", "using", "from", "to", "at", "in",
        "tk", "taka", "টাকা", "bdt", "usd", "dollar", "dollars", "rs", "inr", "add", "added", "log", "record", "an", "a", "the", "my",
        "i", "of", "and", "expense", "income", "got", "received", "receive", "earned", "today", "yesterday", "tonight",
        "this", "morning", "evening", "last", "ago", "day", "days", "before", "cash", "card", "bank", "transfer",
        "bkash", "nagad", "rocket", "upay", "k", "lakh", "lac", "thousand", "please", "just", "around", "about",
    )

    private val WEEKDAYS = setOf(
        "monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday",
        "mon", "tue", "tues", "wed", "thu", "thur", "thurs", "fri", "sat", "sun",
    )

    private val MONTH_WORDS = setOf(
        "january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november",
        "december", "jan", "feb", "mar", "apr", "jun", "jul", "aug", "sep", "sept", "oct", "nov", "dec",
    )

    /** True for "how much did I spend…", "show my budget", "who owes me?". */
    fun looksLikeQuestion(text: String): Boolean {
        val p = Resolve.normalize(text)
        return p.endsWith("?") || p.endsWith("؟") || p.startsWith("¿") || QUESTION_START.containsMatchIn(p) ||
            QuickWords.says(p, QuickWords.question)
    }

    /** A draft from [text], or null when it doesn't look like an entry (no amount, or a question). */
    fun parse(text: String, book: Book, myUid: String?, today: LocalDate): DraftEntry? {
        if (looksLikeQuestion(text)) return null
        val amount = Resolve.amount(text) ?: return null
        val type = if (Resolve.looksLikeIncome(text)) TxType.INCOME else TxType.EXPENSE
        val category = Resolve.category(book, text, type)
            ?: if (type == TxType.INCOME) DefaultCategories.income.last() else DefaultCategories.other
        val payment = Resolve.paymentMethod(text) ?: PAYMENT_METHODS.first()
        val date = Resolve.date(text, today)?.takeIf { !it.isAfter(today) } ?: today
        val paidBy = if (book.splitMode) paidBy(text, book, myUid) else null
        return DraftEntry(
            type = type,
            amount = amount,
            title = title(text, book).ifBlank { category.label },
            categoryId = category.id,
            paymentMethod = payment,
            date = date,
            paidBy = paidBy,
        )
    }

    /** "Rahim paid 900 for dinner" or "dinner 900 paid by Rahim" in a split book. */
    private fun paidBy(text: String, book: Book, myUid: String?): String? {
        val p = Resolve.normalize(text)
        Regex("paid by ([\\p{L}]+)").find(p)?.let { m -> Resolve.person(book, m.groupValues[1], myUid)?.let { return it } }
        Regex("^([\\p{L}]+) (paid|spent|bought)\\b").find(p)?.let { m -> Resolve.person(book, m.groupValues[1], myUid)?.let { return it } }
        return null
    }

    /** What's left once the amount, date, payment and filler words are taken out. */
    private fun title(text: String, book: Book): String {
        val names = book.people.flatMap { Resolve.words(it.name) }.toSet()
        val kept = Resolve.words(text).filter { w ->
            w !in FILLER && w !in WEEKDAYS && w !in MONTH_WORDS && w !in names && QuickWords.fold(w) !in QuickWords.filler &&
                !w.any { it.isDigit() } && w.length > 1
        }
        return kept.take(5).joinToString(" ").replaceFirstChar { it.titlecase(Locale.ROOT) }
    }
}
