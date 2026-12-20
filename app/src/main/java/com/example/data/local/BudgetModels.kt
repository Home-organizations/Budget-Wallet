package com.example.data.local

data class CategoryWithItems(
    val category: CategoryEntity,
    val items: List<SubItemEntity>,
    val totalAmount: Double,
    val sharePercent: Double
)

data class BudgetSummary(
    val month: MonthEntity,
    val baseSalary: Double,
    val extraIncentives: Double,
    val totalIncome: Double,
    val totalCommitments: Double,
    val surplusOrDeficit: Double,
    val ratioPercent: Double,
    val categories: List<CategoryWithItems>
) {
    val isDeficit: Boolean get() = surplusOrDeficit < 0.0
}

fun buildBudgetSummary(
    month: MonthEntity,
    categories: List<CategoryEntity>,
    items: List<SubItemEntity>
): BudgetSummary {
    val grouped = items.groupBy { it.categoryId }
    val rawTotals = categories.associate { it.id to (grouped[it.id].orEmpty().sumOf { item -> item.amount }) }
    val totalCommitments = rawTotals.values.sum()
    val baseSalary = month.monthlyIncome
    val extra = month.extraIncentives ?: 0.0
    val totalIncome = baseSalary + extra
    val surplus = totalIncome - totalCommitments
    val ratio = if (totalIncome > 0.0) (surplus / totalIncome) * 100.0 else 0.0

    val categoryModels = categories.map { cat ->
        val catItems = grouped[cat.id].orEmpty()
        val catTotal = rawTotals[cat.id] ?: 0.0
        val share = if (totalCommitments > 0.0) (catTotal / totalCommitments) * 100.0 else 0.0
        CategoryWithItems(
            category = cat,
            items = catItems,
            totalAmount = catTotal,
            sharePercent = share
        )
    }

    return BudgetSummary(
        month = month,
        baseSalary = baseSalary,
        extraIncentives = extra,
        totalIncome = totalIncome,
        totalCommitments = totalCommitments,
        surplusOrDeficit = surplus,
        ratioPercent = ratio,
        categories = categoryModels
    )
}
