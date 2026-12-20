package com.example.util

import androidx.compose.ui.graphics.Color
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

// Non-breaking space keeps the Egyptian Pound symbol attached to its number.
const val NBSP = "\u00A0"
const val CURRENCY_SYMBOL = "ج"

private val usSymbols = DecimalFormatSymbols(Locale.US).apply {
    groupingSeparator = ','
    decimalSeparator = '.'
}

fun formatAmount(amount: Double): String {
    val rounded = amount.roundToLong()
    val df = DecimalFormat("#,###", usSymbols)
    return df.format(rounded)
}

fun formatCurrency(amount: Double, showPositiveSign: Boolean = false): String {
    val rounded = amount.roundToLong()
    val sign = when {
        rounded < 0 -> "-"
        rounded > 0 && showPositiveSign -> "+"
        else -> ""
    }
    val formatted = formatAmount(abs(rounded).toDouble())
    return "$sign$formatted$NBSP$CURRENCY_SYMBOL"
}

fun formatPlainNumberForInput(amount: Double?): String {
    if (amount == null || amount == 0.0) return ""
    val rounded = amount.roundToLong()
    return rounded.toString()
}

fun parseLocalizedDouble(raw: String): Double? {
    val normalized = raw
        .replace(",", "")
        .replace(" ", "")
        .replace(NBSP, "")
        .replace('٠', '0')
        .replace('١', '1')
        .replace('٢', '2')
        .replace('٣', '3')
        .replace('٤', '4')
        .replace('٥', '5')
        .replace('٦', '6')
        .replace('٧', '7')
        .replace('٨', '8')
        .replace('٩', '9')
        .replace('٫', '.')
        .trim()
    if (normalized.isEmpty()) return null
    return normalized.toDoubleOrNull()
}

fun parseHexColor(hex: String, fallback: Color = Color(0xFF1EB980)): Color {
    return try {
        val clean = hex.trim().removePrefix("#")
        val value = when (clean.length) {
            6 -> "FF$clean".toLong(16)
            8 -> clean.toLong(16)
            else -> return fallback
        }
        Color(value)
    } catch (_: Exception) {
        fallback
    }
}

fun sanitizeHexColor(hex: String): String {
    val clean = hex.trim().removePrefix("#").uppercase(Locale.US)
    return if (clean.length == 6 && clean.all { it in "0123456789ABCDEF" }) {
        "#$clean"
    } else {
        "#1EB980"
    }
}

fun formatPercent(ratio: Double): String {
    val rounded = ratio.roundToLong()
    val sign = if (rounded < 0) "-" else ""
    return "$sign${abs(rounded)}%"
}
