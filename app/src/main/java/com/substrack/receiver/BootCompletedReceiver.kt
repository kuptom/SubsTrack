package com.substrack.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.substrack.data.SubscriptionDatabase
import com.substrack.data.hasPeriodicReminders
import com.substrack.data.isRemindersEnabled
import com.substrack.scheduler.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

/**
 * Re-arms reminder alarms after a device reboot.
 *
 * AlarmManager alarms do not survive a reboot, so after BOOT_COMPLETED every
 * active subscription with reminders enabled gets its alarm re-scheduled via
 * [ReminderScheduler.scheduleReminder] — the same single-trigger model used by
 * [ReminderScheduler.scheduleAllReminders] (exact/inexact alarm mode resolution
 * is handled inside scheduleReminder).
 *
 * The DAO is read directly (same pattern as [ReminderScheduler.scheduleAllReminders])
 * instead of SubsTrackApp.viewModel to avoid the singleton race during boot.
 * goAsync() keeps the receiver alive until the DB/alarm work finishes.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    private companion object {
        const val TAG = "BootCompletedReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        // goAsync keeps the receiver alive until the coroutine finishes so the
        // DB/alarm work is not killed mid-flight by the system.
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val subs = SubscriptionDatabase.getDatabase(context).subscriptionDao()
                    .getAllSubscriptions().first()
                for (sub in subs) {
                    // Periodic reminders (INDEFINITE + positive interval) are
                    // included even though isRemindersEnabled() excludes INDEFINITE.
                    if (!sub.isActive || (!sub.isRemindersEnabled() && !sub.hasPeriodicReminders())) continue
                    ReminderScheduler.getReminderTriggerMillis(sub)?.let { trigger ->
                        ReminderScheduler.scheduleReminder(context, sub.id, trigger)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to re-arm reminder alarms after boot", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}