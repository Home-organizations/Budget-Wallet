package com.example.data.local

import com.example.data.ai.ParsedStatementPreview
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.example.ui.theme.CategoryBlueHex
import com.example.util.formatCurrency
import com.example.util.sanitizeHexColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.max

data class SubItemSpec(
    val name: String,
    val amount: Double,
    val maxSlider: Double? = null,
    val isRecurring: Boolean = false,
    val isInstallment: Boolean = false,
    val installmentTotalMonths: Int? = null,
    val installmentRemainingMonths: Int? = null,
    val dueDayOfMonth: Int? = null
)

class BudgetRepository(
    private val dao: BudgetDao
) {
    val months: Flow<List<MonthEntity>> = dao.observeMonths()
    val chatMessages: Flow<List<ChatMessageEntity>> = dao.observeChatMessages()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeBudgetSummary(monthId: Long): Flow<BudgetSummary?> {
        return dao.observeMonth(monthId).flatMapLatest { month ->
            if (month == null) {
                flowOf(null)
            } else {
                combine(
                    dao.observeCategoriesForMonth(monthId),
                    dao.observeSubItemsForMonth(monthId),
                    dao.observeIncomeEntriesForMonth(monthId)
                ) { categories, items, incomeEntries ->
                    buildBudgetSummary(month, categories, items, incomeEntries)
                }
            }
        }
    }

    suspend fun ensureSeeded(): Long = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val count = dao.getMonthCount()
        val activeId = if (count == 0) {
            val id = AsserWalletDatabase.seedDefaultDecemberMonth(dao)
            DiagnosticLogger.log(
                DiagnosticCategory.DB,
                "Seeded default December 2026 budget",
                System.currentTimeMillis() - start
            )
            id
        } else {
            val latest = dao.getLatestMonth()
            if (latest != null && latest.yearMonth.isNullOrBlank()) {
                val inferred = inferYearMonthFromTitle(latest.title) ?: AsserWalletDatabase.DEFAULT_YEAR_MONTH
                dao.updateMonthYearMonth(latest.id, inferred)
            }
            latest?.id ?: AsserWalletDatabase.seedDefaultDecemberMonth(dao)
        }
        activeId
    }

    suspend fun setMonthlyIncome(monthId: Long, amount: Double) = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val safe = max(0.0, amount)
        dao.updateMonthlyIncome(monthId, safe)
        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Updated base salary to ${formatCurrency(safe)}",
            System.currentTimeMillis() - start
        )
    }

    suspend fun setSalaryReceived(
        monthId: Long,
        received: Boolean,
        receivedDate: Long? = null
    ) = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val resolvedDate = if (received) (receivedDate ?: System.currentTimeMillis()) else null
        dao.updateSalaryReceived(monthId, received, resolvedDate)
        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Base salary month #$monthId received=$received date=${resolvedDate != null}",
            System.currentTimeMillis() - start
        )
    }

    /**
     * One-time safe migration repair: resets future cycles (>= 2027-01) that were
     * erroneously marked salaryReceived=true with no explicit receipt date.
     */
    suspend fun resetFutureUnreceivedSalariesOnce() = withContext(Dispatchers.IO) {
        val months = dao.getAllMonthsOrdered()
        for (m in months) {
            val ym = m.yearMonth?.takeIf { isValidYearMonth(it) } ?: inferYearMonthFromTitle(m.title)
            if (ym != null && ym >= "2027-01" && m.salaryReceived && m.salaryReceivedDate == null) {
                dao.updateSalaryReceived(m.id, false, null)
                DiagnosticLogger.log(
                    DiagnosticCategory.DB,
                    "Reset future month $ym salaryReceived=false (awaiting actual receipt)"
                )
            }
        }
    }

    /**
     * Replaces (never accumulates) the exact work-incentives income entry.
     */
    suspend fun setExtraIncentives(
        monthId: Long,
        amount: Double?,
        isReceived: Boolean = true
    ) = withContext(Dispatchers.IO) {
        setIncomeEntryByIdOrName(
            monthId = monthId,
            incomeEntryId = null,
            name = "حوافز إضافية من العمل",
            type = "حافز عمل",
            amount = amount ?: 0.0,
            isReceived = isReceived
        )
    }

    /**
     * Targeted income setter: updates by exact [incomeEntryId] or exact normalized [name],
     * replacing the amount (never blindly adding/accumulating). Passing amount <= 0 deletes it.
     */
    suspend fun setIncomeEntryByIdOrName(
        monthId: Long,
        incomeEntryId: Long? = null,
        name: String,
        type: String = "حافز عمل",
        amount: Double,
        isReceived: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val safeAmount = max(0.0, amount)
        val cleanName = name.trim().ifEmpty { "حوافز إضافية من العمل" }
        val cleanType = type.trim().ifEmpty { "دخل إضافي" }
        val entries = dao.getIncomeEntriesForMonth(monthId)

        val matched = when {
            incomeEntryId != null && incomeEntryId > 0L -> entries.find { it.id == incomeEntryId }
            else -> entries.find { normalizeArabic(it.name) == normalizeArabic(cleanName) }
        }

        // Clear legacy single column so summary never double-counts.
        dao.updateExtraIncentives(monthId, null)

        val message = if (safeAmount <= 0.0) {
            if (matched != null) {
                dao.deleteIncomeEntryById(matched.id)
                "تم حذف بند الدخل «${matched.name}»"
            } else {
                dao.deleteIncomeEntriesByName(monthId, cleanName)
                "تم مسح «$cleanName»"
            }
        } else if (matched != null) {
            dao.updateIncomeEntry(
                entryId = matched.id,
                name = cleanName,
                type = cleanType,
                amount = safeAmount,
                isReceived = isReceived
            )
            val statusTxt = if (isReceived) "مستلم" else "متوقع"
            "تم تعيين «$cleanName» إلى ${formatCurrency(safeAmount)} ($statusTxt)"
        } else {
            dao.insertIncomeEntry(
                IncomeEntryEntity(
                    monthId = monthId,
                    name = cleanName,
                    type = cleanType,
                    amount = safeAmount,
                    isReceived = isReceived
                )
            )
            val statusTxt = if (isReceived) "مستلم" else "متوقع"
            "تم تسجيل «$cleanName» بقيمة ${formatCurrency(safeAmount)} ($statusTxt)"
        }

        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Income set: $cleanName=${formatCurrency(safeAmount)} recv=$isReceived",
            System.currentTimeMillis() - start
        )
        Result.success(message)
    }

    suspend fun addIncomeEntry(
        monthId: Long,
        name: String,
        type: String,
        amount: Double,
        isReceived: Boolean = false,
        isRecurring: Boolean = false
    ): Long = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val safe = max(0.0, amount)
        val series = if (isRecurring) "inc_series_${UUID.randomUUID().toString().take(8)}" else null
        val id = dao.insertIncomeEntry(
            IncomeEntryEntity(
                monthId = monthId,
                name = name.trim().ifEmpty { "دخل إضافي" },
                type = type.trim().ifEmpty { "دخل متنوع" },
                amount = safe,
                isReceived = isReceived,
                receivedDate = if (isReceived) System.currentTimeMillis() else null,
                isRecurring = isRecurring,
                seriesId = series
            )
        )
        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Added income entry: $name (${formatCurrency(safe)}) recv=$isReceived rec=$isRecurring",
            System.currentTimeMillis() - start
        )
        id
    }

    suspend fun updateIncomeEntry(
        entryId: Long,
        name: String,
        type: String,
        amount: Double,
        isReceived: Boolean = false,
        isRecurring: Boolean = false,
        applyToFutureMonths: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val existing = dao.getIncomeEntryById(entryId) ?: return@withContext
        val safe = max(0.0, amount)
        val cleanName = name.trim().ifEmpty { "دخل إضافي" }
        val cleanType = type.trim().ifEmpty { "دخل متنوع" }
        val series = if (isRecurring) {
            existing.seriesId ?: "inc_series_${UUID.randomUUID().toString().take(8)}"
        } else {
            null
        }
        val receivedDate = if (isReceived) (existing.receivedDate ?: System.currentTimeMillis()) else null
        dao.updateIncomeEntryFull(
            entryId = entryId,
            name = cleanName,
            type = cleanType,
            amount = safe,
            isReceived = isReceived,
            receivedDate = receivedDate,
            isRecurring = isRecurring,
            seriesId = series
        )
        if (applyToFutureMonths && series != null) {
            propagateIncomeSeriesUpdate(
                sourceMonthId = existing.monthId,
                seriesId = series,
                name = cleanName,
                type = cleanType,
                amount = safe,
                isRecurring = isRecurring
            )
        }
        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Updated income entry: $cleanName recv=$isReceived rec=$isRecurring future=$applyToFutureMonths"
        )
    }

    private suspend fun propagateIncomeSeriesUpdate(
        sourceMonthId: Long,
        seriesId: String,
        name: String,
        type: String,
        amount: Double,
        isRecurring: Boolean
    ) {
        val sourceMonth = dao.getMonthById(sourceMonthId) ?: return
        val sourceYm = sourceMonth.yearMonth?.takeIf { isValidYearMonth(it) }
            ?: inferYearMonthFromTitle(sourceMonth.title)
            ?: return
        val futureMonths = dao.getAllMonthsOrdered().filter { m ->
            if (m.id == sourceMonthId) return@filter false
            val mYm = m.yearMonth?.takeIf { isValidYearMonth(it) } ?: inferYearMonthFromTitle(m.title)
            mYm != null && mYm > sourceYm
        }
        if (futureMonths.isEmpty()) return
        val siblings = dao.getIncomeEntriesBySeriesId(seriesId)
        for (fm in futureMonths) {
            val match = siblings.find { it.monthId == fm.id }
            if (match != null) {
                dao.updateIncomeEntryFull(
                    entryId = match.id,
                    name = name,
                    type = type,
                    amount = amount,
                    isReceived = match.isReceived,
                    receivedDate = match.receivedDate,
                    isRecurring = isRecurring,
                    seriesId = seriesId
                )
            } else if (isRecurring) {
                dao.insertIncomeEntry(
                    IncomeEntryEntity(
                        monthId = fm.id,
                        name = name,
                        type = type,
                        amount = amount,
                        isReceived = false,
                        receivedDate = null,
                        isRecurring = true,
                        seriesId = seriesId
                    )
                )
            }
        }
    }

    suspend fun setIncomeEntryReceived(entryId: Long, isReceived: Boolean) =
        withContext(Dispatchers.IO) {
            val resolvedDate = if (isReceived) System.currentTimeMillis() else null
            dao.updateIncomeEntryReceivedWithDate(entryId, isReceived, resolvedDate)
            DiagnosticLogger.log(DiagnosticCategory.DB, "Income entry #$entryId received=$isReceived")
        }

    suspend fun deleteIncomeEntry(entryId: Long) = withContext(Dispatchers.IO) {
        dao.deleteIncomeEntryById(entryId)
        DiagnosticLogger.log(DiagnosticCategory.DB, "Deleted income entry #$entryId")
    }

    suspend fun updateMonthTitle(monthId: Long, title: String) = withContext(Dispatchers.IO) {
        val trimmed = title.trim()
        if (trimmed.isNotEmpty()) {
            dao.updateMonthTitle(monthId, trimmed)
            inferYearMonthFromTitle(trimmed)?.let { ym ->
                dao.updateMonthYearMonth(monthId, ym)
            }
        }
    }

    suspend fun createMonth(
        title: String,
        income: Double,
        extraIncentives: Double? = null,
        yearMonth: String? = null
    ): Long = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val resolvedYm = yearMonth?.takeIf { isValidYearMonth(it) }
            ?: inferYearMonthFromTitle(title)
            ?: AsserWalletDatabase.DEFAULT_YEAR_MONTH
        val id = dao.insertMonth(
            MonthEntity(
                title = title.trim().ifEmpty { buildCycleTitleFromYearMonth(resolvedYm) },
                monthlyIncome = max(0.0, income),
                extraIncentives = extraIncentives?.let { max(0.0, it) },
                yearMonth = resolvedYm,
                salaryReceived = false,
                salaryReceivedDate = null
            )
        )
        // Automatically carry over recurring incomes, recurring expenses & active installments from prior cycles.
        ensureRecurringCarriedOverToMonth(id)
        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Created month: $title ($resolvedYm) salaryReceived=false",
            System.currentTimeMillis() - start
        )
        id
    }

    /**
     * Clones a month into the next cycle with intelligent recurrence & installment rollover:
     * - Recurring items are always copied fresh (unpaid) preserving their `seriesId`.
     * - Installments are copied ONLY if remaining months > 1, decrementing remaining by 1.
     * - Non-recurring one-off items are copied only when [includeNonRecurring] is true.
     */
    suspend fun cloneMonth(
        sourceMonthId: Long,
        newTitle: String,
        newIncome: Double? = null,
        explicitYearMonth: String? = null,
        includeNonRecurring: Boolean = true
    ): Long = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val source = dao.getMonthById(sourceMonthId)
            ?: return@withContext AsserWalletDatabase.seedDefaultDecemberMonth(dao)
        val sourceYm = source.yearMonth?.takeIf { isValidYearMonth(it) }
            ?: inferYearMonthFromTitle(source.title)
            ?: AsserWalletDatabase.DEFAULT_YEAR_MONTH
        val targetYm = explicitYearMonth?.takeIf { isValidYearMonth(it) }
            ?: inferYearMonthFromTitle(newTitle)
            ?: nextYearMonth(sourceYm)
            ?: sourceYm
        val resolvedTitle = newTitle.trim().ifEmpty { buildCycleTitleFromYearMonth(targetYm) }

        val newMonthId = dao.insertMonth(
            MonthEntity(
                title = resolvedTitle,
                monthlyIncome = max(0.0, newIncome ?: source.monthlyIncome),
                extraIncentives = null,
                yearMonth = targetYm,
                salaryReceived = false,
                salaryReceivedDate = null
            )
        )

        var rolledRecurring = 0
        var rolledIncomes = 0
        var rolledInstallments = 0
        var skippedCompleted = 0

        // Carry over recurring income entries (e.g., recurring incentives/extra income) as unreceived
        val sourceIncomes = dao.getIncomeEntriesForMonth(sourceMonthId)
        for (inc in sourceIncomes) {
            if (!inc.isRecurring) continue
            val series = inc.seriesId ?: "inc_series_${UUID.randomUUID().toString().take(8)}"
            if (inc.seriesId == null) {
                dao.updateIncomeEntryEntity(inc.copy(seriesId = series))
            }
            dao.insertIncomeEntry(
                IncomeEntryEntity(
                    monthId = newMonthId,
                    name = inc.name,
                    type = inc.type,
                    amount = inc.amount,
                    isReceived = false,
                    receivedDate = null,
                    isRecurring = true,
                    seriesId = series
                )
            )
            rolledIncomes++
        }

        val sourceCategories = dao.getCategoriesForMonth(sourceMonthId)
        for (cat in sourceCategories) {
            val sourceItems = dao.getSubItemsForCategory(cat.id)
            val itemsToCopy = mutableListOf<SubItemEntity>()

            for (item in sourceItems) {
                when {
                    item.isInstallment -> {
                        val currentRemaining = item.installmentRemainingMonths
                            ?: item.installmentTotalMonths
                            ?: 0
                        val nextRemaining = currentRemaining - 1
                        if (nextRemaining >= 1) {
                            val series = item.seriesId ?: "series_${UUID.randomUUID().toString().take(8)}"
                            if (item.seriesId == null) {
                                dao.updateSubItem(item.copy(seriesId = series))
                            }
                            itemsToCopy.add(
                                item.copy(
                                    id = 0L,
                                    categoryId = 0L,
                                    paidAmount = 0.0,
                                    isMarkedPaid = false,
                                    installmentRemainingMonths = nextRemaining,
                                    installmentEndMonth = item.installmentEndMonth
                                        ?: computeInstallmentEndMonth(targetYm, nextRemaining),
                                    seriesId = series
                                )
                            )
                            rolledInstallments++
                        } else {
                            skippedCompleted++
                        }
                    }

                    item.isRecurring -> {
                        val series = item.seriesId ?: "series_${UUID.randomUUID().toString().take(8)}"
                        if (item.seriesId == null) {
                            dao.updateSubItem(item.copy(seriesId = series))
                        }
                        itemsToCopy.add(
                            item.copy(
                                id = 0L,
                                categoryId = 0L,
                                paidAmount = 0.0,
                                isMarkedPaid = false,
                                seriesId = series
                            )
                        )
                        rolledRecurring++
                    }

                    includeNonRecurring -> {
                        itemsToCopy.add(
                            item.copy(
                                id = 0L,
                                categoryId = 0L,
                                paidAmount = 0.0,
                                isMarkedPaid = false
                            )
                        )
                    }
                }
            }

            if (itemsToCopy.isNotEmpty() || includeNonRecurring) {
                val newCatId = dao.insertCategory(
                    CategoryEntity(
                        monthId = newMonthId,
                        name = cat.name,
                        colorHex = cat.colorHex,
                        sortOrder = cat.sortOrder,
                        isExpanded = cat.isExpanded
                    )
                )
                itemsToCopy.forEachIndexed { idx, copyItem ->
                    dao.insertSubItem(copyItem.copy(categoryId = newCatId, sortOrder = idx))
                }
            }
        }

        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Cloned -> $targetYm (incomes=$rolledIncomes, recurring=$rolledRecurring, inst=$rolledInstallments, ended=$skippedCompleted)",
            System.currentTimeMillis() - start
        )
        newMonthId
    }

    /**
     * Ensures recurring incomes, recurring commitments, and active installments from the nearest
     * earlier cycle exist inside [targetMonthId] whenever the user creates or opens a future month.
     * Deduplicates strictly by `seriesId` and respects remaining installment durations.
     */
    suspend fun ensureRecurringCarriedOverToMonth(targetMonthId: Long) = withContext(Dispatchers.IO) {
        val targetMonth = dao.getMonthById(targetMonthId) ?: return@withContext
        val targetYm = targetMonth.yearMonth?.takeIf { isValidYearMonth(it) }
            ?: inferYearMonthFromTitle(targetMonth.title)
            ?: return@withContext

        val earlierMonths = dao.getAllMonthsOrdered().filter { m ->
            if (m.id == targetMonthId) return@filter false
            val mYm = m.yearMonth?.takeIf { isValidYearMonth(it) } ?: inferYearMonthFromTitle(m.title)
            mYm != null && mYm < targetYm
        }.sortedByDescending { m ->
            m.yearMonth?.takeIf { isValidYearMonth(it) } ?: inferYearMonthFromTitle(m.title) ?: ""
        }
        if (earlierMonths.isEmpty()) return@withContext

        val targetIncomes = dao.getIncomeEntriesForMonth(targetMonthId)
        val existingIncomeSeries = targetIncomes.mapNotNull { it.seriesId }.toMutableSet()
        val targetItems = dao.getSubItemsForMonth(targetMonthId)
        val existingItemSeries = targetItems.mapNotNull { it.seriesId }.toMutableSet()
        val targetCategories = dao.getCategoriesForMonth(targetMonthId).toMutableList()

        // 1. Recurring Income & Incentives
        for (srcMonth in earlierMonths) {
            val srcIncomes = dao.getIncomeEntriesForMonth(srcMonth.id)
            for (inc in srcIncomes) {
                if (!inc.isRecurring) continue
                val series = inc.seriesId ?: "inc_series_${UUID.randomUUID().toString().take(8)}"
                if (inc.seriesId == null) {
                    dao.updateIncomeEntryEntity(inc.copy(seriesId = series))
                }
                if (existingIncomeSeries.add(series)) {
                    dao.insertIncomeEntry(
                        IncomeEntryEntity(
                            monthId = targetMonthId,
                            name = inc.name,
                            type = inc.type,
                            amount = inc.amount,
                            isReceived = false,
                            receivedDate = null,
                            isRecurring = true,
                            seriesId = series
                        )
                    )
                }
            }
        }

        // 2. Recurring Commitments & Active Installments
        for (srcMonth in earlierMonths) {
            val srcYm = srcMonth.yearMonth?.takeIf { isValidYearMonth(it) }
                ?: inferYearMonthFromTitle(srcMonth.title)
                ?: continue
            val monthDelta = monthsBetweenYearMonths(srcYm, targetYm) ?: continue
            if (monthDelta <= 0) continue

            val srcCats = dao.getCategoriesForMonth(srcMonth.id)
            for (srcCat in srcCats) {
                val srcItems = dao.getSubItemsForCategory(srcCat.id)
                for (item in srcItems) {
                    if (!item.isRecurring && !item.isInstallment) continue
                    val series = item.seriesId ?: "series_${UUID.randomUUID().toString().take(8)}"
                    if (item.seriesId == null) {
                        dao.updateSubItem(item.copy(seriesId = series))
                    }
                    if (series in existingItemSeries) continue

                    val nextRemaining: Int? = if (item.isInstallment) {
                        val baseRem = item.installmentRemainingMonths ?: item.installmentTotalMonths ?: 0
                        val rem = baseRem - monthDelta
                        if (rem < 1) {
                            existingItemSeries.add(series) // Completed before targetYm
                            continue
                        }
                        rem
                    } else null

                    val targetCat = targetCategories.find { normalizeArabic(it.name) == normalizeArabic(srcCat.name) }
                        ?: run {
                            val newCatId = dao.insertCategory(
                                CategoryEntity(
                                    monthId = targetMonthId,
                                    name = srcCat.name,
                                    colorHex = srcCat.colorHex,
                                    sortOrder = targetCategories.size,
                                    isExpanded = srcCat.isExpanded
                                )
                            )
                            CategoryEntity(
                                id = newCatId,
                                monthId = targetMonthId,
                                name = srcCat.name,
                                colorHex = srcCat.colorHex,
                                sortOrder = targetCategories.size,
                                isExpanded = srcCat.isExpanded
                            ).also { targetCategories.add(it) }
                        }

                    val existingCatItems = dao.getSubItemsForCategory(targetCat.id)
                    dao.insertSubItem(
                        item.copy(
                            id = 0L,
                            categoryId = targetCat.id,
                            sortOrder = existingCatItems.size,
                            paidAmount = 0.0,
                            isMarkedPaid = false,
                            paidDate = null,
                            installmentRemainingMonths = nextRemaining,
                            installmentEndMonth = if (item.isInstallment) {
                                item.installmentEndMonth ?: computeInstallmentEndMonth(targetYm, nextRemaining)
                            } else null,
                            seriesId = series
                        )
                    )
                    existingItemSeries.add(series)
                }
            }
        }
    }

    suspend fun deleteMonth(monthId: Long): Long? = withContext(Dispatchers.IO) {
        dao.deleteMonthById(monthId)
        dao.getLatestMonth()?.id
    }

    suspend fun resetToDefaultDecember(): Long = withContext(Dispatchers.IO) {
        val id = AsserWalletDatabase.seedDefaultDecemberMonth(dao)
        DiagnosticLogger.log(DiagnosticCategory.DB, "Created fresh December 2026 default template")
        id
    }

    suspend fun toggleCategoryExpanded(categoryId: Long, expanded: Boolean) =
        withContext(Dispatchers.IO) {
            dao.setCategoryExpanded(categoryId, expanded)
        }

    suspend fun addCategory(monthId: Long, name: String, colorHex: String): Long =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            val existing = dao.getCategoriesForMonth(monthId)
            val id = dao.insertCategory(
                CategoryEntity(
                    monthId = monthId,
                    name = name.trim(),
                    colorHex = sanitizeHexColor(colorHex),
                    sortOrder = existing.size,
                    isExpanded = true
                )
            )
            DiagnosticLogger.log(
                DiagnosticCategory.DB,
                "Added category: $name",
                System.currentTimeMillis() - start
            )
            id
        }

    suspend fun updateCategoryDetails(categoryId: Long, name: String, colorHex: String) =
        withContext(Dispatchers.IO) {
            dao.updateCategoryDetails(categoryId, name.trim(), sanitizeHexColor(colorHex))
        }

    suspend fun deleteCategory(categoryId: Long) = withContext(Dispatchers.IO) {
        dao.deleteCategoryById(categoryId)
        DiagnosticLogger.log(DiagnosticCategory.DB, "Deleted category #$categoryId")
    }

    suspend fun addSubItem(
        categoryId: Long,
        spec: SubItemSpec
    ): Long = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val safeAmount = max(0.0, spec.amount)
        val computedMax = computeSliderMax(safeAmount, spec.maxSlider)
        val existing = dao.getSubItemsForCategory(categoryId)
        val monthId = dao.getMonthIdForCategory(categoryId)
        val month = monthId?.let { dao.getMonthById(it) }
        val startYm = month?.yearMonth?.takeIf { isValidYearMonth(it) }
            ?: month?.title?.let { inferYearMonthFromTitle(it) }
            ?: AsserWalletDatabase.DEFAULT_YEAR_MONTH

        val totalMonths = if (spec.isInstallment) spec.installmentTotalMonths?.takeIf { it > 0 } else null
        val remainingMonths = if (spec.isInstallment) {
            (spec.installmentRemainingMonths ?: totalMonths)?.coerceAtLeast(1)
        } else {
            null
        }
        val endYm = if (spec.isInstallment) computeInstallmentEndMonth(startYm, remainingMonths) else null
        val series = if (spec.isRecurring || spec.isInstallment) {
            "series_${UUID.randomUUID().toString().take(8)}"
        } else {
            null
        }

        val id = dao.insertSubItem(
            SubItemEntity(
                categoryId = categoryId,
                name = spec.name.trim(),
                amount = safeAmount,
                maxSlider = computedMax,
                sortOrder = existing.size,
                isRecurring = spec.isRecurring,
                isInstallment = spec.isInstallment,
                installmentTotalMonths = totalMonths,
                installmentRemainingMonths = remainingMonths,
                installmentEndMonth = endYm,
                dueDayOfMonth = spec.dueDayOfMonth?.takeIf { it in 1..31 },
                seriesId = series
            )
        )
        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Added sub-item: ${spec.name} (${formatCurrency(safeAmount)}) rec=${spec.isRecurring} inst=${spec.isInstallment}",
            System.currentTimeMillis() - start
        )
        id
    }

    suspend fun addSubItem(
        categoryId: Long,
        name: String,
        amount: Double,
        maxSlider: Double? = null
    ): Long = addSubItem(
        categoryId = categoryId,
        spec = SubItemSpec(name = name, amount = amount, maxSlider = maxSlider)
    )

    suspend fun updateSubItemAmount(itemId: Long, amount: Double, currentMax: Double) =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            val safeAmount = max(0.0, amount)
            val existing = dao.getSubItemById(itemId)
            val nextMax = if (safeAmount > currentMax) computeSliderMax(safeAmount, null) else currentMax
            val nextPaid = when {
                existing == null -> 0.0
                existing.isMarkedPaid -> safeAmount
                else -> existing.paidAmount.coerceIn(0.0, safeAmount)
            }
            dao.updateSubItemAmountAndPaid(itemId, safeAmount, nextMax, nextPaid)
            DiagnosticLogger.log(
                DiagnosticCategory.DB,
                "Updated amount item #$itemId -> ${formatCurrency(safeAmount)}",
                System.currentTimeMillis() - start
            )
        }

    suspend fun updateSubItemDetails(
        itemId: Long,
        spec: SubItemSpec,
        applyToFutureMonths: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val existing = dao.getSubItemById(itemId) ?: return@withContext
        val monthId = dao.getMonthIdForCategory(existing.categoryId)
        val month = monthId?.let { dao.getMonthById(it) }
        val startYm = month?.yearMonth?.takeIf { isValidYearMonth(it) }
            ?: month?.title?.let { inferYearMonthFromTitle(it) }
            ?: AsserWalletDatabase.DEFAULT_YEAR_MONTH

        val safeAmount = max(0.0, spec.amount)
        val safeMax = max(max(safeAmount, spec.maxSlider ?: existing.maxSlider), 100.0)
        val nextPaid = if (existing.isMarkedPaid) safeAmount else existing.paidAmount.coerceIn(0.0, safeAmount)
        val totalMonths = if (spec.isInstallment) spec.installmentTotalMonths?.takeIf { it > 0 } else null
        val remainingMonths = if (spec.isInstallment) {
            (spec.installmentRemainingMonths ?: totalMonths)?.coerceAtLeast(1)
        } else {
            null
        }
        val endYm = if (spec.isInstallment) computeInstallmentEndMonth(startYm, remainingMonths) else null
        val series = if (spec.isRecurring || spec.isInstallment) {
            existing.seriesId ?: "series_${UUID.randomUUID().toString().take(8)}"
        } else {
            null
        }

        val updated = existing.copy(
            name = spec.name.trim(),
            amount = safeAmount,
            maxSlider = safeMax,
            paidAmount = nextPaid,
            isRecurring = spec.isRecurring,
            isInstallment = spec.isInstallment,
            installmentTotalMonths = totalMonths,
            installmentRemainingMonths = remainingMonths,
            installmentEndMonth = endYm,
            dueDayOfMonth = spec.dueDayOfMonth?.takeIf { it in 1..31 },
            seriesId = series
        )
        dao.updateSubItem(updated)

        if (applyToFutureMonths && series != null && monthId != null) {
            propagateSeriesUpdate(
                sourceMonthId = monthId,
                sourceYearMonth = startYm,
                seriesId = series,
                updatedTemplate = updated
            )
        }

        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Updated sub-item: ${spec.name} (future=$applyToFutureMonths)"
        )
    }

    private suspend fun propagateSeriesUpdate(
        sourceMonthId: Long,
        sourceYearMonth: String,
        seriesId: String,
        updatedTemplate: SubItemEntity
    ) {
        val allMonths = dao.getAllMonthsOrdered()
        val futureMonths = allMonths.filter { m ->
            if (m.id == sourceMonthId) return@filter false
            val mYm = m.yearMonth?.takeIf { isValidYearMonth(it) } ?: inferYearMonthFromTitle(m.title)
            mYm != null && mYm > sourceYearMonth
        }
        if (futureMonths.isEmpty()) return

        val siblingRows = dao.getSubItemsBySeriesId(seriesId)
        for (futureMonth in futureMonths) {
            val futureYm = futureMonth.yearMonth?.takeIf { isValidYearMonth(it) }
                ?: inferYearMonthFromTitle(futureMonth.title)
                ?: continue
            val monthDelta = monthsBetweenYearMonths(sourceYearMonth, futureYm) ?: continue
            val computedRemaining = if (updatedTemplate.isInstallment) {
                val baseRem = updatedTemplate.installmentRemainingMonths
                    ?: updatedTemplate.installmentTotalMonths
                    ?: 0
                baseRem - monthDelta
            } else null

            val futureMonthCategories = dao.getCategoriesForMonth(futureMonth.id)
            val catIds = futureMonthCategories.map { it.id }.toSet()
            val match = siblingRows.find { it.categoryId in catIds } ?: continue

            if (updatedTemplate.isInstallment && computedRemaining != null && computedRemaining < 1) {
                // Installment shortened and already completed before this future month.
                dao.deleteSubItemById(match.id)
                continue
            }

            val nextPaid = if (match.isMarkedPaid) updatedTemplate.amount else match.paidAmount.coerceIn(0.0, updatedTemplate.amount)
            dao.updateSubItem(
                match.copy(
                    name = updatedTemplate.name,
                    amount = updatedTemplate.amount,
                    maxSlider = max(match.maxSlider, updatedTemplate.maxSlider),
                    paidAmount = nextPaid,
                    isRecurring = updatedTemplate.isRecurring,
                    isInstallment = updatedTemplate.isInstallment,
                    installmentTotalMonths = updatedTemplate.installmentTotalMonths,
                    installmentRemainingMonths = computedRemaining,
                    installmentEndMonth = if (updatedTemplate.isInstallment) {
                        updatedTemplate.installmentEndMonth ?: computeInstallmentEndMonth(futureYm, computedRemaining)
                    } else null,
                    dueDayOfMonth = updatedTemplate.dueDayOfMonth
                )
            )
        }
    }

    suspend fun setSubItemPayment(
        itemId: Long,
        paidAmount: Double,
        isMarkedPaid: Boolean
    ) = withContext(Dispatchers.IO) {
        val existing = dao.getSubItemById(itemId) ?: return@withContext
        val finalPaid = if (isMarkedPaid) {
            existing.amount
        } else {
            paidAmount.coerceIn(0.0, existing.amount)
        }
        val finalMarked = isMarkedPaid || (existing.amount > 0.0 && finalPaid >= existing.amount - 0.01)
        dao.updateSubItemPayment(itemId, if (finalMarked) existing.amount else finalPaid, finalMarked)
        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Payment updated for ${existing.name}: paid=${formatCurrency(if (finalMarked) existing.amount else finalPaid)}"
        )
    }

    suspend fun toggleSubItemPaid(itemId: Long) = withContext(Dispatchers.IO) {
        val existing = dao.getSubItemById(itemId) ?: return@withContext
        if (existing.paymentStatus() == PaymentStatus.PAID) {
            dao.updateSubItemPayment(itemId, 0.0, false)
        } else {
            dao.updateSubItemPayment(itemId, existing.amount, true)
        }
    }

    suspend fun deleteSubItem(itemId: Long) = withContext(Dispatchers.IO) {
        dao.deleteSubItemById(itemId)
        DiagnosticLogger.log(DiagnosticCategory.DB, "Deleted sub-item #$itemId")
    }

    // Chat storage
    suspend fun addChatMessage(
        role: String,
        content: String,
        actionsSummary: String? = null,
        isError: Boolean = false
    ) = withContext(Dispatchers.IO) {
        dao.insertChatMessage(
            ChatMessageEntity(
                role = role,
                content = content,
                actionsSummary = actionsSummary,
                isError = isError
            )
        )
    }

    suspend fun getRecentChatMessages(limit: Int = 6): List<ChatMessageEntity> =
        withContext(Dispatchers.IO) {
            dao.getRecentChatMessages(limit).reversed()
        }

    suspend fun clearChatHistory() = withContext(Dispatchers.IO) {
        dao.clearChatMessages()
        DiagnosticLogger.log(DiagnosticCategory.DB, "Cleared chat history")
    }

    // Snapshot & Single-Source-of-Truth Compact JSON
    suspend fun getBudgetSummarySnapshot(monthId: Long): BudgetSummary? =
        withContext(Dispatchers.IO) {
            val month = dao.getMonthById(monthId) ?: return@withContext null
            val categories = dao.getCategoriesForMonth(monthId)
            val items = dao.getSubItemsForMonth(monthId)
            val incomeEntries = dao.getIncomeEntriesForMonth(monthId)
            buildBudgetSummary(month, categories, items, incomeEntries)
        }

    /**
     * Compact JSON snapshot produced strictly in Kotlin (Single Source of Truth).
     * Eliminates prompt bloat and prevents AI mental-arithmetic hallucinations.
     */
    fun buildCompactBudgetJson(summary: BudgetSummary): String {
        val root = JSONObject()
        root.put("monthId", summary.month.id)
        root.put("monthTitle", summary.month.title)
        root.put("yearMonth", summary.month.yearMonth ?: inferYearMonthFromTitle(summary.month.title) ?: "")
        root.put("baseSalary", summary.baseSalary.toLong())
        root.put("totalExpectedIncome", summary.totalExpectedIncome.toLong())
        root.put("actualReceivedIncome", summary.actualReceivedIncome.toLong())
        root.put("totalCommitments", summary.totalCommitments.toLong())
        root.put("actualPaid", summary.actualPaid.toLong())
        root.put("unpaidCommitments", summary.unpaidCommitments.toLong())
        root.put("expectedBalance", summary.expectedBalance.toLong())
        root.put("actualCashBalance", summary.actualCashBalance.toLong())

        val incomesArr = JSONArray()
        summary.incomeEntries.forEach { entry ->
            incomesArr.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("name", entry.name)
                    .put("type", entry.type)
                    .put("amount", entry.amount.toLong())
                    .put("isReceived", entry.isReceived)
            )
        }
        root.put("incomeEntries", incomesArr)

        val catsArr = JSONArray()
        summary.categories.forEach { cw ->
            val itemsArr = JSONArray()
            cw.items.forEach { item ->
                val itemObj = JSONObject()
                    .put("id", item.id)
                    .put("name", item.name)
                    .put("amount", item.amount.toLong())
                    .put("paid", item.effectivePaidAmount().toLong())
                    .put("status", item.paymentStatus().name.lowercase())
                if (item.isRecurring) itemObj.put("recurring", true)
                if (item.isInstallment) {
                    itemObj.put("installment", true)
                    item.installmentTotalMonths?.let { itemObj.put("totalM", it) }
                    item.installmentRemainingMonths?.let { itemObj.put("remM", it) }
                    item.installmentEndMonth?.let { itemObj.put("endYm", it) }
                }
                item.dueDayOfMonth?.let { itemObj.put("dueDay", it) }
                itemsArr.put(itemObj)
            }
            catsArr.put(
                JSONObject()
                    .put("name", cw.category.name)
                    .put("total", cw.totalAmount.toLong())
                    .put("items", itemsArr)
            )
        }
        root.put("categories", catsArr)
        return root.toString()
    }

    // AI Mutation tools
    suspend fun findAndSetSubItemAmount(
        monthId: Long,
        itemName: String,
        newAmount: Double,
        applyToFutureMonths: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        val target = findBestMatchingItem(monthId, itemName)
            ?: return@withContext Result.failure(IllegalArgumentException("لم يتم العثور على بند باسم «$itemName»."))
        val safe = max(0.0, newAmount)
        val nextMax = if (safe > target.maxSlider) computeSliderMax(safe, null) else target.maxSlider
        val nextPaid = if (target.isMarkedPaid) safe else target.paidAmount.coerceIn(0.0, safe)
        dao.updateSubItemAmountAndPaid(target.id, safe, nextMax, nextPaid)

        if (applyToFutureMonths && target.seriesId != null) {
            val month = dao.getMonthById(monthId)
            val ym = month?.yearMonth?.takeIf { isValidYearMonth(it) }
                ?: month?.title?.let { inferYearMonthFromTitle(it) }
                ?: AsserWalletDatabase.DEFAULT_YEAR_MONTH
            propagateSeriesUpdate(monthId, ym, target.seriesId, target.copy(amount = safe, maxSlider = nextMax))
        }

        val scopeNote = if (applyToFutureMonths && target.seriesId != null) " (وللشهور القادمة)" else ""
        Result.success("تم تعديل «${target.name}» إلى ${formatCurrency(safe)}$scopeNote")
    }

    suspend fun findAndAdjustSubItemAmount(
        monthId: Long,
        itemName: String,
        delta: Double,
        applyToFutureMonths: Boolean = false
    ): Result<String> = withContext(Dispatchers.IO) {
        val target = findBestMatchingItem(monthId, itemName)
            ?: return@withContext Result.failure(IllegalArgumentException("لم يتم العثور على بند باسم «$itemName»."))
        val updated = max(0.0, target.amount + delta)
        val nextMax = if (updated > target.maxSlider) computeSliderMax(updated, null) else target.maxSlider
        val nextPaid = if (target.isMarkedPaid) updated else target.paidAmount.coerceIn(0.0, updated)
        dao.updateSubItemAmountAndPaid(target.id, updated, nextMax, nextPaid)

        if (applyToFutureMonths && target.seriesId != null) {
            val month = dao.getMonthById(monthId)
            val ym = month?.yearMonth?.takeIf { isValidYearMonth(it) }
                ?: month?.title?.let { inferYearMonthFromTitle(it) }
                ?: AsserWalletDatabase.DEFAULT_YEAR_MONTH
            propagateSeriesUpdate(monthId, ym, target.seriesId, target.copy(amount = updated, maxSlider = nextMax))
        }

        val deltaText = if (delta >= 0) "+${formatCurrency(delta)}" else formatCurrency(delta)
        Result.success("تم تعديل «${target.name}» ($deltaText) ليصبح ${formatCurrency(updated)}")
    }

    suspend fun findAndAddSubItem(
        monthId: Long,
        categoryName: String,
        itemName: String,
        amount: Double,
        isRecurring: Boolean = false,
        isInstallment: Boolean = false,
        installmentTotalMonths: Int? = null,
        dueDayOfMonth: Int? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val categories = dao.getCategoriesForMonth(monthId)
        val targetCat = categories.find { normalizeArabic(it.name) == normalizeArabic(categoryName) }
            ?: categories.find {
                normalizeArabic(it.name).contains(normalizeArabic(categoryName)) ||
                    normalizeArabic(categoryName).contains(normalizeArabic(it.name))
            }
            ?: categories.firstOrNull()
            ?: run {
                val newId = addCategory(monthId, categoryName.ifBlank { "التزامات إضافية" }, "#1EB980")
                CategoryEntity(id = newId, monthId = monthId, name = categoryName.ifBlank { "التزامات إضافية" }, colorHex = "#1EB980")
            }
        val safe = max(0.0, amount)
        addSubItem(
            categoryId = targetCat.id,
            spec = SubItemSpec(
                name = itemName,
                amount = safe,
                isRecurring = isRecurring,
                isInstallment = isInstallment,
                installmentTotalMonths = installmentTotalMonths,
                installmentRemainingMonths = installmentTotalMonths,
                dueDayOfMonth = dueDayOfMonth
            )
        )
        Result.success("تم إضافة «$itemName» (${formatCurrency(safe)}) ضمن قسم «${targetCat.name}»")
    }

    suspend fun findAndDeleteSubItem(monthId: Long, itemName: String): Result<String> =
        withContext(Dispatchers.IO) {
            val target = findBestMatchingItem(monthId, itemName)
                ?: return@withContext Result.failure(IllegalArgumentException("لم يتم العثور على بند باسم «$itemName»."))
            dao.deleteSubItemById(target.id)
            Result.success("تم حذف «${target.name}»")
        }

    /**
     * Applies a parsed NBE credit card statement / SMS preview directly into the target (next) month.
     * Creates the next cycle month automatically if it doesn't exist yet (preserving recurring items).
     */
    suspend fun applyParsedStatementToNextMonth(
        currentMonthId: Long,
        preview: ParsedStatementPreview
    ): Result<Pair<Long, String>> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val targetYm = preview.targetYearMonth.takeIf { isValidYearMonth(it) }
            ?: run {
                val curr = dao.getMonthById(currentMonthId)
                val currYm = curr?.yearMonth ?: inferYearMonthFromTitle(curr?.title.orEmpty())
                    ?: AsserWalletDatabase.DEFAULT_YEAR_MONTH
                nextYearMonth(currYm) ?: currYm
            }

        val existingMonth = dao.findMonthByYearMonth(targetYm)
        val targetMonthId = existingMonth?.id ?: cloneMonth(
            sourceMonthId = currentMonthId,
            newTitle = buildCycleTitleFromYearMonth(targetYm),
            explicitYearMonth = targetYm,
            includeNonRecurring = false
        )

        val categories = dao.getCategoriesForMonth(targetMonthId)
        val cardCat = categories.find {
            val n = normalizeArabic(it.name)
            n.contains("الاقساط") || n.contains("البطاقه") || n.contains("فيزا")
        } ?: categories.firstOrNull() ?: run {
            val catId = addCategory(targetMonthId, "الأقساط والبطاقة الائتمانية", CategoryBlueHex)
            CategoryEntity(id = catId, monthId = targetMonthId, name = "الأقساط والبطاقة الائتمانية", colorHex = CategoryBlueHex)
        }

        val existingItems = dao.getSubItemsForCategory(cardCat.id)
        var addedCount = 0
        var updatedCount = 0

        // 1. Apply RLOP installments
        for (inst in preview.rlopInstallments) {
            val label = "قسط ${inst.merchant.trim()}"
            val remaining = inst.remainingMonths
                ?: if (inst.totalInstallments != null && inst.currentInstallment != null) {
                    (inst.totalInstallments - inst.currentInstallment + 1).coerceAtLeast(1)
                } else {
                    inst.totalInstallments
                }
            val match = existingItems.find {
                normalizeArabic(it.name).contains(normalizeArabic(inst.merchant))
            }
            if (match != null) {
                val nextMax = if (inst.amount > match.maxSlider) computeSliderMax(inst.amount, null) else match.maxSlider
                dao.updateSubItem(
                    match.copy(
                        amount = inst.amount,
                        maxSlider = nextMax,
                        isInstallment = true,
                        installmentTotalMonths = inst.totalInstallments ?: match.installmentTotalMonths,
                        installmentRemainingMonths = remaining ?: match.installmentRemainingMonths,
                        installmentEndMonth = computeInstallmentEndMonth(targetYm, remaining) ?: match.installmentEndMonth,
                        dueDayOfMonth = 20
                    )
                )
                updatedCount++
            } else {
                addSubItem(
                    categoryId = cardCat.id,
                    spec = SubItemSpec(
                        name = label,
                        amount = inst.amount,
                        isInstallment = true,
                        installmentTotalMonths = inst.totalInstallments,
                        installmentRemainingMonths = remaining,
                        dueDayOfMonth = 20
                    )
                )
                addedCount++
            }
        }

        // 2. Apply total due amount or post-cutoff day-20 amount
        val billAmount = preview.totalDueAmount?.takeIf { it > 0.0 }
            ?: preview.postCutoffTotal?.takeIf { it > 0.0 }
        if (billAmount != null) {
            val visaItem = existingItems.find {
                val n = normalizeArabic(it.name)
                n.contains("فيزا") || n.contains("مشتريات")
            }
            if (visaItem != null) {
                val nextMax = if (billAmount > visaItem.maxSlider) computeSliderMax(billAmount, null) else visaItem.maxSlider
                dao.updateSubItem(
                    visaItem.copy(
                        amount = billAmount,
                        maxSlider = nextMax,
                        dueDayOfMonth = 20
                    )
                )
                updatedCount++
            } else {
                addSubItem(
                    categoryId = cardCat.id,
                    spec = SubItemSpec(
                        name = "قسط فيزا المشتريات (كشف يوم 20)",
                        amount = billAmount,
                        isRecurring = true,
                        dueDayOfMonth = 20
                    )
                )
                addedCount++
            }
        }

        val targetTitle = formatYearMonthArabic(targetYm) ?: targetYm
        val summaryMsg = "تم تطبيق الكشف على دورة $targetTitle (إضافة $addedCount • تحديث $updatedCount)"
        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Applied parsed statement to $targetYm (+$addedCount, ~$updatedCount)",
            System.currentTimeMillis() - start
        )
        Result.success(targetMonthId to summaryMsg)
    }

    private suspend fun findBestMatchingItem(monthId: Long, query: String): SubItemEntity? {
        val items = dao.getSubItemsForMonth(monthId)
        val normQuery = normalizeArabic(query)
        if (normQuery.isBlank()) return null

        items.find { normalizeArabic(it.name) == normQuery }?.let { return it }
        items.find { normalizeArabic(it.name).contains(normQuery) }?.let { return it }
        items.find { normQuery.contains(normalizeArabic(it.name)) }?.let { return it }

        val queryTokens = normQuery.split(" ").filter { it.length >= 2 }
        return items.maxByOrNull { item ->
            val normName = normalizeArabic(item.name)
            queryTokens.count { token -> normName.contains(token) }
        }?.takeIf { item ->
            val normName = normalizeArabic(item.name)
            queryTokens.any { token -> normName.contains(token) }
        }
    }

    private fun normalizeArabic(text: String): String {
        return text.trim()
            .lowercase()
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ة', 'ه')
            .replace('ى', 'ي')
            .replace(Regex("[()\\[\\]{}:،.,_-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun computeSliderMax(amount: Double, explicitMax: Double?): Double {
        if (explicitMax != null && explicitMax >= amount && explicitMax >= 500.0) {
            return explicitMax
        }
        val suggested = (amount * 2.0).coerceAtLeast(1000.0)
        return ceil(suggested / 500.0) * 500.0
    }
}
