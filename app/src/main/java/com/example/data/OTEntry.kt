package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.google.firebase.firestore.PropertyName
import com.squareup.moshi.JsonClass

@Entity(tableName = "ot_entries", primaryKeys = ["userId", "dateString"])
@JsonClass(generateAdapter = true)
data class OTEntry(
    val userId: String,
    val dateString: String,
    val otHour: Double = 0.0,
    @get:PropertyName("isHoliday")
    val isHoliday: Boolean = false,
    @get:PropertyName("isAbsent")
    val isAbsent: Boolean = false,
    val notes: String = "",
    val nightBill: Double = 0.0,
    val nastaBill: Double = 0.0
)
