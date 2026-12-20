package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.ui.theme.CategoryAmberHex
import com.example.ui.theme.CategoryBlueHex
import com.example.ui.theme.CategoryCoralHex
import com.example.ui.theme.CategoryGreenHex
import com.example.util.currentYearMonth
import com.example.util.monthTitleAr
import com.example.util.parseYearMonth
import com.example.util.shiftYearMonth

@Database(
    entities = [
        MonthEntity::class,
        IncomeEntryEntity::class,
        CategoryEntity::class,
        SubItemEntity::class,
        ChatMessageEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class AsserWalletDatabase : RoomDatabase() {
    abstract fun budgetDao(): BudgetDao

    companion object {
        const val DATABASE_NAME = "asser_wallet_local.db"
        const val DEFAULT_MONTHLY_INCOME = 20200.0

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sub_items ADD COLUMN paidAmount REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE sub_items ADD COLUMN isMarkedPaid INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `income_entries` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `monthId` INTEGER NOT NULL,
                        `name` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `amount` REAL NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`monthId`) REFERENCES `months`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_income_entries_monthId` ON `income_entries` (`monthId`)")

                db.execSQL(
                    """
                    INSERT INTO income_entries (monthId, name, type, amount, createdAt)
                    SELECT id, 'حوافز إضافية من العمل', 'حافز', extraIncentives, createdAt
                    FROM months
                    WHERE extraIncentives IS NOT NULL AND extraIncentives > 0
                    """.trimIndent()
                )
                db.execSQL("UPDATE months SET extraIncentives = NULL WHERE extraIncentives IS NOT NULL AND extraIncentives > 0")
            }
        }

        /**
         * Non-destructive upgrade to multi-month calendar schema (v3).
         * Assigns the most recent existing month to the device's current calendar month (YYYY-MM),
         * and assigns any older months to consecutive preceding unique months so zero rows are lost.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val baseYm = currentYearMonth()
                val (baseYear, baseMonth) = parseYearMonth(baseYm)

                // 1. Add columns to months
                db.execSQL("ALTER TABLE months ADD COLUMN yearMonth TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE months ADD COLUMN year INTEGER NOT NULL DEFAULT $baseYear")
                db.execSQL("ALTER TABLE months ADD COLUMN month INTEGER NOT NULL DEFAULT $baseMonth")
                db.execSQL("ALTER TABLE months ADD COLUMN salaryReceived INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE months ADD COLUMN salaryReceivedDate INTEGER")
                db.execSQL("ALTER TABLE months ADD COLUMN isClosed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE months ADD COLUMN closedAt INTEGER")

                // 2. Assign unique yearMonth values to every existing month (newest -> current calendar month)
                val monthIds = mutableListOf<Long>()
                db.query("SELECT id FROM months ORDER BY createdAt DESC, id DESC").use { cursor ->
                    while (cursor.moveToNext()) {
                        monthIds.add(cursor.getLong(0))
                    }
                }
                monthIds.forEachIndexed { index, monthId ->
                    val assignedYm = shiftYearMonth(baseYm, -index)
                    val (y, m) = parseYearMonth(assignedYm)
                    db.execSQL(
                        "UPDATE months SET yearMonth = ?, year = ?, month = ? WHERE id = ?",
                        arrayOf<Any>(assignedYm, y, m, monthId)
                    )
                }

                // 3. Add columns to income_entries and backfill yearMonth
                db.execSQL("ALTER TABLE income_entries ADD COLUMN yearMonth TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE income_entries ADD COLUMN isReceived INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE income_entries ADD COLUMN receivedDate INTEGER")
                db.execSQL(
                    """
                    UPDATE income_entries
                    SET yearMonth = (SELECT months.yearMonth FROM months WHERE months.id = income_entries.monthId)
                    """.trimIndent()
                )

                // 4. Add column to categories and backfill yearMonth
                db.execSQL("ALTER TABLE categories ADD COLUMN yearMonth TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    UPDATE categories
                    SET yearMonth = (SELECT months.yearMonth FROM months WHERE months.id = categories.monthId)
                    """.trimIndent()
                )

                // 5. Add columns to sub_items and backfill yearMonth
                db.execSQL("ALTER TABLE sub_items ADD COLUMN yearMonth TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE sub_items ADD COLUMN dueDate INTEGER")
                db.execSQL("ALTER TABLE sub_items ADD COLUMN paidDate INTEGER")
                db.execSQL(
                    """
                    UPDATE sub_items
                    SET yearMonth = (
                        SELECT categories.yearMonth
                        FROM categories
                        WHERE categories.id = sub_items.categoryId
                    )
                    """.trimIndent()
                )

                // 6. Create required Room indices (must match @Entity definitions exactly)
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_months_yearMonth` ON `months` (`yearMonth`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_income_entries_yearMonth` ON `income_entries` (`yearMonth`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_yearMonth` ON `categories` (`yearMonth`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sub_items_yearMonth` ON `sub_items` (`yearMonth`)")
            }
        }

        /**
         * Non-destructive upgrade adding expense recurrence fields (v4).
         * All existing items default to monthly recurrence (1) anchored at their existing yearMonth.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sub_items ADD COLUMN recurrenceMonths INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE sub_items ADD COLUMN recurrenceAnchorYearMonth TEXT DEFAULT NULL")
                db.execSQL(
                    """
                    UPDATE sub_items
                    SET recurrenceAnchorYearMonth = yearMonth
                    WHERE recurrenceAnchorYearMonth IS NULL AND yearMonth != ''
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var instance: AsserWalletDatabase? = null

        fun getInstance(context: Context): AsserWalletDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AsserWalletDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { instance = it }
            }
        }

        suspend fun seedDefaultDecemberMonth(
            dao: BudgetDao,
            targetYearMonth: String = currentYearMonth()
        ): Long {
            val (year, month) = parseYearMonth(targetYearMonth)
            val existing = dao.getMonthByYearMonth(targetYearMonth)
            if (existing != null) return existing.id

            val title = monthTitleAr(targetYearMonth)
            val monthId = dao.insertMonth(
                MonthEntity(
                    title = title,
                    monthlyIncome = DEFAULT_MONTHLY_INCOME,
                    extraIncentives = null,
                    yearMonth = targetYearMonth,
                    year = year,
                    month = month,
                    salaryReceived = false,
                    salaryReceivedDate = null,
                    isClosed = false,
                    closedAt = null
                )
            )

            // 1. الأقساط والبطاقة الائتمانية (Blue)
            val cat1 = dao.insertCategory(
                CategoryEntity(
                    monthId = monthId,
                    name = "الأقساط والبطاقة الائتمانية",
                    colorHex = CategoryBlueHex,
                    sortOrder = 0,
                    isExpanded = true,
                    yearMonth = targetYearMonth
                )
            )
            dao.insertSubItem(SubItemEntity(categoryId = cat1, name = "قسط فيزا المشتريات (فواتير وتأمينات)", amount = 10352.0, maxSlider = 20000.0, sortOrder = 0, yearMonth = targetYearMonth, recurrenceMonths = 1, recurrenceAnchorYearMonth = targetYearMonth))
            dao.insertSubItem(SubItemEntity(categoryId = cat1, name = "قسط مدارس فوري (1 يناير)", amount = 556.0, maxSlider = 5000.0, sortOrder = 1, yearMonth = targetYearMonth, recurrenceMonths = 1, recurrenceAnchorYearMonth = targetYearMonth))

            // 2. الالتزامات العائلية الثابتة (Emerald/Green)
            val cat2 = dao.insertCategory(
                CategoryEntity(
                    monthId = monthId,
                    name = "الالتزامات العائلية الثابتة",
                    colorHex = CategoryGreenHex,
                    sortOrder = 1,
                    isExpanded = true,
                    yearMonth = targetYearMonth
                )
            )
            dao.insertSubItem(SubItemEntity(categoryId = cat2, name = "مصروف الأولاد (آمن وزين)", amount = 5000.0, maxSlider = 15000.0, sortOrder = 0, yearMonth = targetYearMonth, recurrenceMonths = 1, recurrenceAnchorYearMonth = targetYearMonth))
            dao.insertSubItem(SubItemEntity(categoryId = cat2, name = "مصروف البيت (مريم والتوأم)", amount = 6000.0, maxSlider = 15000.0, sortOrder = 1, yearMonth = targetYearMonth, recurrenceMonths = 1, recurrenceAnchorYearMonth = targetYearMonth))

            // 3. مأمورية العريش والفواتير والشقة (Amber/Gold)
            val cat3 = dao.insertCategory(
                CategoryEntity(
                    monthId = monthId,
                    name = "مأمورية العريش والفواتير والشقة",
                    colorHex = CategoryAmberHex,
                    sortOrder = 2,
                    isExpanded = false,
                    yearMonth = targetYearMonth
                )
            )
            dao.insertSubItem(SubItemEntity(categoryId = cat3, name = "سفر ومواصلات العريش", amount = 1200.0, maxSlider = 5000.0, sortOrder = 0, yearMonth = targetYearMonth, recurrenceMonths = 1, recurrenceAnchorYearMonth = targetYearMonth))
            dao.insertSubItem(SubItemEntity(categoryId = cat3, name = "أكل وإعاشة العريش", amount = 2000.0, maxSlider = 6000.0, sortOrder = 1, yearMonth = targetYearMonth, recurrenceMonths = 1, recurrenceAnchorYearMonth = targetYearMonth))
            dao.insertSubItem(SubItemEntity(categoryId = cat3, name = "مصاريف الشقة (شهر 1 و2)", amount = 530.0, maxSlider = 3000.0, sortOrder = 2, yearMonth = targetYearMonth, recurrenceMonths = 1, recurrenceAnchorYearMonth = targetYearMonth))
            dao.insertSubItem(SubItemEntity(categoryId = cat3, name = "أرضي المنصورة (ربع سنوي)", amount = 136.0, maxSlider = 1000.0, sortOrder = 3, yearMonth = targetYearMonth, recurrenceMonths = 3, recurrenceAnchorYearMonth = targetYearMonth))
            dao.insertSubItem(SubItemEntity(categoryId = cat3, name = "صدقة خير", amount = 200.0, maxSlider = 3000.0, sortOrder = 4, yearMonth = targetYearMonth, recurrenceMonths = 1, recurrenceAnchorYearMonth = targetYearMonth))

            // 4. ملابس شتوية وصيانة سيارة (Coral/Red)
            val cat4 = dao.insertCategory(
                CategoryEntity(
                    monthId = monthId,
                    name = "ملابس شتوية وصيانة سيارة",
                    colorHex = CategoryCoralHex,
                    sortOrder = 3,
                    isExpanded = false,
                    yearMonth = targetYearMonth
                )
            )
            dao.insertSubItem(SubItemEntity(categoryId = cat4, name = "ملابس شتوية وترزي", amount = 1000.0, maxSlider = 5000.0, sortOrder = 0, yearMonth = targetYearMonth, recurrenceMonths = 0, recurrenceAnchorYearMonth = targetYearMonth))
            dao.insertSubItem(SubItemEntity(categoryId = cat4, name = "تصليح كمبروسر السيارة", amount = 400.0, maxSlider = 5000.0, sortOrder = 1, yearMonth = targetYearMonth, recurrenceMonths = 0, recurrenceAnchorYearMonth = targetYearMonth))

            return monthId
        }
    }
}
