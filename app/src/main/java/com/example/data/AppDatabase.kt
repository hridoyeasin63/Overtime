package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [OTEntry::class, UserMonthSettings::class], version = 4, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun otEntryDao(): OTEntryDao
    abstract fun userMonthSettingsDao(): UserMonthSettingsDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN otRateFormula TEXT NOT NULL DEFAULT '(Salary - 2450) / 156'")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN isSalaryExplicitlySet INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN isFormulaExplicitlySet INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE user_month_settings SET isSalaryExplicitlySet = 1 WHERE salary > 0.0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN isBonusExplicitlySet INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE user_month_settings SET isBonusExplicitlySet = 1 WHERE bonus > 0.0")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN showAbsentDeduction INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN showAdvance INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN showOtSalary INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN showNightBill INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN isDisplaySettingsExplicitlySet INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "ot_manager_db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
