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
 * Exports and restores AsserWallet Room v3 database records as versioned JSON.
 * - Runs completely on Dispatchers.IO.
 * - Explicitly excludes SecureKeyStore secrets and OAuth tokens.
 * - Validates JSON schema before clearing/replacing data inside a single DB transaction.
 */
object LocalBackupManager {
    private const val BACKUP_FORMAT = "asserwallet_local_backup"
    private const val BACKUP_SCHEMA_VERSION = 3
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

            if (format.isNotBlank() && format != BACKUP_FORMAT) {
                throw IllegalArgumentException("صيغة الملف غير متوافقة مع AsserWallet ($format).")
            }
            if (monthsArr.length() == 0) {
                throw IllegalArgumentException("ملف النسخة الاحتياطية فارغ (0 شهور).")
            }

            val incomeArr = root.optJSONArray("incomeEntries") ?: JSONArray()
            val categoriesArr = root.optJSONArray("categories") ?: JSONArray()
            val itemsArr = root.optJSONArray("subItems") ?: JSONArray()
            val chatArr = root.optJSONArray("chatMessages") ?: JSONArray()

            // Parse & validate all records in memory BEFORE modifying the live DB.
            val parsedMonths = mutableListOf<MonthEntity>()
            val validMonthIds = mutableSetOf<Long>()
            for (i in 0 until monthsArr.length()) {
                val obj = monthsArr.getJSONObject(i)
                val title = obj.optString("title").trim()
                val monthlyIncome = obj.optDouble("monthlyIncome", Double.NaN)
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
                        extraIncentives = obj.optNullableDouble("extraIncentives"),
                        yearMonth = obj.optNullableString("yearMonth"),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }

            val parsedIncomes = mutableListOf<IncomeEntryEntity>()
            for (i in 0 until incomeArr.length()) {
                val obj = incomeArr.getJSONObject(i)
                val mId = obj.optLong("monthId", -1L)
                if (mId !in validMonthIds) continue
                val name = obj.optString("name").trim()
                val amount = obj.optDouble("amount", Double.NaN)
                if (name.isBlank() || amount.isNaN() || amount < 0.0) continue
                parsedIncomes.add(
                    IncomeEntryEntity(
                        id = obj.optLong("id", 0L),
                        monthId = mId,
                        name = name,
                        type = obj.optString("type").ifBlank { "دخل متنوع" },
                        amount = amount,
                        isReceived = obj.optBoolean("isReceived", true),
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }

            val parsedCategories = mutableListOf<CategoryEntity>()
            val validCategoryIds = mutableSetOf<Long>()
            for (i in 0 until categoriesArr.length()) {
                val obj = categoriesArr.getJSONObject(i)
                val mId = obj.optLong("monthId", -1L)
                if (mId !in validMonthIds) continue
                val name = obj.optString("name").trim()
                if (name.isBlank()) continue
                val id = obj.optLong("id", i + 1L)
                validCategoryIds.add(id)
                parsedCategories.add(
                    CategoryEntity(
                        id = id,
                        monthId = mId,
                        name = name,
                        colorHex = obj.optString("colorHex").ifBlank { "#3B82F6" },
                        sortOrder = obj.optInt("sortOrder", i),
                        isExpanded = obj.optBoolean("isExpanded", true)
                    )
                )
            }

            val parsedItems = mutableListOf<SubItemEntity>()
            for (i in 0 until itemsArr.length()) {
                val obj = itemsArr.getJSONObject(i)
                val cId = obj.optLong("categoryId", -1L)
                if (cId !in validCategoryIds) continue
                val name = obj.optString("name").trim()
                val amount = obj.optDouble("amount", Double.NaN)
                if (name.isBlank() || amount.isNaN() || amount < 0.0) continue
                parsedItems.add(
                    SubItemEntity(
                        id = obj.optLong("id", 0L),
                        categoryId = cId,
                        name = name,
                        amount = amount,
                        maxSlider = obj.optDouble("maxSlider", amount.coerceAtLeast(1000.0)),
                        sortOrder = obj.optInt("sortOrder", i),
                        paidAmount = obj.optDouble("paidAmount", 0.0).coerceAtLeast(0.0),
                        isMarkedPaid = obj.optBoolean("isMarkedPaid", false),
                        isRecurring = obj.optBoolean("isRecurring", false),
                        isInstallment = obj.optBoolean("isInstallment", false),
                        installmentTotalMonths = obj.optNullableInt("installmentTotalMonths"),
                        installmentRemainingMonths = obj.optNullableInt("installmentRemainingMonths"),
                        installmentEndMonth = obj.optNullableString("installmentEndMonth"),
                        dueDayOfMonth = obj.optNullableInt("dueDayOfMonth"),
                        seriesId = obj.optNullableString("seriesId")
                    )
                )
            }

            val parsedMessages = mutableListOf<ChatMessageEntity>()
            for (i in 0 until chatArr.length()) {
                val obj = chatArr.getJSONObject(i)
                val role = obj.optString("role")
                if (role != "user" && role != "assistant") continue
                val content = obj.optString("content").trim()
                if (content.isBlank()) continue
                parsedMessages.add(
                    ChatMessageEntity(
                        role = role,
                        content = content,
                        actionsSummary = obj.optNullableString("actionsSummary"),
                        isError = obj.optBoolean("isError", false),
                        timestampMs = obj.optLong("timestampMs", System.currentTimeMillis())
                    )
                )
            }

            val dao = db.budgetDao()
            val firstRestoredMonthId = db.withTransaction {
                // Deleting months cascades cleanly to income_entries, categories, sub_items.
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
                "Backup restored OK: months=${summary.monthsCount} items=${summary.subItemsCount}",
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

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).trim().takeIf { it.isNotBlank() && it != "null" }
    }

    private fun JSONObject.optNullableDouble(key: String): Double? {
        if (!has(key) || isNull(key)) return null
        return optDouble(key).takeIf { !it.isNaN() }
    }

    private fun JSONObject.optNullableInt(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        return optInt(key)
    }
}
