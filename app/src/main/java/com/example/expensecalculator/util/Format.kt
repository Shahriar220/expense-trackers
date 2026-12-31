package com.example.expensecalculator.util

import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAccessor
import java.util.Currency
import java.util.Locale

class CurrencyOption(val code: String, val symbol: String, private val english: String) {
    val name: String get() = tr(english)
}

val CURRENCIES = listOf(
    CurrencyOption("BDT", "৳", "Bangladeshi Taka"),
    CurrencyOption("USD", "$", "US Dollar"),
    CurrencyOption("EUR", "€", "Euro"),
    CurrencyOption("GBP", "£", "British Pound"),
    CurrencyOption("INR", "₹", "Indian Rupee"),
    CurrencyOption("PKR", "Rs", "Pakistani Rupee"),
    CurrencyOption("AED", "AED", "UAE Dirham"),
    CurrencyOption("SAR", "SAR", "Saudi Riyal"),
    CurrencyOption("MYR", "RM", "Malaysian Ringgit"),
    CurrencyOption("SGD", "S$", "Singapore Dollar"),
    CurrencyOption("CAD", "C$", "Canadian Dollar"),
    CurrencyOption("AUD", "A$", "Australian Dollar"),
    CurrencyOption("JPY", "¥", "Japanese Yen"),
    CurrencyOption("CNY", "CN¥", "Chinese Yuan"),
)

fun currencySymbol(code: String): String =
    CURRENCIES.firstOrNull { it.code == code }?.symbol
        ?: runCatching { Currency.getInstance(code).symbol }.getOrDefault(code)

fun defaultCurrencyCode(): String =
    runCatching { Currency.getInstance(Locale.getDefault()).currencyCode }.getOrNull()
        ?.takeIf { c -> CURRENCIES.any { it.code == c } } ?: "BDT"

private val numberFormat: NumberFormat
    get() = NumberFormat.getNumberInstance(Language.locale()).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 2
    }

/** Every language writes numbers with the digits of [localDigits], whatever this phone's formats use. */
private fun uniformDigits(s: String) = localDigits(asciiDigits(s))

private fun money(amount: Double, currency: String): String {
    val sign = if (amount < 0) "-" else ""
    return "$sign${currencySymbol(currency)}${uniformDigits(numberFormat.format(kotlin.math.abs(amount)))}"
}

fun formatMoney(amount: Double, currency: String): String = ltr(money(amount, currency))

/** An amount with its own sign in front, "+৳500", kept together in right-to-left text. */
fun formatSigned(sign: String, amount: Double, currency: String): String = ltr(sign + money(amount, currency))

/** 12500 -> 12.5K. Used on chart axes where space is tight. */
fun formatCompact(amount: Double): String {
    val a = kotlin.math.abs(amount)
    return localDigits(
        when {
            a >= 1_000_000 -> String.format(Locale.US, "%.1fM", amount / 1_000_000)
            a >= 1_000 -> String.format(Locale.US, "%.1fK", amount / 1_000)
            else -> String.format(Locale.US, "%.0f", amount)
        }.replace(".0", "")
    )
}

/** "12.5" with [digits] decimals, in the language's own digits. */
fun formatDecimal(value: Double, digits: Int): String = localDigits(String.format(Locale.US, "%.${digits}f", value))

/** "45%" */
fun formatPercent(ratio: Number): String = localDigits("${(ratio.toDouble() * 100).toInt()}%")

/** "21:05" */
fun formatTime(hour: Int, minute: Int): String = localDigits(String.format(Locale.US, "%02d:%02d", hour, minute))

/** An amount for a text field, which always starts out with 0-9 and a point: 350, 12.50 */
fun amountText(v: Double): String = if (v % 1.0 == 0.0) v.toLong().toString() else String.format(Locale.US, "%.2f", v)

fun TemporalAccessor.formatDate(pattern: String): String =
    uniformDigits(DateTimeFormatter.ofPattern(if (Language.rtl) pattern.replace(",", "،") else pattern, Language.locale()).format(this))

fun YearMonth.label(): String = formatDate("MMMM yyyy")
fun YearMonth.shortLabel(): String = formatDate("MMM")
fun LocalDate.fullLabel(): String = formatDate("d MMM yyyy")

fun LocalDate.friendlyLabel(): String {
    val today = LocalDate.now()
    return when (ChronoUnit.DAYS.between(this, today)) {
        0L -> tr("Today")
        1L -> tr("Yesterday")
        else -> formatDate("EEE, d MMM")
    }
}

private val DECIMAL_COMMA = Regex("(^|[^\\d.,])(\\d+),(\\d{1,2})(?![\\d.,])")

/**
 * Digits of any script as 0-9, without thousands separators. A comma before the last one or two digits
 * is a decimal comma, "12,50", as Spanish speakers write it: thousands always come in threes.
 */
fun plainNumber(text: String): String = asciiDigits(text).replace(DECIMAL_COMMA, "$1$2.$3").replace(",", "")

fun parseAmount(text: String): Double? =
    plainNumber(text).trim().toDoubleOrNull()?.takeIf { it > 0 && it < 1e12 }
