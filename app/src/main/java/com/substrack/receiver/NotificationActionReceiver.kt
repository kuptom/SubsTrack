package com.substrack.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.substrack.SubsTrackApp
import com.substrack.data.Subscription
import com.substrack.data.clearDismissal
import com.substrack.data.dismissUntilTomorrowNoon
import com.substrack.data.markAsNotified
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Handles action buttons on prolongation notification.
 * 
 * PROLONGATE_{id} — marks as notified, clears dismissal
 * SNOOZE_{id} — dismisses until tomorrow noon
 */
class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val subscriptionId = intent.getLongExtra("SUBSCRIPTION_ID", -1)
        if (subscriptionId < 0) return

        val app = SubsTrackApp.getApp(context)
        val action = intent.action ?: return

        CoroutineScope(Dispatchers.IO).launch {
            val subscription = app.viewModel.getSubscriptionById(subscriptionId) ?: return@launch
            
            when {
                action.startsWith("PROLONGATE_") -> {
                    // Mark as notified, clear dismissal re-enables notifications for next cycle
                    val updated = subscription.markAsNotified().clearDismissal()
                    app.viewModel.update(updated)
                }
                action.startsWith("SNOOZE_") -> {
                    // Dismiss until tomorrow noon
                    val updated = subscription.dismissUntilTomorrowNoon()
                    app.viewModel.update(updated)
                }
            }
        }
    }
}
