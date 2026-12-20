package com.example.data.local

import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import com.example.util.formatCurrency
import com.example.util.formatPercent
import com.example.util.sanitizeHexColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import kotlin.math.max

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

    suspend fun setExtraIncentives(monthId: Long, amount: Double?) = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val label = "حوافز إضافية من العمل"
        dao.deleteIncomeEntriesByName(monthId, label)
        dao.updateExtraIncentives(monthId, null)
        if (amount != null && amount > 0.0) {
            dao.insertIncomeEntry(
                IncomeEntryEntity(
                    monthId = monthId,
                    name = label,
                    type = "حافز عمل",
                    amount = max(0.0, amount)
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
        amount: Double
    ): Long = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val safe = max(0.0, amount)
        val id = dao.insertIncomeEntry(
            IncomeEntryEntity(
                monthId = monthId,
                name = name.trim().ifEmpty { "دخل إضافي" },
                type = type.trim().ifEmpty { "دخل متنوع" },
                amount = safe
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
        amount: Double
    ) = withContext(Dispatchers.IO) {
        val safe = max(0.0, amount)
        dao.updateIncomeEntry(
            entryId = entryId,
            name = name.trim().ifEmpty { "دخل إضافي" },
            type = type.trim().ifEmpty { "دخل متنوع" },
            amount = safe
        )
        DiagnosticLogger.log(DiagnosticCategory.DB, "Updated income entry: $name")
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

    suspend fun createMonth(title: String, income: Double, extraIncentives: Double? = null): Long =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            val id = dao.insertMonth(
                MonthEntity(
                    title = title.trim().ifEmpty { "دورة شهرية جديدة" },
                    monthlyIncome = max(0.0, income),
                    extraIncentives = extraIncentives?.let { max(0.0, it) }
                )
            )
            DiagnosticLogger.log(
                DiagnosticCategory.DB,
                "Created month: $title",
                System.currentTimeMillis() - start
            )
            id
        }

    suspend fun cloneMonth(sourceMonthId: Long, newTitle: String, newIncome: Double? = null): Long =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            val source = dao.getMonthById(sourceMonthId)
                ?: return@withContext AsserWalletDatabase.seedDefaultDecemberMonth(dao)
            val newMonthId = dao.insertMonth(
                MonthEntity(
                    title = newTitle.trim().ifEmpty { "نسخة من ${source.title}" },
                    monthlyIncome = max(0.0, newIncome ?: source.monthlyIncome),
                    extraIncentives = null // Reset extra incentives for the new month
                )
            )
            val sourceCategories = dao.getCategoriesForMonth(sourceMonthId)
            for (cat in sourceCategories) {
                val newCatId = dao.insertCategory(
                    CategoryEntity(
                        monthId = newMonthId,
                        name = cat.name,
                        colorHex = cat.colorHex,
                        sortOrder = cat.sortOrder,
                        isExpanded = cat.isExpanded
                    )
                )
                val sourceItems = dao.getSubItemsForCategory(cat.id)
                for (item in sourceItems) {
                    dao.insertSubItem(
                        SubItemEntity(
                            categoryId = newCatId,
                            name = item.name,
                            amount = item.amount,
                            maxSlider = item.maxSlider,
                            sortOrder = item.sortOrder
                        )
                    )
                }
            }
            DiagnosticLogger.log(
                DiagnosticCategory.DB,
                "Cloned month into $newTitle",
                System.currentTimeMillis() - start
            )
            newMonthId
        }

    suspend fun deleteMonth(monthId: Long): Long? = withContext(Dispatchers.IO) {
        dao.deleteMonthById(monthId)
        val latest = dao.getLatestMonth()
        latest?.id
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
        name: String,
        amount: Double,
        maxSlider: Double? = null
    ): Long = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val safeAmount = max(0.0, amount)
        val computedMax = computeSliderMax(safeAmount, maxSlider)
        val existing = dao.getSubItemsForCategory(categoryId)
        val id = dao.insertSubItem(
            SubItemEntity(
                categoryId = categoryId,
                name = name.trim(),
                amount = safeAmount,
                maxSlider = computedMax,
                sortOrder = existing.size
            )
        )
        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Added sub-item: $name (${formatCurrency(safeAmount)})",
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
        maxSlider: Double
    ) = withContext(Dispatchers.IO) {
        val safeAmount = max(0.0, amount)
        val safeMax = max(max(safeAmount, maxSlider), 100.0)
        val existing = dao.getSubItemById(itemId)
        val nextPaid = when {
            existing == null -> 0.0
            existing.isMarkedPaid -> safeAmount
            else -> existing.paidAmount.coerceIn(0.0, safeAmount)
        }
        dao.updateSubItemDetailsAndPaid(itemId, name.trim(), safeAmount, safeMax, nextPaid)
        DiagnosticLogger.log(DiagnosticCategory.DB, "Updated sub-item: $name")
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
                CategoryEntity(id = newId, monthId = monthId, name = categoryName.ifBlank { "التزامات إضافية" }, colorHex = "#1EB980")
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
        sb.appendLine("الدورة الشهرية: ${summary.month.title}")
        sb.appendLine("الراتب الأساسي: ${formatCurrency(summary.baseSalary)}")
        if (summary.incomeEntries.isEmpty()) {
            sb.appendLine("الدخول الإضافية: لا توجد (0 ج)")
        } else {
            sb.appendLine("الدخول الإضافية (${formatCurrency(summary.extraIncentives)}):")
            summary.incomeEntries.forEach { entry ->
                sb.appendLine("  + ${entry.name} [${entry.type}]: ${formatCurrency(entry.amount)}")
            }
        }
        sb.appendLine("إجمالي الدخل المتاح: ${formatCurrency(summary.totalIncome)}")
        sb.appendLine("إجمالي الالتزامات: ${formatCurrency(summary.totalCommitments)}")
        sb.appendLine("تم دفعه فعلياً: ${formatCurrency(summary.totalPaid)} | المتبقي للسداد: ${formatCurrency(summary.totalRemaining)}")
        val statusLabel = if (summary.isDeficit) "العجز" else "الفائض"
        sb.appendLine("$statusLabel: ${formatCurrency(summary.surplusOrDeficit, showPositiveSign = true)} (${formatPercent(summary.ratioPercent)})")
        sb.appendLine("التفاصيل:")
        summary.categories.forEach { cw ->
            sb.appendLine("- قسم «${cw.category.name}» (لون ${cw.category.colorHex}) | الإجمالي: ${formatCurrency(cw.totalAmount)} (${formatPercent(cw.sharePercent)}) | مدفوع: ${formatCurrency(cw.paidAmount)} | متبقي: ${formatCurrency(cw.remainingAmount)}")
            cw.items.forEach { item ->
                val pStatus = when (item.paymentStatus()) {
                    PaymentStatus.PAID -> "مدفوع بالكامل"
                    PaymentStatus.PARTIAL -> "دفع جزئي (مدفوع ${formatCurrency(item.effectivePaidAmount())}، متبقي ${formatCurrency(item.remainingAmount())})"
                    PaymentStatus.UNPAID -> "غير مدفوع"
                }
                sb.appendLine("  * ${item.name}: ${formatCurrency(item.amount)} — [$pStatus]")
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
}
