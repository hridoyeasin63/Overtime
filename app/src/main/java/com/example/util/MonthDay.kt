package com.example.util

data class MonthDay(
    val dateString: String,
    val dayOfMonth: Int,
    val dayOfWeek: Int,
    val dayNameBengali: String,
    val isHoliday: Boolean = false,
    val isAbsent: Boolean = false
)
