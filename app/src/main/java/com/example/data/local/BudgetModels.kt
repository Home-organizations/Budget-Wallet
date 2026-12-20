package com.example.data.local

import kotlin.math.max

enum class PaymentStatus(val labelAr: String) {
    UNPAID("غير مدفوع"),
    PARTIAL("دفع جزئي"),
    PAID("تم الدفع")
}

enum class ExpenseRecurrence(
    val months: Int,
    val labelAr: String,
    val shortBadgeAr: String
) {
    MONTHLY(1, "مكرر شهرياً", "مكرر شهرياً"),
    ONE_TIME(0, "مرة واحدة فقط (غير مكرر)", "مرة واحدة فقط"),
    EVERY_2_MONTHS(2, "كل شهرين (شهر أه وشهر لا)", "كل شهرين"),
    EVERY_3_MONTHS(3, "كل 3 شهور", "كل 3 شهور"),
    EVERY_4_MONTHS(4, "كل 4 شهور", "كل 4 شهور"),
    EVERY_6_MONTHS(6, "كل 6 شهور", "كل 6 شهور"),
    YEARLY(12, "سنوياً (كل 12 شهر)", "سنوياً");

    companion object {
        fun fromMonths(months: Int): ExpenseRecurrence {
            return entries.firstOrNull { it.months == months } ?: MONTHLY
        }
    }
}

fun SubItemEntity.recurrence(): ExpenseRecurrence = ExpenseRecurrence.fromMonths(recurrenceMonths)

val PRESET_INCOME_TYPES = listOf(
    "حافز عمل",
    "مكافأة / بونص",
    "عمل إضافي",
    "إيجار / عائد",
    "مساعدة / تحويل",
    "دخل متنوع"
)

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
    val incomeEntries: List<IncomeEntryEntity>,
    val totalIncome: Double,
    val totalReceivedIncome: Double,
    val receivedEntriesCount: Int,
    val totalCommitments: Double,
    val totalPaid: Double,
    val totalRemaining: Double,
    val paidItemsCount: Int,
    val partialItemsCount: Int,
    val unpaidItemsCount: Int,
    val surplusOrDeficit: Double,
    val ratioPercent: Double,
    val categories: List<CategoryWithItems>
) {
    val isDeficit: Boolean get() = surplusOrDeficit < 0.0
    val totalItemsCount: Int get() = paidItemsCount + partialItemsCount + unpaidItemsCount
    val pendingIncome: Double get() = max(0.0, totalIncome - totalReceivedIncome)
    val cashOnHandAfterPaid: Double get() = totalReceivedIncome - totalPaid
    val paidProgressFraction: Float
        get() = if (totalCommitments > 0.0) (totalPaid / totalCommitments).toFloat().coerceIn(0f, 1f) else 0f
    val receivedProgressFraction: Float
        get() = if (totalIncome > 0.0) (totalReceivedIncome / totalIncome).toFloat().coerceIn(0f, 1f) else 0f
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
    val extra = if (incomeEntries.isNotEmpty()) extraFromEntries else (month.extraIncentives ?: 0.0)
    val totalIncome = baseSalary + extra

    val receivedBase = if (month.salaryReceived) baseSalary else 0.0
    val receivedExtra = incomeEntries.filter { it.isReceived }.sumOf { it.amount }
    val totalReceived = receivedBase + receivedExtra
    val receivedEntriesCount = incomeEntries.count { it.isReceived }

    val surplus = totalIncome - totalCommitments
    val ratio = if (totalIncome > 0.0) (surplus / totalIncome) * 100.0 else 0.0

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

    return BudgetSummary(
        month = month,
        baseSalary = baseSalary,
        extraIncentives = extra,
        incomeEntries = incomeEntries,
        totalIncome = totalIncome,
        totalReceivedIncome = totalReceived,
        receivedEntriesCount = receivedEntriesCount,
        totalCommitments = totalCommitments,
        totalPaid = totalPaid,
        totalRemaining = totalRemaining,
        paidItemsCount = paidCount,
        partialItemsCount = partialCount,
        unpaidItemsCount = unpaidCount,
        surplusOrDeficit = surplus,
        ratioPercent = ratio,
        categories = categoryModels
    )
}
