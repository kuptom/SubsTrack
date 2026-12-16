package com.substrack.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.substrack.R
import com.substrack.SubsTrackApp
import com.substrack.data.ReminderConfig
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.hasPeriodicReminders
import com.substrack.data.isReminderActive
import com.substrack.data.isRemindersEnabled
import com.substrack.data.isSnoozed
import com.substrack.data.markAsNotified
import com.substrack.scheduler.ReminderScheduler
import com.substrack.util.DateUtils
import com.substrack.util.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Handles action buttons on reminder notifications via BroadcastReceiver.
 *
 * ACTION_SEND_NOTIFICATION — the reminder alarm target (new single-trigger
 *                            model): after gate checks, sends the reminder
 *                            notification directly from the receiver (no app
 *                            opening) and marks it as sent.
 * ACTION_SNOOZE — dismisses until tomorrow at the subscription's
 *                 reminderTimeHour via viewModel.snoozeUntil; re-arms the
 *                 reminder alarm at the dismissal timestamp.
 * ACTION_DISABLE_REMINDERS — permanently disables reminders for the
 *                            subscription (remindersEnabled = false) and
 *                            cancels its alarm.
 *
 * SNOOZE is re-validated against the current subscription state (exists,
 * active, reminder active per the shared gate, not already snoozed) before
 * executing; stale actions are ignored and their notification cancelled.
 * ACTION_TERMINATE — shows a terminate-confirmation notification (no immediate termination;
 *                    the original reminder stays and the confirmation joins its group)
 * ACTION_CONFIRM_TERMINATE — terminates the subscription and sends an undo notification
 * ACTION_KEEP — keeps the subscription, cancels only the terminate-confirmation notification
 * ACTION_RESTORE — reactivates a terminated subscription (undo)
 */
class NotificationActionReceiver : BroadcastReceiver() {

