package com.example.expensecalculator.util

import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Currency
import java.util.Locale

data class CurrencyOption(val code: String, val symbol: String, val name: String)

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
    get() = NumberFormat.getNumberInstance(Locale.getDefault()).apply {
        minimumFractionDigits = 0
        maximumFractionDigits = 2
    }

fun formatMoney(amount: Double, currency: String): String {
    val sign = if (amount < 0) "-" else ""
    return "$sign${currencySymbol(currency)}${numberFormat.format(kotlin.math.abs(amount))}"
}

/** 12500 -> 12.5K. Used on chart axes where space is tight. */
fun formatCompact(amount: Double): String {
    val a = kotlin.math.abs(amount)
    return when {
        a >= 1_000_000 -> String.format(Locale.US, "%.1fM", amount / 1_000_000)
        a >= 1_000 -> String.format(Locale.US, "%.1fK", amount / 1_000)
        else -> String.format(Locale.US, "%.0f", amount)
    }.replace(".0", "")
}

private val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy")
private val shortMonthFmt = DateTimeFormatter.ofPattern("MMM")
private val dayFmt = DateTimeFormatter.ofPattern("EEE, d MMM")
private val fullDateFmt = DateTimeFormatter.ofPattern("d MMM yyyy")

fun YearMonth.label(): String = format(monthFmt)
fun YearMonth.shortLabel(): String = format(shortMonthFmt)
fun LocalDate.fullLabel(): String = format(fullDateFmt)

fun LocalDate.friendlyLabel(): String {
    val today = LocalDate.now()
    return when (ChronoUnit.DAYS.between(this, today)) {
        0L -> "Today"
        1L -> "Yesterday"
        else -> format(dayFmt)
    }
}

fun parseAmount(text: String): Double? =
    text.replace(",", "").trim().toDoubleOrNull()?.takeIf { it > 0 && it < 1e12 }
