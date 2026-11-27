package com.example.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppDatabase
import com.example.data.OTEntry
import com.example.data.OTRepository
import com.example.data.UserMonthSettings
import com.example.util.DateUtils
import com.example.util.FormulaEvaluator
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.util.Locale
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getDatabase(application)
    private val repository = OTRepository(db.otEntryDao(), db.userMonthSettingsDao())
    private val legacyDisplayDefaults: DisplayToggleDefaults = run {
        val prefs = application.getSharedPreferences("display_settings_prefs", Context.MODE_PRIVATE)
        DisplayToggleDefaults(
            showAbsentDeduction = prefs.getBoolean("pref_show_absent_deduction", true),
            showAdvance = prefs.getBoolean("pref_show_advance", true),
            showOtSalary = prefs.getBoolean("pref_show_ot_salary", true),
            showNightBill = prefs.getBoolean("pref_show_night_bill", true)
        )
    }

    // Multi-user Support ("user1", "user2", "user3")
    val activeUser = MutableStateFlow("user1")

    // Active Year, Month, and Day (for quick addition and selector controls)
    val currentYear = MutableStateFlow(DateUtils.getTodayYear())
    val currentMonth = MutableStateFlow(DateUtils.getTodayMonth())
    val currentDay = MutableStateFlow(DateUtils.getTodayDayOfMonth())

    // Option to include night bill in Extra Salary and Final Salary calculation (default true)
    val includeNightBill = MutableStateFlow(true)

    // Option to exclude advance deduction from calculations
    val excludeAdvance = MutableStateFlow(false)

    // Flow of current month setting key "yyyy-M"
    val monthKey: StateFlow<String> = combine(currentYear, currentMonth) { year, month ->
        "$year-$month"
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "${DateUtils.getTodayYear()}-${DateUtils.getTodayMonth()}")

    // Settings for user and month combined reactively (auto-filling salary, bonus, formula & display settings from previous months)
    val currentSettings: StateFlow<UserMonthSettings> = combine(activeUser, monthKey) { user, mKey ->
        Pair(user, mKey)
    }.flatMapLatest { (user, mKey) ->
        repository.getAllSettingsForUserFlow(user).map { allSettings ->
            resolveSettingsForMonth(user, mKey, allSettings, legacyDisplayDefaults)
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        UserMonthSettings("user1", "${DateUtils.getTodayYear()}-${DateUtils.getTodayMonth()}")
    )

    // Flow of items from DB for selected user, year & month
    val otEntries: StateFlow<List<OTEntry>> = combine(activeUser, currentYear, currentMonth) { user, year, month ->
        Triple(user, year, month)
    }.flatMapLatest { (user, year, month) ->
        repository.getEntriesForMonth(user, year, month)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Unified live salary and overtime computations
    val calculations: StateFlow<SalaryCalculations> = combine(
        otEntries,
        currentSettings,
        combine(includeNightBill, excludeAdvance) { night, adv -> Pair(night, adv) },
        currentYear,
        currentMonth
    ) { entries, settings, toggles, year, month ->
        val nightToggled = toggles.first
        val excludeAdv = toggles.second
        val entriesMap = entries.associateBy { it.dateString }
        val daysInMonth = DateUtils.getDaysInMonth(year, month)

        var totalOTVal = 0.0
        var totalGOTVal = 0.0
        var totalEOTVal = 0.0
        var absentCount = 0
        var halfNightCount = 0
        var fullNightCount = 0

        val todayString = DateUtils.getCurrentDateString()
        for (day in daysInMonth) {
            val entry = entriesMap[day.dateString]
            if (day.dateString > todayString && entry == null) {
                continue
            }
            val isWeekend = day.dayOfWeek == java.util.Calendar.FRIDAY
            val isHoliday = entry?.isHoliday == true || (entry == null && isWeekend)
            val isAbsent = entry?.isAbsent == true

            if (isAbsent) {
                absentCount++
            } else if (isHoliday && entry == null) {
                // Auto holiday, no OT hours
            } else if (entry != null) {
                if (entry.isHoliday) {
                    // Manual holiday
                } else {
                    val rawHours = entry.otHour
                    val absHours = kotlin.math.abs(rawHours)
                    totalOTVal += absHours

                    val isFriday = day.dayOfWeek == java.util.Calendar.FRIDAY
                    val isNegZero = java.lang.Double.compare(rawHours, -0.0) == 0
                    val normalMode = rawHours < 0.0 || isNegZero || (isFriday && rawHours == 0.0)

                    val isHolidayOvertime = isFriday && !normalMode

                    val (got, eot) = if (isHolidayOvertime) {
                        Pair(0.0, absHours)
                    } else {
                        if (absHours <= 2.0) {
                            Pair(absHours, 0.0)
                        } else {
                            Pair(2.0, absHours - 2.0)
                        }
                    }

                    totalGOTVal += got
                    totalEOTVal += eot

                    // Night Bill rules formula: 0.5 for regular OT=7 / Friday OT=15; 1.0 for regular OT>7 / Friday OT>15
                    if (isHolidayOvertime) {
                        if (absHours == 15.0) {
                            halfNightCount++
                        } else if (absHours > 15.0) {
                            fullNightCount++
                        }
                    } else {
                        if (absHours == 7.0) {
                            halfNightCount++
                        } else if (absHours > 7.0) {
                            fullNightCount++
                        }
                    }
                }
            }
        }

        val countNightVal = (halfNightCount * 0.5) + (fullNightCount * 1.0)

        val salary = settings.salary
        val rate = if (settings.useAutomatedOtRate) {
            FormulaEvaluator.evaluateOtRate(settings.otRateFormula, salary)
        } else {
            settings.customOtRate
        }

        val finalBonus = if (absentCount > 0) 0.0 else settings.bonus
        val totalWorkingDays = daysInMonth.size - absentCount

        val perDayDeductRaw = if (salary > 2450.0) {
            ((salary - 2450.0) / 1.5) / 30.0
        } else {
            0.0
        }
        val perDayDeductFormatted = try {
            String.format(Locale.US, "%.1f", perDayDeductRaw).toDouble()
        } catch (e: Exception) {
            perDayDeductRaw
        }

        val absentDeduction = perDayDeductFormatted * absentCount

        val otSalary = kotlin.math.round(totalOTVal * rate)
        val gotSalary = kotlin.math.round(totalGOTVal * rate)
        val eotSalary = kotlin.math.round(totalEOTVal * rate)
        val nightBillVal = countNightVal * 200.0
        val effectiveNightBill = if (nightToggled) nightBillVal else 0.0
        val extraSalary = eotSalary + effectiveNightBill

        val advanceDeducted = if (excludeAdv) 0.0 else settings.advance
        val payslip = (salary + finalBonus + gotSalary) - advanceDeducted - kotlin.math.round(absentDeduction)
        val finalSalary = payslip + extraSalary

        SalaryCalculations(
            totalOT = totalOTVal,
            totalGOT = totalGOTVal,
            totalEOT = totalEOTVal,
            totalOTHours = totalOTVal,
            otSalary = otSalary,
            gotSalary = gotSalary,
            eotSalary = eotSalary,
            extraSalary = extraSalary,
            nightBill = nightBillVal,
            countNight = countNightVal,
            halfNightCount = halfNightCount,
            fullNightCount = fullNightCount,
            absentCount = absentCount,
            perDayDeduction = perDayDeductFormatted,
            absentDeduction = absentDeduction,
            rate = rate,
            payslip = payslip,
            finalSalary = if (finalSalary < 0.0) 0.0 else finalSalary
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SalaryCalculations())

    // Switch User and preserve/get correct data
    fun selectUser(userId: String) {
        if (userId.isNotEmpty()) {
            activeUser.value = userId
            includeNightBill.value = true
            excludeAdvance.value = false
        }
    }

    private suspend fun getResolvedCurrentSettings(user: String, mKey: String): UserMonthSettings {
        val current = currentSettings.value
        if (current.userId == user && current.monthKey == mKey) {
            return current
        }
        val allSettings = repository.getAllSettingsForUserFlow(user).first()
        return resolveSettingsForMonth(user, mKey, allSettings, legacyDisplayDefaults)
    }

    fun updateDisplaySettings(
        showAbsentDeduction: Boolean,
        showAdvance: Boolean,
        showOtSalary: Boolean,
        showNightBill: Boolean
    ) {
        viewModelScope.launch {
            val user = activeUser.value
            val mKey = monthKey.value
            val cur = getResolvedCurrentSettings(user, mKey)
            val updated = cur.copy(
                showAbsentDeduction = showAbsentDeduction,
                showAdvance = showAdvance,
                showOtSalary = showOtSalary,
                showNightBill = showNightBill,
                isDisplaySettingsExplicitlySet = true
            )
            repository.insertSettings(updated)
            com.example.util.FirebaseSyncHelper.uploadSettings(user, updated)
        }
    }

    // Settings modifiers
    fun updateOtRateSettings(
        useAutomated: Boolean,
        customRate: Double,
        formula: String = currentSettings.value.otRateFormula
    ) {
        viewModelScope.launch {
            val user = activeUser.value
            val mKey = monthKey.value
            val cur = getResolvedCurrentSettings(user, mKey)
            val cleanFormula = formula.trim().ifBlank { UserMonthSettings.DEFAULT_OT_RATE_FORMULA }
            val markFormulaExplicit = cur.isFormulaExplicitlySet || cleanFormula != cur.otRateFormula
            val updated = cur.copy(
                useAutomatedOtRate = useAutomated,
                customOtRate = customRate,
                otRateFormula = cleanFormula,
                isFormulaExplicitlySet = markFormulaExplicit
            )
            repository.insertSettings(updated)
            com.example.util.FirebaseSyncHelper.uploadSettings(user, updated)
        }
    }

    fun updateUseAutomatedOtRate(enabled: Boolean) {
        viewModelScope.launch {
            val user = activeUser.value
            val mKey = monthKey.value
            val cur = getResolvedCurrentSettings(user, mKey)
            val updated = cur.copy(useAutomatedOtRate = enabled)
            repository.insertSettings(updated)
            com.example.util.FirebaseSyncHelper.uploadSettings(user, updated)
        }
    }

    fun updateCustomOtRate(newRate: Double) {
        viewModelScope.launch {
            val user = activeUser.value
            val mKey = monthKey.value
            val cur = getResolvedCurrentSettings(user, mKey)
            val updated = cur.copy(customOtRate = newRate)
            repository.insertSettings(updated)
            com.example.util.FirebaseSyncHelper.uploadSettings(user, updated)
        }
    }

    fun updateSalary(newSalary: Double) {
        viewModelScope.launch {
            val user = activeUser.value
            val mKey = monthKey.value
            val cur = getResolvedCurrentSettings(user, mKey)
            val updated = cur.copy(salary = newSalary, isSalaryExplicitlySet = true)
            repository.insertSettings(updated)
            com.example.util.FirebaseSyncHelper.uploadSettings(user, updated)
        }
    }

    fun updateBonus(newBonus: Double) {
        viewModelScope.launch {
            val user = activeUser.value
            val mKey = monthKey.value
            val cur = getResolvedCurrentSettings(user, mKey)
            val updated = cur.copy(bonus = newBonus, isBonusExplicitlySet = true)
            repository.insertSettings(updated)
            com.example.util.FirebaseSyncHelper.uploadSettings(user, updated)
        }
    }

    fun updateAdvance(newAdvance: Double) {
        viewModelScope.launch {
            val user = activeUser.value
            val mKey = monthKey.value
            val cur = getResolvedCurrentSettings(user, mKey)
            val updated = cur.copy(advance = newAdvance)
            repository.insertSettings(updated)
            com.example.util.FirebaseSyncHelper.uploadSettings(user, updated)
        }
    }

    fun toggleNightBill() {
        includeNightBill.value = !includeNightBill.value
    }

    fun toggleExcludeAdvance() {
        excludeAdvance.value = !excludeAdvance.value
    }

    // Save, update, or remove entries
    fun saveOTEntry(
        dateString: String,
        otHour: Double,
        isHoliday: Boolean,
        isAbsent: Boolean,
        notes: String = ""
    ) {
        viewModelScope.launch {
            val entry = OTEntry(
                userId = activeUser.value,
                dateString = dateString,
                otHour = otHour,
                isHoliday = isHoliday,
                isAbsent = isAbsent,
                notes = notes
            )
            repository.insertEntry(entry)
            com.example.util.FirebaseSyncHelper.uploadOTEntry(activeUser.value, entry)
        }
    }

    fun deleteOTEntry(dateString: String) {
        viewModelScope.launch {
            repository.deleteEntryByDate(activeUser.value, dateString)
            com.example.util.FirebaseSyncHelper.deleteOTEntry(activeUser.value, dateString)
        }
    }

    // Quick Day Progression & Addition flow
    fun addQuickOT(valStr: String) {
        viewModelScope.launch {
            val year = currentYear.value
            val month = currentMonth.value
            val day = currentDay.value
            val key = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

            when (valStr) {
                "000" -> {
                    saveOTEntry(key, 0.0, isHoliday = false, isAbsent = true)
                }
                "0000" -> {
                    saveOTEntry(key, 0.0, isHoliday = true, isAbsent = false)
                }
                else -> {
                    val num = valStr.toDoubleOrNull()
                    if (num != null && num in -24.0..24.0 && !(num > 0.0 && num < 1.0)) {
                        saveOTEntry(
                            dateString = key,
                            otHour = num,
                            isHoliday = false,
                            isAbsent = false
                        )
                    }
                }
            }

            // Progression logic (JS `nextDayOT()`)
            val daysInMonth = DateUtils.getDaysInMonth(year, month).size
            if (day < daysInMonth) {
                currentDay.value = day + 1
            } else {
                if (month < 12) {
                    currentMonth.value = month + 1
                    currentDay.value = 1
                } else {
                    currentMonth.value = 1
                    currentYear.value = year + 1
                    currentDay.value = 1
                }
            }
        }
    }

    suspend fun exportBackupJson(): String? {
        return try {
            val allEntries = db.otEntryDao().getAllEntriesList()
            val allSettings = db.userMonthSettingsDao().getAllSettingsList()
            val backup = DatabaseBackup(version = 4, entries = allEntries, settings = allSettings)
            val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
            val adapter = moshi.adapter(DatabaseBackup::class.java)
            adapter.toJson(backup)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun importBackupJson(jsonString: String): Boolean {
        return try {
            val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
            val adapter = moshi.adapter(DatabaseBackup::class.java)
            val backup = adapter.fromJson(jsonString) ?: return false
            if (backup.entries.isNotEmpty()) {
                db.otEntryDao().insertAllEntries(backup.entries)
                for (entry in backup.entries) {
                    if (entry.userId == activeUser.value) {
                        com.example.util.FirebaseSyncHelper.uploadOTEntry(activeUser.value, entry)
                    }
                }
            }
            if (backup.settings.isNotEmpty()) {
                val normalizedSettings = backup.settings.map { setting ->
                    val formula = setting.otRateFormula.ifBlank { UserMonthSettings.DEFAULT_OT_RATE_FORMULA }
                    val hasDisplayDiff = !setting.showAbsentDeduction || !setting.showAdvance || !setting.showOtSalary || !setting.showNightBill
                    when {
                        backup.version < 2 -> setting.copy(
                            otRateFormula = formula,
                            isSalaryExplicitlySet = setting.isSalaryExplicitlySet || setting.salary > 0.0,
                            isBonusExplicitlySet = setting.isBonusExplicitlySet || setting.bonus > 0.0,
                            isFormulaExplicitlySet = setting.isFormulaExplicitlySet || formula != UserMonthSettings.DEFAULT_OT_RATE_FORMULA,
                            isDisplaySettingsExplicitlySet = setting.isDisplaySettingsExplicitlySet || hasDisplayDiff
                        )
                        backup.version < 3 -> setting.copy(
                            otRateFormula = formula,
                            isBonusExplicitlySet = setting.isBonusExplicitlySet || setting.bonus > 0.0,
                            isDisplaySettingsExplicitlySet = setting.isDisplaySettingsExplicitlySet || hasDisplayDiff
                        )
                        backup.version < 4 -> setting.copy(
                            otRateFormula = formula,
                            isDisplaySettingsExplicitlySet = setting.isDisplaySettingsExplicitlySet || hasDisplayDiff
                        )
                        else -> setting.copy(otRateFormula = formula)
                    }
                }
                db.userMonthSettingsDao().insertAllSettings(normalizedSettings)
                for (setting in normalizedSettings) {
                    if (setting.userId == activeUser.value) {
                        com.example.util.FirebaseSyncHelper.uploadSettings(activeUser.value, setting)
                    }
                }
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    companion object {
        internal fun parseMonthOrder(monthKey: String): Int? {
            val parts = monthKey.split("-")
            if (parts.size != 2) return null
            val year = parts[0].toIntOrNull() ?: return null
            val month = parts[1].toIntOrNull() ?: return null
            if (month !in 1..12) return null
            return year * 12 + month
        }

        internal fun resolveSettingsForMonth(
            userId: String,
            monthKey: String,
            allSettings: List<UserMonthSettings>,
            fallbackDisplay: DisplayToggleDefaults = DisplayToggleDefaults()
        ): UserMonthSettings {
            val userSettings = allSettings.filter { it.userId == userId }
            val exact = userSettings.find { it.monthKey == monthKey }
            val targetOrder = parseMonthOrder(monthKey) ?: return (exact ?: UserMonthSettings(
                userId = userId,
                monthKey = monthKey,
                showAbsentDeduction = fallbackDisplay.showAbsentDeduction,
                showAdvance = fallbackDisplay.showAdvance,
                showOtSalary = fallbackDisplay.showOtSalary,
                showNightBill = fallbackDisplay.showNightBill
            ))

            val upToTarget = userSettings
                .mapNotNull { setting -> parseMonthOrder(setting.monthKey)?.let { order -> order to setting } }
                .filter { (order, _) -> order <= targetOrder }
                .sortedBy { (order, _) -> order }
                .map { (_, setting) -> setting }

            val (resolvedSalary, salaryExplicit) = if (exact != null && exact.isSalaryExplicitlySet) {
                exact.salary to true
            } else {
                val inheritedSalary = upToTarget.lastOrNull { it.isSalaryExplicitlySet }?.salary
                    ?: upToTarget.lastOrNull { it.salary > 0.0 }?.salary
                (inheritedSalary ?: (exact?.salary ?: 0.0)) to false
            }

            val (resolvedBonus, bonusExplicit) = if (exact != null && exact.isBonusExplicitlySet) {
                exact.bonus to true
            } else {
                val inheritedBonus = upToTarget.lastOrNull { it.isBonusExplicitlySet }?.bonus
                    ?: upToTarget.lastOrNull { it.bonus > 0.0 }?.bonus
                (inheritedBonus ?: (exact?.bonus ?: 0.0)) to false
            }

            val (resolvedFormula, formulaExplicit) = if (exact != null && exact.isFormulaExplicitlySet) {
                exact.otRateFormula.ifBlank { UserMonthSettings.DEFAULT_OT_RATE_FORMULA } to true
            } else {
                val inheritedFormula = upToTarget.lastOrNull { it.isFormulaExplicitlySet }?.otRateFormula
                    ?: upToTarget.lastOrNull {
                        it.otRateFormula.isNotBlank() && it.otRateFormula != UserMonthSettings.DEFAULT_OT_RATE_FORMULA
                    }?.otRateFormula
                val finalFormula = (inheritedFormula ?: exact?.otRateFormula)
                    ?.takeIf { it.isNotBlank() }
                    ?: UserMonthSettings.DEFAULT_OT_RATE_FORMULA
                finalFormula to false
            }

            val (resolvedDisplay, displayExplicit) = if (exact != null && exact.isDisplaySettingsExplicitlySet) {
                DisplayToggleDefaults(
                    showAbsentDeduction = exact.showAbsentDeduction,
                    showAdvance = exact.showAdvance,
                    showOtSalary = exact.showOtSalary,
                    showNightBill = exact.showNightBill
                ) to true
            } else {
                val inheritedDisplaySetting = upToTarget.lastOrNull { it.isDisplaySettingsExplicitlySet }
                    ?: upToTarget.lastOrNull {
                        !it.showAbsentDeduction || !it.showAdvance || !it.showOtSalary || !it.showNightBill
                    }
                val toggles = if (inheritedDisplaySetting != null) {
                    DisplayToggleDefaults(
                        showAbsentDeduction = inheritedDisplaySetting.showAbsentDeduction,
                        showAdvance = inheritedDisplaySetting.showAdvance,
                        showOtSalary = inheritedDisplaySetting.showOtSalary,
                        showNightBill = inheritedDisplaySetting.showNightBill
                    )
                } else if (exact != null) {
                    DisplayToggleDefaults(
                        showAbsentDeduction = exact.showAbsentDeduction,
                        showAdvance = exact.showAdvance,
                        showOtSalary = exact.showOtSalary,
                        showNightBill = exact.showNightBill
                    )
                } else {
                    fallbackDisplay
                }
                toggles to false
            }

            return UserMonthSettings(
                userId = userId,
                monthKey = monthKey,
                salary = resolvedSalary,
                bonus = resolvedBonus,
                advance = exact?.advance ?: 0.0,
                useAutomatedOtRate = exact?.useAutomatedOtRate ?: true,
                customOtRate = exact?.customOtRate ?: 0.0,
                otRateFormula = resolvedFormula,
                isSalaryExplicitlySet = salaryExplicit,
                isBonusExplicitlySet = bonusExplicit,
                isFormulaExplicitlySet = formulaExplicit,
                showAbsentDeduction = resolvedDisplay.showAbsentDeduction,
                showAdvance = resolvedDisplay.showAdvance,
                showOtSalary = resolvedDisplay.showOtSalary,
                showNightBill = resolvedDisplay.showNightBill,
                isDisplaySettingsExplicitlySet = displayExplicit
            )
        }
    }
}

data class DisplayToggleDefaults(
    val showAbsentDeduction: Boolean = true,
    val showAdvance: Boolean = true,
    val showOtSalary: Boolean = true,
    val showNightBill: Boolean = true
)

data class DatabaseBackup(
    val version: Int = 1,
    val entries: List<OTEntry> = emptyList(),
    val settings: List<UserMonthSettings> = emptyList()
)

data class SalaryCalculations(
    val totalOT: Double = 0.0,
    val totalGOT: Double = 0.0,
    val totalEOT: Double = 0.0,
    val totalOTHours: Double = 0.0,
    val otSalary: Double = 0.0,
    val gotSalary: Double = 0.0,
    val eotSalary: Double = 0.0,
    val extraSalary: Double = 0.0,
    val nightBill: Double = 0.0,
    val countNight: Double = 0.0,
    val halfNightCount: Int = 0,
    val fullNightCount: Int = 0,
    val absentCount: Int = 0,
    val perDayDeduction: Double = 0.0,
    val absentDeduction: Double = 0.0,
    val rate: Double = 0.0,
    val payslip: Double = 0.0,
    val finalSalary: Double = 0.0
)
