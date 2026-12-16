package com.substrack.scheduler

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.substrack.MainActivity
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionDatabase
import com.substrack.data.getPeriodicReminderTriggerDayMillis
import com.substrack.data.getReminderTriggerDayMillis
import com.substrack.data.hasPeriodicReminders
import com.substrack.data.isRemindersEnabled
import com.substrack.receiver.NotificationActionReceiver
import com.substrack.util.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import com.substrack.util.DateUtils
import com.substrack.viewmodel.SubscriptionViewModel
import java.util.Calendar

/**
 * Schedules reminder notifications for subscriptions approaching contract expiry.
 *
 * Single-trigger model: one AlarmManager alarm per subscription fires at
 * expiry − reminderDaysBefore days + reminderTimeHour; the alarm targets
 * [NotificationActionReceiver], which sends the notification directly (no app
 * opening). [ProlongationCheckWorker] is a periodic fallback for lost alarms.
 */
object ReminderScheduler {

    private const val TAG = "ReminderScheduler"

    /**
     * Request-code base for the reminder-alarm broadcast PendingIntent. Must stay
     * in sync with [NotificationHelper]'s private BROADCAST_REQUEST_CODE_BASE:
     * request code = base + subscriptionId * 16 + actionIndex, where the alarm
     * uses actionIndex 9 ([NotificationHelper.ACTION_SEND_NOTIFICATION]).
     */
    private const val BROADCAST_REQUEST_CODE_BASE = 10_000_000

