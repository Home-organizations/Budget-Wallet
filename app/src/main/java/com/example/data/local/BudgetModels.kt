package com.example.data.local

import kotlin.math.max

enum class PaymentStatus(val labelAr: String) {
    UNPAID("غير مدفوع"),
    PARTIAL("دفع جزئي"),
    PAID("تم الدفع")
}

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
    val cashOnHandAfterPaid: Double get() = totalIncome - totalPaid
    val paidProgressFraction: Float
        get() = if (totalCommitments > 0.0) (totalPaid / totalCommitments).toFloat().coerceIn(0f, 1f) else 0f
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
