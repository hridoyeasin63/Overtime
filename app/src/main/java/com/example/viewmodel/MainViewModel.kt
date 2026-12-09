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
import com.example.util.MonthDay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.util.Calendar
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
    private val nightBillPrefs = application.getSharedPreferences("night_bill_suggestions_prefs", Context.MODE_PRIVATE)
    private val savedNightBillTrigger = MutableStateFlow(0)
    private val savedNastaBillTrigger = MutableStateFlow(0)

    // Multi-user Support ("user1", "user2", "user3")
    val activeUser = MutableStateFlow("user1")

    // Active Year, Month, and Day (for quick addition and selector controls)
    val currentYear = MutableStateFlow(DateUtils.getTodayYear())
    val currentMonth = MutableStateFlow(DateUtils.getTodayMonth())
    val currentDay = MutableStateFlow(DateUtils.getTodayDayOfMonth())

    // Option to include night bill in Extra Salary and Final Salary calculation (default true)
    val includeNightBill = MutableStateFlow(true)

    // Option to include nasta bill in Extra Salary and Final Salary calculation (default true)
    val includeNastaBill = MutableStateFlow(true)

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

    // Distinct saved Night Bill amounts (persisted history + current month entries)
    val nightBillSuggestions: StateFlow<List<Double>> = combine(
        activeUser,
        otEntries,
        savedNightBillTrigger
    ) { user, monthEntries, _ ->
        val savedRaw = nightBillPrefs.getString("saved_$user", "").orEmpty()
        val fromPrefs = savedRaw.split(",")
            .mapNotNull { it.trim().toDoubleOrNull() }
            .filter { it > 0.0 }
        val fromMonth = monthEntries
            .filter { !it.isAbsent && !it.isHoliday && it.nightBill > 0.0 }
            .map { it.nightBill }
        (fromPrefs + fromMonth)
            .distinctBy { formatAmountKey(it) }
            .take(8)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Distinct saved Nasta Bill amounts (persisted history + current month entries)
    val nastaBillSuggestions: StateFlow<List<Double>> = combine(
        activeUser,
        otEntries,
        savedNastaBillTrigger
    ) { user, monthEntries, _ ->
        val savedRaw = nightBillPrefs.getString("saved_nasta_$user", "").orEmpty()
        val fromPrefs = savedRaw.split(",")
            .mapNotNull { it.trim().toDoubleOrNull() }
            .filter { it > 0.0 }
        val fromMonth = monthEntries
            .filter { !it.isAbsent && !it.isHoliday && it.nastaBill > 0.0 }
            .map { it.nastaBill }
        (fromPrefs + fromMonth)
            .distinctBy { formatAmountKey(it) }
            .take(8)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Unified live salary and overtime computations
    val calculations: StateFlow<SalaryCalculations> = combine(
        otEntries,
        currentSettings,
        combine(includeNightBill, includeNastaBill, excludeAdvance) { night, nasta, adv -> Triple(night, nasta, adv) },
        currentYear,
        currentMonth
    ) { entries, settings, toggles, year, month ->
        val nightToggled = toggles.first
        val nastaToggled = toggles.second
        val excludeAdv = toggles.third
        val daysInMonth = DateUtils.getDaysInMonth(year, month)
        calculateMonthMetrics(
            daysInMonth = daysInMonth,
            entries = entries,
            settings = settings,
            includeNightBill = nightToggled,
            includeNastaBill = nastaToggled,
            excludeAdvance = excludeAdv,
            todayString = DateUtils.getCurrentDateString()
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SalaryCalculations())

    // Switch User and preserve/get correct data
    fun selectUser(userId: String) {
        if (userId.isNotEmpty()) {
            activeUser.value = userId
            includeNightBill.value = true
            includeNastaBill.value = true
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

    fun updateAppSettings(
        showAbsentDeduction: Boolean,
        showAdvance: Boolean,
        showOtSalary: Boolean,
        showNightBill: Boolean,
        offDayOfWeek: Int,
        customizeNightBill: Boolean,
        customizeNastaBill: Boolean
    ) {
        viewModelScope.launch {
            val user = activeUser.value
            val mKey = monthKey.value
            val cur = getResolvedCurrentSettings(user, mKey)
            val validOffDay = offDayOfWeek.takeIf { it in Calendar.SUNDAY..Calendar.SATURDAY }
                ?: Calendar.FRIDAY
            val markDisplayExplicit = cur.isDisplaySettingsExplicitlySet ||
                showAbsentDeduction != cur.showAbsentDeduction ||
                showAdvance != cur.showAdvance ||
                showOtSalary != cur.showOtSalary ||
                showNightBill != cur.showNightBill
            val markOffDayExplicit = cur.isOffDayExplicitlySet || validOffDay != cur.offDayOfWeek
            val markCustomizeNightExplicit = cur.isCustomizeNightBillExplicitlySet ||
                customizeNightBill != cur.customizeNightBill
            val markCustomizeNastaExplicit = cur.isCustomizeNastaBillExplicitlySet ||
                customizeNastaBill != cur.customizeNastaBill
            val updated = cur.copy(
                showAbsentDeduction = showAbsentDeduction,
                showAdvance = showAdvance,
                showOtSalary = showOtSalary,
                showNightBill = showNightBill,
                isDisplaySettingsExplicitlySet = markDisplayExplicit,
                offDayOfWeek = validOffDay,
                isOffDayExplicitlySet = markOffDayExplicit,
                customizeNightBill = customizeNightBill,
                isCustomizeNightBillExplicitlySet = markCustomizeNightExplicit,
                customizeNastaBill = customizeNastaBill,
                isCustomizeNastaBillExplicitlySet = markCustomizeNastaExplicit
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
            val markFormulaExplicit = cur.isFormulaExplicitlySet ||
                (useAutomated && cleanFormula != cur.otRateFormula)
            val markCustomRateExplicit = cur.isOtRateExplicitlySet || !useAutomated
            val updated = cur.copy(
                useAutomatedOtRate = useAutomated,
                isOtRateModeExplicitlySet = true,
                customOtRate = if (!useAutomated) customRate.coerceAtLeast(0.0) else cur.customOtRate,
                isOtRateExplicitlySet = markCustomRateExplicit,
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
            val updated = cur.copy(
                useAutomatedOtRate = enabled,
                isOtRateModeExplicitlySet = true
            )
            repository.insertSettings(updated)
            com.example.util.FirebaseSyncHelper.uploadSettings(user, updated)
        }
    }

    fun updateCustomOtRate(newRate: Double) {
        viewModelScope.launch {
            val user = activeUser.value
            val mKey = monthKey.value
            val cur = getResolvedCurrentSettings(user, mKey)
            val updated = cur.copy(
                useAutomatedOtRate = false,
                isOtRateModeExplicitlySet = true,
                customOtRate = newRate.coerceAtLeast(0.0),
                isOtRateExplicitlySet = true
            )
            repository.insertSettings(updated)
            com.example.util.FirebaseSyncHelper.uploadSettings(user, updated)
        }
    }

    fun updateSalary(newSalary: Double) {
        viewModelScope.launch {
            val user = activeUser.value
            val mKey = monthKey.value
            val cur = getResolvedCurrentSettings(user, mKey)
            val updated = cur.copy(salary = newSalary.coerceAtLeast(0.0), isSalaryExplicitlySet = true)
            repository.insertSettings(updated)
            com.example.util.FirebaseSyncHelper.uploadSettings(user, updated)
        }
    }

    fun updateBasic(newBasic: Double) {
        viewModelScope.launch {
            val user = activeUser.value
            val mKey = monthKey.value
            val cur = getResolvedCurrentSettings(user, mKey)
            val updated = cur.copy(basic = newBasic.coerceAtLeast(0.0), isBasicExplicitlySet = true)
            repository.insertSettings(updated)
            com.example.util.FirebaseSyncHelper.uploadSettings(user, updated)
        }
    }

    fun updateSalaryAndBasic(newSalary: Double, newBasic: Double) {
        viewModelScope.launch {
            val user = activeUser.value
            val mKey = monthKey.value
            val cur = getResolvedCurrentSettings(user, mKey)
            val updated = cur.copy(
                salary = newSalary.coerceAtLeast(0.0),
                isSalaryExplicitlySet = true,
                basic = newBasic.coerceAtLeast(0.0),
                isBasicExplicitlySet = true
            )
            repository.insertSettings(updated)
            com.example.util.FirebaseSyncHelper.uploadSettings(user, updated)
        }
    }

    fun updateAbsentDeductionSettings(
        useAutomated: Boolean,
        customPerDay: Double
    ) {
        viewModelScope.launch {
            val user = activeUser.value
            val mKey = monthKey.value
            val cur = getResolvedCurrentSettings(user, mKey)
            val updated = cur.copy(
                useAutomatedAbsentDeduction = useAutomated,
                customPerDayDeduction = if (!useAutomated) customPerDay.coerceAtLeast(0.0) else cur.customPerDayDeduction,
                isAbsentDeductionExplicitlySet = true
            )
            repository.insertSettings(updated)
            com.example.util.FirebaseSyncHelper.uploadSettings(user, updated)
        }
    }

    fun updateBonus(newBonus: Double) {
        viewModelScope.launch {
            val user = activeUser.value
            val mKey = monthKey.value
            val cur = getResolvedCurrentSettings(user, mKey)
            val updated = cur.copy(bonus = newBonus.coerceAtLeast(0.0), isBonusExplicitlySet = true)
            repository.insertSettings(updated)
            com.example.util.FirebaseSyncHelper.uploadSettings(user, updated)
        }
    }

    fun updateAdvance(newAdvance: Double) {
        viewModelScope.launch {
            val user = activeUser.value
            val mKey = monthKey.value
            val cur = getResolvedCurrentSettings(user, mKey)
            val updated = cur.copy(advance = newAdvance.coerceAtLeast(0.0))
            repository.insertSettings(updated)
            com.example.util.FirebaseSyncHelper.uploadSettings(user, updated)
        }
    }

    fun toggleNightBill() {
        includeNightBill.value = !includeNightBill.value
    }

    fun toggleNastaBill() {
        includeNastaBill.value = !includeNastaBill.value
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
        notes: String = "",
        nightBill: Double = 0.0,
        nastaBill: Double = 0.0
    ) {
        viewModelScope.launch {
            val user = activeUser.value
            val sanitizedNightBill = if (isHoliday || isAbsent || nightBill < 0.0) 0.0 else nightBill
            val sanitizedNastaBill = if (isHoliday || isAbsent || nastaBill < 0.0) 0.0 else nastaBill
            if (sanitizedNightBill > 0.0) {
                rememberNightBillAmount(user, sanitizedNightBill)
            }
            if (sanitizedNastaBill > 0.0) {
                rememberNastaBillAmount(user, sanitizedNastaBill)
            }
            val entry = OTEntry(
                userId = user,
                dateString = dateString,
                otHour = otHour,
                isHoliday = isHoliday,
                isAbsent = isAbsent,
                notes = notes,
                nightBill = sanitizedNightBill,
                nastaBill = sanitizedNastaBill
            )
            repository.insertEntry(entry)
            com.example.util.FirebaseSyncHelper.uploadOTEntry(user, entry)
        }
    }

    private fun rememberNightBillAmount(userId: String, amount: Double) {
        if (amount <= 0.0) return
        val existing = nightBillPrefs.getString("saved_$userId", "").orEmpty()
            .split(",")
            .mapNotNull { it.trim().toDoubleOrNull() }
            .filter { it > 0.0 }
        val key = formatAmountKey(amount)
        val updated = (listOf(amount) + existing.filterNot { formatAmountKey(it) == key }).take(8)
        nightBillPrefs.edit()
            .putString("saved_$userId", updated.joinToString(",") { formatAmountKey(it) })
            .apply()
        savedNightBillTrigger.value++
    }

    private fun rememberNastaBillAmount(userId: String, amount: Double) {
        if (amount <= 0.0) return
        val existing = nightBillPrefs.getString("saved_nasta_$userId", "").orEmpty()
            .split(",")
            .mapNotNull { it.trim().toDoubleOrNull() }
            .filter { it > 0.0 }
        val key = formatAmountKey(amount)
        val updated = (listOf(amount) + existing.filterNot { formatAmountKey(it) == key }).take(8)
        nightBillPrefs.edit()
            .putString("saved_nasta_$userId", updated.joinToString(",") { formatAmountKey(it) })
            .apply()
        savedNastaBillTrigger.value++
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
            val backup = DatabaseBackup(version = 10, entries = allEntries, settings = allSettings)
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
                    val rawFormula = setting.otRateFormula.trim()
                    val formula = when {
                        rawFormula.isBlank() -> UserMonthSettings.DEFAULT_OT_RATE_FORMULA
                        backup.version < 9 &&
                            !setting.isFormulaExplicitlySet &&
                            rawFormula == UserMonthSettings.LEGACY_DEFAULT_OT_RATE_FORMULA -> UserMonthSettings.DEFAULT_OT_RATE_FORMULA
                        else -> rawFormula
                    }
                    val validOffDay = setting.offDayOfWeek.takeIf { it in Calendar.SUNDAY..Calendar.SATURDAY } ?: Calendar.FRIDAY
                    val hasDisplayDiff = !setting.showAbsentDeduction || !setting.showAdvance || !setting.showOtSalary || !setting.showNightBill
                    val hasOffDayDiff = validOffDay != Calendar.FRIDAY
                    val hasNightDiff = setting.customizeNightBill
                    val effectiveCustomNight = if (backup.version < 6 && !setting.isCustomizeNightBillExplicitlySet) {
                        backup.entries.any { it.userId == setting.userId && it.nightBill > 0.0 }
                    } else {
                        setting.customizeNightBill
                    }
                    val hasNastaDiff = setting.customizeNastaBill
                    val hasExplicitOtRate = setting.isOtRateExplicitlySet || (!setting.useAutomatedOtRate && setting.customOtRate > 0.0)
                    val effectiveUseAutomatedOt = if (backup.version < 9) {
                        !hasExplicitOtRate
                    } else {
                        setting.useAutomatedOtRate
                    }
                    val effectiveModeExplicit = if (backup.version < 9) {
                        hasExplicitOtRate
                    } else {
                        setting.isOtRateModeExplicitlySet || hasExplicitOtRate
                    }
                    val hasExplicitBasic = setting.isBasicExplicitlySet || setting.basic > 0.0
                    val hasExplicitFormula = setting.isFormulaExplicitlySet ||
                        (formula != UserMonthSettings.DEFAULT_OT_RATE_FORMULA &&
                            formula != UserMonthSettings.LEGACY_DEFAULT_OT_RATE_FORMULA)
                    when {
                        backup.version < 2 -> setting.copy(
                            otRateFormula = formula,
                            offDayOfWeek = validOffDay,
                            customizeNightBill = effectiveCustomNight,
                            useAutomatedOtRate = effectiveUseAutomatedOt,
                            isOtRateModeExplicitlySet = effectiveModeExplicit,
                            isOtRateExplicitlySet = hasExplicitOtRate,
                            isBasicExplicitlySet = hasExplicitBasic,
                            isSalaryExplicitlySet = setting.isSalaryExplicitlySet || setting.salary > 0.0,
                            isBonusExplicitlySet = setting.isBonusExplicitlySet || setting.bonus > 0.0,
                            isFormulaExplicitlySet = hasExplicitFormula,
                            isDisplaySettingsExplicitlySet = setting.isDisplaySettingsExplicitlySet || hasDisplayDiff,
                            isOffDayExplicitlySet = setting.isOffDayExplicitlySet || hasOffDayDiff,
                            isCustomizeNastaBillExplicitlySet = setting.isCustomizeNastaBillExplicitlySet || hasNastaDiff
                        )
                        backup.version < 3 -> setting.copy(
                            otRateFormula = formula,
                            offDayOfWeek = validOffDay,
                            customizeNightBill = effectiveCustomNight,
                            useAutomatedOtRate = effectiveUseAutomatedOt,
                            isOtRateModeExplicitlySet = effectiveModeExplicit,
                            isOtRateExplicitlySet = hasExplicitOtRate,
                            isBasicExplicitlySet = hasExplicitBasic,
                            isFormulaExplicitlySet = hasExplicitFormula,
                            isBonusExplicitlySet = setting.isBonusExplicitlySet || setting.bonus > 0.0,
                            isDisplaySettingsExplicitlySet = setting.isDisplaySettingsExplicitlySet || hasDisplayDiff,
                            isOffDayExplicitlySet = setting.isOffDayExplicitlySet || hasOffDayDiff,
                            isCustomizeNastaBillExplicitlySet = setting.isCustomizeNastaBillExplicitlySet || hasNastaDiff
                        )
                        backup.version < 4 -> setting.copy(
                            otRateFormula = formula,
                            offDayOfWeek = validOffDay,
                            customizeNightBill = effectiveCustomNight,
                            useAutomatedOtRate = effectiveUseAutomatedOt,
                            isOtRateModeExplicitlySet = effectiveModeExplicit,
                            isOtRateExplicitlySet = hasExplicitOtRate,
                            isBasicExplicitlySet = hasExplicitBasic,
                            isFormulaExplicitlySet = hasExplicitFormula,
                            isDisplaySettingsExplicitlySet = setting.isDisplaySettingsExplicitlySet || hasDisplayDiff,
                            isOffDayExplicitlySet = setting.isOffDayExplicitlySet || hasOffDayDiff,
                            isCustomizeNastaBillExplicitlySet = setting.isCustomizeNastaBillExplicitlySet || hasNastaDiff
                        )
                        backup.version < 5 -> setting.copy(
                            otRateFormula = formula,
                            offDayOfWeek = validOffDay,
                            customizeNightBill = effectiveCustomNight,
                            useAutomatedOtRate = effectiveUseAutomatedOt,
                            isOtRateModeExplicitlySet = effectiveModeExplicit,
                            isOtRateExplicitlySet = hasExplicitOtRate,
                            isBasicExplicitlySet = hasExplicitBasic,
                            isFormulaExplicitlySet = hasExplicitFormula,
                            isOffDayExplicitlySet = setting.isOffDayExplicitlySet || hasOffDayDiff,
                            isCustomizeNastaBillExplicitlySet = setting.isCustomizeNastaBillExplicitlySet || hasNastaDiff
                        )
                        backup.version < 6 -> setting.copy(
                            otRateFormula = formula,
                            offDayOfWeek = validOffDay,
                            customizeNightBill = effectiveCustomNight,
                            useAutomatedOtRate = effectiveUseAutomatedOt,
                            isOtRateModeExplicitlySet = effectiveModeExplicit,
                            isOtRateExplicitlySet = hasExplicitOtRate,
                            isBasicExplicitlySet = hasExplicitBasic,
                            isFormulaExplicitlySet = hasExplicitFormula,
                            isCustomizeNastaBillExplicitlySet = setting.isCustomizeNastaBillExplicitlySet || hasNastaDiff
                        )
                        backup.version < 7 -> setting.copy(
                            otRateFormula = formula,
                            offDayOfWeek = validOffDay,
                            useAutomatedOtRate = effectiveUseAutomatedOt,
                            isOtRateModeExplicitlySet = effectiveModeExplicit,
                            isOtRateExplicitlySet = hasExplicitOtRate,
                            isBasicExplicitlySet = hasExplicitBasic,
                            isFormulaExplicitlySet = hasExplicitFormula,
                            isCustomizeNastaBillExplicitlySet = setting.isCustomizeNastaBillExplicitlySet || hasNastaDiff
                        )
                        backup.version < 10 -> setting.copy(
                            otRateFormula = formula,
                            offDayOfWeek = validOffDay,
                            useAutomatedOtRate = effectiveUseAutomatedOt,
                            isOtRateModeExplicitlySet = effectiveModeExplicit,
                            isOtRateExplicitlySet = hasExplicitOtRate,
                            isBasicExplicitlySet = hasExplicitBasic,
                            isFormulaExplicitlySet = hasExplicitFormula,
                            isCustomizeNightBillExplicitlySet = setting.isCustomizeNightBillExplicitlySet || hasNightDiff
                        )
                        else -> setting.copy(otRateFormula = formula, offDayOfWeek = validOffDay)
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

            val (resolvedBasic, basicExplicit) = if (exact != null && exact.isBasicExplicitlySet) {
                exact.basic to true
            } else {
                val inheritedBasic = upToTarget.lastOrNull { it.isBasicExplicitlySet }?.basic
                    ?: upToTarget.lastOrNull { it.basic > 0.0 }?.basic
                (inheritedBasic ?: (exact?.basic ?: 0.0)) to false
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
                        it.otRateFormula.isNotBlank() &&
                            it.otRateFormula != UserMonthSettings.DEFAULT_OT_RATE_FORMULA &&
                            it.otRateFormula != UserMonthSettings.LEGACY_DEFAULT_OT_RATE_FORMULA
                    }?.otRateFormula
                val candidate = inheritedFormula ?: exact?.otRateFormula
                val finalFormula = when {
                    candidate.isNullOrBlank() -> UserMonthSettings.DEFAULT_OT_RATE_FORMULA
                    candidate == UserMonthSettings.LEGACY_DEFAULT_OT_RATE_FORMULA -> UserMonthSettings.DEFAULT_OT_RATE_FORMULA
                    else -> candidate
                }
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

            val (resolvedOffDay, offDayExplicit) = if (exact != null && exact.isOffDayExplicitlySet) {
                (exact.offDayOfWeek.takeIf { it in Calendar.SUNDAY..Calendar.SATURDAY } ?: Calendar.FRIDAY) to true
            } else {
                val inheritedOffDay = upToTarget.lastOrNull { it.isOffDayExplicitlySet }?.offDayOfWeek
                    ?: upToTarget.lastOrNull {
                        it.offDayOfWeek in Calendar.SUNDAY..Calendar.SATURDAY && it.offDayOfWeek != Calendar.FRIDAY
                    }?.offDayOfWeek
                val finalOffDay = (inheritedOffDay ?: exact?.offDayOfWeek)
                    ?.takeIf { it in Calendar.SUNDAY..Calendar.SATURDAY }
                    ?: Calendar.FRIDAY
                finalOffDay to false
            }

            val (resolvedCustomizeNightBill, customizeNightBillExplicit) = if (exact != null && exact.isCustomizeNightBillExplicitlySet) {
                exact.customizeNightBill to true
            } else {
                val inheritedCustomize = upToTarget.lastOrNull { it.isCustomizeNightBillExplicitlySet }?.customizeNightBill
                    ?: upToTarget.lastOrNull { it.customizeNightBill }?.customizeNightBill
                (inheritedCustomize ?: (exact?.customizeNightBill ?: false)) to false
            }

            val (resolvedCustomizeNastaBill, customizeNastaBillExplicit) = if (exact != null && exact.isCustomizeNastaBillExplicitlySet) {
                exact.customizeNastaBill to true
            } else {
                val inheritedNasta = upToTarget.lastOrNull { it.isCustomizeNastaBillExplicitlySet }?.customizeNastaBill
                    ?: upToTarget.lastOrNull { it.customizeNastaBill }?.customizeNastaBill
                (inheritedNasta ?: (exact?.customizeNastaBill ?: false)) to false
            }

            val (resolvedOtRate, otRateExplicit) = if (exact != null && exact.isOtRateExplicitlySet) {
                exact.customOtRate to true
            } else {
                val inheritedOtRate = upToTarget.lastOrNull { it.isOtRateExplicitlySet }?.customOtRate
                    ?: upToTarget.lastOrNull { !it.useAutomatedOtRate && it.customOtRate > 0.0 }?.customOtRate
                    ?: upToTarget.lastOrNull { it.customOtRate > 0.0 }?.customOtRate
                (inheritedOtRate ?: (exact?.customOtRate ?: 0.0)) to false
            }

            val (resolvedUseAutomatedOt, otRateModeExplicit) = if (exact != null && exact.isOtRateModeExplicitlySet) {
                exact.useAutomatedOtRate to true
            } else {
                val inheritedMode = upToTarget.lastOrNull { it.isOtRateModeExplicitlySet }?.useAutomatedOtRate
                val fallbackMode = inheritedMode
                    ?: if (upToTarget.any { it.isOtRateExplicitlySet || (!it.useAutomatedOtRate && it.customOtRate > 0.0) }) {
                        false
                    } else {
                        true
                    }
                fallbackMode to false
            }

            val (resolvedAbsentAuto, resolvedCustomPerDay, absentDeductionExplicit) =
                if (exact != null && exact.isAbsentDeductionExplicitlySet) {
                    Triple(exact.useAutomatedAbsentDeduction, exact.customPerDayDeduction, true)
                } else {
                    val inherited = upToTarget.lastOrNull { it.isAbsentDeductionExplicitlySet }
                    if (inherited != null) {
                        Triple(inherited.useAutomatedAbsentDeduction, inherited.customPerDayDeduction, false)
                    } else {
                        Triple(true, exact?.customPerDayDeduction ?: 0.0, false)
                    }
                }

            return UserMonthSettings(
                userId = userId,
                monthKey = monthKey,
                salary = resolvedSalary,
                basic = resolvedBasic,
                isBasicExplicitlySet = basicExplicit,
                bonus = resolvedBonus,
                advance = exact?.advance ?: 0.0,
                useAutomatedOtRate = resolvedUseAutomatedOt,
                customOtRate = resolvedOtRate,
                isOtRateExplicitlySet = otRateExplicit,
                isOtRateModeExplicitlySet = otRateModeExplicit,
                otRateFormula = resolvedFormula,
                isSalaryExplicitlySet = salaryExplicit,
                isBonusExplicitlySet = bonusExplicit,
                isFormulaExplicitlySet = formulaExplicit,
                showAbsentDeduction = resolvedDisplay.showAbsentDeduction,
                showAdvance = resolvedDisplay.showAdvance,
                showOtSalary = resolvedDisplay.showOtSalary,
                showNightBill = resolvedDisplay.showNightBill,
                isDisplaySettingsExplicitlySet = displayExplicit,
                offDayOfWeek = resolvedOffDay,
                isOffDayExplicitlySet = offDayExplicit,
                customizeNightBill = resolvedCustomizeNightBill,
                isCustomizeNightBillExplicitlySet = customizeNightBillExplicit,
                customizeNastaBill = resolvedCustomizeNastaBill,
                isCustomizeNastaBillExplicitlySet = customizeNastaBillExplicit,
                useAutomatedAbsentDeduction = resolvedAbsentAuto,
                customPerDayDeduction = resolvedCustomPerDay,
                isAbsentDeductionExplicitlySet = absentDeductionExplicit
            )
        }

        private fun formatAmountKey(amount: Double): String {
            return if (amount % 1.0 == 0.0) {
                amount.toInt().toString()
            } else {
                String.format(Locale.US, "%.1f", amount)
            }
        }

        internal fun calculateMonthMetrics(
            daysInMonth: List<MonthDay>,
            entries: List<OTEntry>,
            settings: UserMonthSettings,
            includeNightBill: Boolean,
            excludeAdvance: Boolean,
            todayString: String = DateUtils.getCurrentDateString(),
            includeNastaBill: Boolean = true
        ): SalaryCalculations {
            val entriesMap = entries.associateBy { it.dateString }
            val offDayOfWeek = settings.offDayOfWeek.takeIf { it in Calendar.SUNDAY..Calendar.SATURDAY } ?: Calendar.FRIDAY
            val customizeNightBill = settings.customizeNightBill
            val customizeNastaBill = settings.customizeNastaBill

            var totalOTVal = 0.0
            var totalGOTVal = 0.0
            var totalEOTVal = 0.0
            var absentCount = 0
            var manualNightBillTotal = 0.0
            var manualNastaBillTotal = 0.0

            for (day in daysInMonth) {
                val entry = entriesMap[day.dateString]
                if (day.dateString > todayString && entry == null) {
                    continue
                }
                val isOffDay = day.dayOfWeek == offDayOfWeek
                val isHoliday = entry?.isHoliday == true || (entry == null && isOffDay)
                val isAbsent = entry?.isAbsent == true

                if (isAbsent) {
                    absentCount++
                } else if (isHoliday && entry == null) {
                    // Auto weekly off day, no OT hours
                } else if (entry != null) {
                    if (entry.isHoliday) {
                        // Manual holiday
                    } else {
                        val rawHours = entry.otHour
                        val absHours = kotlin.math.abs(rawHours)
                        totalOTVal += absHours

                        val isNegZero = java.lang.Double.compare(rawHours, -0.0) == 0
                        val normalMode = rawHours < 0.0 || isNegZero || (isOffDay && rawHours == 0.0)

                        val isHolidayOvertime = isOffDay && !normalMode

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

                        if (customizeNightBill) {
                            manualNightBillTotal += entry.nightBill.coerceAtLeast(0.0)
                        }
                        if (customizeNastaBill) {
                            manualNastaBillTotal += entry.nastaBill.coerceAtLeast(0.0)
                        }
                    }
                }
            }

            val salary = settings.salary
            val basic = settings.basic.coerceAtLeast(0.0)
            val rate = if (settings.useAutomatedOtRate) {
                FormulaEvaluator.evaluateOtRate(settings.otRateFormula, salary = salary, basic = basic)
            } else {
                settings.customOtRate.coerceAtLeast(0.0)
            }

            val finalBonus = if (absentCount > 0) 0.0 else settings.bonus

            val perDayDeductRaw = if (settings.useAutomatedAbsentDeduction) {
                if (basic > 0.0) basic / 30.0 else 0.0
            } else {
                settings.customPerDayDeduction.coerceAtLeast(0.0)
            }
            val perDayDeductFormatted = try {
                String.format(Locale.US, "%.2f", perDayDeductRaw).toDouble()
            } catch (e: Exception) {
                perDayDeductRaw
            }

            val absentDeduction = perDayDeductFormatted * absentCount

            val otSalary = kotlin.math.round(totalOTVal * rate)
            val gotSalary = kotlin.math.round(totalGOTVal * rate)
            val eotSalary = kotlin.math.round(totalEOTVal * rate)
            val nightBillVal = if (customizeNightBill) manualNightBillTotal else 0.0
            val effectiveNightBill = if (includeNightBill) nightBillVal else 0.0
            val nastaBillVal = if (customizeNastaBill) manualNastaBillTotal else 0.0
            val effectiveNastaBill = if (includeNastaBill) nastaBillVal else 0.0
            val extraSalary = eotSalary + effectiveNightBill + effectiveNastaBill

            val advanceDeducted = if (excludeAdvance) 0.0 else settings.advance
            val payslip = (salary + finalBonus + gotSalary) - advanceDeducted - kotlin.math.round(absentDeduction)
            val finalSalary = payslip + extraSalary

            return SalaryCalculations(
                totalOT = totalOTVal,
                totalGOT = totalGOTVal,
                totalEOT = totalEOTVal,
                totalOTHours = totalOTVal,
                otSalary = otSalary,
                gotSalary = gotSalary,
                eotSalary = eotSalary,
                extraSalary = extraSalary,
                nightBill = nightBillVal,
                nastaBill = nastaBillVal,
                absentCount = absentCount,
                perDayDeduction = perDayDeductFormatted,
                absentDeduction = absentDeduction,
                rate = rate,
                payslip = payslip,
                finalSalary = if (finalSalary < 0.0) 0.0 else finalSalary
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
    val nastaBill: Double = 0.0,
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
