package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.google.firebase.firestore.PropertyName
import com.squareup.moshi.JsonClass
import java.util.Calendar

@Entity(tableName = "user_month_settings", primaryKeys = ["userId", "monthKey"])
@JsonClass(generateAdapter = true)
data class UserMonthSettings(
    val userId: String,
    val monthKey: String,
    val salary: Double = 0.0,
    val bonus: Double = 0.0,
    val advance: Double = 0.0,
    @get:PropertyName("useAutomatedOtRate")
    val useAutomatedOtRate: Boolean = false,
    val customOtRate: Double = 0.0,
    @get:PropertyName("isOtRateExplicitlySet")
    val isOtRateExplicitlySet: Boolean = false,
    val otRateFormula: String = DEFAULT_OT_RATE_FORMULA,
    @get:PropertyName("isSalaryExplicitlySet")
    val isSalaryExplicitlySet: Boolean = false,
    @get:PropertyName("isBonusExplicitlySet")
    val isBonusExplicitlySet: Boolean = false,
    @get:PropertyName("isFormulaExplicitlySet")
    val isFormulaExplicitlySet: Boolean = false,
    val showAbsentDeduction: Boolean = true,
    val showAdvance: Boolean = true,
    val showOtSalary: Boolean = true,
    val showNightBill: Boolean = true,
    @get:PropertyName("isDisplaySettingsExplicitlySet")
    val isDisplaySettingsExplicitlySet: Boolean = false,
    val offDayOfWeek: Int = Calendar.FRIDAY,
    @get:PropertyName("isOffDayExplicitlySet")
    val isOffDayExplicitlySet: Boolean = false,
    val customizeNightBill: Boolean = true,
    @get:PropertyName("isCustomizeNightBillExplicitlySet")
    val isCustomizeNightBillExplicitlySet: Boolean = false,
    val customizeNastaBill: Boolean = false,
    @get:PropertyName("isCustomizeNastaBillExplicitlySet")
    val isCustomizeNastaBillExplicitlySet: Boolean = false
) {
    companion object {
        const val DEFAULT_OT_RATE_FORMULA = "(Salary - 2450) / 156"
    }
}
