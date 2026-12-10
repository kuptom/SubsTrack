package com.substrack.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.substrack.MainActivity
import com.substrack.data.ReminderPhase
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionDatabase
import com.substrack.data.getContractExpirationDate
import com.substrack.data.isRemindersEnabled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import com.substrack.util.DateUtils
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
            val canExact = Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()
            // On API 31+ without SCHEDULE_EXACT_ALARM permission an exact alarm throws
            // SecurityException, so we fall back to setAndAllowWhileIdle — it still
            // fires in doze/idle and only loses the exact-millisecond timing, which is
            // the closest behavioral match for a reminder (setWindow would additionally
            // introduce an arbitrary delay window).
            when (resolveAlarmMode(Build.VERSION.SDK_INT, canExact)) {
                AlarmMode.EXACT -> {
                    val pendingIntent = buildOpenPendingIntent(context, subscriptionId)
                    if (Build.VERSION.SDK_INT >= 23) {
                        alarmManager.setExactAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP,
                            triggerMillis,
                            pendingIntent
                        )
                    } else {
                        // setExactAndAllowWhileIdle requires API 23; on API 21–22 use
                        // setExact (API 19+). Doze/idle modes don't exist below API 23,
                        // so there is no behavioral loss on those old releases.
                        alarmManager.setExact(
                            AlarmManager.RTC_WAKEUP,
                            triggerMillis,
                            pendingIntent
                        )
                    }
                }
                AlarmMode.INEXACT -> alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerMillis,
                    buildOpenPendingIntent(context, subscriptionId)
                )
            }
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
     * Margin added on top of a snooze/dismissal deadline when re-arming the
     * follow-up reminder alarm (see [scheduleReminderAfterSnooze]).
     *
     * Alarms delivered under Doze (or via the inexact setAndAllowWhileIdle fallback)
     * can arrive late, and the notification pipeline treats "now < dismissedUntil"
     * as "still snoozed". The one-minute margin guarantees the dismissal window has
     * definitely elapsed when the alarm fires, so the re-fired reminder is not
     * suppressed by a few-seconds race against the stored dismissedUntil timestamp.
     */
    const val SNOOZE_ALARM_BUFFER_MS = 60_000L

    /**
     * Re-arm the reminder alarm after a snooze/dismissal so the reminder re-fires
     * when the snooze ends: the alarm fires at [dismissedUntilMillis] plus a small
     * buffer (see [SNOOZE_ALARM_BUFFER_MS]). Any existing alarm for the subscription
     * is replaced (scheduleReminder cancels first).
     */
    fun scheduleReminderAfterSnooze(context: Context, subscriptionId: Long, dismissedUntilMillis: Long) {
        scheduleReminder(context, subscriptionId, dismissedUntilMillis + SNOOZE_ALARM_BUFFER_MS)
    }

    /**
     * Compute the trigger timestamp (ms) for a given phase of a subscription.
     *
     * reminderType-aware: the offset is derived from the SAME phase boundaries as
     * [ReminderPhase.phaseForLeadTime] via [ReminderPhase.leadTimeOffsetDays] —
     * the trigger fires on the first day the phase applies (e.g. leadDays=60 ->
     * WARN_30 at -60d, WARN_14 at -30d, URGENT at -15d, CRITICAL at -10d,
     * FINAL at expiry day), so escalation alarms never fire after the worker
     * already escalated to that phase.
     *
     * When leadDays <= 0 (e.g. CUSTOM without customReminderDays), the legacy fixed
     * thresholds apply: WARN_30: -30d, WARN_14: -14d, URGENT: -7d, CRITICAL: -3d,
     * FINAL: start-of-day of the expiry day itself.
     *
     * The trigger is always a whole number of calendar days before the (normalized,
     * start-of-day) contract expiration date. Returns null if the trigger is in the past.
     */
    fun getPhaseTriggerMillis(subscription: Subscription, phase: ReminderPhase): Long? {
        // INDEFINITE contracts (and disabled reminders) are filtered by isRemindersEnabled.
        if (!subscription.isRemindersEnabled()) return null
        // Expiry is local start-of-day of the expiry day (inclusive-day convention):
        // the subscription is active through the end of that day.
        val expiry = DateUtils.startOfDay(subscription.getContractExpirationDate())
        val leadDays = subscription.reminderType.getReminderDays(subscription.customReminderDays)
        // FINAL fires at the beginning of the expiry day itself (00:00 of the last
        // active day). If start-of-day has already passed when scheduling runs
        // (e.g. later on the expiry day), the past-trigger guard below returns null
        // and the CRITICAL phase covers it.
        val offsetDays = if (leadDays > 0) {
            phase.leadTimeOffsetDays(leadDays)
        } else {
            when (phase) {
                ReminderPhase.WARN_30 -> 30
                ReminderPhase.WARN_14 -> 14
                ReminderPhase.URGENT -> 7
                ReminderPhase.CRITICAL -> 3
                ReminderPhase.FINAL -> 0
            }
        }
        val trigger = DateUtils.shiftDays(expiry, -offsetDays)
        return if (trigger > System.currentTimeMillis()) trigger else null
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
            // Cancel for ALL statuses — a SUSPENDED/TERMINATED subscription must not
            // keep a stale alarm alive either.
            for (sub in subs) {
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
