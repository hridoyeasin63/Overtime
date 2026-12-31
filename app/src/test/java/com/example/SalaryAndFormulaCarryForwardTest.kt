package com.example

import com.example.data.OTEntry
import com.example.data.UserMonthSettings
import com.example.util.DateUtils
import com.example.util.FormulaEvaluator
import com.example.viewmodel.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class SalaryAndFormulaCarryForwardTest {

    @Test
    fun `default formula evaluates accurately with Basic and clamps negative to zero`() {
        val rate = FormulaEvaluator.evaluateOtRate("Basic / 104", salary = 15000.0, basic = 10400.0)
        assertEquals(100.0, rate, 0.001)

        val zeroRate = FormulaEvaluator.evaluateOtRate("Basic / 104", salary = 15000.0, basic = 0.0)
        assertEquals(0.0, zeroRate, 0.001)

        val legacyRate = FormulaEvaluator.evaluateOtRate("(Salary - 2450) / 156", 15000.0)
        assertEquals(80.45, legacyRate, 0.001)
    }

    @Test
    fun `custom formulas with Bengali digits, Basic, and operators evaluate accurately`() {
        val custom = FormulaEvaluator.evaluateOtRate("(Salary - ২৫০০) ÷ ১০৪", 12900.0)
        assertEquals(100.0, custom, 0.001)

        val basicBengali = FormulaEvaluator.evaluateOtRate("বেসিক ÷ ১০৪", salary = 15000.0, basic = 9360.0)
        assertEquals(90.0, basicBengali, 0.001)

        val simple = FormulaEvaluator.evaluateOtRate("salary / 208 * 2", 20800.0)
        assertEquals(200.0, simple, 0.001)
    }

    @Test
    fun `invalid formulas fail validation safely`() {
        assertFalse(FormulaEvaluator.evaluateWithStatus("", 15000.0, 10000.0).isValid)
        assertFalse(FormulaEvaluator.evaluateWithStatus("(Salary - 2450", 15000.0, 10000.0).isValid)
        assertFalse(FormulaEvaluator.evaluateWithStatus("Basic + ", 15000.0, 10000.0).isValid)
        assertFalse(FormulaEvaluator.evaluateWithStatus("UnknownVar / 100", 15000.0, 10000.0).isValid)
        assertTrue(FormulaEvaluator.evaluateWithStatus("Basic / 104", 15000.0, 10400.0).isValid)
        assertTrue(FormulaEvaluator.evaluateWithStatus("(Salary - 2450) / 156", 15000.0, 10400.0).isValid)
    }

    @Test
    fun `salary carries forward across months and updates downstream when changed`() {
        val user = "user1"
        val oct = UserMonthSettings(
            userId = user,
            monthKey = "2026-10",
            salary = 15000.0,
            isSalaryExplicitlySet = true
        )
        val initialList = listOf(oct)

        // Prior month (Sept) should remain 0.0
        assertEquals(0.0, MainViewModel.resolveSettingsForMonth(user, "2026-9", initialList).salary, 0.001)
        // Future months (Nov, Dec, Jan next year) auto-fill 15000
        assertEquals(15000.0, MainViewModel.resolveSettingsForMonth(user, "2026-11", initialList).salary, 0.001)
        assertEquals(15000.0, MainViewModel.resolveSettingsForMonth(user, "2026-12", initialList).salary, 0.001)
        assertEquals(15000.0, MainViewModel.resolveSettingsForMonth(user, "2027-1", initialList).salary, 0.001)

        // User edits bonus in Nov without editing salary explicitly, then updates Oct salary -> Nov still inherits
        val novWithBonusOnly = UserMonthSettings(
            userId = user,
            monthKey = "2026-11",
            salary = 15000.0,
            bonus = 1000.0,
            isSalaryExplicitlySet = false
        )
        val octUpdated = oct.copy(salary = 16500.0)
        val updatedFromOctList = listOf(octUpdated, novWithBonusOnly)
        val resolvedNov = MainViewModel.resolveSettingsForMonth(user, "2026-11", updatedFromOctList)
        assertEquals(16500.0, resolvedNov.salary, 0.001)
        assertEquals(1000.0, resolvedNov.bonus, 0.001)

        // Now user explicitly changes Nov salary to 18000 -> Oct stays 16500, Nov & Dec become 18000
        val novExplicit = novWithBonusOnly.copy(salary = 18000.0, isSalaryExplicitlySet = true)
        val afterNovOverride = listOf(octUpdated, novExplicit)
        assertEquals(16500.0, MainViewModel.resolveSettingsForMonth(user, "2026-10", afterNovOverride).salary, 0.001)
        assertEquals(18000.0, MainViewModel.resolveSettingsForMonth(user, "2026-11", afterNovOverride).salary, 0.001)
        assertEquals(18000.0, MainViewModel.resolveSettingsForMonth(user, "2026-12", afterNovOverride).salary, 0.001)
        assertEquals(18000.0, MainViewModel.resolveSettingsForMonth(user, "2027-2", afterNovOverride).salary, 0.001)
    }

    @Test
    fun `ot rate formula carries forward across months and respects subsequent edits`() {
        val user = "user1"
        val feb = UserMonthSettings(
            userId = user,
            monthKey = "2026-2",
            salary = 12900.0,
            otRateFormula = "(Salary - 2500) / 104",
            isSalaryExplicitlySet = true,
            isFormulaExplicitlySet = true
        )
        val list1 = listOf(feb)

        // Chronological check: 2026-10 is AFTER 2026-2 even though "2026-10" < "2026-2" alphabetically
        val octResolved = MainViewModel.resolveSettingsForMonth(user, "2026-10", list1)
        assertEquals("(Salary - 2500) / 104", octResolved.otRateFormula)

        // Edit formula in May to Salary / 208
        val may = UserMonthSettings(
            userId = user,
            monthKey = "2026-5",
            otRateFormula = "Salary / 208",
            isFormulaExplicitlySet = true
        )
        val list2 = listOf(feb, may)

        assertEquals("(Salary - 2500) / 104", MainViewModel.resolveSettingsForMonth(user, "2026-3", list2).otRateFormula)
        assertEquals("Salary / 208", MainViewModel.resolveSettingsForMonth(user, "2026-5", list2).otRateFormula)
        assertEquals("Salary / 208", MainViewModel.resolveSettingsForMonth(user, "2026-10", list2).otRateFormula)
    }

    @Test
    fun `attendance bonus carries forward across months and updates downstream when changed`() {
        val user = "user1"
        val oct = UserMonthSettings(
            userId = user,
            monthKey = "2026-10",
            bonus = 1000.0,
            isBonusExplicitlySet = true
        )
        val initialList = listOf(oct)

        assertEquals(0.0, MainViewModel.resolveSettingsForMonth(user, "2026-9", initialList).bonus, 0.001)
        assertEquals(1000.0, MainViewModel.resolveSettingsForMonth(user, "2026-11", initialList).bonus, 0.001)
        assertEquals(1000.0, MainViewModel.resolveSettingsForMonth(user, "2027-1", initialList).bonus, 0.001)

        // Override in Nov to 1500 -> Oct stays 1000, Nov & Dec become 1500
        val novOverride = UserMonthSettings(
            userId = user,
            monthKey = "2026-11",
            bonus = 1500.0,
            isBonusExplicitlySet = true
        )
        val updatedList = listOf(oct, novOverride)
        assertEquals(1000.0, MainViewModel.resolveSettingsForMonth(user, "2026-10", updatedList).bonus, 0.001)
        assertEquals(1500.0, MainViewModel.resolveSettingsForMonth(user, "2026-11", updatedList).bonus, 0.001)
        assertEquals(1500.0, MainViewModel.resolveSettingsForMonth(user, "2026-12", updatedList).bonus, 0.001)
    }

    @Test
    fun `display settings carry forward across months without altering past months`() {
        val user = "user1"
        val oct = UserMonthSettings(
            userId = user,
            monthKey = "2026-10",
            showAbsentDeduction = true,
            showAdvance = true,
            showOtSalary = true,
            showNightBill = false,
            isDisplaySettingsExplicitlySet = true
        )
        val nov = UserMonthSettings(
            userId = user,
            monthKey = "2026-11",
            showAbsentDeduction = false,
            showAdvance = false,
            showOtSalary = true,
            showNightBill = true,
            isDisplaySettingsExplicitlySet = true
        )
        val list = listOf(oct, nov)

        // Sept (before Oct) defaults to all true
        val septResolved = MainViewModel.resolveSettingsForMonth(user, "2026-9", list)
        assertTrue(septResolved.showNightBill)
        assertTrue(septResolved.showAbsentDeduction)

        // Oct retains its own settings
        val octResolved = MainViewModel.resolveSettingsForMonth(user, "2026-10", list)
        assertFalse(octResolved.showNightBill)
        assertTrue(octResolved.showAbsentDeduction)

        // Dec inherits Nov's updated settings
        val decResolved = MainViewModel.resolveSettingsForMonth(user, "2026-12", list)
        assertFalse(decResolved.showAbsentDeduction)
        assertFalse(decResolved.showAdvance)
        assertTrue(decResolved.showOtSalary)
        assertTrue(decResolved.showNightBill)

        assertEquals("09:05 PM", com.example.util.ReminderHelper.formatTime12Hour(21, 5))
        assertEquals("12:00 AM", com.example.util.ReminderHelper.formatTime12Hour(0, 0))
    }

    @Test
    fun `off day and night bill carry forward without affecting past months`() {
        val user = "user1"
        val nov = UserMonthSettings(
            userId = user,
            monthKey = "2026-11",
            offDayOfWeek = Calendar.SUNDAY,
            isOffDayExplicitlySet = true,
            customizeNightBill = true,
            isCustomizeNightBillExplicitlySet = true
        )
        val janNext = UserMonthSettings(
            userId = user,
            monthKey = "2027-1",
            offDayOfWeek = Calendar.SATURDAY,
            isOffDayExplicitlySet = true,
            customizeNightBill = false,
            isCustomizeNightBillExplicitlySet = true
        )
        val list = listOf(nov, janNext)

        // Prior month Oct retains defaults (Friday, customizeNightBill = false)
        val octResolved = MainViewModel.resolveSettingsForMonth(user, "2026-10", list)
        assertEquals(Calendar.FRIDAY, octResolved.offDayOfWeek)
        assertFalse(octResolved.customizeNightBill)

        // Nov and Dec inherit Sunday and customizeNightBill = true
        val novResolved = MainViewModel.resolveSettingsForMonth(user, "2026-11", list)
        assertEquals(Calendar.SUNDAY, novResolved.offDayOfWeek)
        assertTrue(novResolved.customizeNightBill)

        val decResolved = MainViewModel.resolveSettingsForMonth(user, "2026-12", list)
        assertEquals(Calendar.SUNDAY, decResolved.offDayOfWeek)
        assertTrue(decResolved.customizeNightBill)

        // Feb 2027 inherits Jan 2027 overrides (Saturday, customizeNightBill = false)
        val febResolved = MainViewModel.resolveSettingsForMonth(user, "2027-2", list)
        assertEquals(Calendar.SATURDAY, febResolved.offDayOfWeek)
        assertFalse(febResolved.customizeNightBill)
    }

    @Test
    fun `custom off day applies off-day overtime rules to selected day and ignores legacy auto night bill`() {
        val days = DateUtils.getDaysInMonth(2026, 10)
        // 2026-10-02 is Friday, 2026-10-03 is Saturday
        val satSettings = UserMonthSettings(
            userId = "user1",
            monthKey = "2026-10",
            salary = 15000.0,
            offDayOfWeek = Calendar.SATURDAY,
            isOffDayExplicitlySet = true,
            customizeNightBill = true,
            isCustomizeNightBillExplicitlySet = true
        )
        val entries = listOf(
            // Friday worked 8h -> regular day rules (2h GOT, 6h EOT), manual nightBill = 150
            OTEntry(userId = "user1", dateString = "2026-10-02", otHour = 8.0, nightBill = 150.0),
            // Saturday worked 15h -> off-day rules (0h GOT, 15h EOT), no nightBill entered
            OTEntry(userId = "user1", dateString = "2026-10-03", otHour = 15.0)
        )

        val calc = MainViewModel.calculateMonthMetrics(
            daysInMonth = days,
            entries = entries,
            settings = satSettings,
            includeNightBill = true,
            excludeAdvance = false,
            todayString = "2026-10-31"
        )

        assertEquals(23.0, calc.totalOT, 0.001)
        assertEquals(2.0, calc.totalGOT, 0.001)
        assertEquals(21.0, calc.totalEOT, 0.001)
        assertEquals(150.0, calc.nightBill, 0.001)
        assertEquals(0, calc.absentCount)
    }

    @Test
    fun `night bill defaults off and calculates purely from manual amounts when enabled`() {
        val days = DateUtils.getDaysInMonth(2026, 10)
        val entries = listOf(
            OTEntry(userId = "user1", dateString = "2026-10-05", otHour = 8.0, nightBill = 100.0),
            OTEntry(userId = "user1", dateString = "2026-10-06", otHour = 3.0, nightBill = 250.0)
        )

        val defaultSettings = UserMonthSettings(
            userId = "user1",
            monthKey = "2026-10",
            salary = 15000.0
        )
        assertFalse(defaultSettings.customizeNightBill)

        val defaultCalc = MainViewModel.calculateMonthMetrics(
            daysInMonth = days,
            entries = entries,
            settings = defaultSettings,
            includeNightBill = true,
            excludeAdvance = false,
            todayString = "2026-10-31"
        )
        assertEquals(0.0, defaultCalc.nightBill, 0.001)
        assertEquals(defaultCalc.eotSalary, defaultCalc.extraSalary, 0.001)

        val enabledSettings = defaultSettings.copy(customizeNightBill = true)
        val customCalc = MainViewModel.calculateMonthMetrics(
            daysInMonth = days,
            entries = entries,
            settings = enabledSettings,
            includeNightBill = true,
            excludeAdvance = false,
            todayString = "2026-10-31"
        )
        assertEquals(350.0, customCalc.nightBill, 0.001)
        assertEquals(customCalc.eotSalary + 350.0, customCalc.extraSalary, 0.001)

        // When night bill toggle is excluded, extraSalary excludes manual night bill
        val excludedNightCalc = MainViewModel.calculateMonthMetrics(
            daysInMonth = days,
            entries = entries,
            settings = enabledSettings,
            includeNightBill = false,
            excludeAdvance = false,
            todayString = "2026-10-31"
        )
        assertEquals(350.0, excludedNightCalc.nightBill, 0.001)
        assertEquals(excludedNightCalc.eotSalary, excludedNightCalc.extraSalary, 0.001)
    }

    @Test
    fun `nasta bill defaults off, carries forward per month, and calculates with toggle support`() {
        val user = "user1"
        val defaultResolved = MainViewModel.resolveSettingsForMonth(user, "2026-9", emptyList())
        assertFalse(defaultResolved.customizeNastaBill)

        val octEnabled = UserMonthSettings(
            userId = user,
            monthKey = "2026-10",
            salary = 15000.0,
            customizeNightBill = true,
            isCustomizeNightBillExplicitlySet = true,
            customizeNastaBill = true,
            isCustomizeNastaBillExplicitlySet = true
        )
        val decDisabled = UserMonthSettings(
            userId = user,
            monthKey = "2026-12",
            customizeNastaBill = false,
            isCustomizeNastaBillExplicitlySet = true
        )
        val settingsList = listOf(octEnabled, decDisabled)

        // Prior month Sept remains OFF; Oct & Nov are ON; Dec & Jan 2027 are OFF
        assertFalse(MainViewModel.resolveSettingsForMonth(user, "2026-9", settingsList).customizeNastaBill)
        assertTrue(MainViewModel.resolveSettingsForMonth(user, "2026-10", settingsList).customizeNastaBill)
        assertTrue(MainViewModel.resolveSettingsForMonth(user, "2026-11", settingsList).customizeNastaBill)
        assertFalse(MainViewModel.resolveSettingsForMonth(user, "2026-12", settingsList).customizeNastaBill)
        assertFalse(MainViewModel.resolveSettingsForMonth(user, "2027-1", settingsList).customizeNastaBill)

        val days = DateUtils.getDaysInMonth(2026, 10)
        val entries = listOf(
            OTEntry(userId = user, dateString = "2026-10-05", otHour = 4.0, nightBill = 100.0, nastaBill = 50.0),
            OTEntry(userId = user, dateString = "2026-10-06", otHour = 2.0, nightBill = 0.0, nastaBill = 80.0)
        )

        val includedCalc = MainViewModel.calculateMonthMetrics(
            daysInMonth = days,
            entries = entries,
            settings = octEnabled,
            includeNightBill = true,
            excludeAdvance = false,
            todayString = "2026-10-31",
            includeNastaBill = true
        )
        assertEquals(130.0, includedCalc.nastaBill, 0.001)
        assertEquals(100.0, includedCalc.nightBill, 0.001)
        assertEquals(includedCalc.eotSalary + 100.0 + 130.0, includedCalc.extraSalary, 0.001)

        val excludedCalc = MainViewModel.calculateMonthMetrics(
            daysInMonth = days,
            entries = entries,
            settings = octEnabled,
            includeNightBill = true,
            excludeAdvance = false,
            todayString = "2026-10-31",
            includeNastaBill = false
        )
        assertEquals(130.0, excludedCalc.nastaBill, 0.001)
        assertEquals(excludedCalc.eotSalary + 100.0, excludedCalc.extraSalary, 0.001)

        val offCalc = MainViewModel.calculateMonthMetrics(
            daysInMonth = days,
            entries = entries,
            settings = octEnabled.copy(customizeNastaBill = false),
            includeNightBill = true,
            excludeAdvance = false,
            todayString = "2026-10-31",
            includeNastaBill = true
        )
        assertEquals(0.0, offCalc.nastaBill, 0.001)
        assertEquals(offCalc.eotSalary + 100.0, offCalc.extraSalary, 0.001)
    }

    @Test
    fun `ot rate carries forward across months and supports switching between Auto and Custom`() {
        val user = "user1"
        val oct = UserMonthSettings(
            userId = user,
            monthKey = "2026-10",
            salary = 15000.0,
            basic = 10400.0,
            useAutomatedOtRate = false,
            customOtRate = 95.5,
            isSalaryExplicitlySet = true,
            isBasicExplicitlySet = true,
            isOtRateModeExplicitlySet = true,
            isOtRateExplicitlySet = true
        )
        val initialList = listOf(oct)

        // Prior month defaults to Auto (true) and customOtRate 0.0; subsequent months auto-fill Custom 95.5
        val septResolved = MainViewModel.resolveSettingsForMonth(user, "2026-9", initialList)
        assertTrue(septResolved.useAutomatedOtRate)
        assertEquals(0.0, septResolved.customOtRate, 0.001)

        val novResolved = MainViewModel.resolveSettingsForMonth(user, "2026-11", initialList)
        assertFalse(novResolved.useAutomatedOtRate)
        assertEquals(95.5, novResolved.customOtRate, 0.001)
        assertEquals(10400.0, novResolved.basic, 0.001)

        // Switch back to Auto in Dec with custom editable formula -> Oct & Nov stay Custom 95.5; Dec & Jan become Auto
        val decAutoOverride = UserMonthSettings(
            userId = user,
            monthKey = "2026-12",
            useAutomatedOtRate = true,
            isOtRateModeExplicitlySet = true,
            otRateFormula = "Basic / 104 + 10",
            isFormulaExplicitlySet = true
        )
        val updatedList = listOf(oct, decAutoOverride)
        assertFalse(MainViewModel.resolveSettingsForMonth(user, "2026-11", updatedList).useAutomatedOtRate)
        val decResolved = MainViewModel.resolveSettingsForMonth(user, "2026-12", updatedList)
        val janResolved = MainViewModel.resolveSettingsForMonth(user, "2027-1", updatedList)
        assertTrue(decResolved.useAutomatedOtRate)
        assertEquals("Basic / 104 + 10", decResolved.otRateFormula)
        assertTrue(janResolved.useAutomatedOtRate)
        assertEquals("Basic / 104 + 10", janResolved.otRateFormula)

        // Verify calculation in Custom mode (95.5) vs Auto mode (Basic / 104 = 100.0)
        val days = DateUtils.getDaysInMonth(2026, 10)
        val entries = listOf(
            OTEntry(userId = user, dateString = "2026-10-05", otHour = 5.0)
        )
        val customCalc = MainViewModel.calculateMonthMetrics(
            daysInMonth = days,
            entries = entries,
            settings = oct,
            includeNightBill = true,
            excludeAdvance = false,
            todayString = "2026-10-31"
        )
        assertEquals(95.5, customCalc.rate, 0.001)
        assertEquals(kotlin.math.round(2.0 * 95.5), customCalc.gotSalary, 0.001)
        assertEquals(kotlin.math.round(3.0 * 95.5), customCalc.eotSalary, 0.001)
        assertEquals(kotlin.math.round(5.0 * 95.5), customCalc.otSalary, 0.001)

        val autoCalc = MainViewModel.calculateMonthMetrics(
            daysInMonth = days,
            entries = entries,
            settings = oct.copy(useAutomatedOtRate = true, otRateFormula = "Basic / 104"),
            includeNightBill = true,
            excludeAdvance = false,
            todayString = "2026-10-31"
        )
        assertEquals(100.0, autoCalc.rate, 0.001)
        assertEquals(200.0, autoCalc.gotSalary, 0.001)
        assertEquals(300.0, autoCalc.eotSalary, 0.001)
        assertEquals(500.0, autoCalc.otSalary, 0.001)
    }

    @Test
    fun `basic carries forward independently and absent deduction switches between Auto Basic div 30 and Custom`() {
        val user = "user1"
        val oct = UserMonthSettings(
            userId = user,
            monthKey = "2026-10",
            salary = 16000.0,
            basic = 9000.0,
            isSalaryExplicitlySet = true,
            isBasicExplicitlySet = true,
            useAutomatedAbsentDeduction = true,
            isAbsentDeductionExplicitlySet = true
        )
        val decCustomAbsent = UserMonthSettings(
            userId = user,
            monthKey = "2026-12",
            useAutomatedAbsentDeduction = false,
            customPerDayDeduction = 450.0,
            isAbsentDeductionExplicitlySet = true
        )
        val list = listOf(oct, decCustomAbsent)

        // Nov inherits Basic=9000 and Auto Absent Deduction
        val nov = MainViewModel.resolveSettingsForMonth(user, "2026-11", list)
        assertEquals(9000.0, nov.basic, 0.001)
        assertTrue(nov.useAutomatedAbsentDeduction)

        // Jan inherits Custom Absent Deduction (450/day) and Basic=9000
        val jan = MainViewModel.resolveSettingsForMonth(user, "2027-1", list)
        assertEquals(9000.0, jan.basic, 0.001)
        assertFalse(jan.useAutomatedAbsentDeduction)
        assertEquals(450.0, jan.customPerDayDeduction, 0.001)

        val days = DateUtils.getDaysInMonth(2026, 10)
        val entriesWith2Absents = listOf(
            OTEntry(userId = user, dateString = "2026-10-05", otHour = 0.0, isAbsent = true),
            OTEntry(userId = user, dateString = "2026-10-06", otHour = 0.0, isAbsent = true)
        )

        // Auto Absent Deduction = Basic / 30 = 9000 / 30 = 300/day -> 600 total for 2 absents
        val autoAbsentCalc = MainViewModel.calculateMonthMetrics(
            daysInMonth = days,
            entries = entriesWith2Absents,
            settings = oct,
            includeNightBill = true,
            excludeAdvance = false,
            todayString = "2026-10-31"
        )
        assertEquals(2, autoAbsentCalc.absentCount)
        assertEquals(300.0, autoAbsentCalc.perDayDeduction, 0.001)
        assertEquals(600.0, autoAbsentCalc.absentDeduction, 0.001)

        // Custom Absent Deduction = 450/day -> 900 total for 2 absents
        val customAbsentCalc = MainViewModel.calculateMonthMetrics(
            daysInMonth = days,
            entries = entriesWith2Absents,
            settings = oct.copy(useAutomatedAbsentDeduction = false, customPerDayDeduction = 450.0),
            includeNightBill = true,
            excludeAdvance = false,
            todayString = "2026-10-31"
        )
        assertEquals(2, customAbsentCalc.absentCount)
        assertEquals(450.0, customAbsentCalc.perDayDeduction, 0.001)
        assertEquals(900.0, customAbsentCalc.absentDeduction, 0.001)
    }

    @Test
    fun `calculateBasicFromSalary computes (salary - 3230) divided by 1_5 and clamps to zero`() {
        assertEquals(8000.0, FormulaEvaluator.calculateBasicFromSalary(15230.0), 0.001)
        assertEquals(7846.67, FormulaEvaluator.calculateBasicFromSalary(15000.0), 0.001)
        assertEquals(0.0, FormulaEvaluator.calculateBasicFromSalary(3230.0), 0.001)
        assertEquals(0.0, FormulaEvaluator.calculateBasicFromSalary(2000.0), 0.001)
        assertEquals(0.0, FormulaEvaluator.calculateBasicFromSalary(0.0), 0.001)
        assertEquals(0.0, FormulaEvaluator.calculateBasicFromSalary(Double.NaN), 0.001)
    }
}
