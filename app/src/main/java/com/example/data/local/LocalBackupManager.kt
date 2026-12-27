package com.example.data.local

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.example.diagnostics.DiagnosticCategory
import com.example.diagnostics.DiagnosticLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class BackupSummary(
    val monthsCount: Int,
    val incomeEntriesCount: Int,
    val categoriesCount: Int,
    val subItemsCount: Int,
    val chatMessagesCount: Int
)

/**
 * Exports and restores AsserWallet Room v5 database records as versioned JSON.
 * - Runs completely on Dispatchers.IO.
 * - Explicitly excludes SecureKeyStore secrets and OAuth tokens.
 * - Supports both camelCase and snake_case keys (and nested categories/items arrays)
 *   so older backup files restore cleanly without dropping items.
 */
object LocalBackupManager {
    private const val BACKUP_FORMAT = "asserwallet_local_backup"
    private const val BACKUP_SCHEMA_VERSION = 6
    private const val MAX_BACKUP_BYTES = 15L * 1024L * 1024L

    suspend fun exportToUri(
        context: Context,
        db: AsserWalletDatabase,
        uri: Uri
    ): Result<BackupSummary> = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        runCatching {
            val dao = db.budgetDao()
            val months = dao.getAllMonthsOrdered()

            val monthsArr = JSONArray()
            var incomeCount = 0
            var catCount = 0
            var itemCount = 0

            val incomeArr = JSONArray()
            val categoriesArr = JSONArray()
            val itemsArr = JSONArray()

            for (m in months) {
                monthsArr.put(
                    JSONObject().apply {
                        put("id", m.id)
                        put("title", m.title)
                        put("monthlyIncome", m.monthlyIncome)
                        if (m.extraIncentives != null) put("extraIncentives", m.extraIncentives)
                        if (m.yearMonth != null) put("yearMonth", m.yearMonth)
                        put("isClosed", m.isClosed)
                        put("salaryReceived", m.salaryReceived)
                        if (m.salaryReceivedDate != null) put("salaryReceivedDate", m.salaryReceivedDate)
                        put("createdAt", m.createdAt)
                    }
                )
                for (entry in dao.getIncomeEntriesForMonth(m.id)) {
                    incomeCount += 1
                    incomeArr.put(
                        JSONObject().apply {
                            put("id", entry.id)
                            put("monthId", entry.monthId)
                            put("name", entry.name)
                            put("type", entry.type)
                            put("amount", entry.amount)
                            put("isReceived", entry.isReceived)
                            if (entry.receivedDate != null) put("receivedDate", entry.receivedDate)
                            put("isRecurring", entry.isRecurring)
                            if (entry.seriesId != null) put("seriesId", entry.seriesId)
                            put("createdAt", entry.createdAt)
                        }
                    )
                }
                for (cat in dao.getCategoriesForMonth(m.id)) {
                    catCount += 1
                    categoriesArr.put(
                        JSONObject().apply {
                            put("id", cat.id)
                            put("monthId", cat.monthId)
                            put("name", cat.name)
                            put("colorHex", cat.colorHex)
                            put("sortOrder", cat.sortOrder)
                            put("isExpanded", cat.isExpanded)
                        }
                    )
                    for (item in dao.getSubItemsForCategory(cat.id)) {
                        itemCount += 1
                        itemsArr.put(
                            JSONObject().apply {
                                put("id", item.id)
                                put("categoryId", item.categoryId)
                                put("name", item.name)
                                put("amount", item.amount)
                                put("maxSlider", item.maxSlider)
                                put("sortOrder", item.sortOrder)
                                put("paidAmount", item.paidAmount)
                                put("isMarkedPaid", item.isMarkedPaid)
                                if (item.paidDate != null) put("paidDate", item.paidDate)
                                if (item.dueDate != null) put("dueDate", item.dueDate)
                                put("isRecurring", item.isRecurring)
                                put("isInstallment", item.isInstallment)
                                if (item.installmentTotalMonths != null) {
                                    put("installmentTotalMonths", item.installmentTotalMonths)
                                }
                                if (item.installmentRemainingMonths != null) {
                                    put("installmentRemainingMonths", item.installmentRemainingMonths)
                                }
                                if (item.installmentEndMonth != null) {
                                    put("installmentEndMonth", item.installmentEndMonth)
                                }
                                if (item.dueDayOfMonth != null) {
                                    put("dueDayOfMonth", item.dueDayOfMonth)
                                }
                                if (item.seriesId != null) {
                                    put("seriesId", item.seriesId)
                                }
                            }
                        )
                    }
                }
            }

            val chatMessages = dao.getRecentChatMessages(500).reversed()
            val chatArr = JSONArray()
            for (msg in chatMessages) {
                chatArr.put(
                    JSONObject().apply {
                        put("role", msg.role)
                        put("content", msg.content)
                        if (msg.actionsSummary != null) put("actionsSummary", msg.actionsSummary)
                        put("isError", msg.isError)
                        put("timestampMs", msg.timestampMs)
                    }
                )
            }

            val root = JSONObject().apply {
                put("format", BACKUP_FORMAT)
                put("schemaVersion", BACKUP_SCHEMA_VERSION)
                put("exportedAtMs", System.currentTimeMillis())
                put("months", monthsArr)
                put("incomeEntries", incomeArr)
                put("categories", categoriesArr)
                put("subItems", itemsArr)
                put("chatMessages", chatArr)
            }

            val bytes = root.toString(2).toByteArray(Charsets.UTF_8)
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: throw IllegalStateException("تعذر فتح ملف الحفظ المختار.")

            val summary = BackupSummary(
                monthsCount = months.size,
                incomeEntriesCount = incomeCount,
                categoriesCount = catCount,
                subItemsCount = itemCount,
                chatMessagesCount = chatMessages.size
            )
            DiagnosticLogger.log(
                DiagnosticCategory.DB,
                "Backup exported OK: months=${summary.monthsCount} items=${summary.subItemsCount} (${bytes.size}B)",
                System.currentTimeMillis() - startMs
            )
            summary
        }.onFailure { err ->
            DiagnosticLogger.log(
                DiagnosticCategory.ERROR,
                "Backup export failed: ${err.javaClass.simpleName}: ${err.message}",
                System.currentTimeMillis() - startMs
            )
        }
    }

    suspend fun restoreFromUri(
        context: Context,
        db: AsserWalletDatabase,
        uri: Uri,
        preferences: PreferencesRepository
    ): Result<BackupSummary> = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        runCatching {
            val rawText = context.contentResolver.openInputStream(uri)?.use { input ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var total = 0L
                while (true) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_BACKUP_BYTES) {
                        throw IllegalArgumentException("حجم ملف النسخة الاحتياطية يتجاوز الحد المسموح (15 MB).")
                    }
                    buffer.write(chunk, 0, read)
                }
                buffer.toString("UTF-8")
            } ?: throw IllegalStateException("تعذر قراءة ملف النسخة الاحتياطية.")

            val root = JSONObject(rawText)
            val format = root.optString("format", "")
            val monthsArr = root.optJSONArray("months")
                ?: throw IllegalArgumentException("ملف النسخة الاحتياطية غير صالح (لا يحتوي على جدول الشهور).")

            if (format.isNotBlank() && format != BACKUP_FORMAT && !format.startsWith("asserwallet")) {
                throw IllegalArgumentException("صيغة الملف غير متوافقة مع AsserWallet ($format).")
            }
            if (monthsArr.length() == 0) {
                throw IllegalArgumentException("ملف النسخة الاحتياطية فارغ (0 شهور).")
            }

            // Support camelCase, snake_case, and nested categories/items arrays from older versions.
            val incomeArr = root.optFirstArray("incomeEntries", "income_entries", "incomes")
            val categoriesArr = root.optFirstArray("categories")
            val itemsArr = root.optFirstArray("subItems", "sub_items", "items")
            val chatArr = root.optFirstArray("chatMessages", "chat_messages", "messages")

            val parsedMonths = mutableListOf<MonthEntity>()
            val validMonthIds = mutableSetOf<Long>()
            val parsedIncomes = mutableListOf<IncomeEntryEntity>()
            val parsedCategories = mutableListOf<CategoryEntity>()
            val validCategoryIds = mutableSetOf<Long>()
            val parsedItems = mutableListOf<SubItemEntity>()

            var syntheticCatId = 900_000L
            for (i in 0 until monthsArr.length()) {
                val obj = monthsArr.getJSONObject(i)
                val title = obj.optString("title").trim()
                val monthlyIncome = obj.optFirstDouble("monthlyIncome", "monthly_income") ?: Double.NaN
                if (title.isBlank() || monthlyIncome.isNaN() || monthlyIncome < 0.0) {
                    throw IllegalArgumentException("بيانات شهر غير صالحة عند الفهرس $i.")
                }
                val id = obj.optLong("id", i + 1L)
                validMonthIds.add(id)
                parsedMonths.add(
                    MonthEntity(
                        id = id,
                        title = title,
                        monthlyIncome = monthlyIncome,
                        extraIncentives = obj.optNullableDoubleAny("extraIncentives", "extra_incentives"),
                        yearMonth = obj.optNullableStringAny("yearMonth", "year_month"),
                        isClosed = obj.optBooleanAny(false, "isClosed", "is_closed"),
                        salaryReceived = obj.optBooleanAny(true, "salaryReceived", "salary_received"),
                        salaryReceivedDate = obj.optNullableLongAny("salaryReceivedDate", "salary_received_date"),
                        createdAt = obj.optFirstLong("createdAt", "created_at") ?: System.currentTimeMillis()
                    )
                )

                // Handle nested income entries inside month object if present.
                val nestedIncomes = obj.optFirstArray("incomeEntries", "income_entries")
                for (j in 0 until nestedIncomes.length()) {
                    val inc = nestedIncomes.optJSONObject(j) ?: continue
                    parseIncomeEntry(inc, fallbackMonthId = id)?.let { parsedIncomes.add(it) }
                }

                // Handle nested categories (and their nested items) inside month object if present.
                val nestedCats = obj.optFirstArray("categories")
                for (j in 0 until nestedCats.length()) {
                    val catObj = nestedCats.optJSONObject(j) ?: continue
                    val catId = catObj.optLong("id", syntheticCatId++)
                    val name = catObj.optString("name").trim()
                    if (name.isBlank()) continue
                    validCategoryIds.add(catId)
                    parsedCategories.add(
                        CategoryEntity(
                            id = catId,
                            monthId = id,
                            name = name,
                            colorHex = catObj.optNullableStringAny("colorHex", "color_hex") ?: "#3B82F6",
                            sortOrder = catObj.optFirstInt("sortOrder", "sort_order") ?: j,
                            isExpanded = catObj.optBooleanAny(true, "isExpanded", "is_expanded")
                        )
                    )
                    val nestedItems = catObj.optFirstArray("items", "subItems", "sub_items")
                    for (k in 0 until nestedItems.length()) {
                        val itemObj = nestedItems.optJSONObject(k) ?: continue
                        parseSubItem(itemObj, fallbackCategoryId = catId, fallbackSort = k)?.let { parsedItems.add(it) }
                    }
                }
            }

            // Top-level income entries
            for (i in 0 until incomeArr.length()) {
                val obj = incomeArr.optJSONObject(i) ?: continue
                val mId = obj.optFirstLong("monthId", "month_id") ?: -1L
                if (mId !in validMonthIds) continue
                parseIncomeEntry(obj, fallbackMonthId = mId)?.let { parsedIncomes.add(it) }
            }

            // Top-level categories
            for (i in 0 until categoriesArr.length()) {
                val obj = categoriesArr.optJSONObject(i) ?: continue
                val mId = obj.optFirstLong("monthId", "month_id") ?: -1L
                if (mId !in validMonthIds) continue
                val name = obj.optString("name").trim()
                if (name.isBlank()) continue
                val id = obj.optLong("id", i + 1L)
                if (validCategoryIds.add(id)) {
                    parsedCategories.add(
                        CategoryEntity(
                            id = id,
                            monthId = mId,
                            name = name,
                            colorHex = obj.optNullableStringAny("colorHex", "color_hex") ?: "#3B82F6",
                            sortOrder = obj.optFirstInt("sortOrder", "sort_order") ?: i,
                            isExpanded = obj.optBooleanAny(true, "isExpanded", "is_expanded")
                        )
                    )
                }
                val nestedItems = obj.optFirstArray("items", "subItems", "sub_items")
                for (k in 0 until nestedItems.length()) {
                    val itemObj = nestedItems.optJSONObject(k) ?: continue
                    parseSubItem(itemObj, fallbackCategoryId = id, fallbackSort = k)?.let { parsedItems.add(it) }
                }
            }

            // Top-level sub-items
            for (i in 0 until itemsArr.length()) {
                val obj = itemsArr.optJSONObject(i) ?: continue
                val cId = obj.optFirstLong("categoryId", "category_id") ?: -1L
                if (cId !in validCategoryIds) continue
                parseSubItem(obj, fallbackCategoryId = cId, fallbackSort = i)?.let { parsedItems.add(it) }
            }

            val parsedMessages = mutableListOf<ChatMessageEntity>()
            for (i in 0 until chatArr.length()) {
                val obj = chatArr.optJSONObject(i) ?: continue
                val role = obj.optString("role")
                if (role != "user" && role != "assistant") continue
                val content = obj.optString("content").trim()
                if (content.isBlank()) continue
                parsedMessages.add(
                    ChatMessageEntity(
                        role = role,
                        content = content,
                        actionsSummary = obj.optNullableStringAny("actionsSummary", "actions_summary"),
                        isError = obj.optBooleanAny(false, "isError", "is_error"),
                        timestampMs = obj.optFirstLong("timestampMs", "timestamp_ms") ?: System.currentTimeMillis()
                    )
                )
            }

            val dao = db.budgetDao()
            val firstRestoredMonthId = db.withTransaction {
                dao.getAllMonthsOrdered().forEach { dao.deleteMonthById(it.id) }
                dao.clearChatMessages()

                val monthIdMap = mutableMapOf<Long, Long>()
                parsedMonths.forEach { m ->
                    val newId = dao.insertMonth(m.copy(id = 0L))
                    monthIdMap[m.id] = newId
                }
                parsedIncomes.forEach { entry ->
                    val mappedMonthId = monthIdMap[entry.monthId] ?: return@forEach
                    dao.insertIncomeEntry(entry.copy(id = 0L, monthId = mappedMonthId))
                }
                val categoryIdMap = mutableMapOf<Long, Long>()
                parsedCategories.forEach { cat ->
                    val mappedMonthId = monthIdMap[cat.monthId] ?: return@forEach
                    val newCatId = dao.insertCategory(cat.copy(id = 0L, monthId = mappedMonthId))
                    categoryIdMap[cat.id] = newCatId
                }
                parsedItems.forEach { item ->
                    val mappedCatId = categoryIdMap[item.categoryId] ?: return@forEach
                    dao.insertSubItem(item.copy(id = 0L, categoryId = mappedCatId))
                }
                parsedMessages.forEach { msg ->
                    dao.insertChatMessage(msg.copy(id = 0L))
                }
                monthIdMap.values.lastOrNull()
            }

            if (firstRestoredMonthId != null) {
                preferences.setActiveMonthId(firstRestoredMonthId)
            }

            val summary = BackupSummary(
                monthsCount = parsedMonths.size,
                incomeEntriesCount = parsedIncomes.size,
                categoriesCount = parsedCategories.size,
                subItemsCount = parsedItems.size,
                chatMessagesCount = parsedMessages.size
            )
            DiagnosticLogger.log(
                DiagnosticCategory.DB,
                "Backup restored OK: months=${summary.monthsCount} cats=${summary.categoriesCount} items=${summary.subItemsCount}",
                System.currentTimeMillis() - startMs
            )
            summary
        }.onFailure { err ->
            DiagnosticLogger.log(
                DiagnosticCategory.ERROR,
                "Backup restore failed: ${err.javaClass.simpleName}: ${err.message}",
                System.currentTimeMillis() - startMs
            )
        }
    }

    private fun parseIncomeEntry(obj: JSONObject, fallbackMonthId: Long): IncomeEntryEntity? {
        val name = obj.optString("name").trim()
        val amount = obj.optDouble("amount", Double.NaN)
        if (name.isBlank() || amount.isNaN() || amount < 0.0) return null
        return IncomeEntryEntity(
            id = obj.optLong("id", 0L),
            monthId = obj.optFirstLong("monthId", "month_id") ?: fallbackMonthId,
            name = name,
            type = obj.optString("type").ifBlank { "دخل متنوع" },
            amount = amount,
            isReceived = obj.optBooleanAny(true, "isReceived", "is_received"),
            receivedDate = obj.optNullableLongAny("receivedDate", "received_date"),
            isRecurring = obj.optBooleanAny(false, "isRecurring", "is_recurring"),
            seriesId = obj.optNullableStringAny("seriesId", "series_id"),
            createdAt = obj.optFirstLong("createdAt", "created_at") ?: System.currentTimeMillis()
        )
    }

    private fun parseSubItem(obj: JSONObject, fallbackCategoryId: Long, fallbackSort: Int): SubItemEntity? {
        val name = obj.optString("name").trim()
        val amount = obj.optDouble("amount", Double.NaN)
        if (name.isBlank() || amount.isNaN() || amount < 0.0) return null
        val recStr = obj.optNullableStringAny("recurrence")
        val isRecurring = obj.optBooleanAny(
            recStr.equals("MONTHLY", ignoreCase = true),
            "isRecurring",
            "is_recurring"
        )
        return SubItemEntity(
            id = obj.optLong("id", 0L),
            categoryId = obj.optFirstLong("categoryId", "category_id") ?: fallbackCategoryId,
            name = name,
            amount = amount,
            maxSlider = obj.optFirstDouble("maxSlider", "max_slider") ?: amount.coerceAtLeast(1000.0),
            sortOrder = obj.optFirstInt("sortOrder", "sort_order") ?: fallbackSort,
            paidAmount = (obj.optFirstDouble("paidAmount", "paid_amount") ?: 0.0).coerceAtLeast(0.0),
            isMarkedPaid = obj.optBooleanAny(false, "isMarkedPaid", "is_marked_paid"),
            paidDate = obj.optNullableLongAny("paidDate", "paid_date"),
            dueDate = obj.optNullableLongAny("dueDate", "due_date"),
            isRecurring = isRecurring,
            isInstallment = obj.optBooleanAny(false, "isInstallment", "is_installment"),
            installmentTotalMonths = obj.optNullableIntAny("installmentTotalMonths", "installment_total_months"),
            installmentRemainingMonths = obj.optNullableIntAny("installmentRemainingMonths", "installment_remaining_months"),
            installmentEndMonth = obj.optNullableStringAny("installmentEndMonth", "installment_end_month"),
            dueDayOfMonth = obj.optNullableIntAny("dueDayOfMonth", "due_day_of_month"),
            seriesId = obj.optNullableStringAny("seriesId", "series_id")
        )
    }

    private fun JSONObject.optFirstArray(vararg keys: String): JSONArray {
        for (k in keys) {
            val arr = optJSONArray(k)
            if (arr != null) return arr
        }
        return JSONArray()
    }

    private fun JSONObject.optNullableStringAny(vararg keys: String): String? {
        for (k in keys) {
            if (has(k) && !isNull(k)) {
                val value = optString(k).trim()
                if (value.isNotBlank() && value != "null") return value
            }
        }
        return null
    }

    private fun JSONObject.optFirstDouble(vararg keys: String): Double? {
        for (k in keys) {
            if (has(k) && !isNull(k)) {
                val value = optDouble(k, Double.NaN)
                if (!value.isNaN()) return value
            }
        }
        return null
    }

    private fun JSONObject.optNullableDoubleAny(vararg keys: String): Double? = optFirstDouble(*keys)

    private fun JSONObject.optFirstInt(vararg keys: String): Int? {
        for (k in keys) {
            if (has(k) && !isNull(k)) return optInt(k)
        }
        return null
    }

    private fun JSONObject.optNullableIntAny(vararg keys: String): Int? = optFirstInt(*keys)

    private fun JSONObject.optFirstLong(vararg keys: String): Long? {
        for (k in keys) {
            if (has(k) && !isNull(k)) return optLong(k)
        }
        return null
    }

    private fun JSONObject.optNullableLongAny(vararg keys: String): Long? = optFirstLong(*keys)

    private fun JSONObject.optBooleanAny(default: Boolean, vararg keys: String): Boolean {
        for (k in keys) {
            if (has(k) && !isNull(k)) return optBoolean(k, default)
        }
        return default
    }
}
