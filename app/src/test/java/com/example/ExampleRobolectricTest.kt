package com.example

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.OTEntry
import com.example.ui.theme.MyApplicationTheme
import com.example.util.MonthDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("OVERTIME", appName)
  }

  @Test
  fun `tapping overtime quick response chip populates and saves OT hours`() {
    var savedEntry: OTEntry? = null
    var deletedFlag: Boolean? = null

    composeTestRule.setContent {
      MyApplicationTheme {
        EditOTEntryDialog(
          day = MonthDay(
            dateString = "2026-10-12",
            dayOfMonth = 12,
            dayNameBengali = "সোমবার",
            dayOfWeek = Calendar.MONDAY,
            isHoliday = false,
            isAbsent = false
          ),
          entry = OTEntry(userId = "user1", dateString = "2026-10-12", isAbsent = true),
          hasExistingEntry = false,
          customizeNightBill = true,
          customizeNastaBill = false,
          onDismiss = {},
          onSave = { updated, shouldDelete ->
            savedEntry = updated
            deletedFlag = shouldDelete
          }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ot_quick_chip_5").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("সংরক্ষণ").performClick()
    composeTestRule.waitForIdle()

    assertNotNull(savedEntry)
    assertFalse(deletedFlag ?: true)
    assertEquals(5.0, savedEntry!!.otHour, 0.001)
    assertFalse(savedEntry!!.isAbsent)
    assertFalse(savedEntry!!.isHoliday)
  }
}
