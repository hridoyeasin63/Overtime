package com.example.util

import android.content.Context
import com.example.data.AppDatabase
import com.example.data.OTEntry
import com.example.data.UserMonthSettings
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await
import java.util.Calendar

object FirebaseSyncHelper {
    private val db by lazy { FirebaseFirestore.getInstance() }

    fun uploadSettings(userId: String, settings: UserMonthSettings) {
        try {
            val data = hashMapOf<String, Any>(
                "userId" to userId,
                "monthKey" to settings.monthKey,
                "salary" to settings.salary,
                "basic" to settings.basic,
                "isBasicExplicitlySet" to settings.isBasicExplicitlySet,
                "bonus" to settings.bonus,
                "advance" to settings.advance,
                "useAutomatedOtRate" to settings.useAutomatedOtRate,
                "customOtRate" to settings.customOtRate,
                "isOtRateExplicitlySet" to settings.isOtRateExplicitlySet,
                "isOtRateModeExplicitlySet" to settings.isOtRateModeExplicitlySet,
                "otRateFormula" to settings.otRateFormula,
                "isSalaryExplicitlySet" to settings.isSalaryExplicitlySet,
                "isBonusExplicitlySet" to settings.isBonusExplicitlySet,
                "isFormulaExplicitlySet" to settings.isFormulaExplicitlySet,
                "showAbsentDeduction" to settings.showAbsentDeduction,
                "showAdvance" to settings.showAdvance,
                "showOtSalary" to settings.showOtSalary,
                "showNightBill" to settings.showNightBill,
                "isDisplaySettingsExplicitlySet" to settings.isDisplaySettingsExplicitlySet,
                "offDayOfWeek" to settings.offDayOfWeek,
                "isOffDayExplicitlySet" to settings.isOffDayExplicitlySet,
                "customizeNightBill" to settings.customizeNightBill,
                "isCustomizeNightBillExplicitlySet" to settings.isCustomizeNightBillExplicitlySet,
                "customizeNastaBill" to settings.customizeNastaBill,
                "isCustomizeNastaBillExplicitlySet" to settings.isCustomizeNastaBillExplicitlySet,
                "useAutomatedAbsentDeduction" to settings.useAutomatedAbsentDeduction,
                "customPerDayDeduction" to settings.customPerDayDeduction,
                "isAbsentDeductionExplicitlySet" to settings.isAbsentDeductionExplicitlySet
            )
            db.collection("users")
                .document(userId)
                .collection("settings")
                .document(settings.monthKey)
                .set(data, SetOptions.merge())
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun uploadOTEntry(userId: String, entry: OTEntry) {
        try {
            val status = when {
                entry.isAbsent -> "absent"
                entry.isHoliday -> "holiday"
                else -> "work"
            }
            val data = hashMapOf<String, Any>(
                "userId" to userId,
                "dateString" to entry.dateString,
                "otHour" to if (entry.isAbsent || entry.isHoliday) 0.0 else entry.otHour,
                // Persist both camelCase and JavaBean property names to guarantee cross-compatibility
                "isHoliday" to entry.isHoliday,
                "holiday" to entry.isHoliday,
                "isAbsent" to entry.isAbsent,
                "absent" to entry.isAbsent,
                "status" to status,
                "notes" to entry.notes,
                "nightBill" to if (entry.isAbsent || entry.isHoliday) 0.0 else entry.nightBill,
                "nastaBill" to if (entry.isAbsent || entry.isHoliday) 0.0 else entry.nastaBill
            )
            db.collection("users")
                .document(userId)
                .collection("entries")
                .document(entry.dateString)
                .set(data, SetOptions.merge())
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun deleteOTEntry(userId: String, dateString: String) {
        try {
            db.collection("users")
                .document(userId)
                .collection("entries")
                .document(dateString)
                .delete()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun syncAll(context: Context, userId: String, onProgress: (String) -> Unit) {
        try {
            onProgress("ডাটাবেজ প্রস্তুত করা হচ্ছে...")
            val localDb = AppDatabase.getDatabase(context)

            // 1. Upload local data to cloud FIRST so newly entered local absent/holiday entries are backed up
            onProgress("লোকাল ডাটা ক্লাউডে ব্যাকআপ নেওয়া হচ্ছে...")
            val initialLocalEntries = localDb.otEntryDao().getAllEntriesList().filter { it.userId == userId }
            for (entry in initialLocalEntries) {
                uploadOTEntry(userId, entry)
            }

            val initialLocalSettings = localDb.userMonthSettingsDao().getAllSettingsList().filter { it.userId == userId }
            for (setting in initialLocalSettings) {
                uploadSettings(userId, setting)
            }

            val existingLocalMap = initialLocalEntries.associateBy { it.dateString }

            // 2. Download settings from cloud
            onProgress("ক্লাউড থেকে সেটিংস সিঙ্ক হচ্ছে...")
            val cloudSettingsSnapshot = db.collection("users")
                .document(userId)
                .collection("settings")
                .get()
                .await()

            for (doc in cloudSettingsSnapshot.documents) {
                val monthKey = doc.getString("monthKey") ?: doc.id
                val salary = doc.getDouble("salary") ?: 0.0
                val basic = doc.getDouble("basic") ?: 0.0
                val isBasicExplicitlySet = doc.getBoolean("isBasicExplicitlySet") ?: (basic > 0.0)
                val bonus = doc.getDouble("bonus") ?: 0.0
                val advance = doc.getDouble("advance") ?: 0.0
                val customOtRate = doc.getDouble("customOtRate") ?: 0.0
                val cloudUseAutomated = doc.getBoolean("useAutomatedOtRate") ?: true
                val isOtRateExplicitlySet = doc.getBoolean("isOtRateExplicitlySet")
                    ?: (!cloudUseAutomated && customOtRate > 0.0)
                val isOtRateModeExplicitlySet = doc.getBoolean("isOtRateModeExplicitlySet")
                    ?: isOtRateExplicitlySet
                val effectiveUseAutomatedOt = if (isOtRateModeExplicitlySet) {
                    cloudUseAutomated
                } else {
                    !isOtRateExplicitlySet
                }
                val rawFormula = doc.getString("otRateFormula")?.trim()
                val isFormulaExplicitlySet = doc.getBoolean("isFormulaExplicitlySet")
                    ?: (!rawFormula.isNullOrBlank() &&
                        rawFormula != UserMonthSettings.DEFAULT_OT_RATE_FORMULA &&
                        rawFormula != UserMonthSettings.LEGACY_DEFAULT_OT_RATE_FORMULA)
                val otRateFormula = when {
                    rawFormula.isNullOrBlank() -> UserMonthSettings.DEFAULT_OT_RATE_FORMULA
                    !isFormulaExplicitlySet && rawFormula == UserMonthSettings.LEGACY_DEFAULT_OT_RATE_FORMULA -> UserMonthSettings.DEFAULT_OT_RATE_FORMULA
                    else -> rawFormula
                }
                val isSalaryExplicitlySet = doc.getBoolean("isSalaryExplicitlySet") ?: (salary > 0.0)
                val isBonusExplicitlySet = doc.getBoolean("isBonusExplicitlySet") ?: (bonus > 0.0)
                val showAbsentDeduction = doc.getBoolean("showAbsentDeduction") ?: true
                val showAdvance = doc.getBoolean("showAdvance") ?: true
                val showOtSalary = doc.getBoolean("showOtSalary") ?: true
                val showNightBill = doc.getBoolean("showNightBill") ?: true
                val isDisplaySettingsExplicitlySet = doc.getBoolean("isDisplaySettingsExplicitlySet")
                    ?: (!showAbsentDeduction || !showAdvance || !showOtSalary || !showNightBill)
                val offDayOfWeek = (doc.getLong("offDayOfWeek")?.toInt())
                    ?.takeIf { it in Calendar.SUNDAY..Calendar.SATURDAY }
                    ?: Calendar.FRIDAY
                val isOffDayExplicitlySet = doc.getBoolean("isOffDayExplicitlySet")
                    ?: (offDayOfWeek != Calendar.FRIDAY)
                val isCustomizeNightBillExplicitlySet = doc.getBoolean("isCustomizeNightBillExplicitlySet") ?: false
                val customizeNightBill = if (isCustomizeNightBillExplicitlySet) {
                    doc.getBoolean("customizeNightBill") ?: true
                } else {
                    true
                }
                val customizeNastaBill = doc.getBoolean("customizeNastaBill") ?: false
                val isCustomizeNastaBillExplicitlySet = doc.getBoolean("isCustomizeNastaBillExplicitlySet")
                    ?: customizeNastaBill
                val useAutomatedAbsentDeduction = doc.getBoolean("useAutomatedAbsentDeduction") ?: true
                val customPerDayDeduction = doc.getDouble("customPerDayDeduction") ?: 0.0
                val isAbsentDeductionExplicitlySet = doc.getBoolean("isAbsentDeductionExplicitlySet")
                    ?: (!useAutomatedAbsentDeduction || customPerDayDeduction > 0.0)

                val setting = UserMonthSettings(
                    userId = userId,
                    monthKey = monthKey,
                    salary = salary,
                    basic = basic,
                    isBasicExplicitlySet = isBasicExplicitlySet,
                    bonus = bonus,
                    advance = advance,
                    useAutomatedOtRate = effectiveUseAutomatedOt,
                    customOtRate = customOtRate,
                    isOtRateExplicitlySet = isOtRateExplicitlySet,
                    isOtRateModeExplicitlySet = isOtRateModeExplicitlySet,
                    otRateFormula = otRateFormula,
                    isSalaryExplicitlySet = isSalaryExplicitlySet,
                    isBonusExplicitlySet = isBonusExplicitlySet,
                    isFormulaExplicitlySet = isFormulaExplicitlySet,
                    showAbsentDeduction = showAbsentDeduction,
                    showAdvance = showAdvance,
                    showOtSalary = showOtSalary,
                    showNightBill = showNightBill,
                    isDisplaySettingsExplicitlySet = isDisplaySettingsExplicitlySet,
                    offDayOfWeek = offDayOfWeek,
                    isOffDayExplicitlySet = isOffDayExplicitlySet,
                    customizeNightBill = customizeNightBill,
                    isCustomizeNightBillExplicitlySet = isCustomizeNightBillExplicitlySet,
                    customizeNastaBill = customizeNastaBill,
                    isCustomizeNastaBillExplicitlySet = isCustomizeNastaBillExplicitlySet,
                    useAutomatedAbsentDeduction = useAutomatedAbsentDeduction,
                    customPerDayDeduction = customPerDayDeduction,
                    isAbsentDeductionExplicitlySet = isAbsentDeductionExplicitlySet
                )
                localDb.userMonthSettingsDao().insertSettings(setting)
            }

            // 3. Download entries from cloud
            onProgress("ক্লাউড থেকে ওটি ডাটা সিঙ্ক হচ্ছে...")
            val cloudEntriesSnapshot = db.collection("users")
                .document(userId)
                .collection("entries")
                .get()
                .await()

            for (doc in cloudEntriesSnapshot.documents) {
                val dateString = doc.getString("dateString") ?: doc.id
                val otHour = doc.getDouble("otHour") ?: 0.0
                val status = doc.getString("status") ?: ""

                // Check isHoliday, holiday, or status field
                val cloudHoliday = doc.getBoolean("isHoliday")
                    ?: doc.getBoolean("holiday")
                    ?: (status.equals("holiday", ignoreCase = true))
                    ?: false

                // Check isAbsent, absent, or status field
                val cloudAbsent = doc.getBoolean("isAbsent")
                    ?: doc.getBoolean("absent")
                    ?: (status.equals("absent", ignoreCase = true))
                    ?: false

                val existingLocal = existingLocalMap[dateString]

                // Guard: if cloud document was saved under the old bug with otHour=0 and missing boolean flags,
                // do not overwrite if the local device already has the correct isHoliday or isAbsent state
                val isHoliday = when {
                    cloudHoliday -> true
                    cloudAbsent -> false
                    existingLocal != null && existingLocal.isHoliday && otHour == 0.0 -> true
                    else -> false
                }

                val isAbsent = when {
                    cloudAbsent -> true
                    cloudHoliday -> false
                    existingLocal != null && existingLocal.isAbsent && otHour == 0.0 -> true
                    else -> false
                }

                val finalOtHour = if (isHoliday || isAbsent) 0.0 else otHour
                val notes = doc.getString("notes") ?: (existingLocal?.notes ?: "")
                val cloudNightBill = doc.getDouble("nightBill") ?: (existingLocal?.nightBill ?: 0.0)
                val finalNightBill = if (isHoliday || isAbsent || cloudNightBill < 0.0) 0.0 else cloudNightBill
                val cloudNastaBill = doc.getDouble("nastaBill") ?: (existingLocal?.nastaBill ?: 0.0)
                val finalNastaBill = if (isHoliday || isAbsent || cloudNastaBill < 0.0) 0.0 else cloudNastaBill

                val entry = OTEntry(
                    userId = userId,
                    dateString = dateString,
                    otHour = finalOtHour,
                    isHoliday = isHoliday,
                    isAbsent = isAbsent,
                    notes = notes,
                    nightBill = finalNightBill,
                    nastaBill = finalNastaBill
                )
                localDb.otEntryDao().insertEntry(entry)

                // If cloud document lacked the proper boolean flags, heal it in the cloud now
                if ((isHoliday && !cloudHoliday) || (isAbsent && !cloudAbsent)) {
                    uploadOTEntry(userId, entry)
                }
            }

            onProgress("সিঙ্ক সম্পন্ন হয়েছে!")
        } catch (e: Exception) {
            e.printStackTrace()
            onProgress("সিঙ্ক ত্রুটি: ${e.localizedMessage}")
        }
    }
}
