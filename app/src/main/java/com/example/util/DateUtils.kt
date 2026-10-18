package com.example.util

import java.util.Calendar
import java.util.Locale

object DateUtils {
    fun getTodayYear(): Int {
        return Calendar.getInstance().get(Calendar.YEAR)
    }

    fun getTodayMonth(): Int {
        return Calendar.getInstance().get(Calendar.MONTH) + 1
    }

    fun getTodayDayOfMonth(): Int {
        return Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
    }

    fun getCurrentDateString(): String {
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        return String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
    }

    fun getEnglishMonthName(month: Int): String {
        return when (month) {
            1 -> "Jan"
            2 -> "Feb"
            3 -> "Mar"
            4 -> "Apr"
            5 -> "May"
            6 -> "Jun"
            7 -> "Jul"
            8 -> "Aug"
            9 -> "Sep"
            10 -> "Oct"
            11 -> "Nov"
            12 -> "Dec"
            else -> ""
        }
    }

    fun getBengaliDayName(dayOfWeek: Int): String {
        return when (dayOfWeek) {
            Calendar.FRIDAY -> "শুক্রবার"
            Calendar.SATURDAY -> "শনিবার"
            Calendar.SUNDAY -> "রবিবার"
            Calendar.MONDAY -> "সোমবার"
            Calendar.TUESDAY -> "মঙ্গলবার"
            Calendar.WEDNESDAY -> "বুধবার"
            Calendar.THURSDAY -> "বৃহস্পতিবার"
            else -> ""
        }
    }

    fun getDaysInMonth(year: Int, month: Int): List<MonthDay> {
        val days = mutableListOf<MonthDay>()
        val cal = Calendar.getInstance()
        cal.set(Calendar.YEAR, year)
        cal.set(Calendar.MONTH, month - 1)
        cal.set(Calendar.DAY_OF_MONTH, 1)

        val maxDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH)

        for (d in 1..maxDays) {
            cal.set(Calendar.DAY_OF_MONTH, d)
            val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
            val dateStr = String.format(Locale.US, "%04d-%02d-%02d", year, month, d)
            val bengaliDay = getBengaliDayName(dayOfWeek)
            val isWeekend = dayOfWeek == Calendar.FRIDAY

            days.add(
                MonthDay(
                    dateString = dateStr,
                    dayOfMonth = d,
                    dayOfWeek = dayOfWeek,
                    dayNameBengali = bengaliDay,
                    isHoliday = isWeekend,
                    isAbsent = false
                )
            )
        }

        return days
    }
}