    /** Action index of [NotificationHelper.ACTION_SEND_NOTIFICATION] (< 16). */
    private const val SEND_NOTIFICATION_ACTION_INDEX = 9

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
     * Build the broadcast PendingIntent the reminder alarm fires: it targets
     * [NotificationActionReceiver] with [NotificationHelper.ACTION_SEND_NOTIFICATION],
     * which sends the notification directly from the receiver (no app opening).
     *
     * Request code follows the existing per-(subscription, action) scheme:
     * 10M base + subscriptionId * 16 + actionIndex 9 (see [NotificationHelper.actionIndex]).
     */
    fun buildSendNotificationPendingIntent(context: Context, subscriptionId: Long): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = NotificationHelper.ACTION_SEND_NOTIFICATION
            putExtra("SUBSCRIPTION_ID", subscriptionId)
        }
        return PendingIntent.getBroadcast(
            context,
            BROADCAST_REQUEST_CODE_BASE + subscriptionId.toInt() * 16 + SEND_NOTIFICATION_ACTION_INDEX,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Schedule a reminder alarm for the given subscription at [triggerMillis].
     */
    fun scheduleReminder(context: Context, subscriptionId: Long, triggerMillis: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return
        try {
            alarmManager.cancel(buildSendNotificationPendingIntent(context, subscriptionId))
            val canExact = Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()
            // On API 31+ without SCHEDULE_EXACT_ALARM permission an exact alarm throws
            // SecurityException, so we fall back to setAndAllowWhileIdle — it still
            // fires in doze/idle and only loses the exact-millisecond timing, which is
            // the closest behavioral match for a reminder (setWindow would additionally
            // introduce an arbitrary delay window).
            when (resolveAlarmMode(Build.VERSION.SDK_INT, canExact)) {
                AlarmMode.EXACT -> {
                    val pendingIntent = buildSendNotificationPendingIntent(context, subscriptionId)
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
                AlarmMode.INEXACT -> {
                    // setAndAllowWhileIdle requires API 23, but resolveAlarmMode
                    // (see AlarmMode.kt) only returns INEXACT when apiLevel >= 31,
                    // so this call is safe; lint cannot prove it.
                    @SuppressLint("NewApi")
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerMillis,
                        buildSendNotificationPendingIntent(context, subscriptionId)
                    )
                }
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
            alarmManager.cancel(buildSendNotificationPendingIntent(context, subscriptionId))
            // Also cancel the legacy app-opening PendingIntent so alarms armed by
            // older builds do not survive the migration.
            alarmManager.cancel(buildOpenPendingIntent(context, subscriptionId))
        } catch (e: SecurityException) {
            android.util.Log.e(TAG, "Failed to cancel reminder for $subscriptionId", e)
        }
    }

    /**
     * Re-arm the reminder alarm after a snooze/dismissal: the alarm fires directly
     * at [dismissedUntilMillis] — the snooze/dismissal path stores the exact
     * reminder-time timestamp (e.g. tomorrow at reminderTimeHour), so no extra
     * buffer is needed; the receiver's "dismissedUntil in the future" gate only
     * suppresses alarms that fire strictly before the deadline, and AlarmManager
     * never fires early. Any existing alarm for the subscription is replaced
     * (scheduleReminder cancels first).
     */
    fun scheduleReminderAfterSnooze(context: Context, subscriptionId: Long, dismissedUntilMillis: Long) {
        scheduleReminder(context, subscriptionId, dismissedUntilMillis)
    }

    /**
     * Compute the single-trigger reminder timestamp for the new reminder model:
     * [Subscription.getReminderTriggerDayMillis] (start-of-day of the contract
     * expiry minus [Subscription.reminderDaysBefore] whole calendar days, DST-safe
     * Calendar arithmetic) plus [Subscription.reminderTimeHour] hours.
     *
     * Returns null when reminders are disabled, reminderDaysBefore <= 0, a
     * dismissal extends STRICTLY PAST today's reminder moment (a dismissal
     * exactly at it is the snooze-day case and does NOT suppress), or the
     * computed trigger is already in the past.
     *
     * INDEFINITE contracts: on the PERIODIC path when
     * [Subscription.hasPeriodicReminders] (positive reminderIntervalMonths) —
     * the trigger is the next anniversary minus reminderDaysBefore, advanced to
     * the next period when the current one has already passed. Otherwise
     * (null/non-positive interval) the legacy behavior applies: no reminder.
     */
    fun getReminderTriggerMillis(subscription: Subscription): Long? {
        if (subscription.hasPeriodicReminders()) {
            if (subscription.reminderDaysBefore <= 0) return null
            return getPeriodicReminderTriggerMillis(subscription)
        }
        if (!subscription.isRemindersEnabled()) return null
        if (subscription.reminderDaysBefore <= 0) return null
        // Trigger day: start-of-day of expiry shifted by whole calendar days
        // (DateUtils.shiftDays uses Calendar arithmetic — DST-safe). Null for
        // INDEFINITE contracts (also filtered by isRemindersEnabled above).
        val triggerDay = subscription.getReminderTriggerDayMillis() ?: return null
        val hour = subscription.reminderTimeHour.coerceIn(0, 23)
        // Dismissed check: a dismissal suppresses the reminder only if it extends
        // STRICTLY PAST today's reminder moment — compare against today at
        // reminderTimeHour, not raw "now". A dismissal set exactly AT today's
        // reminder moment is the snooze-day case (snoozeUntil targets tomorrow at
        // reminderTimeHour, which re-arms this alarm at exactly that timestamp),
        // so the reminder MUST fire; only a dismissal extending past it suppresses.
        val todayReminderTime = Calendar.getInstance().apply {
            timeInMillis = DateUtils.startOfDay(System.currentTimeMillis())
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        if ((subscription.dismissedUntil ?: 0L) > todayReminderTime) return null
        // Add the reminder hour via Calendar (not raw millis arithmetic) so a DST
        // transition on the trigger day is handled correctly.
        val trigger = Calendar.getInstance().apply {
            timeInMillis = triggerDay
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        return if (trigger > System.currentTimeMillis()) trigger else null
    }

    /**
     * Periodic reminder trigger for INDEFINITE contracts with a positive
     * [Subscription.reminderIntervalMonths] (see [Subscription.hasPeriodicReminders]).
     *
     * The trigger day comes from [Subscription.getPeriodicReminderTriggerDayMillis]
     * (next anniversary of startDate, DST-safe Calendar arithmetic, minus
     * reminderDaysBefore). The reminder hour is applied via Calendar — same
     * DST-safe approach as the legacy path.
     *
     * Dismissal semantics mirror [getReminderTriggerMillis]: a dismissal
     * suppresses the reminder only when it extends STRICTLY PAST today's
     * reminder moment.
     *
     * If the trigger moment has already passed today (e.g. the alarm fired and
     * this is the re-arm path), the next period is computed by adding the whole
     * interval in months to the trigger day — Calendar arithmetic, DST-safe.
     * Each iteration advances at least one month, so the loop always terminates
     * with a trigger strictly in the future.
     */
    private fun getPeriodicReminderTriggerMillis(subscription: Subscription): Long? {
        val interval = subscription.reminderIntervalMonths ?: return null
        val hour = subscription.reminderTimeHour.coerceIn(0, 23)
        // Dismissed check — identical semantics to the legacy path: compare
        // dismissedUntil against today at reminderTimeHour (a dismissal exactly
        // at it is the snooze-day case and does NOT suppress).
        val todayReminderTime = Calendar.getInstance().apply {
            timeInMillis = DateUtils.startOfDay(System.currentTimeMillis())
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        if ((subscription.dismissedUntil ?: 0L) > todayReminderTime) return null

        var triggerDay = subscription.getPeriodicReminderTriggerDayMillis() ?: return null
        while (true) {
            // Add the reminder hour via Calendar (not raw millis arithmetic) so a
            // DST transition on the trigger day is handled correctly.
            val trigger = Calendar.getInstance().apply {
                timeInMillis = triggerDay
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            if (trigger > System.currentTimeMillis()) return trigger
            // Trigger already passed today — advance to the next period.
            // [triggerDay] already includes the −reminderDaysBefore shift (it is
            // "anniversary − reminderDaysBefore"), so adding the whole interval in
            // months to it lands exactly on the next period's trigger day
            // (Calendar month arithmetic, DST-safe). Shifting by reminderDaysBefore
            // AGAIN here would subtract the lead time twice — do not do it.
            val next = Calendar.getInstance().apply { timeInMillis = triggerDay }
            next.add(Calendar.MONTH, interval)
            triggerDay = next.timeInMillis
        }
    }

    /**
     * Schedule the single-trigger reminder alarm for every active subscription
     * with reminders enabled, via [getReminderTriggerMillis]: one alarm per
     * subscription at expiry − reminderDaysBefore days + reminderTimeHour.
     *
     * [viewModel] is kept for API compatibility with existing callers; the fresh
     * DB state is read directly through the DAO (same pattern as
     * [rescheduleAfterImport]).
     */
    fun scheduleAllReminders(context: Context, viewModel: SubscriptionViewModel) {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            val subs = try {
                SubscriptionDatabase.getDatabase(context).subscriptionDao()
                    .getAllSubscriptions().first()
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Failed to load subscriptions for scheduling", e)
                return@launch
            }
            for (sub in subs) {
                // Periodic reminders (INDEFINITE + positive interval) are included
                // even though isRemindersEnabled() excludes INDEFINITE contracts.
                if (!sub.isActive || (!sub.isRemindersEnabled() && !sub.hasPeriodicReminders())) continue
                getReminderTriggerMillis(sub)?.let { trigger ->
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
