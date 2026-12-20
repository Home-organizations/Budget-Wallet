package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "months",
    indices = [Index(value = ["yearMonth"], unique = true)]
)
data class MonthEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val monthlyIncome: Double,
    val extraIncentives: Double? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val yearMonth: String = "",
    val year: Int = 2026,
    val month: Int = 12,
    val salaryReceived: Boolean = false,
    val salaryReceivedDate: Long? = null,
    val isClosed: Boolean = false,
    val closedAt: Long? = null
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
    indices = [Index("monthId"), Index("yearMonth")]
)
data class IncomeEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val monthId: Long,
    val name: String,
    val type: String,
    val amount: Double,
    val createdAt: Long = System.currentTimeMillis(),
    val yearMonth: String = "",
    val isReceived: Boolean = false,
    val receivedDate: Long? = null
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
    indices = [Index("monthId"), Index("yearMonth")]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val monthId: Long,
    val name: String,
    val colorHex: String,
    val sortOrder: Int = 0,
    val isExpanded: Boolean = true,
    val yearMonth: String = ""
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
    indices = [Index("categoryId"), Index("yearMonth")]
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
    val yearMonth: String = "",
    val dueDate: Long? = null,
    val paidDate: Long? = null,
    val recurrenceMonths: Int = 1,
    val recurrenceAnchorYearMonth: String? = null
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
