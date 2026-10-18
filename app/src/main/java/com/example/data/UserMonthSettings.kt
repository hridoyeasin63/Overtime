package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.google.firebase.firestore.PropertyName
import com.squareup.moshi.JsonClass

@Entity(tableName = "user_month_settings", primaryKeys = ["userId", "monthKey"])
@JsonClass(generateAdapter = true)
data class UserMonthSettings(
    val userId: String,
    val monthKey: String,
    val salary: Double = 0.0,
    val bonus: Double = 0.0,
    val advance: Double = 0.0,
    @get:PropertyName("useAutomatedOtRate")
    val useAutomatedOtRate: Boolean = true,
    val customOtRate: Double = 0.0
)
