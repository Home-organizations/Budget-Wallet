package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BudgetDao {

    // Months
    @Query("SELECT * FROM months ORDER BY createdAt DESC, id DESC")
    fun observeMonths(): Flow<List<MonthEntity>>

    @Query("SELECT * FROM months ORDER BY createdAt ASC, id ASC")
    suspend fun getAllMonthsOrdered(): List<MonthEntity>

    @Query("SELECT * FROM months WHERE id = :monthId LIMIT 1")
    fun observeMonth(monthId: Long): Flow<MonthEntity?>

    @Query("SELECT * FROM months WHERE id = :monthId LIMIT 1")
    suspend fun getMonthById(monthId: Long): MonthEntity?

    @Query("SELECT * FROM months WHERE yearMonth = :yearMonth ORDER BY id DESC LIMIT 1")
    suspend fun findMonthByYearMonth(yearMonth: String): MonthEntity?

    @Query("SELECT COUNT(*) FROM months")
    suspend fun getMonthCount(): Int

    @Query("SELECT * FROM months ORDER BY createdAt DESC, id DESC LIMIT 1")
    suspend fun getLatestMonth(): MonthEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMonth(month: MonthEntity): Long

    @Update
    suspend fun updateMonth(month: MonthEntity)

    @Query("UPDATE months SET monthlyIncome = :amount WHERE id = :monthId")
    suspend fun updateMonthlyIncome(monthId: Long, amount: Double)

    @Query("UPDATE months SET extraIncentives = :amount WHERE id = :monthId")
    suspend fun updateExtraIncentives(monthId: Long, amount: Double?)

    @Query("UPDATE months SET title = :title WHERE id = :monthId")
    suspend fun updateMonthTitle(monthId: Long, title: String)

    @Query("UPDATE months SET yearMonth = :yearMonth WHERE id = :monthId")
    suspend fun updateMonthYearMonth(monthId: Long, yearMonth: String)

    @Query("UPDATE months SET salaryReceived = :received, salaryReceivedDate = :receivedDate WHERE id = :monthId")
    suspend fun updateSalaryReceived(monthId: Long, received: Boolean, receivedDate: Long?)

    @Query("DELETE FROM months WHERE id = :monthId")
    suspend fun deleteMonthById(monthId: Long)

    // Additional Income Entries
    @Query("SELECT * FROM income_entries WHERE monthId = :monthId ORDER BY createdAt ASC, id ASC")
    fun observeIncomeEntriesForMonth(monthId: Long): Flow<List<IncomeEntryEntity>>

    @Query("SELECT * FROM income_entries WHERE monthId = :monthId ORDER BY createdAt ASC, id ASC")
    suspend fun getIncomeEntriesForMonth(monthId: Long): List<IncomeEntryEntity>

    @Query("SELECT * FROM income_entries WHERE id = :entryId LIMIT 1")
    suspend fun getIncomeEntryById(entryId: Long): IncomeEntryEntity?

    @Query("SELECT * FROM income_entries WHERE seriesId = :seriesId")
    suspend fun getIncomeEntriesBySeriesId(seriesId: String): List<IncomeEntryEntity>

    @Query("SELECT * FROM income_entries")
    suspend fun getAllIncomeEntries(): List<IncomeEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIncomeEntry(entry: IncomeEntryEntity): Long

    @Update
    suspend fun updateIncomeEntryEntity(entry: IncomeEntryEntity)

    @Query("UPDATE income_entries SET name = :name, type = :type, amount = :amount, isReceived = :isReceived, receivedDate = :receivedDate, isRecurring = :isRecurring, seriesId = :seriesId WHERE id = :entryId")
    suspend fun updateIncomeEntryFull(
        entryId: Long,
        name: String,
        type: String,
        amount: Double,
        isReceived: Boolean,
        receivedDate: Long?,
        isRecurring: Boolean,
        seriesId: String?
    )

    @Query("UPDATE income_entries SET name = :name, type = :type, amount = :amount, isReceived = :isReceived WHERE id = :entryId")
    suspend fun updateIncomeEntry(entryId: Long, name: String, type: String, amount: Double, isReceived: Boolean)

    @Query("UPDATE income_entries SET isReceived = :isReceived WHERE id = :entryId")
    suspend fun updateIncomeEntryReceived(entryId: Long, isReceived: Boolean)

    @Query("UPDATE income_entries SET isReceived = :isReceived, receivedDate = :receivedDate WHERE id = :entryId")
    suspend fun updateIncomeEntryReceivedWithDate(entryId: Long, isReceived: Boolean, receivedDate: Long?)

    @Query("DELETE FROM income_entries WHERE id = :entryId")
    suspend fun deleteIncomeEntryById(entryId: Long)

    @Query("DELETE FROM income_entries WHERE monthId = :monthId AND name = :name")
    suspend fun deleteIncomeEntriesByName(monthId: Long, name: String)

    // Categories
    @Query("SELECT * FROM categories WHERE monthId = :monthId ORDER BY sortOrder ASC, id ASC")
    fun observeCategoriesForMonth(monthId: Long): Flow<List<CategoryEntity>>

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

    @Query("SELECT * FROM sub_items WHERE id = :itemId LIMIT 1")
    suspend fun getSubItemById(itemId: Long): SubItemEntity?

    @Query("SELECT * FROM sub_items WHERE seriesId = :seriesId")
    suspend fun getSubItemsBySeriesId(seriesId: String): List<SubItemEntity>

    @Query("SELECT * FROM sub_items")
    suspend fun getAllSubItems(): List<SubItemEntity>

    @Query("SELECT * FROM categories WHERE id = :categoryId LIMIT 1")
    suspend fun getCategoryById(categoryId: Long): CategoryEntity?

    @Query("SELECT monthId FROM categories WHERE id = :categoryId LIMIT 1")
    suspend fun getMonthIdForCategory(categoryId: Long): Long?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubItem(item: SubItemEntity): Long

    @Update
    suspend fun updateSubItem(item: SubItemEntity)

    @Query("UPDATE sub_items SET amount = :amount, maxSlider = :maxSlider, paidAmount = :paidAmount WHERE id = :itemId")
    suspend fun updateSubItemAmountAndPaid(itemId: Long, amount: Double, maxSlider: Double, paidAmount: Double)

    @Query("UPDATE sub_items SET name = :name, amount = :amount, maxSlider = :maxSlider, paidAmount = :paidAmount WHERE id = :itemId")
    suspend fun updateSubItemDetailsAndPaid(itemId: Long, name: String, amount: Double, maxSlider: Double, paidAmount: Double)

    @Query("UPDATE sub_items SET paidAmount = :paidAmount, isMarkedPaid = :isMarkedPaid WHERE id = :itemId")
    suspend fun updateSubItemPayment(itemId: Long, paidAmount: Double, isMarkedPaid: Boolean)

    @Query("DELETE FROM sub_items WHERE id = :itemId")
    suspend fun deleteSubItemById(itemId: Long)

    // Chat messages
    @Query("SELECT * FROM chat_messages ORDER BY timestampMs ASC, id ASC")
    fun observeChatMessages(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY timestampMs DESC, id DESC LIMIT :limit")
    suspend fun getRecentChatMessages(limit: Int): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChatMessage(message: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages")
    suspend fun clearChatMessages()
}
