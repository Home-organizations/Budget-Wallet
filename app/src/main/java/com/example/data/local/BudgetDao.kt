package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class BackupSubItemData(
    val name: String,
    val amount: Double,
    val maxSlider: Double,
    val sortOrder: Int,
    val paidAmount: Double,
    val isMarkedPaid: Boolean,
    val dueDate: Long? = null,
    val paidDate: Long? = null,
    val recurrenceMonths: Int = 1,
    val recurrenceAnchorYearMonth: String? = null
)

data class BackupCategoryData(
    val name: String,
    val colorHex: String,
    val sortOrder: Int,
    val isExpanded: Boolean,
    val items: List<BackupSubItemData>
)

data class BackupIncomeEntryData(
    val name: String,
    val type: String,
    val amount: Double,
    val createdAt: Long,
    val isReceived: Boolean = false,
    val receivedDate: Long? = null
)

data class BackupMonthData(
    val title: String,
    val monthlyIncome: Double,
    val extraIncentives: Double?,
    val createdAt: Long,
    val yearMonth: String,
    val year: Int,
    val month: Int,
    val salaryReceived: Boolean = false,
    val salaryReceivedDate: Long? = null,
    val isClosed: Boolean = false,
    val closedAt: Long? = null,
    val incomeEntries: List<BackupIncomeEntryData>,
    val categories: List<BackupCategoryData>
)

data class BackupChatMessageData(
    val role: String,
    val content: String,
    val actionsSummary: String?,
    val isError: Boolean,
    val timestampMs: Long
)

@Dao
interface BudgetDao {

    // Months
    @Query("SELECT * FROM months ORDER BY yearMonth DESC, id DESC")
    fun observeMonths(): Flow<List<MonthEntity>>

    @Query("SELECT * FROM months ORDER BY yearMonth DESC, id DESC")
    suspend fun getAllMonths(): List<MonthEntity>

    @Query("SELECT * FROM months WHERE id = :monthId LIMIT 1")
    fun observeMonth(monthId: Long): Flow<MonthEntity?>

    @Query("SELECT * FROM months WHERE yearMonth = :yearMonth LIMIT 1")
    fun observeMonthByYearMonth(yearMonth: String): Flow<MonthEntity?>

    @Query("SELECT * FROM months WHERE yearMonth = :yearMonth LIMIT 1")
    suspend fun getMonthByYearMonth(yearMonth: String): MonthEntity?

    @Query("SELECT * FROM months WHERE id = :monthId LIMIT 1")
    suspend fun getMonthById(monthId: Long): MonthEntity?

    @Query("SELECT COUNT(*) FROM months")
    suspend fun getMonthCount(): Int

    @Query("SELECT * FROM months ORDER BY yearMonth DESC, createdAt DESC, id DESC LIMIT 1")
    suspend fun getLatestMonth(): MonthEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMonth(month: MonthEntity): Long

    @Update
    suspend fun updateMonth(month: MonthEntity)

    @Query("UPDATE months SET monthlyIncome = :amount WHERE id = :monthId")
    suspend fun updateMonthlyIncome(monthId: Long, amount: Double)

    @Query("UPDATE months SET salaryReceived = :received, salaryReceivedDate = :receivedDate WHERE id = :monthId")
    suspend fun updateSalaryReceipt(monthId: Long, received: Boolean, receivedDate: Long?)

    @Query("UPDATE months SET isClosed = :closed, closedAt = :closedAt WHERE id = :monthId")
    suspend fun updateMonthClosedState(monthId: Long, closed: Boolean, closedAt: Long?)

    @Query("UPDATE months SET extraIncentives = :amount WHERE id = :monthId")
    suspend fun updateExtraIncentives(monthId: Long, amount: Double?)

    @Query("UPDATE months SET title = :title WHERE id = :monthId")
    suspend fun updateMonthTitle(monthId: Long, title: String)

    @Query("DELETE FROM months WHERE id = :monthId")
    suspend fun deleteMonthById(monthId: Long)

    // Additional Income Entries
    @Query("SELECT * FROM income_entries WHERE monthId = :monthId ORDER BY createdAt ASC, id ASC")
    fun observeIncomeEntriesForMonth(monthId: Long): Flow<List<IncomeEntryEntity>>

    @Query("SELECT * FROM income_entries WHERE monthId = :monthId ORDER BY createdAt ASC, id ASC")
    suspend fun getIncomeEntriesForMonth(monthId: Long): List<IncomeEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIncomeEntry(entry: IncomeEntryEntity): Long

