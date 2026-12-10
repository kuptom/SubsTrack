package com.substrack.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.substrack.SubsTrackApp
import com.substrack.data.isReminderActive
import com.substrack.data.isSnoozed
import com.substrack.data.markAsNotified
import com.substrack.scheduler.ReminderScheduler
import com.substrack.util.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles action buttons on reminder notifications via BroadcastReceiver.
 *
 * ACTION_PROLONGATE — extends the contract (1 month) via viewModel
 * ACTION_SNOOZE — dismisses until tomorrow noon via viewModel; re-arms the
 *                 reminder alarm so it re-fires when the snooze ends. Kept for
 *                 backward compatibility with notifications posted before the
 *                 snooze button became an in-app deep link; new notifications
 *                 deep-link into the actions sheet instead.
 * ACTION_DISMISS_7D — dismisses for 7 days via viewModel; re-arms the alarm
 * ACTION_DISMISS_30D — dismisses for 30 days via viewModel; re-arms the alarm
 *
 * SNOOZE/DISMISS/PROLONGATE are re-validated against the current subscription
 * state (exists, active, reminder active per the shared gate, not already
 * snoozed) before executing; stale actions are ignored and their notification
 * cancelled.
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

                // Re-validate snooze/dismiss/prolong actions against the CURRENT
                // subscription state before executing. The notification (and its
                // PendingIntents) may be stale — e.g. the user already snoozed from
                // the app, reminders were turned off, or the contract expired in the
                // meantime. Uses the same shared reminderActive gate as the actions
                // sheet and NotificationHelper, plus two extra checks that only make
                // sense at execution time: the subscription must still be active, and
                // an already-applied snooze (dismissedUntil in the future) means this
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
                val isGatedAction = action == NotificationHelper.ACTION_SNOOZE ||
                    action == NotificationHelper.ACTION_DISMISS_7D ||
                    action == NotificationHelper.ACTION_DISMISS_30D ||
                    action == NotificationHelper.ACTION_PROLONGATE
                if (isGatedAction) {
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
                    NotificationHelper.ACTION_PROLONGATE -> {
                        app.viewModel.prolongateSubscription(subscriptionId, 1)
                        ReminderScheduler.cancelReminder(context, subscriptionId)
                        ReminderScheduler.scheduleAllReminders(context, app.viewModel)
                        NotificationHelper.cancelReminderNotification(context, subscriptionId)
                    }
                    NotificationHelper.ACTION_SNOOZE -> {
                        // Snooze until tomorrow noon (records SNOOZE history) and re-arm
                        // the reminder alarm at the new dismissal time so the reminder
                        // re-fires when the snooze ends.
                        val snoozedUntil = app.viewModel.snoozeUntilTomorrowNoon(subscriptionId)
                        ReminderScheduler.cancelReminder(context, subscriptionId)
                        if (snoozedUntil != null) {
                            ReminderScheduler.scheduleReminderAfterSnooze(context, subscriptionId, snoozedUntil)
                        }
                        NotificationHelper.cancelReminderNotification(context, subscriptionId)
                    }
                    NotificationHelper.ACTION_DISMISS_7D -> {
                        // Dismiss for 7 days (records DISMISS history) and re-arm the
                        // reminder alarm at the new dismissal time.
                        val dismissedUntil = app.viewModel.dismissForDays(subscriptionId, 7)
                        ReminderScheduler.cancelReminder(context, subscriptionId)
                        if (dismissedUntil != null) {
                            ReminderScheduler.scheduleReminderAfterSnooze(context, subscriptionId, dismissedUntil)
                        }
                        NotificationHelper.cancelReminderNotification(context, subscriptionId)
                    }
                    NotificationHelper.ACTION_DISMISS_30D -> {
                        // Dismiss for 30 days (records DISMISS history) and re-arm the
                        // reminder alarm at the new dismissal time.
                        val dismissedUntil = app.viewModel.dismissForDays(subscriptionId, 30)
                        ReminderScheduler.cancelReminder(context, subscriptionId)
                        if (dismissedUntil != null) {
                            ReminderScheduler.scheduleReminderAfterSnooze(context, subscriptionId, dismissedUntil)
                        }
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
                        context.getSystemService(android.app.NotificationManager::class.java)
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
}
