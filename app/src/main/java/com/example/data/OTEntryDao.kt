package com.example.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface OTEntryDao {
    @Query("SELECT * FROM ot_entries WHERE userId = :userId AND dateString LIKE :monthPattern ORDER BY dateString ASC")
    fun getEntriesForMonth(userId: String, monthPattern: String): Flow<List<OTEntry>>

    @Query("SELECT * FROM ot_entries WHERE userId = :userId ORDER BY dateString ASC")
    fun getAllEntries(userId: String): Flow<List<OTEntry>>

    @Query("SELECT * FROM ot_entries WHERE userId = :userId AND dateString = :dateString LIMIT 1")
    suspend fun getEntryByDate(userId: String, dateString: String): OTEntry?

    @Query("SELECT * FROM ot_entries")
    suspend fun getAllEntriesList(): List<OTEntry>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntry(entry: OTEntry)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllEntries(entries: List<OTEntry>)

    @Query("DELETE FROM ot_entries WHERE userId = :userId AND dateString = :dateString")
    suspend fun deleteEntry(userId: String, dateString: String)

    @Query("DELETE FROM ot_entries WHERE userId = :userId")
    suspend fun clearUserEntries(userId: String)
}
