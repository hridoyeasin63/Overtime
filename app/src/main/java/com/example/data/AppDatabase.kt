package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [OTEntry::class, UserMonthSettings::class], version = 10, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun otEntryDao(): OTEntryDao
    abstract fun userMonthSettingsDao(): UserMonthSettingsDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN otRateFormula TEXT NOT NULL DEFAULT '(Salary - 2450) / 156'")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN isSalaryExplicitlySet INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN isFormulaExplicitlySet INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE user_month_settings SET isSalaryExplicitlySet = 1 WHERE salary > 0.0")
            }
        }

        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN isBonusExplicitlySet INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE user_month_settings SET isBonusExplicitlySet = 1 WHERE bonus > 0.0")
            }
        }

        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN showAbsentDeduction INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN showAdvance INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN showOtSalary INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN showNightBill INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN isDisplaySettingsExplicitlySet INTEGER NOT NULL DEFAULT 0")
            }
        }

        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ot_entries ADD COLUMN nightBill REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN offDayOfWeek INTEGER NOT NULL DEFAULT 6")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN isOffDayExplicitlySet INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN customizeNightBill INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN isCustomizeNightBillExplicitlySet INTEGER NOT NULL DEFAULT 0")
            }
        }

        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("UPDATE user_month_settings SET customizeNightBill = 1 WHERE isCustomizeNightBillExplicitlySet = 0")
            }
        }

        internal val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ot_entries ADD COLUMN nastaBill REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN customizeNastaBill INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN isCustomizeNastaBillExplicitlySet INTEGER NOT NULL DEFAULT 0")
            }
        }

        internal val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN isOtRateExplicitlySet INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE user_month_settings SET isOtRateExplicitlySet = 1 WHERE useAutomatedOtRate = 0 AND customOtRate > 0.0")
                db.execSQL("UPDATE user_month_settings SET useAutomatedOtRate = 0")
            }
        }

        internal val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN basic REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN isBasicExplicitlySet INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN isOtRateModeExplicitlySet INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN useAutomatedAbsentDeduction INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN customPerDayDeduction REAL NOT NULL DEFAULT 0.0")
                db.execSQL("ALTER TABLE user_month_settings ADD COLUMN isAbsentDeductionExplicitlySet INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE user_month_settings SET otRateFormula = 'Basic / 104' WHERE isFormulaExplicitlySet = 0 AND otRateFormula = '(Salary - 2450) / 156'")
                db.execSQL("UPDATE user_month_settings SET isOtRateModeExplicitlySet = 1, useAutomatedOtRate = 0 WHERE isOtRateExplicitlySet = 1")
                db.execSQL("UPDATE user_month_settings SET useAutomatedOtRate = 1 WHERE isOtRateExplicitlySet = 0 AND customOtRate <= 0.0")
            }
        }

        internal val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    UPDATE user_month_settings
                    SET customizeNightBill = 0
                    WHERE isCustomizeNightBillExplicitlySet = 0
                      AND NOT EXISTS (
                          SELECT 1 FROM ot_entries
                          WHERE ot_entries.userId = user_month_settings.userId
                            AND ot_entries.nightBill > 0.0
                      )
                    """.trimIndent()
                )
            }
        }

        internal val ALL_MIGRATIONS = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10
        )

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "ot_manager_db"
                )
                    .addMigrations(*ALL_MIGRATIONS)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
