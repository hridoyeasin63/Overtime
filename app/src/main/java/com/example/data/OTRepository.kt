package com.example.data

import kotlinx.coroutines.flow.Flow
import java.util.Locale

class OTRepository(
    private val otEntryDao: OTEntryDao,
    private val userMonthSettingsDao: UserMonthSettingsDao
) {
    fun getEntriesForMonth(userId: String, year: Int, month: Int): Flow<List<OTEntry>> {
        val pattern = String.format(Locale.US, "%04d-%02d-%%", year, month)
        return otEntryDao.getEntriesForMonth(userId, pattern)
    }

    fun getEntriesForMonth(userId: String, monthPattern: String): Flow<List<OTEntry>> {
        return otEntryDao.getEntriesForMonth(userId, monthPattern)
    }

    fun getAllEntries(userId: String): Flow<List<OTEntry>> {
        return otEntryDao.getAllEntries(userId)
    }

    suspend fun insertEntry(entry: OTEntry) {
        otEntryDao.insertEntry(entry)
    }

    suspend fun deleteEntryByDate(userId: String, dateString: String) {
        otEntryDao.deleteEntry(userId, dateString)
    }

    fun getSettingsFlow(userId: String, monthKey: String): Flow<UserMonthSettings?> {
        return userMonthSettingsDao.getSettings(userId, monthKey)
    }

    fun getAllSettingsForUserFlow(userId: String): Flow<List<UserMonthSettings>> {
        return userMonthSettingsDao.getAllSettingsForUserFlow(userId)
    }

    fun getSettings(userId: String, monthKey: String): Flow<UserMonthSettings?> {
        return userMonthSettingsDao.getSettings(userId, monthKey)
    }

    suspend fun insertSettings(settings: UserMonthSettings) {
        userMonthSettingsDao.insertSettings(settings)
    }
}
