package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "months")
data class MonthEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val monthlyIncome: Double,
    val extraIncentives: Double? = null,
    val yearMonth: String? = null, // e.g. "2026-12", "2027-01"
    val isClosed: Boolean = false,
    val salaryReceived: Boolean = false,
    val salaryReceivedDate: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "income_entries",
    foreignKeys = [
        ForeignKey(
            entity = MonthEntity::class,
            parentColumns = ["id"],
            childColumns = ["monthId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("monthId")]
)
data class IncomeEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val monthId: Long,
    val name: String,
    val type: String,
    val amount: Double,
    val isReceived: Boolean = false,
    val receivedDate: Long? = null,
    val isRecurring: Boolean = false,
    val seriesId: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "categories",
    foreignKeys = [
        ForeignKey(
            entity = MonthEntity::class,
            parentColumns = ["id"],
            childColumns = ["monthId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("monthId")]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val monthId: Long,
    val name: String,
    val colorHex: String,
    val sortOrder: Int = 0,
    val isExpanded: Boolean = true
)

@Entity(
    tableName = "sub_items",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("categoryId")]
)
data class SubItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val categoryId: Long,
    val name: String,
    val amount: Double,
    val maxSlider: Double,
    val sortOrder: Int = 0,
    val paidAmount: Double = 0.0,
    val isMarkedPaid: Boolean = false,
    val paidDate: Long? = null,
    val dueDate: Long? = null,
    val isRecurring: Boolean = false,
    val isInstallment: Boolean = false,
    val installmentTotalMonths: Int? = null,
    val installmentRemainingMonths: Int? = null,
    val installmentEndMonth: String? = null, // e.g. "2028-03"
    val dueDayOfMonth: Int? = null,
    val seriesId: String? = null
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val role: String, // "user" or "assistant"
    val content: String,
    val actionsSummary: String? = null,
    val isError: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)
