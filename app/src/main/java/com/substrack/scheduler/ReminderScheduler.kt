package com.substrack.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.substrack.MainActivity
import com.substrack.data.ReminderPhase
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionDatabase
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.isRemindersEnabled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import com.substrack.viewmodel.SubscriptionViewModel

/**
 * Schedules reminder notifications for subscriptions approaching contract expiry.
 *
 * Uses AlarmManager to fire a one-time alarm at the right moment before each
 * notification phase (e.g., 14 days, 7 days, final day). The actual notification
 * sending is delegated to ProlongationCheckWorker via NotificationHelper.
 */
object ReminderScheduler {

    private const val TAG = "ReminderScheduler"

    /** Build a PendingIntent that opens the app at the subscription's screen. */
    fun buildOpenPendingIntent(context: Context, subscriptionId: Long): PendingIntent {
        return Intent(context, MainActivity::class.java).let { intent ->
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            intent.putExtra("OPEN_SUBSCRIPTION_ID", subscriptionId)
            PendingIntent.getActivity(
                context,
                (subscriptionId xor 0x7FFFFFFF).toInt(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }

    /**
     * Schedule a reminder alarm for the given subscription at [triggerMillis].
     */
    fun scheduleReminder(context: Context, subscriptionId: Long, triggerMillis: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return
        try {
            alarmManager.cancel(buildOpenPendingIntent(context, subscriptionId))
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerMillis,
                buildOpenPendingIntent(context, subscriptionId)
            )
        } catch (e: SecurityException) {
            android.util.Log.e(TAG, "Failed to schedule reminder for $subscriptionId", e)
        }
    }

    /**
     * Cancel any scheduled reminder alarm for a subscription.
     */
    fun cancelReminder(context: Context, subscriptionId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return
        try {
            alarmManager.cancel(buildOpenPendingIntent(context, subscriptionId))
        } catch (e: SecurityException) {
            android.util.Log.e(TAG, "Failed to cancel reminder for $subscriptionId", e)
        }
    }

    /**
     * Compute the trigger timestamp (ms) for a given phase of a subscription.
     */
    fun getPhaseTriggerMillis(subscription: Subscription, phase: ReminderPhase): Long? {
        if (!subscription.isRemindersEnabled()) return null
        val daysLeft = subscription.daysUntilContractExpiry()
        if (daysLeft < 0) return null
        val now = System.currentTimeMillis()
        val millisPerDay = 86_400_000L
        return when (phase) {
            ReminderPhase.WARN_30 -> now + (minOf(daysLeft, 30).coerceAtLeast(1)) * millisPerDay
            ReminderPhase.WARN_14 -> now + (minOf(daysLeft, 14).coerceAtLeast(1)) * millisPerDay
            ReminderPhase.URGENT -> now + (minOf(daysLeft, 7).coerceAtLeast(1)) * millisPerDay
            ReminderPhase.CRITICAL -> now + (minOf(daysLeft, 3).coerceAtLeast(1)) * millisPerDay
            ReminderPhase.FINAL -> subscription.contractEndDate?.let { it - 3600000L } ?: null
        }
    }

    /**
     * Schedule reminders for all subscriptions that need a notification.
     */
    fun scheduleAllReminders(context: Context, viewModel: SubscriptionViewModel) {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val subs = try {
                viewModel.getSubscriptionsNeedingNotification()
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Failed to load subscriptions for scheduling", e)
                return@launch
            }
            for ((sub, phase) in subs) {
                getPhaseTriggerMillis(sub, phase)?.let { trigger ->
                    scheduleReminder(context, sub.id, trigger)
                }
            }
        }
    }

    /**
     * Cancel all scheduled reminders (e.g., on subscription deletion).
     */
    fun cancelAllReminders(context: Context, viewModel: SubscriptionViewModel) {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val subs = try {
                viewModel.subscriptions.first()
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Failed to load subscriptions for cancellation", e)
                return@launch
            }
            for (sub in subs.filter { it.isActive }) {
                cancelReminder(context, sub.id)
            }
        }
    }

    /**
     * Cancel alarms for subscription ids that are no longer live after a backup import.
     * [staleSubscriptionIds] is the set of ids captured BEFORE the import; any id in it
     * that is not present in [liveSubscriptionIds] gets its alarm cancelled.
     *
     * Note: the periodic "prolongation_check" WorkManager worker is global (not per
     * subscription) and is intentionally left untouched.
     */
    fun cancelStaleReminders(
        context: Context,
        staleSubscriptionIds: Set<Long>,
        liveSubscriptionIds: Set<Long>
    ) {
        val stale = staleSubscriptionIds - liveSubscriptionIds
        for (id in stale) {
            cancelReminder(context, id)
        }
    }

    /**
     * Cancel alarms for stale subscriptions and then schedule reminders for the live
     * set, reading fresh DB state. Used after a backup/restore import.
     */
    fun rescheduleAfterImport(
        context: Context,
        viewModel: SubscriptionViewModel,
        staleSubscriptionIds: Set<Long> = emptySet()
    ) {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val live = try {
                SubscriptionDatabase.getDatabase(context).subscriptionDao()
                    .getAllSubscriptions().first()
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Failed to load subscriptions after import", e)
                return@launch
            }
            cancelStaleReminders(context, staleSubscriptionIds, live.mapTo(mutableSetOf()) { it.id })
            scheduleAllReminders(context, viewModel)
        }
    }
}
