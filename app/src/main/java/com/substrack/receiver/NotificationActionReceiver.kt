package com.substrack.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.substrack.SubsTrackApp
import com.substrack.data.dismissForDays
import com.substrack.data.dismissUntilTomorrowNoon
import com.substrack.data.markAsNotified
import com.substrack.util.NotificationHelper

/**
 * Handles action buttons on reminder notifications.
 * 
 * PROLONGATE_{id} — marks as notified, clears dismissal
 * SNOOZE_{id} — dismisses until tomorrow noon
 * DISMISS_7D_{id} — dismisses for 7 days
 * DISMISS_30D_{id} — dismisses for 30 days
 * TERMINATE_{id} — terminates the subscription
 */
class NotificationActionReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "NotificationActionReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val subscriptionId = intent.getLongExtra("SUBSCRIPTION_ID", -1)
        if (subscriptionId < 0) return

        val app = SubsTrackApp.getApp(context)
        val action = intent.action ?: return

        android.util.Log.d(TAG, "Action received: $action for subscription $subscriptionId")

        kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val subscription = app.viewModel.getSubscriptionById(subscriptionId) ?: return@launch
            
            when {
                action.startsWith("PROLONGATE_") -> {
                    val updated = subscription.markAsNotified().copy(dismissedUntil = null)
                    app.viewModel.update(updated)
                    app.viewModel.recordNotificationHistory(
                        subscriptionId = subscriptionId,
                        phase = subscription.lastNotifiedPhase ?: com.substrack.data.ReminderPhase.WARN_30,
                        action = com.substrack.data.NotificationAction.PROLONGATE,
                        actionDetails = "Prodlouženo"
                    )
                }
                action.startsWith("SNOOZE_") -> {
                    val updated = subscription.dismissUntilTomorrowNoon()
                    app.viewModel.update(updated)
                    app.viewModel.recordNotificationHistory(
                        subscriptionId = subscriptionId,
                        phase = subscription.lastNotifiedPhase ?: com.substrack.data.ReminderPhase.WARN_30,
                        action = com.substrack.data.NotificationAction.SNOOZE,
                        actionDetails = "Odloženo do zítra"
                    )
                }
                action == NotificationHelper.ACTION_DISMISS_7D -> {
                    val updated = subscription.dismissForDays(7)
                    app.viewModel.update(updated)
                    app.viewModel.recordNotificationHistory(
                        subscriptionId = subscriptionId,
                        phase = subscription.lastNotifiedPhase ?: com.substrack.data.ReminderPhase.WARN_30,
                        action = com.substrack.data.NotificationAction.DISMISS,
                        actionDetails = "Odloženo na 7 dní",
                        dismissDuration = 7
                    )
                }
                action == NotificationHelper.ACTION_DISMISS_30D -> {
                    val updated = subscription.dismissForDays(30)
                    app.viewModel.update(updated)
                    app.viewModel.recordNotificationHistory(
                        subscriptionId = subscriptionId,
                        phase = subscription.lastNotifiedPhase ?: com.substrack.data.ReminderPhase.WARN_30,
                        action = com.substrack.data.NotificationAction.DISMISS,
                        actionDetails = "Odloženo na 30 dní",
                        dismissDuration = 30
                    )
                }
                action == NotificationHelper.ACTION_TERMINATE -> {
                    val updated = subscription.copy(isActive = false)
                    app.viewModel.update(updated)
                    app.viewModel.recordNotificationHistory(
                        subscriptionId = subscriptionId,
                        phase = subscription.lastNotifiedPhase ?: com.substrack.data.ReminderPhase.WARN_30,
                        action = com.substrack.data.NotificationAction.TERMINATE,
                        actionDetails = "Služba zrušena"
                    )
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