    @Query("UPDATE income_entries SET name = :name, type = :type, amount = :amount WHERE id = :entryId")
    suspend fun updateIncomeEntry(entryId: Long, name: String, type: String, amount: Double)

    @Query("UPDATE income_entries SET name = :name, type = :type, amount = :amount, isReceived = :isReceived, receivedDate = :receivedDate WHERE id = :entryId")
    suspend fun updateIncomeEntryFull(
        entryId: Long,
        name: String,
        type: String,
        amount: Double,
        isReceived: Boolean,
        receivedDate: Long?
    )

    @Query("UPDATE income_entries SET isReceived = :isReceived, receivedDate = :receivedDate WHERE id = :entryId")
    suspend fun updateIncomeEntryReceipt(entryId: Long, isReceived: Boolean, receivedDate: Long?)

    @Query("DELETE FROM income_entries WHERE id = :entryId")
    suspend fun deleteIncomeEntryById(entryId: Long)

    @Query("DELETE FROM income_entries WHERE monthId = :monthId AND name = :name")
    suspend fun deleteIncomeEntriesByName(monthId: Long, name: String)

    // Categories
    @Query("SELECT * FROM categories WHERE monthId = :monthId ORDER BY sortOrder ASC, id ASC")
    fun observeCategoriesForMonth(monthId: Long): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE id = :categoryId LIMIT 1")
    suspend fun getCategoryById(categoryId: Long): CategoryEntity?

    @Query("SELECT * FROM categories WHERE monthId = :monthId ORDER BY sortOrder ASC, id ASC")
    suspend fun getCategoriesForMonth(monthId: Long): List<CategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategory(category: CategoryEntity): Long

    @Update
    suspend fun updateCategory(category: CategoryEntity)

    @Query("UPDATE categories SET isExpanded = :expanded WHERE id = :categoryId")
    suspend fun setCategoryExpanded(categoryId: Long, expanded: Boolean)

    @Query("UPDATE categories SET name = :name, colorHex = :colorHex WHERE id = :categoryId")
    suspend fun updateCategoryDetails(categoryId: Long, name: String, colorHex: String)

    @Query("DELETE FROM categories WHERE id = :categoryId")
    suspend fun deleteCategoryById(categoryId: Long)

    // Sub-items
    @Query(
        """
        SELECT sub_items.* FROM sub_items
        INNER JOIN categories ON sub_items.categoryId = categories.id
        WHERE categories.monthId = :monthId
        ORDER BY sub_items.sortOrder ASC, sub_items.id ASC
        """
    )
    fun observeSubItemsForMonth(monthId: Long): Flow<List<SubItemEntity>>

    @Query("SELECT * FROM sub_items WHERE categoryId = :categoryId ORDER BY sortOrder ASC, id ASC")
    suspend fun getSubItemsForCategory(categoryId: Long): List<SubItemEntity>

    @Query(
        """
        SELECT sub_items.* FROM sub_items
        INNER JOIN categories ON sub_items.categoryId = categories.id
        WHERE categories.monthId = :monthId
        ORDER BY sub_items.sortOrder ASC, sub_items.id ASC
        """
    )
    suspend fun getSubItemsForMonth(monthId: Long): List<SubItemEntity>

    @Query("SELECT * FROM categories WHERE yearMonth != '' AND yearMonth < :targetYearMonth ORDER BY yearMonth DESC, sortOrder ASC, id ASC")
    suspend fun getCategoriesBeforeYearMonth(targetYearMonth: String): List<CategoryEntity>

    @Query("SELECT * FROM sub_items WHERE yearMonth != '' AND yearMonth < :targetYearMonth ORDER BY yearMonth DESC, id DESC")
    suspend fun getSubItemsBeforeYearMonth(targetYearMonth: String): List<SubItemEntity>

    @Query("SELECT * FROM sub_items WHERE id = :itemId LIMIT 1")
    suspend fun getSubItemById(itemId: Long): SubItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubItem(item: SubItemEntity): Long

    @Update
    suspend fun updateSubItem(item: SubItemEntity)

    @Query("UPDATE sub_items SET amount = :amount, maxSlider = :maxSlider, paidAmount = :paidAmount WHERE id = :itemId")
    suspend fun updateSubItemAmountAndPaid(itemId: Long, amount: Double, maxSlider: Double, paidAmount: Double)

