package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.ui.theme.CategoryAmberHex
import com.example.ui.theme.CategoryBlueHex
import com.example.ui.theme.CategoryCoralHex
import com.example.ui.theme.CategoryGreenHex

@Database(
    entities = [
        MonthEntity::class,
        CategoryEntity::class,
        SubItemEntity::class,
        ChatMessageEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AsserWalletDatabase : RoomDatabase() {
    abstract fun budgetDao(): BudgetDao

    companion object {
        const val DATABASE_NAME = "asser_wallet_local.db"
        const val DEFAULT_MONTH_TITLE = "ديسمبر 2026 (حتى 20 يناير 2027)"
        const val DEFAULT_MONTHLY_INCOME = 20200.0

        @Volatile
        private var instance: AsserWalletDatabase? = null

        fun getInstance(context: Context): AsserWalletDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AsserWalletDatabase::class.java,
                    DATABASE_NAME
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }

        suspend fun seedDefaultDecemberMonth(dao: BudgetDao): Long {
            val monthId = dao.insertMonth(
                MonthEntity(
                    title = DEFAULT_MONTH_TITLE,
                    monthlyIncome = DEFAULT_MONTHLY_INCOME,
                    extraIncentives = null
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
            dao.insertSubItem(SubItemEntity(categoryId = cat1, name = "قسط فيزا المشتريات (فواتير وتأمينات)", amount = 10352.0, maxSlider = 20000.0, sortOrder = 0))
            dao.insertSubItem(SubItemEntity(categoryId = cat1, name = "قسط مدارس فوري (1 يناير)", amount = 556.0, maxSlider = 5000.0, sortOrder = 1))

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
            dao.insertSubItem(SubItemEntity(categoryId = cat2, name = "مصروف الأولاد (آمن وزين)", amount = 5000.0, maxSlider = 15000.0, sortOrder = 0))
            dao.insertSubItem(SubItemEntity(categoryId = cat2, name = "مصروف البيت (مريم والتوأم)", amount = 6000.0, maxSlider = 15000.0, sortOrder = 1))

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
            dao.insertSubItem(SubItemEntity(categoryId = cat3, name = "صدقة خير", amount = 200.0, maxSlider = 3000.0, sortOrder = 4))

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
