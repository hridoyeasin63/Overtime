package com.example

import com.example.data.UserMonthSettings
import com.example.util.FormulaEvaluator
import com.example.viewmodel.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SalaryAndFormulaCarryForwardTest {

    @Test
    fun `default formula evaluates accurately and clamps negative to zero`() {
        val rate = FormulaEvaluator.evaluateOtRate("(Salary - 2450) / 156", 15000.0)
        assertEquals(80.45, rate, 0.001)

        val zeroRate = FormulaEvaluator.evaluateOtRate("(Salary - 2450) / 156", 0.0)
        assertEquals(0.0, zeroRate, 0.001)
    }

    @Test
    fun `custom formulas with Bengali digits and operators evaluate accurately`() {
        val custom = FormulaEvaluator.evaluateOtRate("(Salary - ২৫০০) ÷ ১০৪", 12900.0)
        assertEquals(100.0, custom, 0.001)

        val simple = FormulaEvaluator.evaluateOtRate("salary / 208 * 2", 20800.0)
        assertEquals(200.0, simple, 0.001)
    }

    @Test
    fun `invalid formulas fail validation safely`() {
        assertFalse(FormulaEvaluator.evaluateWithStatus("", 15000.0).isValid)
        assertFalse(FormulaEvaluator.evaluateWithStatus("(Salary - 2450", 15000.0).isValid)
        assertFalse(FormulaEvaluator.evaluateWithStatus("Salary + ", 15000.0).isValid)
        assertFalse(FormulaEvaluator.evaluateWithStatus("UnknownVar / 100", 15000.0).isValid)
        assertTrue(FormulaEvaluator.evaluateWithStatus("(Salary - 2450) / 156", 15000.0).isValid)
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
}
