package com.example.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

val ARABIC_MONTH_NAMES = listOf(
    "يناير",
    "فبراير",
    "مارس",
    "أبريل",
    "مايو",
    "يونيو",
    "يوليو",
    "أغسطس",
    "سبتمبر",
    "أكتوبر",
    "نوفمبر",
    "ديسمبر"
)

private val ARABIC_WEEKDAY_NAMES = mapOf(
    Calendar.SATURDAY to "السبت",
    Calendar.SUNDAY to "الأحد",
    Calendar.MONDAY to "الإثنين",
    Calendar.TUESDAY to "الثلاثاء",
    Calendar.WEDNESDAY to "الأربعاء",
    Calendar.THURSDAY to "الخميس",
    Calendar.FRIDAY to "الجمعة"
)

fun currentYear(): Int = Calendar.getInstance().get(Calendar.YEAR)

fun currentMonth1Based(): Int = Calendar.getInstance().get(Calendar.MONTH) + 1

fun currentYearMonth(): String = formatYearMonth(currentYear(), currentMonth1Based())

fun formatYearMonth(year: Int, month1Based: Int): String {
    val safeMonth = month1Based.coerceIn(1, 12)
    return String.format(Locale.US, "%04d-%02d", year, safeMonth)
}

fun parseYearMonth(yearMonth: String): Pair<Int, Int> {
    val parts = yearMonth.trim().split("-")
    val y = parts.getOrNull(0)?.toIntOrNull() ?: currentYear()
    val m = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 12) ?: currentMonth1Based()
    return y to m
}

fun shiftYearMonth(yearMonth: String, deltaMonths: Int): String {
    val (y, m) = parseYearMonth(yearMonth)
    val cal = Calendar.getInstance().apply {
        set(Calendar.YEAR, y)
        set(Calendar.MONTH, m - 1)
        set(Calendar.DAY_OF_MONTH, 1)
        add(Calendar.MONTH, deltaMonths)
    }
    return formatYearMonth(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
}

fun monthNameAr(month1Based: Int): String {
    return ARABIC_MONTH_NAMES.getOrElse(month1Based - 1) { "يناير" }
}

fun monthTitleAr(yearMonth: String): String {
    val (y, m) = parseYearMonth(yearMonth)
    return "${monthNameAr(m)} $y"
}

fun monthDiff(fromYearMonth: String, toYearMonth: String): Int {
    val (fy, fm) = parseYearMonth(fromYearMonth)
    val (ty, tm) = parseYearMonth(toYearMonth)
    return (ty - fy) * 12 + (tm - fm)
}

fun formatTodayArabicFull(nowMillis: Long = System.currentTimeMillis()): String {
    val cal = Calendar.getInstance().apply { timeInMillis = nowMillis }
    val dayName = ARABIC_WEEKDAY_NAMES[cal.get(Calendar.DAY_OF_WEEK)].orEmpty()
    val day = cal.get(Calendar.DAY_OF_MONTH)
    val month = monthNameAr(cal.get(Calendar.MONTH) + 1)
    val year = cal.get(Calendar.YEAR)
    return "$dayName، $day $month $year"
}

fun formatShortArabicDate(epochMs: Long): String {
    val cal = Calendar.getInstance().apply { timeInMillis = epochMs }
    val day = cal.get(Calendar.DAY_OF_MONTH)
    val month = monthNameAr(cal.get(Calendar.MONTH) + 1)
    return "$day $month"
}

fun formatFullArabicDate(epochMs: Long): String {
    val cal = Calendar.getInstance().apply { timeInMillis = epochMs }
    val day = cal.get(Calendar.DAY_OF_MONTH)
    val month = monthNameAr(cal.get(Calendar.MONTH) + 1)
    val year = cal.get(Calendar.YEAR)
    return "$day $month $year"
}

fun startOfTodayMillis(): Long {
    return Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

fun isOverdueDate(dueDateMs: Long): Boolean {
    return dueDateMs < startOfTodayMillis()
}

fun isDueSoon(dueDateMs: Long, withinDays: Int = 3): Boolean {
    val today = startOfTodayMillis()
    val limit = today + withinDays * 86_400_000L
    return dueDateMs in today..limit
}

/**
 * Shifts a timestamp by [deltaMonths] calendar months, safely clamping day-of-month
 * (e.g., Jan 31 + 1 month -> Feb 28/29).
 */
fun shiftEpochMillisByMonths(epochMs: Long, deltaMonths: Int): Long {
    if (deltaMonths == 0) return epochMs
    val src = Calendar.getInstance().apply { timeInMillis = epochMs }
    val originalDay = src.get(Calendar.DAY_OF_MONTH)
    val target = Calendar.getInstance().apply {
        timeInMillis = epochMs
        set(Calendar.DAY_OF_MONTH, 1)
        add(Calendar.MONTH, deltaMonths)
        val maxDay = getActualMaximum(Calendar.DAY_OF_MONTH)
        set(Calendar.DAY_OF_MONTH, originalDay.coerceAtMost(maxDay))
    }
    return target.timeInMillis
}

/**
 * Material3 DatePicker returns UTC midnight epoch millis. Convert to local start-of-day
 * so dates never shift by -1/+1 day in timezones like UTC+2 (Cairo).
 */
fun utcPickerMillisToLocalDayMillis(utcMillis: Long): Long {
    val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        timeInMillis = utcMillis
    }
    return Calendar.getInstance().apply {
        clear()
        set(
            utcCal.get(Calendar.YEAR),
            utcCal.get(Calendar.MONTH),
            utcCal.get(Calendar.DAY_OF_MONTH),
            0, 0, 0
        )
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

fun localDayMillisToUtcPickerMillis(localMillis: Long): Long {
    val localCal = Calendar.getInstance().apply {
        timeInMillis = localMillis
    }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(
            localCal.get(Calendar.YEAR),
            localCal.get(Calendar.MONTH),
            localCal.get(Calendar.DAY_OF_MONTH),
            0, 0, 0
        )
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

fun formatIsoDate(epochMs: Long): String {
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMs))
}
