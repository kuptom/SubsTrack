package com.substrack.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.substrack.SubsTrackApp
import com.substrack.data.ReminderPhase
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.dismissForDays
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
 * ACTION_SNOOZE — dismisses until tomorrow noon
 * ACTION_DISMISS_7D — dismisses for 7 days
 * ACTION_DISMISS_30D — dismisses for 30 days
 * ACTION_TERMINATE — terminates the subscription and sends an undo notification
 * ACTION_RESTORE — reactivates a terminated subscription (undo)
 */
class NotificationActionReceiver : BroadcastReceiver() {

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

        CoroutineScope(Dispatchers.IO).launch {
            val subscription = app.viewModel.getSubscriptionById(subscriptionId) ?: return@launch

            when (action) {
                NotificationHelper.ACTION_PROLONGATE -> {
                    app.viewModel.prolongateSubscription(subscriptionId, 1)
                    ReminderScheduler.cancelReminder(context, subscriptionId)
                    ReminderScheduler.scheduleAllReminders(context, app.viewModel)
                    NotificationHelper.cancelReminderNotification(context, subscriptionId)
                }
                NotificationHelper.ACTION_SNOOZE -> {
                    app.viewModel.snoozeUntilTomorrowNoon(subscriptionId)
                    ReminderScheduler.cancelReminder(context, subscriptionId)
                    NotificationHelper.cancelReminderNotification(context, subscriptionId)
                }
                NotificationHelper.ACTION_DISMISS_7D -> {
                    val updated = subscription.dismissForDays(7)
                    app.viewModel.update(updated)
                    app.viewModel.recordNotificationHistory(
                        subscriptionId = subscriptionId,
                        phase = ReminderPhase.fromDaysLeft(subscription.daysUntilContractExpiry()) ?: ReminderPhase.WARN_14,
                        action = com.substrack.data.NotificationAction.DISMISS,
                        actionDetails = context.getString(com.substrack.R.string.action_details_snooze_7d),
                        dismissDuration = 7
                    )
                    ReminderScheduler.cancelReminder(context, subscriptionId)
                    NotificationHelper.cancelReminderNotification(context, subscriptionId)
                }
                NotificationHelper.ACTION_DISMISS_30D -> {
                    val updated = subscription.dismissForDays(30)
                    app.viewModel.update(updated)
                    app.viewModel.recordNotificationHistory(
                        subscriptionId = subscriptionId,
                        phase = ReminderPhase.fromDaysLeft(subscription.daysUntilContractExpiry()) ?: ReminderPhase.WARN_14,
                        action = com.substrack.data.NotificationAction.DISMISS,
                        actionDetails = context.getString(com.substrack.R.string.action_details_snooze_30d),
                        dismissDuration = 30
                    )
                    ReminderScheduler.cancelReminder(context, subscriptionId)
                    NotificationHelper.cancelReminderNotification(context, subscriptionId)
                }
                NotificationHelper.ACTION_TERMINATE -> {
                    app.viewModel.terminateSubscription(subscriptionId)
                    ReminderScheduler.cancelReminder(context, subscriptionId)
                    NotificationHelper.sendTerminationUndoNotification(context, subscription)
                    NotificationHelper.cancelReminderNotification(context, subscriptionId)
                }
                NotificationHelper.ACTION_RESTORE -> {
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
        }
    }
}
