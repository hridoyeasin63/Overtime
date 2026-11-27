package com.example.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface UserMonthSettingsDao {
    @Query("SELECT * FROM user_month_settings WHERE userId = :userId AND monthKey = :monthKey LIMIT 1")
    fun getSettings(userId: String, monthKey: String): Flow<UserMonthSettings?>

    @Query("SELECT * FROM user_month_settings WHERE userId = :userId")
    fun getAllSettingsForUserFlow(userId: String): Flow<List<UserMonthSettings>>

    @Query("SELECT * FROM user_month_settings")
    suspend fun getAllSettingsList(): List<UserMonthSettings>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSettings(settings: UserMonthSettings)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllSettings(settings: List<UserMonthSettings>)

    @Query("DELETE FROM user_month_settings WHERE userId = :userId")
    suspend fun clearUserSettings(userId: String)
}