    @Query("UPDATE sub_items SET name = :name, amount = :amount, maxSlider = :maxSlider, paidAmount = :paidAmount, dueDate = :dueDate, recurrenceMonths = :recurrenceMonths, recurrenceAnchorYearMonth = :recurrenceAnchorYearMonth WHERE id = :itemId")
    suspend fun updateSubItemDetailsAndPaid(
        itemId: Long,
        name: String,
        amount: Double,
        maxSlider: Double,
        paidAmount: Double,
        dueDate: Long?,
        recurrenceMonths: Int,
        recurrenceAnchorYearMonth: String?
    )

    @Query("UPDATE sub_items SET paidAmount = :paidAmount, isMarkedPaid = :isMarkedPaid, paidDate = :paidDate WHERE id = :itemId")
    suspend fun updateSubItemPayment(
        itemId: Long,
        paidAmount: Double,
        isMarkedPaid: Boolean,
        paidDate: Long?
    )

    @Query("UPDATE sub_items SET dueDate = :dueDate WHERE id = :itemId")
    suspend fun updateSubItemDueDate(itemId: Long, dueDate: Long?)

    @Query("DELETE FROM sub_items WHERE id = :itemId")
    suspend fun deleteSubItemById(itemId: Long)

    // Chat messages
    @Query("SELECT * FROM chat_messages ORDER BY timestampMs ASC, id ASC")
    fun observeChatMessages(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY timestampMs DESC, id DESC LIMIT :limit")
    suspend fun getRecentChatMessages(limit: Int): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatMessage(message: ChatMessageEntity): Long

    @Query("DELETE FROM months")
    suspend fun deleteAllMonths()

    @Query("DELETE FROM chat_messages")
    suspend fun clearChatMessages()

    @Query("SELECT * FROM chat_messages ORDER BY timestampMs ASC, id ASC")
    suspend fun getAllChatMessages(): List<ChatMessageEntity>

    @Transaction
    suspend fun replaceAllBudgetData(
        months: List<BackupMonthData>,
        chatMessages: List<BackupChatMessageData>
    ): Long {
        deleteAllMonths()
        clearChatMessages()

        var latestMonthId = -1L
        var latestYearMonth = ""

        for (month in months) {
            val monthId = insertMonth(
                MonthEntity(
                    title = month.title,
                    monthlyIncome = month.monthlyIncome,
                    extraIncentives = month.extraIncentives,
                    createdAt = month.createdAt,
                    yearMonth = month.yearMonth,
                    year = month.year,
                    month = month.month,
                    salaryReceived = month.salaryReceived,
                    salaryReceivedDate = month.salaryReceivedDate,
                    isClosed = month.isClosed,
                    closedAt = month.closedAt
                )
            )
            if (month.yearMonth >= latestYearMonth) {
                latestYearMonth = month.yearMonth
                latestMonthId = monthId
            }

            for (entry in month.incomeEntries) {
                insertIncomeEntry(
                    IncomeEntryEntity(
                        monthId = monthId,
                        name = entry.name,
                        type = entry.type,
                        amount = entry.amount,
                        createdAt = entry.createdAt,
                        yearMonth = month.yearMonth,
                        isReceived = entry.isReceived,
                        receivedDate = entry.receivedDate
                    )
                )
            }

            for (cat in month.categories) {
                val catId = insertCategory(
                    CategoryEntity(
                        monthId = monthId,
                        name = cat.name,
                        colorHex = cat.colorHex,
                        sortOrder = cat.sortOrder,
                        isExpanded = cat.isExpanded,
                        yearMonth = month.yearMonth
                    )
                )
                for (item in cat.items) {
                    insertSubItem(
                        SubItemEntity(
                            categoryId = catId,
                            name = item.name,
                            amount = item.amount,
                            maxSlider = item.maxSlider,
                            sortOrder = item.sortOrder,
                            paidAmount = item.paidAmount,
                            isMarkedPaid = item.isMarkedPaid,
                            yearMonth = month.yearMonth,
                            dueDate = item.dueDate,
                            paidDate = item.paidDate,
                            recurrenceMonths = item.recurrenceMonths,
                            recurrenceAnchorYearMonth = item.recurrenceAnchorYearMonth ?: month.yearMonth
                        )
                    )
                }
            }
        }

        for (msg in chatMessages) {
            insertChatMessage(
                ChatMessageEntity(
                    role = msg.role,
                    content = msg.content,
                    actionsSummary = msg.actionsSummary,
                    isError = msg.isError,
                    timestampMs = msg.timestampMs
                )
            )
        }

        return latestMonthId
    }
}
