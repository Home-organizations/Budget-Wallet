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
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max

data class BackupImportStats(
    val activeMonthId: Long,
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

    // Local JSON Backup & Restore (excludes Gemini API key for safety)
    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val months = dao.getAllMonths().sortedBy { it.createdAt }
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
                    put("monthlyIncome", month.monthlyIncome)
                    if (month.extraIncentives != null) {
                        put("extraIncentives", month.extraIncentives)
                    } else {
                        put("extraIncentives", JSONObject.NULL)
                    }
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
                    if (msg.actionsSummary != null) {
                        put("actionsSummary", msg.actionsSummary)
                    } else {
                        put("actionsSummary", JSONObject.NULL)
                    }
                    put("isError", msg.isError)
                    put("timestampMs", msg.timestampMs)
                }
            )
        }

        val root = JSONObject().apply {
            put("app", "AsserWallet")
            put("backupVersion", 1)
            put("exportedAtMs", System.currentTimeMillis())
            put("months", monthsArray)
            put("chatMessages", chatArray)
        }

        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Exported JSON backup (${months.size} months)",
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

        val parsedMonths = mutableListOf<BackupMonthData>()
        var totalCategories = 0
        var totalItems = 0
        var totalIncome = 0

        for (i in 0 until monthsArray.length()) {
            val mObj = monthsArray.optJSONObject(i)
                ?: throw IllegalArgumentException("بيانات الشهر رقم ${i + 1} غير صالحة.")
            val title = mObj.optString("title", "").trim().ifEmpty { "دورة مستوردة ${i + 1}" }
            val monthlyIncome = max(0.0, mObj.optDouble("monthlyIncome", 0.0).takeIf { it.isFinite() } ?: 0.0)
            val extraIncentives = if (mObj.has("extraIncentives") && !mObj.isNull("extraIncentives")) {
                mObj.optDouble("extraIncentives").takeIf { it.isFinite() && it >= 0.0 }
            } else {
                null
            }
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
                    incomeList.add(BackupIncomeEntryData(eName, eType, eAmount, eCreated))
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
                            itemsList.add(
                                BackupSubItemData(
                                    name = itName,
                                    amount = itAmount,
                                    maxSlider = itMax,
                                    sortOrder = itOrder,
                                    paidAmount = itPaid,
                                    isMarkedPaid = itMarkedPaid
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
        val safeActiveId = if (activeMonthId > 0L) activeMonthId else ensureSeeded()

        DiagnosticLogger.log(
            DiagnosticCategory.DB,
            "Imported JSON backup (${parsedMonths.size} months, $totalItems items)",
            System.currentTimeMillis() - start
        )

        BackupImportStats(
            activeMonthId = safeActiveId,
            monthsCount = parsedMonths.size,
            categoriesCount = totalCategories,
            itemsCount = totalItems,
            incomeEntriesCount = totalIncome,
            chatMessagesCount = parsedChats.size
        )
    }
}
