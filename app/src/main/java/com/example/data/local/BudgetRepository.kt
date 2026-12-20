package com.example.data.local

import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.example.util.currentYearMonth
import com.example.util.formatCurrency
import com.example.util.formatFullArabicDate
import com.example.util.formatPercent
import com.example.util.formatShortArabicDate
import com.example.util.isOverdueDate
import com.example.util.monthDiff
import com.example.util.monthTitleAr
import com.example.util.parseYearMonth
import com.example.util.sanitizeHexColor
import com.example.util.shiftEpochMillisByMonths
import com.example.util.shiftYearMonth
import com.example.util.startOfTodayMillis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max

data class BackupImportStats(
    val activeMonthId: Long,
    val activeYearMonth: String,
    val monthsCount: Int,
    val categoriesCount: Int,
    val itemsCount: Int,
    val incomeEntriesCount: Int,
    val chatMessagesCount: Int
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

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeBudgetSummaryByYearMonth(yearMonth: String): Flow<BudgetSummary?> {
        return dao.observeMonthByYearMonth(yearMonth).flatMapLatest { month ->
            if (month == null) {
                flowOf(null)
            } else {
                combine(
                    dao.observeCategoriesForMonth(month.id),
                    dao.observeSubItemsForMonth(month.id),
                    dao.observeIncomeEntriesForMonth(month.id)
                ) { categories, items, incomeEntries ->
                    buildBudgetSummary(month, categories, items, incomeEntries)
                }
            }
        }
    }

    suspend fun ensureSeeded(): MonthEntity = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val count = dao.getMonthCount()
        val activeMonth = if (count == 0) {
            val ym = currentYearMonth()
            val id = AsserWalletDatabase.seedDefaultDecemberMonth(dao, ym)
            DiagnosticLogger.log(
                DiagnosticCategory.DB,
                "Seeded default budget for $ym",
                System.currentTimeMillis() - start
            )
            dao.getMonthById(id)!!
        } else {
            dao.getMonthByYearMonth(currentYearMonth())
                ?: dao.getLatestMonth()
                ?: run {
                    val ym = currentYearMonth()
                    val id = AsserWalletDatabase.seedDefaultDecemberMonth(dao, ym)
                    dao.getMonthById(id)!!
                }
        }
        activeMonth
    }

    suspend fun getMonthByYearMonth(yearMonth: String): MonthEntity? = withContext(Dispatchers.IO) {
        dao.getMonthByYearMonth(yearMonth)
    }

    suspend fun getMonthById(monthId: Long): MonthEntity? = withContext(Dispatchers.IO) {
        dao.getMonthById(monthId)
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

    suspend fun setSalaryReceipt(
        monthId: Long,
        received: Boolean,
        receivedDate: Long? = null
    ) = withContext(Dispatchers.IO) {
        val finalDate = if (received) (receivedDate ?: startOfTodayMillis()) else null
        dao.updateSalaryReceipt(monthId, received, finalDate)
        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Salary receipt updated: received=$received"
        )
    }

    suspend fun setExtraIncentives(monthId: Long, amount: Double?) = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val month = dao.getMonthById(monthId) ?: return@withContext
        val label = "حوافز إضافية من العمل"
        dao.deleteIncomeEntriesByName(monthId, label)
        dao.updateExtraIncentives(monthId, null)
        if (amount != null && amount > 0.0) {
            dao.insertIncomeEntry(
                IncomeEntryEntity(
                    monthId = monthId,
                    name = label,
                    type = "حافز عمل",
                    amount = max(0.0, amount),
                    yearMonth = month.yearMonth,
                    isReceived = false,
                    receivedDate = null
                )
            )
        }
        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Updated extra work incentives",
            System.currentTimeMillis() - start
        )
    }

    suspend fun addIncomeEntry(
        monthId: Long,
        name: String,
        type: String,
        amount: Double,
        isReceived: Boolean = false,
        receivedDate: Long? = null
    ): Long = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val month = dao.getMonthById(monthId)
        val safe = max(0.0, amount)
        val finalDate = if (isReceived) (receivedDate ?: startOfTodayMillis()) else null
        val id = dao.insertIncomeEntry(
            IncomeEntryEntity(
                monthId = monthId,
                name = name.trim().ifEmpty { "دخل إضافي" },
                type = type.trim().ifEmpty { "دخل متنوع" },
                amount = safe,
                yearMonth = month?.yearMonth.orEmpty(),
                isReceived = isReceived,
                receivedDate = finalDate
            )
        )
        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Added income entry: $name (${formatCurrency(safe)})",
            System.currentTimeMillis() - start
        )
        id
    }

    suspend fun updateIncomeEntry(
        entryId: Long,
        name: String,
        type: String,
        amount: Double,
        isReceived: Boolean? = null,
        receivedDate: Long? = null
    ) = withContext(Dispatchers.IO) {
        val safe = max(0.0, amount)
        val safeName = name.trim().ifEmpty { "دخل إضافي" }
        val safeType = type.trim().ifEmpty { "دخل متنوع" }
        if (isReceived != null) {
            val finalDate = if (isReceived) (receivedDate ?: startOfTodayMillis()) else null
            dao.updateIncomeEntryFull(entryId, safeName, safeType, safe, isReceived, finalDate)
        } else {
            dao.updateIncomeEntry(entryId, safeName, safeType, safe)
        }
        DiagnosticLogger.log(DiagnosticCategory.DB, "Updated income entry: $name")
    }

    suspend fun setIncomeEntryReceipt(
        entryId: Long,
        isReceived: Boolean,
        receivedDate: Long? = null
    ) = withContext(Dispatchers.IO) {
        val finalDate = if (isReceived) (receivedDate ?: startOfTodayMillis()) else null
        dao.updateIncomeEntryReceipt(entryId, isReceived, finalDate)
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
        }
    }

    suspend fun createMonth(
        title: String,
        income: Double,
        extraIncentives: Double? = null,
        explicitYearMonth: String? = null
    ): Long = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val ym = explicitYearMonth?.takeIf { it.isNotBlank() } ?: findNextAvailableYearMonth()
        val existing = dao.getMonthByYearMonth(ym)
        if (existing != null) return@withContext existing.id

        val (year, monthNum) = parseYearMonth(ym)
        val id = dao.insertMonth(
            MonthEntity(
                title = title.trim().ifEmpty { monthTitleAr(ym) },
                monthlyIncome = max(0.0, income),
                extraIncentives = extraIncentives?.let { max(0.0, it) },
                yearMonth = ym,
                year = year,
                month = monthNum,
                salaryReceived = false,
                salaryReceivedDate = null,
                isClosed = false,
                closedAt = null
            )
        )
        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Created month: $ym ($title)",
            System.currentTimeMillis() - start
        )
        id
    }

    suspend fun cloneMonth(
        sourceMonthId: Long,
        newTitle: String,
        newIncome: Double? = null,
        targetYearMonth: String? = null
    ): Long = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val source = dao.getMonthById(sourceMonthId)
            ?: return@withContext AsserWalletDatabase.seedDefaultDecemberMonth(dao, targetYearMonth ?: currentYearMonth())
        val ym = targetYearMonth?.takeIf { it.isNotBlank() } ?: findNextAvailableYearMonth(base = source.yearMonth)
        val existing = dao.getMonthByYearMonth(ym)
        if (existing != null) return@withContext existing.id

        val (year, monthNum) = parseYearMonth(ym)
        val deltaMonths = monthDiff(source.yearMonth, ym)

        val newMonthId = dao.insertMonth(
            MonthEntity(
                title = newTitle.trim().ifEmpty { monthTitleAr(ym) },
                monthlyIncome = max(0.0, newIncome ?: source.monthlyIncome),
                extraIncentives = null,
                yearMonth = ym,
                year = year,
                month = monthNum,
                salaryReceived = false,
                salaryReceivedDate = null,
                isClosed = false,
                closedAt = null
            )
        )

        // Clone income entries with reset receipt status
        val sourceIncome = dao.getIncomeEntriesForMonth(sourceMonthId)
        for (entry in sourceIncome) {
            dao.insertIncomeEntry(
                IncomeEntryEntity(
                    monthId = newMonthId,
                    name = entry.name,
                    type = entry.type,
                    amount = entry.amount,
                    yearMonth = ym,
                    isReceived = false,
                    receivedDate = null
                )
            )
        }

        // Clone categories & sub-items with smart recurrence scheduling
        val ymRegex = Regex("\\d{4}-\\d{2}")
        val createdCatsByNormName = mutableMapOf<String, Long>()
        val insertedItemKeys = mutableSetOf<Pair<String, String>>()
        val sourceCategories = dao.getCategoriesForMonth(sourceMonthId)
        for (cat in sourceCategories) {
            val newCatId = dao.insertCategory(
                CategoryEntity(
                    monthId = newMonthId,
                    name = cat.name,
                    colorHex = cat.colorHex,
                    sortOrder = cat.sortOrder,
                    isExpanded = cat.isExpanded,
                    yearMonth = ym
                )
            )
            val normCat = normalizeArabic(cat.name)
            createdCatsByNormName[normCat] = newCatId

            val sourceItems = dao.getSubItemsForCategory(cat.id)
            for (item in sourceItems) {
                val rec = item.recurrenceMonths
                if (rec == 0) {
                    // One-time expense: never copy into future months
                    continue
                }
                val anchor = item.recurrenceAnchorYearMonth
                    ?.takeIf { ymRegex.matches(it) }
                    ?: source.yearMonth
                val shouldInclude = when (rec) {
                    1 -> true
                    2, 3, 4, 6, 12 -> {
                        val diff = monthDiff(anchor, ym)
                        diff > 0 && diff % rec == 0
                    }
                    else -> true
                }
                if (!shouldInclude) continue

                val shiftedDueDate = item.dueDate?.let { shiftEpochMillisByMonths(it, deltaMonths) }
                dao.insertSubItem(
                    SubItemEntity(
                        categoryId = newCatId,
                        name = item.name,
                        amount = item.amount,
                        maxSlider = item.maxSlider,
                        sortOrder = item.sortOrder,
                        paidAmount = 0.0,
                        isMarkedPaid = false,
                        yearMonth = ym,
                        dueDate = shiftedDueDate,
                        paidDate = null,
                        recurrenceMonths = rec,
                        recurrenceAnchorYearMonth = anchor
                    )
                )
                insertedItemKeys.add(normCat to normalizeArabic(item.name))
            }
        }

        // Smart multi-month scan: catch bi-monthly/quarterly/4m/6m/yearly items whose
        // latest occurrence was in an earlier month (e.g., skipped in Jan, due again in Feb).
        val priorCategories = dao.getCategoriesBeforeYearMonth(ym)
        val priorCatById = priorCategories.associateBy { it.id }
        val priorItems = dao.getSubItemsBeforeYearMonth(ym)
        val seenPeriodicKeys = mutableSetOf<Pair<String, String>>()
        val periodicIntervals = setOf(2, 3, 4, 6, 12)

        for (item in priorItems) {
            val cat = priorCatById[item.categoryId] ?: continue
            val normCat = normalizeArabic(cat.name)
            val key = normCat to normalizeArabic(item.name)
            // priorItems are ordered DESC by yearMonth/id so first match is the latest occurrence.
            if (!seenPeriodicKeys.add(key)) continue
            if (key in insertedItemKeys) continue
            val rec = item.recurrenceMonths
            if (rec !in periodicIntervals) continue

            val anchor = item.recurrenceAnchorYearMonth
                ?.takeIf { ymRegex.matches(it) }
                ?: item.yearMonth
            val diffFromAnchor = monthDiff(anchor, ym)
            if (diffFromAnchor <= 0 || diffFromAnchor % rec != 0) continue

            val targetCatId = createdCatsByNormName.getOrPut(normCat) {
                dao.insertCategory(
                    CategoryEntity(
                        monthId = newMonthId,
                        name = cat.name,
                        colorHex = cat.colorHex,
                        sortOrder = createdCatsByNormName.size,
                        isExpanded = cat.isExpanded,
                        yearMonth = ym
                    )
                )
            }
            val itemDeltaMonths = monthDiff(item.yearMonth, ym)
            val shiftedDueDate = item.dueDate?.let { shiftEpochMillisByMonths(it, itemDeltaMonths) }
            dao.insertSubItem(
                SubItemEntity(
                    categoryId = targetCatId,
                    name = item.name,
                    amount = item.amount,
                    maxSlider = item.maxSlider,
                    sortOrder = item.sortOrder,
                    paidAmount = 0.0,
                    isMarkedPaid = false,
                    yearMonth = ym,
                    dueDate = shiftedDueDate,
                    paidDate = null,
                    recurrenceMonths = rec,
                    recurrenceAnchorYearMonth = anchor
                )
            )
            insertedItemKeys.add(key)
        }
        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Cloned ${source.yearMonth} -> $ym (delta=$deltaMonths)",
            System.currentTimeMillis() - start
        )
        newMonthId
    }

    suspend fun closeMonthAndRollover(
        monthId: Long,
        cloneToNext: Boolean
    ): MonthEntity? = withContext(Dispatchers.IO) {
        val month = dao.getMonthById(monthId) ?: return@withContext null
        dao.updateMonthClosedState(monthId, closed = true, closedAt = System.currentTimeMillis())
        DiagnosticLogger.log(DiagnosticCategory.DB, "Closed month ${month.yearMonth}")

        if (!cloneToNext) {
            return@withContext dao.getMonthById(monthId)
        }

        val nextYm = shiftYearMonth(month.yearMonth, 1)
        val existingNext = dao.getMonthByYearMonth(nextYm)
        if (existingNext != null) {
            return@withContext existingNext
        }

        val nextId = cloneMonth(
            sourceMonthId = monthId,
            newTitle = monthTitleAr(nextYm),
            newIncome = month.monthlyIncome,
            targetYearMonth = nextYm
        )
        dao.getMonthById(nextId)
    }

    suspend fun reopenMonth(monthId: Long) = withContext(Dispatchers.IO) {
        dao.updateMonthClosedState(monthId, closed = false, closedAt = null)
        DiagnosticLogger.log(DiagnosticCategory.DB, "Reopened month #$monthId")
    }

    suspend fun deleteMonth(monthId: Long): MonthEntity? = withContext(Dispatchers.IO) {
        dao.deleteMonthById(monthId)
        dao.getLatestMonth()
    }

    suspend fun resetToDefaultDecember(): Long = withContext(Dispatchers.IO) {
        val targetYm = findNextAvailableYearMonth(preferCurrentFirst = true)
        val id = AsserWalletDatabase.seedDefaultDecemberMonth(dao, targetYm)
        DiagnosticLogger.log(DiagnosticCategory.DB, "Created default template for $targetYm")
        id
    }

    private suspend fun findNextAvailableYearMonth(
        base: String? = null,
        preferCurrentFirst: Boolean = false
    ): String {
        val existingYms = dao.getAllMonths().map { it.yearMonth }.toSet()
        if (preferCurrentFirst) {
            val cur = currentYearMonth()
            if (cur !in existingYms) return cur
        }
        var candidate = shiftYearMonth(base ?: dao.getLatestMonth()?.yearMonth ?: currentYearMonth(), 1)
        var attempts = 0
        while (candidate in existingYms && attempts < 120) {
            candidate = shiftYearMonth(candidate, 1)
            attempts++
        }
        return candidate
    }

    suspend fun toggleCategoryExpanded(categoryId: Long, expanded: Boolean) =
        withContext(Dispatchers.IO) {
            dao.setCategoryExpanded(categoryId, expanded)
        }

    suspend fun addCategory(monthId: Long, name: String, colorHex: String): Long =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            val month = dao.getMonthById(monthId)
            val existing = dao.getCategoriesForMonth(monthId)
            val id = dao.insertCategory(
                CategoryEntity(
                    monthId = monthId,
                    name = name.trim(),
                    colorHex = sanitizeHexColor(colorHex),
                    sortOrder = existing.size,
                    isExpanded = true,
                    yearMonth = month?.yearMonth.orEmpty()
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
        name: String,
        amount: Double,
        maxSlider: Double? = null,
        dueDate: Long? = null,
        recurrenceMonths: Int = 1
    ): Long = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val safeAmount = max(0.0, amount)
        val computedMax = computeSliderMax(safeAmount, maxSlider)
        val existing = dao.getSubItemsForCategory(categoryId)
        val yearMonth = dao.getCategoryById(categoryId)?.yearMonth.orEmpty()
        val anchor = yearMonth.ifBlank { currentYearMonth() }
        val id = dao.insertSubItem(
            SubItemEntity(
                categoryId = categoryId,
                name = name.trim(),
                amount = safeAmount,
                maxSlider = computedMax,
                sortOrder = existing.size,
                yearMonth = yearMonth,
                dueDate = dueDate,
                recurrenceMonths = recurrenceMonths,
                recurrenceAnchorYearMonth = anchor
            )
        )
        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Added sub-item: $name (${formatCurrency(safeAmount)}, rec=$recurrenceMonths)",
            System.currentTimeMillis() - start
        )
        id
    }

    suspend fun updateSubItemAmount(itemId: Long, amount: Double, currentMax: Double) =
        withContext(Dispatchers.IO) {
            val safeAmount = max(0.0, amount)
            val existing = dao.getSubItemById(itemId)
            val nextMax = if (safeAmount > currentMax) computeSliderMax(safeAmount, null) else currentMax
            val nextPaid = when {
                existing == null -> 0.0
                existing.isMarkedPaid -> safeAmount
                else -> existing.paidAmount.coerceIn(0.0, safeAmount)
            }
            dao.updateSubItemAmountAndPaid(itemId, safeAmount, nextMax, nextPaid)
        }

    suspend fun updateSubItemDetails(
        itemId: Long,
        name: String,
        amount: Double,
        maxSlider: Double,
        dueDate: Long? = null,
        recurrenceMonths: Int? = null
    ) = withContext(Dispatchers.IO) {
        val safeAmount = max(0.0, amount)
        val safeMax = max(max(safeAmount, maxSlider), 100.0)
        val existing = dao.getSubItemById(itemId)
        val nextPaid = when {
            existing == null -> 0.0
            existing.isMarkedPaid -> safeAmount
            else -> existing.paidAmount.coerceIn(0.0, safeAmount)
        }
        val finalRec = recurrenceMonths ?: existing?.recurrenceMonths ?: 1
        val finalAnchor = when {
            existing == null -> currentYearMonth()
            existing.recurrenceMonths != finalRec || existing.recurrenceAnchorYearMonth.isNullOrBlank() ->
                existing.yearMonth.ifBlank { currentYearMonth() }
            else -> existing.recurrenceAnchorYearMonth
        }
        dao.updateSubItemDetailsAndPaid(
            itemId = itemId,
            name = name.trim(),
            amount = safeAmount,
            maxSlider = safeMax,
            paidAmount = nextPaid,
            dueDate = dueDate,
            recurrenceMonths = finalRec,
            recurrenceAnchorYearMonth = finalAnchor
        )
        DiagnosticLogger.log(DiagnosticCategory.DB, "Updated sub-item: $name (rec=$finalRec)")
    }

    suspend fun updateSubItemDueDate(itemId: Long, dueDate: Long?) = withContext(Dispatchers.IO) {
        dao.updateSubItemDueDate(itemId, dueDate)
        DiagnosticLogger.log(DiagnosticCategory.DB, "Updated due date for item #$itemId")
    }

    suspend fun setSubItemPayment(
        itemId: Long,
        paidAmount: Double,
        isMarkedPaid: Boolean,
        paidDate: Long? = null
    ) = withContext(Dispatchers.IO) {
        val existing = dao.getSubItemById(itemId) ?: return@withContext
        val finalPaid = if (isMarkedPaid) {
            existing.amount
        } else {
            paidAmount.coerceIn(0.0, existing.amount)
        }
        val finalMarked = isMarkedPaid || (existing.amount > 0.0 && finalPaid >= existing.amount - 0.01)
        val finalPaidDate = when {
            finalMarked || finalPaid > 0.0 -> paidDate ?: existing.paidDate ?: startOfTodayMillis()
            else -> null
        }
        dao.updateSubItemPayment(
            itemId = itemId,
            paidAmount = if (finalMarked) existing.amount else finalPaid,
            isMarkedPaid = finalMarked,
            paidDate = finalPaidDate
        )
        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Payment updated for ${existing.name}: paid=${formatCurrency(if (finalMarked) existing.amount else finalPaid)}"
        )
    }

    suspend fun toggleSubItemPaid(itemId: Long) = withContext(Dispatchers.IO) {
        val existing = dao.getSubItemById(itemId) ?: return@withContext
        if (existing.paymentStatus() == PaymentStatus.PAID) {
            dao.updateSubItemPayment(itemId, 0.0, false, null)
        } else {
            dao.updateSubItemPayment(itemId, existing.amount, true, startOfTodayMillis())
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

    suspend fun getRecentChatMessages(limit: Int = 12): List<ChatMessageEntity> =
        withContext(Dispatchers.IO) {
            dao.getRecentChatMessages(limit).reversed()
        }

    suspend fun clearChatHistory() = withContext(Dispatchers.IO) {
        dao.clearChatMessages()
        DiagnosticLogger.log(DiagnosticCategory.DB, "Cleared chat history")
    }

    // Snapshot & AI Mutation tools
    suspend fun getBudgetSummarySnapshot(monthId: Long): BudgetSummary? =
        withContext(Dispatchers.IO) {
            val month = dao.getMonthById(monthId) ?: return@withContext null
            val categories = dao.getCategoriesForMonth(monthId)
            val items = dao.getSubItemsForMonth(monthId)
            val incomeEntries = dao.getIncomeEntriesForMonth(monthId)
            buildBudgetSummary(month, categories, items, incomeEntries)
        }

    suspend fun formatMultiMonthHistoryForPrompt(
        activeMonthId: Long,
        limit: Int = 6
    ): String = withContext(Dispatchers.IO) {
        val allMonths = dao.getAllMonths()
            .filter { it.id != activeMonthId }
            .take(limit)
        if (allMonths.isEmpty()) {
            return@withContext "لا توجد شهور أخرى محفوظة للمقارنة بعد."
        }
        val sb = StringBuilder()
        allMonths.forEach { m ->
            val cats = dao.getCategoriesForMonth(m.id)
            val items = dao.getSubItemsForMonth(m.id)
            val incomeEntries = dao.getIncomeEntriesForMonth(m.id)
            val s = buildBudgetSummary(m, cats, items, incomeEntries)
            val stateLabel = if (m.isClosed) "مقفل" else "مفتوح"
            val resultLabel = if (s.isDeficit) "عجز" else "فائض"
            sb.appendLine(
                "- ${m.title} (${m.yearMonth}) [$stateLabel]: دخل متوقع ${formatCurrency(s.totalIncome)} (محصّل ${formatCurrency(s.totalReceivedIncome)}) | التزامات ${formatCurrency(s.totalCommitments)} (مدفوع ${formatCurrency(s.totalPaid)}) | $resultLabel ${formatCurrency(s.surplusOrDeficit, showPositiveSign = true)}"
            )
            if (s.categories.isNotEmpty()) {
                val topCats = s.categories.sortedByDescending { it.totalAmount }.take(3)
                    .joinToString("، ") { "${it.category.name}: ${formatCurrency(it.totalAmount)}" }
                sb.appendLine("  أبرز الأقسام: $topCats")
            }
            val oneTimeSum = items.filter { it.recurrenceMonths == 0 }.sumOf { it.amount }
            val periodicItems = items.filter { it.recurrenceMonths in setOf(2, 3, 4, 6, 12) }
            if (oneTimeSum > 0.0 || periodicItems.isNotEmpty()) {
                val parts = mutableListOf<String>()
                if (oneTimeSum > 0.0) parts.add("مرة واحدة: ${formatCurrency(oneTimeSum)}")
                if (periodicItems.isNotEmpty()) {
                    parts.add("دورية: " + periodicItems.joinToString("، ") { "${it.name} (${it.recurrence().shortBadgeAr})" })
                }
                sb.appendLine("  تصنيف التكرار: ${parts.joinToString(" | ")}")
            }
        }
        sb.toString().trim()
    }

    suspend fun findAndSetSubItemAmount(
        monthId: Long,
        itemName: String,
        newAmount: Double
    ): Result<String> = withContext(Dispatchers.IO) {
        val target = findBestMatchingItem(monthId, itemName)
            ?: return@withContext Result.failure(IllegalArgumentException("لم يتم العثور على بند باسم «$itemName»."))
        val safe = max(0.0, newAmount)
        val nextMax = if (safe > target.maxSlider) computeSliderMax(safe, null) else target.maxSlider
        val nextPaid = if (target.isMarkedPaid) safe else target.paidAmount.coerceIn(0.0, safe)
        dao.updateSubItemAmountAndPaid(target.id, safe, nextMax, nextPaid)
        Result.success("تم تعديل «${target.name}» إلى ${formatCurrency(safe)}")
    }

    suspend fun findAndAdjustSubItemAmount(
        monthId: Long,
        itemName: String,
        delta: Double
    ): Result<String> = withContext(Dispatchers.IO) {
        val target = findBestMatchingItem(monthId, itemName)
            ?: return@withContext Result.failure(IllegalArgumentException("لم يتم العثور على بند باسم «$itemName»."))
        val updated = max(0.0, target.amount + delta)
        val nextMax = if (updated > target.maxSlider) computeSliderMax(updated, null) else target.maxSlider
        val nextPaid = if (target.isMarkedPaid) updated else target.paidAmount.coerceIn(0.0, updated)
        dao.updateSubItemAmountAndPaid(target.id, updated, nextMax, nextPaid)
        val deltaText = if (delta >= 0) "+${formatCurrency(delta)}" else formatCurrency(delta)
        Result.success("تم تعديل «${target.name}» ($deltaText) ليصبح ${formatCurrency(updated)}")
    }

    suspend fun findAndAddSubItem(
        monthId: Long,
        categoryName: String,
        itemName: String,
        amount: Double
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
                val m = dao.getMonthById(monthId)
                CategoryEntity(
                    id = newId,
                    monthId = monthId,
                    name = categoryName.ifBlank { "التزامات إضافية" },
                    colorHex = "#1EB980",
                    yearMonth = m?.yearMonth.orEmpty()
                )
            }
        val safe = max(0.0, amount)
        addSubItem(targetCat.id, itemName, safe, null)
        Result.success("تم إضافة «$itemName» (${formatCurrency(safe)}) ضمن قسم «${targetCat.name}»")
    }

    suspend fun findAndDeleteSubItem(monthId: Long, itemName: String): Result<String> =
        withContext(Dispatchers.IO) {
            val target = findBestMatchingItem(monthId, itemName)
                ?: return@withContext Result.failure(IllegalArgumentException("لم يتم العثور على بند باسم «$itemName»."))
            dao.deleteSubItemById(target.id)
            Result.success("تم حذف «${target.name}»")
        }

    fun formatSummaryForPrompt(summary: BudgetSummary): String {
        val sb = StringBuilder()
        val m = summary.month
        val closedLabel = if (m.isClosed) "مقفل" else "مفتوح"
        sb.appendLine("الشهر النشط: ${m.title} (${m.yearMonth}) — الحالة: $closedLabel")
        val salaryStatus = if (m.salaryReceived) {
            val d = m.salaryReceivedDate?.let { " بتاريخ ${formatShortArabicDate(it)}" }.orEmpty()
            "تم الاستلام$d"
        } else {
            "لم ينزل بعد"
        }
        sb.appendLine("الراتب الأساسي: ${formatCurrency(summary.baseSalary)} — [$salaryStatus]")
        if (summary.incomeEntries.isEmpty()) {
            sb.appendLine("الدخول الإضافية/الحوافز: لا توجد (0 ج)")
        } else {
            sb.appendLine("الدخول الإضافية/الحوافز (${formatCurrency(summary.extraIncentives)}):")
            summary.incomeEntries.forEach { entry ->
                val eStatus = if (entry.isReceived) {
                    val d = entry.receivedDate?.let { " بتاريخ ${formatShortArabicDate(it)}" }.orEmpty()
                    "تم الاستلام$d"
                } else {
                    "متوقع/لم يُستلم"
                }
                sb.appendLine("  + ${entry.name} [${entry.type}]: ${formatCurrency(entry.amount)} — [$eStatus]")
            }
        }
        sb.appendLine("إجمالي الدخل المتوقع: ${formatCurrency(summary.totalIncome)} | المحصل فعلياً: ${formatCurrency(summary.totalReceivedIncome)} | متبقي للتحصيل: ${formatCurrency(summary.pendingIncome)}")
        sb.appendLine("إجمالي الالتزامات: ${formatCurrency(summary.totalCommitments)}")
        sb.appendLine("تم دفعه فعلياً: ${formatCurrency(summary.totalPaid)} | المتبقي للسداد: ${formatCurrency(summary.totalRemaining)}")
        val statusLabel = if (summary.isDeficit) "العجز" else "الفائض"
        sb.appendLine("$statusLabel: ${formatCurrency(summary.surplusOrDeficit, showPositiveSign = true)} (${formatPercent(summary.ratioPercent)})")
        sb.appendLine("التفاصيل:")
        summary.categories.forEach { cw ->
            sb.appendLine("- قسم «${cw.category.name}» (لون ${cw.category.colorHex}) | الإجمالي: ${formatCurrency(cw.totalAmount)} (${formatPercent(cw.sharePercent)}) | مدفوع: ${formatCurrency(cw.paidAmount)} | متبقي: ${formatCurrency(cw.remainingAmount)}")
            cw.items.forEach { item ->
                val pStatus = when (item.paymentStatus()) {
                    PaymentStatus.PAID -> {
                        val pd = item.paidDate?.let { " (${formatShortArabicDate(it)})" }.orEmpty()
                        "مدفوع بالكامل$pd"
                    }
                    PaymentStatus.PARTIAL -> "دفع جزئي (مدفوع ${formatCurrency(item.effectivePaidAmount())}، متبقي ${formatCurrency(item.remainingAmount())})"
                    PaymentStatus.UNPAID -> {
                        val overdue = item.dueDate?.let { if (isOverdueDate(it)) " متأخر!" else "" }.orEmpty()
                        "غير مدفوع$overdue"
                    }
                }
                val dueText = item.dueDate?.let { " | استحقاق: ${formatFullArabicDate(it)}" }.orEmpty()
                val recLabel = item.recurrence().shortBadgeAr
                sb.appendLine("  * ${item.name}: ${formatCurrency(item.amount)} — [$pStatus | $recLabel]$dueText")
            }
        }
        return sb.toString()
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
        return kotlin.math.ceil(suggested / 500.0) * 500.0
    }

    // Multi-month JSON Backup & Restore (v2, backward-compatible with v1)
    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val months = dao.getAllMonths().sortedBy { it.yearMonth }
        val monthsArray = JSONArray()

        for (month in months) {
            val incomeEntries = dao.getIncomeEntriesForMonth(month.id)
            val incomeArray = JSONArray()
            for (entry in incomeEntries) {
                incomeArray.put(
                    JSONObject().apply {
                        put("name", entry.name)
                        put("type", entry.type)
                        put("amount", entry.amount)
                        put("createdAt", entry.createdAt)
                        put("isReceived", entry.isReceived)
                        put("receivedDate", entry.receivedDate ?: JSONObject.NULL)
                    }
                )
            }

            val categories = dao.getCategoriesForMonth(month.id)
            val categoriesArray = JSONArray()
            for (cat in categories) {
                val items = dao.getSubItemsForCategory(cat.id)
                val itemsArray = JSONArray()
                for (item in items) {
                    itemsArray.put(
                        JSONObject().apply {
                            put("name", item.name)
                            put("amount", item.amount)
                            put("maxSlider", item.maxSlider)
                            put("sortOrder", item.sortOrder)
                            put("paidAmount", item.paidAmount)
                            put("isMarkedPaid", item.isMarkedPaid)
                            put("dueDate", item.dueDate ?: JSONObject.NULL)
                            put("paidDate", item.paidDate ?: JSONObject.NULL)
                            put("recurrenceMonths", item.recurrenceMonths)
                            put("recurrenceAnchorYearMonth", item.recurrenceAnchorYearMonth ?: JSONObject.NULL)
                        }
                    )
                }
                categoriesArray.put(
                    JSONObject().apply {
                        put("name", cat.name)
                        put("colorHex", cat.colorHex)
                        put("sortOrder", cat.sortOrder)
                        put("isExpanded", cat.isExpanded)
                        put("items", itemsArray)
                    }
                )
            }

            monthsArray.put(
                JSONObject().apply {
                    put("title", month.title)
                    put("yearMonth", month.yearMonth)
                    put("year", month.year)
                    put("month", month.month)
                    put("monthlyIncome", month.monthlyIncome)
                    put("extraIncentives", month.extraIncentives ?: JSONObject.NULL)
                    put("salaryReceived", month.salaryReceived)
                    put("salaryReceivedDate", month.salaryReceivedDate ?: JSONObject.NULL)
                    put("isClosed", month.isClosed)
                    put("closedAt", month.closedAt ?: JSONObject.NULL)
                    put("createdAt", month.createdAt)
                    put("incomeEntries", incomeArray)
                    put("categories", categoriesArray)
                }
            )
        }

        val chatMessages = dao.getAllChatMessages()
        val chatArray = JSONArray()
        for (msg in chatMessages) {
            chatArray.put(
                JSONObject().apply {
                    put("role", msg.role)
                    put("content", msg.content)
                    put("actionsSummary", msg.actionsSummary ?: JSONObject.NULL)
                    put("isError", msg.isError)
                    put("timestampMs", msg.timestampMs)
                }
            )
        }

        val root = JSONObject().apply {
            put("app", "AsserWallet")
            put("backupVersion", 3)
            put("exportedAtMs", System.currentTimeMillis())
            put("months", monthsArray)
            put("chatMessages", chatArray)
        }

        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Exported JSON backup v2 (${months.size} months)",
            System.currentTimeMillis() - start
        )
        root.toString(2)
    }

    suspend fun importBackupJson(rawJson: String): BackupImportStats = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val root = try {
            JSONObject(rawJson)
        } catch (e: Exception) {
            throw IllegalArgumentException("ملف النسخة الاحتياطية غير صالح (صيغة JSON غير صحيحة).", e)
        }

        val monthsArray = root.optJSONArray("months")
            ?: throw IllegalArgumentException("ملف النسخة الاحتياطية لا يحتوي على بيانات الدورات الشهرية (months).")
        if (monthsArray.length() == 0) {
            throw IllegalArgumentException("ملف النسخة الاحتياطية فارغ (لا توجد دورات شهرية للاستيراد).")
        }

        val baseYm = currentYearMonth()
        val usedYearMonths = mutableSetOf<String>()
        val parsedMonths = mutableListOf<BackupMonthData>()
        var totalCategories = 0
        var totalItems = 0
        var totalIncome = 0

        for (i in 0 until monthsArray.length()) {
            val mObj = monthsArray.optJSONObject(i)
                ?: throw IllegalArgumentException("بيانات الشهر رقم ${i + 1} غير صالحة.")

            // Support v2 explicit yearMonth and legacy v1 backups without yearMonth.
            val rawYm = mObj.optString("yearMonth", "").trim()
            var resolvedYm = if (rawYm.matches(Regex("\\d{4}-\\d{2}"))) rawYm else shiftYearMonth(baseYm, -i)
            var guard = 0
            while (resolvedYm in usedYearMonths && guard < 120) {
                resolvedYm = shiftYearMonth(resolvedYm, -1)
                guard++
            }
            usedYearMonths.add(resolvedYm)
            val (y, mNum) = parseYearMonth(resolvedYm)

            val title = mObj.optString("title", "").trim().ifEmpty { monthTitleAr(resolvedYm) }
            val monthlyIncome = max(0.0, mObj.optDouble("monthlyIncome", 0.0).takeIf { it.isFinite() } ?: 0.0)
            val extraIncentives = if (mObj.has("extraIncentives") && !mObj.isNull("extraIncentives")) {
                mObj.optDouble("extraIncentives").takeIf { it.isFinite() && it >= 0.0 }
            } else {
                null
            }
            val salaryReceived = mObj.optBoolean("salaryReceived", false)
            val salaryReceivedDate = mObj.optNullableLong("salaryReceivedDate")
            val isClosed = mObj.optBoolean("isClosed", false)
            val closedAt = mObj.optNullableLong("closedAt")
            val createdAt = mObj.optLong("createdAt", System.currentTimeMillis() + i)

            val incomeList = mutableListOf<BackupIncomeEntryData>()
            val incArr = mObj.optJSONArray("incomeEntries")
            if (incArr != null) {
                for (j in 0 until incArr.length()) {
                    val eObj = incArr.optJSONObject(j) ?: continue
                    val eName = eObj.optString("name", "").trim().ifEmpty { "دخل إضافي" }
                    val eType = eObj.optString("type", "").trim().ifEmpty { "دخل متنوع" }
                    val eAmount = max(0.0, eObj.optDouble("amount", 0.0).takeIf { it.isFinite() } ?: 0.0)
                    val eCreated = eObj.optLong("createdAt", createdAt + j)
                    val eReceived = eObj.optBoolean("isReceived", false)
                    val eReceivedDate = eObj.optNullableLong("receivedDate")
                    incomeList.add(
                        BackupIncomeEntryData(eName, eType, eAmount, eCreated, eReceived, eReceivedDate)
                    )
                    totalIncome++
                }
            }

            val catList = mutableListOf<BackupCategoryData>()
            val catArr = mObj.optJSONArray("categories")
            if (catArr != null) {
                for (c in 0 until catArr.length()) {
                    val cObj = catArr.optJSONObject(c) ?: continue
                    val cName = cObj.optString("name", "").trim().ifEmpty { "قسم ${c + 1}" }
                    val cColor = sanitizeHexColor(cObj.optString("colorHex", "#1EB980"))
                    val cOrder = cObj.optInt("sortOrder", c)
                    val cExpanded = cObj.optBoolean("isExpanded", true)

                    val itemsList = mutableListOf<BackupSubItemData>()
                    val itemsArr = cObj.optJSONArray("items")
                    if (itemsArr != null) {
                        for (k in 0 until itemsArr.length()) {
                            val itObj = itemsArr.optJSONObject(k) ?: continue
                            val itName = itObj.optString("name", "").trim().ifEmpty { "بند ${k + 1}" }
                            val itAmount = max(0.0, itObj.optDouble("amount", 0.0).takeIf { it.isFinite() } ?: 0.0)
                            val rawMax = itObj.optDouble("maxSlider", 0.0).takeIf { it.isFinite() && it > 0.0 }
                            val itMax = computeSliderMax(itAmount, rawMax)
                            val itOrder = itObj.optInt("sortOrder", k)
                            val rawPaid = max(0.0, itObj.optDouble("paidAmount", 0.0).takeIf { it.isFinite() } ?: 0.0)
                            val itMarkedPaid = itObj.optBoolean("isMarkedPaid", false)
                            val itPaid = if (itMarkedPaid) itAmount else rawPaid.coerceIn(0.0, itAmount)
                            val dueDate = itObj.optNullableLong("dueDate")
                            val paidDate = itObj.optNullableLong("paidDate")
                            val recMonths = if (itObj.has("recurrenceMonths") && !itObj.isNull("recurrenceMonths")) {
                                itObj.optInt("recurrenceMonths", 1)
                            } else {
                                1
                            }
                            val recAnchor = if (itObj.has("recurrenceAnchorYearMonth") && !itObj.isNull("recurrenceAnchorYearMonth")) {
                                itObj.optString("recurrenceAnchorYearMonth").takeIf { it.matches(Regex("\\d{4}-\\d{2}")) }
                            } else {
                                resolvedYm
                            }
                            itemsList.add(
                                BackupSubItemData(
                                    name = itName,
                                    amount = itAmount,
                                    maxSlider = itMax,
                                    sortOrder = itOrder,
                                    paidAmount = itPaid,
                                    isMarkedPaid = itMarkedPaid,
                                    dueDate = dueDate,
                                    paidDate = paidDate,
                                    recurrenceMonths = recMonths,
                                    recurrenceAnchorYearMonth = recAnchor
                                )
                            )
                            totalItems++
                        }
                    }

                    catList.add(BackupCategoryData(cName, cColor, cOrder, cExpanded, itemsList))
                    totalCategories++
                }
            }

            parsedMonths.add(
                BackupMonthData(
                    title = title,
                    monthlyIncome = monthlyIncome,
                    extraIncentives = extraIncentives,
                    createdAt = createdAt,
                    yearMonth = resolvedYm,
                    year = y,
                    month = mNum,
                    salaryReceived = salaryReceived,
                    salaryReceivedDate = salaryReceivedDate,
                    isClosed = isClosed,
                    closedAt = closedAt,
                    incomeEntries = incomeList,
                    categories = catList
                )
            )
        }

        val parsedChats = mutableListOf<BackupChatMessageData>()
        val chatArr = root.optJSONArray("chatMessages")
        if (chatArr != null) {
            for (i in 0 until chatArr.length()) {
                val chObj = chatArr.optJSONObject(i) ?: continue
                val role = if (chObj.optString("role") == "user") "user" else "assistant"
                val content = chObj.optString("content", "")
                val summary = if (chObj.has("actionsSummary") && !chObj.isNull("actionsSummary")) {
                    chObj.optString("actionsSummary").takeIf { it.isNotBlank() }
                } else {
                    null
                }
                val isError = chObj.optBoolean("isError", false)
                val ts = chObj.optLong("timestampMs", System.currentTimeMillis() + i)
                parsedChats.add(BackupChatMessageData(role, content, summary, isError, ts))
            }
        }

        val activeMonthId = dao.replaceAllBudgetData(parsedMonths, parsedChats)
        val activeMonth = dao.getMonthById(activeMonthId) ?: ensureSeeded()

        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Imported JSON backup (${parsedMonths.size} months, $totalItems items)",
            System.currentTimeMillis() - start
        )

        BackupImportStats(
            activeMonthId = activeMonth.id,
            activeYearMonth = activeMonth.yearMonth,
            monthsCount = parsedMonths.size,
            categoriesCount = totalCategories,
            itemsCount = totalItems,
            incomeEntriesCount = totalIncome,
            chatMessagesCount = parsedChats.size
        )
    }

    private fun JSONObject.optNullableLong(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        return optLong(key).takeIf { it > 0L }
    }
}
