package com.example.data.local

import kotlin.math.max

enum class PaymentStatus(val labelAr: String) {
    UNPAID("غير مدفوع"),
    PARTIAL("دفع جزئي"),
    PAID("تم الدفع")
}

enum class ItemRecurrence(val shortBadgeAr: String) {
    ONE_TIME("مرة واحدة"),
    MONTHLY("متكرر شهرياً"),
    INSTALLMENT("قسط محدد")
}

fun SubItemEntity.recurrence(): ItemRecurrence = when {
    isInstallment -> ItemRecurrence.INSTALLMENT
    isRecurring -> ItemRecurrence.MONTHLY
    else -> ItemRecurrence.ONE_TIME
}

val PRESET_INCOME_TYPES = listOf(
    "حافز عمل",
    "مكافأة / بونص",
    "عمل إضافي",
    "إيجار / عائد",
    "مساعدة / تحويل",
    "دخل متنوع"
)

private val ARABIC_MONTH_NAMES = mapOf(
    1 to "يناير",
    2 to "فبراير",
    3 to "مارس",
    4 to "أبريل",
    5 to "مايو",
    6 to "يونيو",
    7 to "يوليو",
    8 to "أغسطس",
    9 to "سبتمبر",
    10 to "أكتوبر",
    11 to "نوفمبر",
    12 to "ديسمبر"
)

private val YEAR_MONTH_REGEX = Regex("^(\\d{4})-(\\d{2})$")

fun isValidYearMonth(ym: String?): Boolean {
    val match = ym?.trim()?.let { YEAR_MONTH_REGEX.matchEntire(it) } ?: return false
    val month = match.groupValues[2].toIntOrNull() ?: return false
    return month in 1..12
}

fun addMonths(yearMonth: String, monthsToAdd: Int): String? {
    val match = YEAR_MONTH_REGEX.matchEntire(yearMonth.trim()) ?: return null
    val year = match.groupValues[1].toIntOrNull() ?: return null
    val month = match.groupValues[2].toIntOrNull() ?: return null
    if (month !in 1..12) return null
    val total = (year * 12 + (month - 1)) + monthsToAdd
    if (total <= 0) return null
    val nextYear = total / 12
    val nextMonth = (total % 12) + 1
    return "%04d-%02d".format(java.util.Locale.US, nextYear, nextMonth)
}

fun nextYearMonth(yearMonth: String): String? = addMonths(yearMonth, 1)

fun monthsBetweenYearMonths(fromYm: String?, toYm: String?): Int? {
    val fromMatch = fromYm?.trim()?.let { YEAR_MONTH_REGEX.matchEntire(it) } ?: return null
    val toMatch = toYm?.trim()?.let { YEAR_MONTH_REGEX.matchEntire(it) } ?: return null
    val fy = fromMatch.groupValues[1].toIntOrNull() ?: return null
    val fm = fromMatch.groupValues[2].toIntOrNull() ?: return null
    val ty = toMatch.groupValues[1].toIntOrNull() ?: return null
    val tm = toMatch.groupValues[2].toIntOrNull() ?: return null
    if (fm !in 1..12 || tm !in 1..12) return null
    return (ty * 12 + (tm - 1)) - (fy * 12 + (fm - 1))
}

fun formatYearMonthArabic(yearMonth: String?): String? {
    val match = yearMonth?.trim()?.let { YEAR_MONTH_REGEX.matchEntire(it) } ?: return null
    val year = match.groupValues[1].toIntOrNull() ?: return null
    val month = match.groupValues[2].toIntOrNull() ?: return null
    val name = ARABIC_MONTH_NAMES[month] ?: return yearMonth
    return "$name $year"
}

fun buildCycleTitleFromYearMonth(yearMonth: String): String {
    val currentLabel = formatYearMonthArabic(yearMonth) ?: yearMonth
    val nextYm = nextYearMonth(yearMonth)
    val nextLabel = formatYearMonthArabic(nextYm)
    return if (nextLabel != null) {
        "$currentLabel (حتى 20 $nextLabel)"
    } else {
        currentLabel
    }
}

fun inferYearMonthFromTitle(title: String): String? {
    val yearMatch = Regex("(20\\d{2})").find(title)
    val year = yearMatch?.groupValues?.get(1)?.toIntOrNull() ?: 2026
    for ((num, name) in ARABIC_MONTH_NAMES) {
        if (title.contains(name)) {
            return "%04d-%02d".format(java.util.Locale.US, year, num)
        }
    }
    return null
}

fun computeInstallmentEndMonth(startYearMonth: String?, remainingMonths: Int?): String? {
    if (startYearMonth == null || !isValidYearMonth(startYearMonth)) return null
    if (remainingMonths == null || remainingMonths <= 0) return null
    return addMonths(startYearMonth, remainingMonths - 1)
}

fun SubItemEntity.paymentStatus(): PaymentStatus {
    if (isMarkedPaid) return PaymentStatus.PAID
    if (amount > 0.0 && paidAmount >= amount - 0.01) return PaymentStatus.PAID
    if (paidAmount > 0.0) return PaymentStatus.PARTIAL
    return PaymentStatus.UNPAID
}

fun SubItemEntity.effectivePaidAmount(): Double {
    return when (paymentStatus()) {
        PaymentStatus.PAID -> amount
        PaymentStatus.PARTIAL -> paidAmount.coerceIn(0.0, amount)
        PaymentStatus.UNPAID -> 0.0
    }
}

fun SubItemEntity.remainingAmount(): Double {
    return max(0.0, amount - effectivePaidAmount())
}

