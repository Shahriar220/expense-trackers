package com.example.expensecalculator.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.Locale

// Screen text in the chosen language. The English text is the key, and /i18n/<language>.json holds the
// translations, shared with the web app (src/core/i18n.ts). Text without a translation stays in English.

/** [locale] formats numbers and dates, [speech] is for voice input. Names are in their own language. */
enum class Lang(val code: String, val label: String, val locale: String, val speech: String, val rtl: Boolean = false) {
    EN("en", "English", "en-GB", "en-US"),
    BN("bn", "বাংলা", "bn-BD", "bn-BD"),
    AR("ar", "العربية", "ar", "ar-SA", rtl = true),
    HI("hi", "हिन्दी", "hi-IN", "hi-IN"),
    UR("ur", "اردو", "ur-PK", "ur-PK", rtl = true),

    // Mexican number style: "1,250.50", which is also how amounts are typed in the app.
    ES("es", "Español", "es-MX", "es-ES");

    companion object {
        fun from(code: String?) = entries.firstOrNull { it.code == code }
    }
}

object Language {
    private const val PREFS = "language"
    private const val KEY = "language"

    private class State(val lang: Lang, val texts: JsonObject)

    private val english = State(Lang.EN, JsonObject())

    @Volatile private var state = english

    /** Set while text for the AI model is made on this thread; the model reads English. */
    private val override = ThreadLocal<State?>()
    private val now: State get() = override.get() ?: state

    val current: Lang get() = now.lang
    val rtl: Boolean get() = current.rtl

    /** Called when the language changes, for text the system shows, such as notification channel names. */
    var onChange: () -> Unit = {}

    fun set(lang: Lang) {
        if (state.lang == lang) return
        state = if (lang == Lang.EN) english else State(lang, load(lang.code))
        onChange()
    }

    /** The files of /i18n are packaged as Java resources, so unit tests can read them too. */
    fun load(name: String): JsonObject =
        Language::class.java.getResourceAsStream("/$name.json")?.use { JsonParser.parseReader(it.reader()).asJsonObject }
            ?: JsonObject()

    /** Runs [block] with English text, for what the AI model reads. */
    fun <T> inEnglish(block: () -> T): T {
        val before = override.get()
        override.set(english)
        try {
            return block()
        } finally {
            override.set(before)
        }
    }

    internal fun text(key: String): String =
        now.texts[key]?.takeIf { it.isJsonPrimitive }?.asString ?: key

    internal fun text(one: String, many: String, n: Int): String {
        val forms = now.texts[many]?.takeIf { it.isJsonObject }?.asJsonObject ?: return if (n == 1) one else many
        return (forms[pluralForm(current, n)] ?: forms["other"]).asString
    }

    /** The Unicode plural rules of the app's languages, for whole numbers. */
    fun pluralForm(lang: Lang, n: Int): String = when (lang) {
        Lang.BN, Lang.HI -> if (n == 0 || n == 1) "one" else "other"
        Lang.AR -> when {
            n == 0 -> "zero"
            n == 1 -> "one"
            n == 2 -> "two"
            n % 100 in 3..10 -> "few"
            n % 100 in 11..99 -> "many"
            else -> "other"
        }
        else -> if (n == 1) "one" else "other"
    }

    // ---- The user's choice ----

    /** The chosen language, or null for the phone's own. */
    fun choice(context: Context): Lang? =
        Lang.from(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

    /** Saves the choice and shows the app again in the new language. */
    fun choose(context: Context, lang: Lang?) {
        if (choice(context) == lang) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, lang?.code).apply()
        apply(context)
        context.activity()?.recreate()
    }

    /** Loads the user's language, or the first of the phone's languages that the app has. */
    fun apply(context: Context) {
        set(choice(context) ?: deviceLocales().firstNotNullOfOrNull { Lang.from(it.language) } ?: Lang.EN)
    }

    /** Makes the screen's own locale match, for right-to-left layout and for the system's date and time pickers. */
    fun configure(activity: Activity) {
        // An empty configuration still sets the font size to 1; 0 leaves the user's size alone.
        val config = Configuration().apply { fontScale = 0f }
        config.setLocale(locale())
        activity.applyOverrideConfiguration(config)
    }

    private fun deviceLocales(): List<Locale> =
        Resources.getSystem().configuration.locales.let { all -> (0 until all.size()).map { all[it] } }

    /** The user's own regional variant when it's the same language (en-US, es-AR), or the usual one. */
    private fun regional(usual: String): Locale =
        Locale.getDefault().takeIf { it.language == current.code } ?: Locale.forLanguageTag(usual)

    /** Formats numbers and dates. Digits are made uniform afterwards, by [localDigits]. */
    fun locale(): Locale = if (current == Lang.EN) regional(Lang.EN.locale) else Locale.forLanguageTag(current.locale)

    fun speechTag(): String = regional(current.speech).toLanguageTag()

    private tailrec fun Context.activity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.activity()
        else -> null
    }
}

// ---------------------------------------------------------------- digits

/** The first digit of each script people may type or dictate: Arabic, Persian/Urdu, Hindi, Bangla. */
private val ZEROS = charArrayOf('٠', '۰', '०', '০')

/** ৩৫০ → 350, ٣٥٠٫٥ → 350.5 */
fun asciiDigits(s: String): String = buildString(s.length) {
    for (c in s) append(
        when (c) {
            '٫' -> '.'
            '٬' -> ','
            else -> ZEROS.firstOrNull { c in it..it + 9 }?.let { '0' + (c - it) } ?: c
        }
    )
}

/** 350 → ৩৫০ in Bangla, which has its own digits; the app's other languages use 0–9. */
fun localDigits(value: Any): String {
    val s = value.toString()
    return if (Language.current != Lang.BN) s else s.map { if (it in '0'..'9') '০' + (it - '0') else it }.joinToString("")
}

// ---------------------------------------------------------------- text

/** Keeps left-to-right text such as a name in one piece inside a right-to-left sentence. */
fun isolate(s: String): String = if (Language.rtl && s.isNotEmpty()) "\u2068$s\u2069" else s

/** Always left to right: amounts, so the minus sign and the currency stay where they belong. */
fun ltr(s: String): String = if (Language.rtl && s.isNotEmpty()) "\u2066$s\u2069" else s

private val SLOT = Regex("\\{(\\d)\\}")

private fun fill(s: String, args: Array<out Any?>): String =
    if (args.isEmpty()) s else SLOT.replace(s) { m ->
        when (val a = args.getOrNull(m.groupValues[1].toInt())) {
            null -> ""
            is Number -> localDigits(a)
            else -> isolate(a.toString())
        }
    }

/** The text for [key], an English sentence with {0}, {1}… where the arguments go. */
fun tr(key: String, vararg args: Any?): String = fill(Language.text(key), args)

/** [one] or [many] (the key) by count. {0} is the count; more arguments follow as {1}, {2}… */
fun trn(one: String, many: String, n: Int, vararg args: Any?): String =
    fill(Language.text(one, many, n), arrayOf<Any?>(n, *args))

/** Marks a text that is translated later, where it is shown. */
fun msg(key: String): String = key
