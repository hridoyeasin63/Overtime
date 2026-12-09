package com.example

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.util.ReminderHelper
import com.example.util.ReminderReceiver
import com.example.viewmodel.MainViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpdateCompatibilityAndMigrationTest {

    private lateinit var context: Context
    private val testDbName = "test_migration_ot_manager_db"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(testDbName)
        context.deleteDatabase("ot_manager_db")
    }

    @After
    fun tearDown() {
        context.deleteDatabase(testDbName)
        context.deleteDatabase("ot_manager_db")
    }

    @Test
    fun `application identity and incremented version metadata remain update-compatible`() {
        assertEquals("com.aistudio.overtime.hridoy", BuildConfig.APPLICATION_ID)
        assertEquals("com.aistudio.overtime.hridoy", context.packageName)
        assertTrue("versionCode must be incremented (> 1) for updates", BuildConfig.VERSION_CODE > 1)
        assertTrue("allowBackup must remain enabled", (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP) != 0)
    }

    @Test
    fun `room database migrates cleanly from version 1 to version 8 without losing any user data`() = runBlocking {
        // 1. Create and populate an authentic Version 1 SQLite database on disk
        val helper = object : SQLiteOpenHelper(context, testDbName, null, 1) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ot_entries` (
                        `userId` TEXT NOT NULL,
                        `dateString` TEXT NOT NULL,
                        `otHour` REAL NOT NULL,
                        `isHoliday` INTEGER NOT NULL,
                        `isAbsent` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        PRIMARY KEY(`userId`, `dateString`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_month_settings` (
                        `userId` TEXT NOT NULL,
                        `monthKey` TEXT NOT NULL,
                        `salary` REAL NOT NULL,
                        `bonus` REAL NOT NULL,
                        `advance` REAL NOT NULL,
                        `useAutomatedOtRate` INTEGER NOT NULL,
                        `customOtRate` REAL NOT NULL,
                        PRIMARY KEY(`userId`, `monthKey`)
                    )
                    """.trimIndent()
                )
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
        }

        helper.writableDatabase.use { sqlite ->
            sqlite.execSQL(
                "INSERT INTO ot_entries (userId, dateString, otHour, isHoliday, isAbsent, notes) VALUES ('user1', '2026-08-10', 4.5, 0, 0, 'Urgent shipment')"
            )
            sqlite.execSQL(
                "INSERT INTO ot_entries (userId, dateString, otHour, isHoliday, isAbsent, notes) VALUES ('google_abc123', '2026-08-11', 0.0, 0, 1, 'Sick leave')"
            )
            sqlite.execSQL(
                "INSERT INTO user_month_settings (userId, monthKey, salary, bonus, advance, useAutomatedOtRate, customOtRate) VALUES ('user1', '2026-8', 15000.0, 1000.0, 500.0, 0, 82.5)"
            )
        }
        helper.close()

        // 2. Open the existing file with Room at current version 8 and apply ALL_MIGRATIONS
        val migratedDb = Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            testDbName
        )
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()

        try {
            val user1Entries = migratedDb.otEntryDao().getAllEntriesList().filter { it.userId == "user1" }
            assertEquals(1, user1Entries.size)
            assertEquals("2026-08-10", user1Entries[0].dateString)
            assertEquals(4.5, user1Entries[0].otHour, 0.001)
            assertEquals("Urgent shipment", user1Entries[0].notes)
            assertEquals(0.0, user1Entries[0].nightBill, 0.001)
            assertEquals(0.0, user1Entries[0].nastaBill, 0.001)

            val googleEntry = migratedDb.otEntryDao().getEntryByDate("google_abc123", "2026-08-11")
            assertNotNull(googleEntry)
            assertTrue(googleEntry!!.isAbsent)
            assertEquals("Sick leave", googleEntry.notes)

            val settingsList = migratedDb.userMonthSettingsDao().getAllSettingsList()
            assertEquals(1, settingsList.size)
            val s = settingsList[0]
            assertEquals(15000.0, s.salary, 0.001)
            assertEquals(1000.0, s.bonus, 0.001)
            assertEquals(500.0, s.advance, 0.001)
            assertEquals(82.5, s.customOtRate, 0.001)
            assertTrue(s.isSalaryExplicitlySet)
            assertTrue(s.isBonusExplicitlySet)
            assertTrue(s.isOtRateExplicitlySet)
            assertFalse(s.useAutomatedOtRate)
            assertEquals(Calendar.FRIDAY, s.offDayOfWeek)
            assertFalse(s.customizeNightBill)
            assertFalse(s.customizeNastaBill)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun `room database migrates cleanly from version 6 and version 7 to version 8 preserving bills and custom settings`() = runBlocking {
        // Simulate Version 6 DB (has nightBill, offDayOfWeek, customizeNightBill)
        val helper = object : SQLiteOpenHelper(context, testDbName, null, 6) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ot_entries` (
                        `userId` TEXT NOT NULL,
                        `dateString` TEXT NOT NULL,
                        `otHour` REAL NOT NULL,
                        `isHoliday` INTEGER NOT NULL,
                        `isAbsent` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `nightBill` REAL NOT NULL DEFAULT 0.0,
                        PRIMARY KEY(`userId`, `dateString`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_month_settings` (
                        `userId` TEXT NOT NULL,
                        `monthKey` TEXT NOT NULL,
                        `salary` REAL NOT NULL,
                        `bonus` REAL NOT NULL,
                        `advance` REAL NOT NULL,
                        `useAutomatedOtRate` INTEGER NOT NULL,
                        `customOtRate` REAL NOT NULL,
                        `otRateFormula` TEXT NOT NULL DEFAULT '(Salary - 2450) / 156',
                        `isSalaryExplicitlySet` INTEGER NOT NULL DEFAULT 0,
                        `isBonusExplicitlySet` INTEGER NOT NULL DEFAULT 0,
                        `isFormulaExplicitlySet` INTEGER NOT NULL DEFAULT 0,
                        `showAbsentDeduction` INTEGER NOT NULL DEFAULT 1,
                        `showAdvance` INTEGER NOT NULL DEFAULT 1,
                        `showOtSalary` INTEGER NOT NULL DEFAULT 1,
                        `showNightBill` INTEGER NOT NULL DEFAULT 1,
                        `isDisplaySettingsExplicitlySet` INTEGER NOT NULL DEFAULT 0,
                        `offDayOfWeek` INTEGER NOT NULL DEFAULT 6,
                        `isOffDayExplicitlySet` INTEGER NOT NULL DEFAULT 0,
                        `customizeNightBill` INTEGER NOT NULL DEFAULT 1,
                        `isCustomizeNightBillExplicitlySet` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`userId`, `monthKey`)
                    )
                    """.trimIndent()
                )
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
        }

        helper.writableDatabase.use { sqlite ->
            sqlite.execSQL(
                "INSERT INTO ot_entries (userId, dateString, otHour, isHoliday, isAbsent, notes, nightBill) VALUES ('user1', '2026-09-15', 6.0, 0, 0, 'Night shift', 150.0)"
            )
            sqlite.execSQL(
                """
                INSERT INTO user_month_settings (
                    userId, monthKey, salary, bonus, advance, useAutomatedOtRate, customOtRate,
                    isSalaryExplicitlySet, isBonusExplicitlySet, offDayOfWeek, isOffDayExplicitlySet,
                    customizeNightBill, isCustomizeNightBillExplicitlySet
                ) VALUES ('user1', '2026-9', 18000.0, 1200.0, 300.0, 0, 95.0, 1, 1, 7, 1, 1, 1)
                """.trimIndent()
            )
        }
        helper.close()

        val migratedDb = Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            testDbName
        )
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()

        try {
            val entry = migratedDb.otEntryDao().getEntryByDate("user1", "2026-09-15")
            assertNotNull(entry)
            assertEquals(150.0, entry!!.nightBill, 0.001)
            assertEquals(0.0, entry.nastaBill, 0.001)

            val settings = migratedDb.userMonthSettingsDao().getAllSettingsList().single()
            assertEquals(18000.0, settings.salary, 0.001)
            assertEquals(0.0, settings.basic, 0.001)
            assertEquals(95.0, settings.customOtRate, 0.001)
            assertTrue(settings.isOtRateExplicitlySet)
            assertFalse(settings.useAutomatedOtRate)
            assertTrue(settings.isOtRateModeExplicitlySet)
            assertTrue(settings.useAutomatedAbsentDeduction)
            assertEquals(Calendar.SATURDAY, settings.offDayOfWeek)
            assertTrue(settings.customizeNightBill)
            assertFalse(settings.customizeNastaBill)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun `room database migrates cleanly from version 8 to version 9 preserving custom rates and defaulting unset to Basic formulas`() = runBlocking {
        val helper = object : SQLiteOpenHelper(context, testDbName, null, 8) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ot_entries` (
                        `userId` TEXT NOT NULL,
                        `dateString` TEXT NOT NULL,
                        `otHour` REAL NOT NULL,
                        `isHoliday` INTEGER NOT NULL,
                        `isAbsent` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `nightBill` REAL NOT NULL DEFAULT 0.0,
                        `nastaBill` REAL NOT NULL DEFAULT 0.0,
                        PRIMARY KEY(`userId`, `dateString`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_month_settings` (
                        `userId` TEXT NOT NULL,
                        `monthKey` TEXT NOT NULL,
                        `salary` REAL NOT NULL,
                        `bonus` REAL NOT NULL,
                        `advance` REAL NOT NULL,
                        `useAutomatedOtRate` INTEGER NOT NULL,
                        `customOtRate` REAL NOT NULL,
                        `otRateFormula` TEXT NOT NULL DEFAULT '(Salary - 2450) / 156',
                        `isSalaryExplicitlySet` INTEGER NOT NULL DEFAULT 0,
                        `isBonusExplicitlySet` INTEGER NOT NULL DEFAULT 0,
                        `isFormulaExplicitlySet` INTEGER NOT NULL DEFAULT 0,
                        `isOtRateExplicitlySet` INTEGER NOT NULL DEFAULT 0,
                        `showAbsentDeduction` INTEGER NOT NULL DEFAULT 1,
                        `showAdvance` INTEGER NOT NULL DEFAULT 1,
                        `showOtSalary` INTEGER NOT NULL DEFAULT 1,
                        `showNightBill` INTEGER NOT NULL DEFAULT 1,
                        `isDisplaySettingsExplicitlySet` INTEGER NOT NULL DEFAULT 0,
                        `offDayOfWeek` INTEGER NOT NULL DEFAULT 6,
                        `isOffDayExplicitlySet` INTEGER NOT NULL DEFAULT 0,
                        `customizeNightBill` INTEGER NOT NULL DEFAULT 1,
                        `isCustomizeNightBillExplicitlySet` INTEGER NOT NULL DEFAULT 0,
                        `customizeNastaBill` INTEGER NOT NULL DEFAULT 0,
                        `isCustomizeNastaBillExplicitlySet` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`userId`, `monthKey`)
                    )
                    """.trimIndent()
                )
            }

            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
        }

        helper.writableDatabase.use { sqlite ->
            // Explicit custom OT rate row
            sqlite.execSQL(
                """
                INSERT INTO user_month_settings (
                    userId, monthKey, salary, bonus, advance, useAutomatedOtRate, customOtRate,
                    otRateFormula, isSalaryExplicitlySet, isFormulaExplicitlySet, isOtRateExplicitlySet
                ) VALUES ('user1', '2026-10', 18000.0, 1000.0, 0.0, 0, 88.5, '(Salary - 2450) / 156', 1, 0, 1)
                """.trimIndent()
            )
            // Unset OT rate row
            sqlite.execSQL(
                """
                INSERT INTO user_month_settings (
                    userId, monthKey, salary, bonus, advance, useAutomatedOtRate, customOtRate,
                    otRateFormula, isSalaryExplicitlySet, isFormulaExplicitlySet, isOtRateExplicitlySet
                ) VALUES ('user1', '2026-11', 18000.0, 1000.0, 500.0, 0, 0.0, '(Salary - 2450) / 156', 0, 0, 0)
                """.trimIndent()
            )
        }
        helper.close()

        val migratedDb = Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            testDbName
        )
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()

        try {
            val all = migratedDb.userMonthSettingsDao().getAllSettingsList().associateBy { it.monthKey }
            val oct = all.getValue("2026-10")
            assertFalse(oct.useAutomatedOtRate)
            assertTrue(oct.isOtRateModeExplicitlySet)
            assertEquals(88.5, oct.customOtRate, 0.001)
            assertEquals("Basic / 104", oct.otRateFormula)
            assertTrue(oct.useAutomatedAbsentDeduction)

            val nov = all.getValue("2026-11")
            assertTrue(nov.useAutomatedOtRate)
            assertEquals("Basic / 104", nov.otRateFormula)
            assertTrue(nov.useAutomatedAbsentDeduction)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun `reminder preferences, shared prefs, profile image, and MY_PACKAGE_REPLACED survive update`() {
        // Seed preferences & local profile picture as they would exist prior to update
        val authPrefs = context.getSharedPreferences("google_auth_prefs", Context.MODE_PRIVATE)
        authPrefs.edit().putString("web_client_id", "custom-client-id").commit()

        ReminderHelper.saveActiveUser(context, "google_user_99")
        ReminderHelper.saveAndApplySettings(context, enabled = true, hour = 20, minute = 45)

        val profileFile = File(context.filesDir, "custom_profile.jpg")
        profileFile.writeText("fake-image-bytes")

        // Simulate OS delivering MY_PACKAGE_REPLACED after APK in-place update
        val receiver = ReminderReceiver()
        receiver.onReceive(context, Intent(Intent.ACTION_MY_PACKAGE_REPLACED))

        // Verify all user preferences and files remain completely intact
        assertEquals("custom-client-id", authPrefs.getString("web_client_id", null))
        assertEquals("google_user_99", ReminderHelper.getActiveUser(context))
        assertTrue(ReminderHelper.isEnabled(context))
        assertEquals(20, ReminderHelper.getHour(context))
        assertEquals(45, ReminderHelper.getMinute(context))
        assertTrue(profileFile.exists())

        profileFile.delete()
    }

    @Test
    fun `legacy json backup version 1 imports cleanly into version 9 schema`() = runBlocking {
        val legacyJson = """
            {
              "version": 1,
              "entries": [
                {
                  "userId": "user1",
                  "dateString": "2026-05-01",
                  "otHour": 4.0,
                  "isHoliday": false,
                  "isAbsent": false,
                  "notes": "Old backup"
                }
              ],
              "settings": [
                {
                  "userId": "user1",
                  "monthKey": "2026-5",
                  "salary": 14000.0,
                  "bonus": 800.0,
                  "advance": 200.0,
                  "useAutomatedOtRate": false,
                  "customOtRate": 75.0
                }
              ]
            }
        """.trimIndent()

        val vm = MainViewModel(ApplicationProvider.getApplicationContext())
        val restored = vm.importBackupJson(legacyJson)
        assertTrue(restored)

        val db = AppDatabase.getDatabase(context)
        val entry = db.otEntryDao().getEntryByDate("user1", "2026-05-01")
        assertNotNull(entry)
        assertEquals(4.0, entry!!.otHour, 0.001)
        assertEquals("Old backup", entry.notes)

        val settings = db.userMonthSettingsDao().getAllSettingsList().first { it.monthKey == "2026-5" }
        assertEquals(14000.0, settings.salary, 0.001)
        assertEquals(75.0, settings.customOtRate, 0.001)
        assertFalse(settings.useAutomatedOtRate)
        assertTrue(settings.isOtRateExplicitlySet)
        assertTrue(settings.useAutomatedAbsentDeduction)
        assertFalse(settings.customizeNightBill)
    }
}
