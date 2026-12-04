package com.example.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            if (ReminderHelper.isEnabled(context)) {
                ReminderHelper.ensureNotificationChannel(context)
                ReminderHelper.scheduleDailyReminder(
                    context,
                    ReminderHelper.getHour(context),
                    ReminderHelper.getMinute(context)
                )
            }
            return
        }

        if (!ReminderHelper.isEnabled(context)) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Reschedule for the next day immediately
                ReminderHelper.scheduleDailyReminder(
                    context,
                    ReminderHelper.getHour(context),
                    ReminderHelper.getMinute(context)
                )

                val todayDateString = DateUtils.getCurrentDateString()
                val activeUser = ReminderHelper.getActiveUser(context)
                val todayEntry = AppDatabase.getDatabase(context)
                    .otEntryDao()
                    .getEntryByDate(activeUser, todayDateString)

                // If today's OT field is blank (no entry saved yet), send reminder notification
                if (todayEntry == null) {
                    ReminderHelper.showMissingOtNotification(context, todayDateString)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                pendingResult.finish()
            }
        }
    }
}
