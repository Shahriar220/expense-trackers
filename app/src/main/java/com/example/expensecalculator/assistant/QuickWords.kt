package com.example.expensecalculator.assistant

import com.example.expensecalculator.util.Language
import com.google.gson.JsonElement
import java.text.Normalizer

/**
 * The words people use for entries in the app's other languages, from /i18n/quick-words.json, which the web
 * app reads too. English words stay in [Resolve]; both are always understood, whatever language is chosen.
 */
internal object QuickWords {
    private val file by lazy { Language.load("quick-words") }
    private fun JsonElement.folded(): List<String> = asJsonArray.map { fold(it.asString) }
    private fun list(key: String) = file[key].folded()
    private fun map(key: String) = file[key].asJsonObject.entrySet().associate { (k, v) -> k to v.folded() }

    val today by lazy { list("today") }
    val yesterday by lazy { list("yesterday") }
    val dayBeforeYesterday by lazy { list("dayBeforeYesterday") }
    val thousand by lazy { list("thousand") }
    val lakh by lazy { list("lakh") }
    val currency by lazy { list("currency") }
    val income by lazy { list("income") }
    val question by lazy { list("question") }
    val payments by lazy { map("payments") }
    val categories by lazy { map("categories") }

    /** Words that describe an entry but aren't its title. */
    val filler by lazy { (list("filler") + today + yesterday + dayBeforeYesterday + thousand + lakh + currency).toSet() }

    private val MARKS = Regex("[\\u0300-\\u036f\\u064b-\\u0655\\u0670\\u0640\\u200c\\u200d]")

    /**
     * One spelling for words people write in several ways: no accents or Arabic vowel marks, one form of alef,
     * ة as ه, and composed or decomposed Bangla and Hindi letters alike.
     */
    fun fold(text: String): String =
        Normalizer.normalize(Resolve.normalize(text), Normalizer.Form.NFD).replace(MARKS, "")
            .replace(Regex("[أإآٱ]"), "ا").replace('ى', 'ي').replace('ة', 'ه')
            .let { Normalizer.normalize(it, Normalizer.Form.NFC) }

    private val ARABIC_PREFIX = Regex("^(?:وال|بال|لل|ال|ب|ل|و)(?=.{3})")

    /**
     * How well a sentence contains a keyword: 2 for a phrase, 1 for the word itself, a half for the word with
     * an ending ("বাজারে" for "বাজার") and 0 when it doesn't. [text] is folded, [ws] are its words.
     */
    fun match(text: String, ws: List<String>, key: String): Double {
        if (' ' in key) return if (" $text ".contains(" $key ")) 2.0 else 0.0
        var best = 0.0
        for (w in ws) {
            if (w == key || w.replace(ARABIC_PREFIX, "") == key) return 1.0
            val extra = w.length - key.length
            if (key.length >= 3 && extra > 0 && w.startsWith(key)) {
                val ending = w.substring(key.length)
                if (if (key[0] in 'a'..'z') ending == "s" || ending == "es" else extra <= 3) best = 0.5
            }
        }
        return best
    }

    /** Whether the sentence has one of the words, not counting words that only begin like one. */
    fun says(text: String, keys: List<String>): Boolean {
        val f = fold(text)
        val ws = Resolve.words(f)
        return keys.any { match(f, ws, it) >= 1 }
    }
}