    private companion object {
        const val TAG = "NotificationActionReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val subscriptionId = intent.getLongExtra("SUBSCRIPTION_ID", -1)
        if (subscriptionId < 0) return

        val app = SubsTrackApp.getApp(context)
        val action = intent.action ?: return

        // Open action: launch the app directly (no coroutine needed)
        if (action == NotificationHelper.ACTION_OPEN) {
            val openIntent = Intent(context, com.substrack.MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                putExtra("OPEN_SUBSCRIPTION_ID", subscriptionId)
            }
            context.startActivity(openIntent)
            return
        }

        // goAsync keeps the receiver alive until the coroutine finishes so the
        // DB/notification work is not killed mid-flight by the system.
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val subscription = app.viewModel.getSubscriptionById(subscriptionId) ?: return@launch

                // === ACTION_SEND_NOTIFICATION — the reminder alarm fired ===
                // Gate checks (new single-trigger model): skip when the
                // subscription is no longer eligible. The alarm may be stale —
                // reminders disabled, snoozed, outside the reminder window,
                // or already notified today.
                if (action == NotificationHelper.ACTION_SEND_NOTIFICATION) {
                    if (!subscription.isActive) {
                        Log.i(TAG, "Skipping send for inactive subscription $subscriptionId")
                        return@launch
                    }
                    // Periodic reminders (INDEFINITE + positive interval) are on
                    // the reminder path even though isRemindersEnabled() excludes
                    // INDEFINITE contracts.
                    val periodic = subscription.hasPeriodicReminders()
                    if (!periodic && !subscription.isRemindersEnabled()) {
                        Log.i(TAG, "Skipping send — reminders disabled for subscription $subscriptionId")
                        return@launch
                    }
                    // Dismissal gate (new single-trigger semantics): a dismissal
                    // suppresses the reminder only if it extends STRICTLY PAST
                    // today's reminder moment — compare against today at
                    // reminderTimeHour, not raw "now". A dismissal exactly AT the
                    // reminder moment is the snooze-day case (snooze re-arms the
                    // alarm at exactly that timestamp), so the reminder MUST fire;
                    // only one extending past it suppresses. Mirrors
                    // ReminderScheduler.getReminderTriggerMillis.
                    val todayReminderTime = Calendar.getInstance().apply {
                        timeInMillis = DateUtils.startOfDay(System.currentTimeMillis())
                        set(Calendar.HOUR_OF_DAY, subscription.reminderTimeHour.coerceIn(0, 23))
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                    val dismissedUntil = subscription.dismissedUntil
                    if (dismissedUntil != null && dismissedUntil > todayReminderTime) {
                        Log.i(TAG, "Skipping send — dismissal $dismissedUntil extends past today's reminder time for subscription $subscriptionId")
                        return@launch
                    }
                    val lastNotified = subscription.lastNotifiedDate
                    if (lastNotified != null &&
                        DateUtils.daysBetween(lastNotified, System.currentTimeMillis()) == 0L
                    ) {
                        Log.i(TAG, "Skipping send — already notified today for subscription $subscriptionId")
                        return@launch
                    }
                    if (!periodic) {
                        val daysLeft = subscription.daysUntilContractExpiry()
                        if (daysLeft < 0) {
                            Log.i(TAG, "Skipping send — contract expired for subscription $subscriptionId")
                            return@launch
                        }
                        // Reminder-window gate: mirrors ProlongationCheckWorker —
                        // the alarm may be stale (armed before the user reduced
                        // reminderDaysBefore), so only send when the contract is
                        // inside the current reminder window.
                        if (daysLeft > subscription.reminderDaysBefore) {
                            Log.i(TAG, "Skipping send — outside reminder window (daysLeft=$daysLeft > ${subscription.reminderDaysBefore}) for subscription $subscriptionId")
                            return@launch
                        }
                    }
                    // Single-trigger model: always use the single reminder_general
                    // channel; the label is the generic localized reminder label.
                    NotificationHelper.sendReminder(
                        context,
                        subscription,
                        context.getString(R.string.notification_label_reminder)
                    )
                    app.viewModel.markNotificationSent(subscriptionId)
                    if (periodic) {
                        // RE-ARM: the periodic reminder has just fired; schedule the
                        // next period. The current trigger is at/past now, so
                        // getReminderTriggerMillis advances to the next anniversary
                        // period and returns a trigger strictly in the future — no
                        // alarm loop is possible.
                        ReminderScheduler.getReminderTriggerMillis(subscription)?.let { next ->
                            ReminderScheduler.scheduleReminder(context, subscriptionId, next)
                        }
                    }
                    return@launch
                }

                // Re-validate the snooze action against the CURRENT subscription
                // state before executing. The notification (and its PendingIntents)
                // may be stale — e.g. the user already snoozed from the app,
                // reminders were turned off, or the contract expired in the meantime.
                // Uses the same shared reminderActive gate as the actions sheet and
                // NotificationHelper, plus two extra checks that only make sense at
                // execution time: the subscription must still be active, and an
                // already-applied snooze (dismissedUntil in the future) means this
                // action is stale and must be ignored.
                //
                // Stale handling: ignore the action, cancel the reminder notification
                // and log gracefully. The pending reminder alarm is deliberately NOT
                // cancelled — when a snooze is already applied, the snooze alarm is
                // armed and must survive; when the subscription is expired/inactive
                // an alarm armed before the state change may still exist, but we
                // deliberately leave it alone — cancelling blindly could kill a valid
                // snooze alarm, and any stale notification posted afterwards carries
                // no action buttons (sendReminder gates them by the same reminderActive
                // check).
                if (action == NotificationHelper.ACTION_SNOOZE) {
                    if (!subscription.isActive) {
                        Log.i(TAG, "Ignoring $action for inactive subscription $subscriptionId")
                        NotificationHelper.cancelReminderNotification(context, subscriptionId)
                        return@launch
                    }
                    if (!subscription.isReminderActive()) {
                        Log.i(TAG, "Ignoring $action — reminder not active for subscription $subscriptionId")
                        NotificationHelper.cancelReminderNotification(context, subscriptionId)
                        return@launch
                    }
                    if (subscription.isSnoozed()) {
                        Log.i(TAG, "Ignoring stale $action — subscription $subscriptionId already snoozed")
                        NotificationHelper.cancelReminderNotification(context, subscriptionId)
                        return@launch
                    }
                }

                when (action) {
                    NotificationHelper.ACTION_SNOOZE -> {
                        // New snooze semantics: remind again tomorrow at the
                        // subscription's reminderTimeHour. snoozeUntil clamps to
                        // the contract expiry and records the REMINDER_ACTION
                        // history; the returned (clamped) timestamp re-arms the
                        // alarm so the reminder re-fires when the snooze ends.
                        val target = tomorrowAtReminderHour(subscription.reminderTimeHour)
                        val snoozedUntil = app.viewModel.snoozeUntil(subscriptionId, target)
                        ReminderScheduler.cancelReminder(context, subscriptionId)
                        if (snoozedUntil != null) {
                            ReminderScheduler.scheduleReminderAfterSnooze(context, subscriptionId, snoozedUntil)
                        }
                        NotificationHelper.cancelReminderNotification(context, subscriptionId)
                    }
                    NotificationHelper.ACTION_DISABLE_REMINDERS -> {
                        // Permanently disable reminders for this subscription and
                        // cancel its alarm (records REMINDER_CONFIG history via
                        // updateReminderConfig).
                        app.viewModel.updateReminderConfig(
                            subscriptionId,
                            ReminderConfig(enabled = false)
                        )
                        ReminderScheduler.cancelReminder(context, subscriptionId)
                        NotificationHelper.cancelReminderNotification(context, subscriptionId)
                    }
                    NotificationHelper.ACTION_TERMINATE -> {
                        // Two-step cancel: show confirmation instead of terminating immediately.
                        // The original reminder notification is kept; the confirmation is a child
                        // in the same group and overwrites itself on repeat taps via FLAG_UPDATE_CURRENT.
                        NotificationHelper.sendTerminateConfirmationNotification(context, subscription)
                    }
                    NotificationHelper.ACTION_CONFIRM_TERMINATE -> {
                        app.viewModel.terminateSubscription(subscriptionId)
                        ReminderScheduler.cancelReminder(context, subscriptionId)
                        NotificationHelper.sendTerminationUndoNotification(context, subscription)
                        NotificationHelper.cancelReminderNotification(context, subscriptionId)
                        NotificationHelper.cancelTerminateConfirmationNotification(context, subscriptionId)
                    }
                    NotificationHelper.ACTION_KEEP -> {
                        // User changed their mind: dismiss only the confirmation notification.
                        NotificationHelper.cancelTerminateConfirmationNotification(context, subscriptionId)
                    }
                    NotificationHelper.ACTION_RESTORE -> {
                        // History row is recorded inside viewModel.restoreSubscription
                        // (action = RESTORE) — no extra record here to avoid duplicates.
                        // Note: undo-restore after terminating a SUSPENDED subscription
                        // returns it to ACTIVE (accepted simplification — the pre-terminate
                        // SUSPENDED state is not remembered).
                        app.viewModel.restoreSubscription(subscriptionId)
                        ReminderScheduler.scheduleAllReminders(context, app.viewModel)
                        val id = NotificationHelper.undoNotificationId(subscriptionId)
                        (context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager)
                            ?.cancel(id)
                    }
                    else -> {
                        // Unknown action, just mark as notified
                        val updated = subscription.markAsNotified()
                        app.viewModel.update(updated)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    /**
     * Tomorrow at [hour] local time — the target of the new snooze semantics
     * ("remind again tomorrow at reminderTimeHour"). DST-safe: shifts by whole
     * calendar days via [DateUtils.shiftDays], then sets the hour components.
     */
    private fun tomorrowAtReminderHour(hour: Int): Long {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = DateUtils.shiftDays(System.currentTimeMillis(), 1)
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return calendar.timeInMillis
    }
}
