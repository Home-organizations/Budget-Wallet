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

@Database(
    entities = [
        MonthEntity::class,
        IncomeEntryEntity::class,
        CategoryEntity::class,
        SubItemEntity::class,
        ChatMessageEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class AsserWalletDatabase : RoomDatabase() {
    abstract fun budgetDao(): BudgetDao

    companion object {
        const val DATABASE_NAME = "asser_wallet_local.db"
        const val DEFAULT_MONTH_TITLE = "ديسمبر 2026 (حتى 20 يناير 2027)"
        const val DEFAULT_YEAR_MONTH = "2026-12"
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

                // Preserve any existing single extraIncentives value into the new income_entries table.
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

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Non-destructive upgrade preserving all existing December 2026 / January 2027 data.
                db.execSQL("ALTER TABLE months ADD COLUMN yearMonth TEXT DEFAULT NULL")
                db.execSQL("UPDATE months SET yearMonth = '2026-12' WHERE yearMonth IS NULL AND title LIKE '%ديسمبر 2026%'")
                db.execSQL("UPDATE months SET yearMonth = '2027-01' WHERE yearMonth IS NULL AND title LIKE '%يناير 2027%'")

                db.execSQL("ALTER TABLE income_entries ADD COLUMN isReceived INTEGER NOT NULL DEFAULT 1")

                db.execSQL("ALTER TABLE sub_items ADD COLUMN isRecurring INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE sub_items ADD COLUMN isInstallment INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE sub_items ADD COLUMN installmentTotalMonths INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE sub_items ADD COLUMN installmentRemainingMonths INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE sub_items ADD COLUMN installmentEndMonth TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE sub_items ADD COLUMN dueDayOfMonth INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE sub_items ADD COLUMN seriesId TEXT DEFAULT NULL")
            }
        }

        /**
         * Safe bridge migration for devices upgrading from v3 -> v4 -> v5.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfMissing(db, "months", "isClosed", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfMissing(db, "months", "salaryReceived", "INTEGER NOT NULL DEFAULT 1")
                addColumnIfMissing(db, "months", "salaryReceivedDate", "INTEGER DEFAULT NULL")
                addColumnIfMissing(db, "income_entries", "receivedDate", "INTEGER DEFAULT NULL")
                addColumnIfMissing(db, "sub_items", "paidDate", "INTEGER DEFAULT NULL")
                addColumnIfMissing(db, "sub_items", "dueDate", "INTEGER DEFAULT NULL")
            }
        }

        /**
         * Non-destructive migration for devices already on schema version 4 (from earlier
         * GitHub builds). Rebuilds each table only into the exact Room v5 column set while
         * preserving every existing row and column value via PRAGMA table_info inspection.
         * Never drops user data and never uses fallbackToDestructiveMigration.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("PRAGMA foreign_keys=OFF")
                try {
                    // 1. months
                    val monthCols = getExistingColumns(db, "months")
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `months_new` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `title` TEXT NOT NULL,
                            `monthlyIncome` REAL NOT NULL,
                            `extraIncentives` REAL,
                            `yearMonth` TEXT,
                            `isClosed` INTEGER NOT NULL,
                            `salaryReceived` INTEGER NOT NULL,
                            `salaryReceivedDate` INTEGER,
                            `createdAt` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    val mTitle = if ("title" in monthCols) "COALESCE(`title`, 'شهر')" else "'شهر'"
                    val mIncome = if ("monthlyIncome" in monthCols) "COALESCE(`monthlyIncome`, 0.0)" else "0.0"
                    val mExtra = if ("extraIncentives" in monthCols) "`extraIncentives`" else "NULL"
                    val mYm = if ("yearMonth" in monthCols) "`yearMonth`" else "NULL"
                    val mClosed = if ("isClosed" in monthCols) "COALESCE(`isClosed`, 0)" else "0"
                    val mSalRec = if ("salaryReceived" in monthCols) "COALESCE(`salaryReceived`, 1)" else "1"
                    val mSalDate = if ("salaryReceivedDate" in monthCols) "`salaryReceivedDate`" else "NULL"
                    val mCreated = if ("createdAt" in monthCols) "COALESCE(`createdAt`, 0)" else "0"
                    db.execSQL(
                        """
                        INSERT INTO `months_new` (`id`, `title`, `monthlyIncome`, `extraIncentives`, `yearMonth`, `isClosed`, `salaryReceived`, `salaryReceivedDate`, `createdAt`)
                        SELECT `id`, $mTitle, $mIncome, $mExtra, $mYm, $mClosed, $mSalRec, $mSalDate, $mCreated FROM `months`
                        """.trimIndent()
                    )
                    db.execSQL("DROP TABLE `months`")
                    db.execSQL("ALTER TABLE `months_new` RENAME TO `months`")
                    db.execSQL("UPDATE `months` SET `yearMonth` = '2026-12' WHERE `yearMonth` IS NULL AND `title` LIKE '%ديسمبر 2026%'")
                    db.execSQL("UPDATE `months` SET `yearMonth` = '2027-01' WHERE `yearMonth` IS NULL AND `title` LIKE '%يناير 2027%'")

                    // 2. income_entries
                    val hasIncomeTable = tableExists(db, "income_entries")
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `income_entries_new` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `monthId` INTEGER NOT NULL,
                            `name` TEXT NOT NULL,
                            `type` TEXT NOT NULL,
                            `amount` REAL NOT NULL,
                            `isReceived` INTEGER NOT NULL,
                            `receivedDate` INTEGER,
                            `createdAt` INTEGER NOT NULL,
                            FOREIGN KEY(`monthId`) REFERENCES `months`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                        )
                        """.trimIndent()
                    )
                    if (hasIncomeTable) {
                        val incCols = getExistingColumns(db, "income_entries")
                        val iRec = if ("isReceived" in incCols) "COALESCE(`isReceived`, 1)" else "1"
                        val iRecDate = if ("receivedDate" in incCols) "`receivedDate`" else "NULL"
                        val iType = if ("type" in incCols) "COALESCE(`type`, 'دخل متنوع')" else "'دخل متنوع'"
                        val iCreated = if ("createdAt" in incCols) "COALESCE(`createdAt`, 0)" else "0"
                        db.execSQL(
                            """
                            INSERT INTO `income_entries_new` (`id`, `monthId`, `name`, `type`, `amount`, `isReceived`, `receivedDate`, `createdAt`)
                            SELECT `id`, `monthId`, COALESCE(`name`, 'دخل إضافي'), $iType, COALESCE(`amount`, 0.0), $iRec, $iRecDate, $iCreated
                            FROM `income_entries`
                            """.trimIndent()
                        )
                        db.execSQL("DROP TABLE `income_entries`")
                    }
                    db.execSQL("ALTER TABLE `income_entries_new` RENAME TO `income_entries`")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_income_entries_monthId` ON `income_entries` (`monthId`)")

                    // 3. categories
                    val catCols = getExistingColumns(db, "categories")
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `categories_new` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `monthId` INTEGER NOT NULL,
                            `name` TEXT NOT NULL,
                            `colorHex` TEXT NOT NULL,
                            `sortOrder` INTEGER NOT NULL,
                            `isExpanded` INTEGER NOT NULL,
                            FOREIGN KEY(`monthId`) REFERENCES `months`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                        )
                        """.trimIndent()
                    )
                    val cColor = if ("colorHex" in catCols) "COALESCE(`colorHex`, '#3B82F6')" else "'#3B82F6'"
                    val cSort = if ("sortOrder" in catCols) "COALESCE(`sortOrder`, 0)" else "0"
                    val cExp = if ("isExpanded" in catCols) "COALESCE(`isExpanded`, 1)" else "1"
                    db.execSQL(
                        """
                        INSERT INTO `categories_new` (`id`, `monthId`, `name`, `colorHex`, `sortOrder`, `isExpanded`)
                        SELECT `id`, `monthId`, COALESCE(`name`, 'قسم'), $cColor, $cSort, $cExp FROM `categories`
                        """.trimIndent()
                    )
                    db.execSQL("DROP TABLE `categories`")
                    db.execSQL("ALTER TABLE `categories_new` RENAME TO `categories`")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_monthId` ON `categories` (`monthId`)")

                    // 4. sub_items
                    val itemCols = getExistingColumns(db, "sub_items")
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `sub_items_new` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `categoryId` INTEGER NOT NULL,
                            `name` TEXT NOT NULL,
                            `amount` REAL NOT NULL,
                            `maxSlider` REAL NOT NULL,
                            `sortOrder` INTEGER NOT NULL,
                            `paidAmount` REAL NOT NULL,
                            `isMarkedPaid` INTEGER NOT NULL,
                            `paidDate` INTEGER,
                            `dueDate` INTEGER,
                            `isRecurring` INTEGER NOT NULL,
                            `isInstallment` INTEGER NOT NULL,
                            `installmentTotalMonths` INTEGER,
                            `installmentRemainingMonths` INTEGER,
                            `installmentEndMonth` TEXT,
                            `dueDayOfMonth` INTEGER,
                            `seriesId` TEXT,
                            FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                        )
                        """.trimIndent()
                    )
                    val sMax = if ("maxSlider" in itemCols) "COALESCE(`maxSlider`, 1000.0)" else "1000.0"
                    val sSort = if ("sortOrder" in itemCols) "COALESCE(`sortOrder`, 0)" else "0"
                    val sPaid = if ("paidAmount" in itemCols) "COALESCE(`paidAmount`, 0.0)" else "0.0"
                    val sMarked = if ("isMarkedPaid" in itemCols) "COALESCE(`isMarkedPaid`, 0)" else "0"
                    val sPaidDate = if ("paidDate" in itemCols) "`paidDate`" else "NULL"
                    val sDueDate = if ("dueDate" in itemCols) "`dueDate`" else "NULL"
                    val sRec = when {
                        "isRecurring" in itemCols -> "COALESCE(`isRecurring`, 0)"
                        "recurrence" in itemCols -> "CASE WHEN UPPER(COALESCE(`recurrence`, '')) = 'MONTHLY' THEN 1 ELSE 0 END"
                        else -> "0"
                    }
                    val sInst = if ("isInstallment" in itemCols) "COALESCE(`isInstallment`, 0)" else "0"
                    val sInstTot = if ("installmentTotalMonths" in itemCols) "`installmentTotalMonths`" else "NULL"
                    val sInstRem = if ("installmentRemainingMonths" in itemCols) "`installmentRemainingMonths`" else "NULL"
                    val sInstEnd = if ("installmentEndMonth" in itemCols) "`installmentEndMonth`" else "NULL"
                    val sDueDay = if ("dueDayOfMonth" in itemCols) "`dueDayOfMonth`" else "NULL"
                    val sSeries = if ("seriesId" in itemCols) "`seriesId`" else "NULL"
                    db.execSQL(
                        """
                        INSERT INTO `sub_items_new` (
                            `id`, `categoryId`, `name`, `amount`, `maxSlider`, `sortOrder`, `paidAmount`, `isMarkedPaid`,
                            `paidDate`, `dueDate`, `isRecurring`, `isInstallment`, `installmentTotalMonths`,
                            `installmentRemainingMonths`, `installmentEndMonth`, `dueDayOfMonth`, `seriesId`
                        )
                        SELECT
                            `id`, `categoryId`, COALESCE(`name`, 'بند'), COALESCE(`amount`, 0.0), $sMax, $sSort, $sPaid, $sMarked,
                            $sPaidDate, $sDueDate, $sRec, $sInst, $sInstTot,
                            $sInstRem, $sInstEnd, $sDueDay, $sSeries
                        FROM `sub_items`
                        """.trimIndent()
                    )
                    db.execSQL("DROP TABLE `sub_items`")
                    db.execSQL("ALTER TABLE `sub_items_new` RENAME TO `sub_items`")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_sub_items_categoryId` ON `sub_items` (`categoryId`)")

                    // 5. chat_messages
                    val hasChat = tableExists(db, "chat_messages")
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `chat_messages_new` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `role` TEXT NOT NULL,
                            `content` TEXT NOT NULL,
                            `actionsSummary` TEXT,
                            `isError` INTEGER NOT NULL,
                            `timestampMs` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    if (hasChat) {
                        val chatCols = getExistingColumns(db, "chat_messages")
                        val chActions = if ("actionsSummary" in chatCols) "`actionsSummary`" else "NULL"
                        val chErr = if ("isError" in chatCols) "COALESCE(`isError`, 0)" else "0"
                        val chTs = if ("timestampMs" in chatCols) "COALESCE(`timestampMs`, 0)" else "0"
                        db.execSQL(
                            """
                            INSERT INTO `chat_messages_new` (`id`, `role`, `content`, `actionsSummary`, `isError`, `timestampMs`)
                            SELECT `id`, COALESCE(`role`, 'assistant'), COALESCE(`content`, ''), $chActions, $chErr, $chTs
                            FROM `chat_messages`
                            """.trimIndent()
                        )
                        db.execSQL("DROP TABLE `chat_messages`")
                    }
                    db.execSQL("ALTER TABLE `chat_messages_new` RENAME TO `chat_messages`")
                } finally {
                    db.execSQL("PRAGMA foreign_keys=ON")
                }
            }
        }

        /**
         * Safe non-destructive migration v5 -> v6 adding recurring income tracking columns.
         * Zero table drops, zero data loss.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfMissing(db, "income_entries", "isRecurring", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfMissing(db, "income_entries", "seriesId", "TEXT DEFAULT NULL")
            }
        }

        private fun tableExists(db: SupportSQLiteDatabase, tableName: String): Boolean {
            db.query("SELECT name FROM sqlite_master WHERE type='table' AND name=?", arrayOf(tableName)).use { cursor ->
                return cursor.moveToFirst()
            }
        }

        private fun getExistingColumns(db: SupportSQLiteDatabase, tableName: String): Set<String> {
            val cols = mutableSetOf<String>()
            db.query("PRAGMA table_info(`$tableName`)").use { cursor ->
                val nameIdx = cursor.getColumnIndex("name")
                while (cursor.moveToNext()) {
                    if (nameIdx >= 0) cols.add(cursor.getString(nameIdx))
                }
            }
            return cols
        }

        private fun addColumnIfMissing(
            db: SupportSQLiteDatabase,
            tableName: String,
            columnName: String,
            definition: String
        ) {
            if (!tableExists(db, tableName)) return
            val cols = getExistingColumns(db, tableName)
            if (columnName !in cols) {
                db.execSQL("ALTER TABLE `$tableName` ADD COLUMN `$columnName` $definition")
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
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                    .build()
                    .also { instance = it }
            }
        }

        suspend fun seedDefaultDecemberMonth(dao: BudgetDao): Long {
            val monthId = dao.insertMonth(
                MonthEntity(
                    title = DEFAULT_MONTH_TITLE,
                    monthlyIncome = DEFAULT_MONTHLY_INCOME,
                    extraIncentives = null,
                    yearMonth = DEFAULT_YEAR_MONTH,
                    salaryReceived = true
                )
            )

            // 1. الأقساط والبطاقة الائتمانية (Blue)
            val cat1 = dao.insertCategory(
                CategoryEntity(
                    monthId = monthId,
                    name = "الأقساط والبطاقة الائتمانية",
                    colorHex = CategoryBlueHex,
                    sortOrder = 0,
                    isExpanded = true
                )
            )
            dao.insertSubItem(
                SubItemEntity(
                    categoryId = cat1,
                    name = "قسط فيزا المشتريات (فواتير وتأمينات)",
                    amount = 10352.0,
                    maxSlider = 20000.0,
                    sortOrder = 0,
                    isRecurring = true,
                    dueDayOfMonth = 20,
                    seriesId = "seed_visa_cycle"
                )
            )
            dao.insertSubItem(
                SubItemEntity(
                    categoryId = cat1,
                    name = "قسط مدارس فوري (1 يناير)",
                    amount = 556.0,
                    maxSlider = 5000.0,
                    sortOrder = 1,
                    dueDayOfMonth = 1
                )
            )

            // 2. الالتزامات العائلية الثابتة (Emerald/Green)
            val cat2 = dao.insertCategory(
                CategoryEntity(
                    monthId = monthId,
                    name = "الالتزامات العائلية الثابتة",
                    colorHex = CategoryGreenHex,
                    sortOrder = 1,
                    isExpanded = true
                )
            )
            dao.insertSubItem(
                SubItemEntity(
                    categoryId = cat2,
                    name = "مصروف الأولاد (آمن وزين)",
                    amount = 5000.0,
                    maxSlider = 15000.0,
                    sortOrder = 0,
                    isRecurring = true,
                    seriesId = "seed_kids_allowance"
                )
            )
            dao.insertSubItem(
                SubItemEntity(
                    categoryId = cat2,
                    name = "مصروف البيت (مريم والتوأم)",
                    amount = 6000.0,
                    maxSlider = 15000.0,
                    sortOrder = 1,
                    isRecurring = true,
                    seriesId = "seed_home_allowance"
                )
            )

            // 3. مأمورية العريش والفواتير والشقة (Amber/Gold)
            val cat3 = dao.insertCategory(
                CategoryEntity(
                    monthId = monthId,
                    name = "مأمورية العريش والفواتير والشقة",
                    colorHex = CategoryAmberHex,
                    sortOrder = 2,
                    isExpanded = false
                )
            )
            dao.insertSubItem(SubItemEntity(categoryId = cat3, name = "سفر ومواصلات العريش", amount = 1200.0, maxSlider = 5000.0, sortOrder = 0))
            dao.insertSubItem(SubItemEntity(categoryId = cat3, name = "أكل وإعاشة العريش", amount = 2000.0, maxSlider = 6000.0, sortOrder = 1))
            dao.insertSubItem(SubItemEntity(categoryId = cat3, name = "مصاريف الشقة (شهر 1 و2)", amount = 530.0, maxSlider = 3000.0, sortOrder = 2))
            dao.insertSubItem(SubItemEntity(categoryId = cat3, name = "أرضي المنصورة (ربع سنوي)", amount = 136.0, maxSlider = 1000.0, sortOrder = 3))
            dao.insertSubItem(
                SubItemEntity(
                    categoryId = cat3,
                    name = "صدقة خير",
                    amount = 200.0,
                    maxSlider = 3000.0,
                    sortOrder = 4,
                    isRecurring = true,
                    seriesId = "seed_charity"
                )
            )

            // 4. ملابس شتوية وصيانة سيارة (Coral/Red)
            val cat4 = dao.insertCategory(
                CategoryEntity(
                    monthId = monthId,
                    name = "ملابس شتوية وصيانة سيارة",
                    colorHex = CategoryCoralHex,
                    sortOrder = 3,
                    isExpanded = false
                )
            )
            dao.insertSubItem(SubItemEntity(categoryId = cat4, name = "ملابس شتوية وترزي", amount = 1000.0, maxSlider = 5000.0, sortOrder = 0))
            dao.insertSubItem(SubItemEntity(categoryId = cat4, name = "تصليح كمبروسر السيارة", amount = 400.0, maxSlider = 5000.0, sortOrder = 1))

            return monthId
        }
    }
}
