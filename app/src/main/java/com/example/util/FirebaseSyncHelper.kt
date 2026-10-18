package com.example.util

import android.content.Context
import com.example.data.AppDatabase
import com.example.data.OTEntry
import com.example.data.UserMonthSettings
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await

object FirebaseSyncHelper {
    private val db by lazy { FirebaseFirestore.getInstance() }

    fun uploadSettings(userId: String, settings: UserMonthSettings) {
        try {
            val data = hashMapOf<String, Any>(
                "userId" to userId,
                "monthKey" to settings.monthKey,
                "salary" to settings.salary,
                "bonus" to settings.bonus,
                "advance" to settings.advance,
                "useAutomatedOtRate" to settings.useAutomatedOtRate,
                "customOtRate" to settings.customOtRate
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
                "notes" to entry.notes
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
                val bonus = doc.getDouble("bonus") ?: 0.0
                val advance = doc.getDouble("advance") ?: 0.0
                val useAutomatedOtRate = doc.getBoolean("useAutomatedOtRate") ?: true
                val customOtRate = doc.getDouble("customOtRate") ?: 0.0

                val setting = UserMonthSettings(
                    userId = userId,
                    monthKey = monthKey,
                    salary = salary,
                    bonus = bonus,
                    advance = advance,
                    useAutomatedOtRate = useAutomatedOtRate,
                    customOtRate = customOtRate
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

                val entry = OTEntry(
                    userId = userId,
                    dateString = dateString,
                    otHour = finalOtHour,
                    isHoliday = isHoliday,
                    isAbsent = isAbsent,
                    notes = notes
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