fun SubItemEntity.installmentDisplayLabel(): String? {
    if (!isInstallment) return null
    val total = installmentTotalMonths?.takeIf { it > 0 }
    val remaining = installmentRemainingMonths?.coerceAtLeast(0)
    val current = if (total != null && remaining != null) {
        (total - remaining + 1).coerceIn(1, total)
    } else {
        null
    }
    val progressText = when {
        current != null && total != null -> "قسط $current من $total"
        remaining != null -> "متبقي $remaining شهر"
        total != null -> "$total أقساط"
        else -> "قسط"
    }
    val endText = formatYearMonthArabic(installmentEndMonth)?.let { " • حتى $it" }.orEmpty()
    return "$progressText$endText"
}

data class CategoryWithItems(
    val category: CategoryEntity,
    val items: List<SubItemEntity>,
    val totalAmount: Double,
    val paidAmount: Double,
    val remainingAmount: Double,
    val sharePercent: Double
)

data class BudgetSummary(
    val month: MonthEntity,
    val baseSalary: Double,
    val extraIncentives: Double,
    val receivedExtraIncome: Double,
    val pendingExtraIncome: Double,
    val incomeEntries: List<IncomeEntryEntity>,
    val totalExpectedIncome: Double,
    val actualReceivedIncome: Double,
    val totalCommitments: Double,
    val actualPaid: Double,
    val unpaidCommitments: Double,
    val expectedBalance: Double,
    val actualCashBalance: Double,
    val paidItemsCount: Int,
    val partialItemsCount: Int,
    val unpaidItemsCount: Int,
    val ratioPercent: Double,
    val categories: List<CategoryWithItems>
) {
    // Compatibility aliases so existing and pulled report components keep working seamlessly.
    val totalIncome: Double get() = totalExpectedIncome
    val totalReceivedIncome: Double get() = actualReceivedIncome
    val totalPaid: Double get() = actualPaid
    val totalRemaining: Double get() = unpaidCommitments
    val surplusOrDeficit: Double get() = expectedBalance
    val isDeficit: Boolean get() = expectedBalance < 0.0
    val isCashDeficit: Boolean get() = actualCashBalance < 0.0
    val totalItemsCount: Int get() = paidItemsCount + partialItemsCount + unpaidItemsCount
    val cashOnHandAfterPaid: Double get() = actualCashBalance
    val paidProgressFraction: Float
        get() = if (totalCommitments > 0.0) (actualPaid / totalCommitments).toFloat().coerceIn(0f, 1f) else 0f
}

fun buildBudgetSummary(
    month: MonthEntity,
    categories: List<CategoryEntity>,
    items: List<SubItemEntity>,
    incomeEntries: List<IncomeEntryEntity> = emptyList()
): BudgetSummary {
    val grouped = items.groupBy { it.categoryId }
    val rawTotals = categories.associate { it.id to (grouped[it.id].orEmpty().sumOf { item -> item.amount }) }
    val totalCommitments = rawTotals.values.sum()
    val baseSalary = month.monthlyIncome
    val extraFromEntries = incomeEntries.sumOf { it.amount }
    val receivedExtra = incomeEntries.filter { it.isReceived }.sumOf { it.amount }
    val extra = if (incomeEntries.isNotEmpty()) extraFromEntries else (month.extraIncentives ?: 0.0)
    val effectiveReceivedExtra = if (incomeEntries.isNotEmpty()) receivedExtra else (month.extraIncentives ?: 0.0)
    val pendingExtra = max(0.0, extra - effectiveReceivedExtra)

    val totalExpectedIncome = baseSalary + extra
    val effectiveReceivedBaseSalary = if (month.salaryReceived) baseSalary else 0.0
    val actualReceivedIncome = effectiveReceivedBaseSalary + effectiveReceivedExtra
    val expectedBalance = totalExpectedIncome - totalCommitments
    val ratio = if (totalExpectedIncome > 0.0) (expectedBalance / totalExpectedIncome) * 100.0 else 0.0

    var totalPaid = 0.0
    var totalRemaining = 0.0
    var paidCount = 0
    var partialCount = 0
    var unpaidCount = 0

    val categoryModels = categories.map { cat ->
        val catItems = grouped[cat.id].orEmpty()
        val catTotal = rawTotals[cat.id] ?: 0.0
        val catPaid = catItems.sumOf { it.effectivePaidAmount() }
        val catRemaining = catItems.sumOf { it.remainingAmount() }
        totalPaid += catPaid
        totalRemaining += catRemaining

        catItems.forEach { item ->
            when (item.paymentStatus()) {
                PaymentStatus.PAID -> paidCount += 1
                PaymentStatus.PARTIAL -> partialCount += 1
                PaymentStatus.UNPAID -> unpaidCount += 1
            }
        }

        val share = if (totalCommitments > 0.0) (catTotal / totalCommitments) * 100.0 else 0.0
        CategoryWithItems(
            category = cat,
            items = catItems,
            totalAmount = catTotal,
            paidAmount = catPaid,
            remainingAmount = catRemaining,
            sharePercent = share
        )
    }

    val actualCashBalance = actualReceivedIncome - totalPaid

    return BudgetSummary(
        month = month,
        baseSalary = baseSalary,
        extraIncentives = extra,
        receivedExtraIncome = effectiveReceivedExtra,
        pendingExtraIncome = pendingExtra,
        incomeEntries = incomeEntries,
        totalExpectedIncome = totalExpectedIncome,
        actualReceivedIncome = actualReceivedIncome,
        totalCommitments = totalCommitments,
        actualPaid = totalPaid,
        unpaidCommitments = totalRemaining,
        expectedBalance = expectedBalance,
        actualCashBalance = actualCashBalance,
        paidItemsCount = paidCount,
        partialItemsCount = partialCount,
        unpaidItemsCount = unpaidCount,
        ratioPercent = ratio,
        categories = categoryModels
    )
}
