package com.substrack.workers

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.substrack.SubsTrackApp
import com.substrack.data.daysUntilContractExpiry
import com.substrack.util.NotificationHelper
import com.substrack.viewmodel.SubscriptionViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Worker that checks all active subscriptions and sends notifications
 * for those approaching prolongation.
 */
class ProlongationCheckWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "ProlongationWorker"
    }

    override suspend fun doWork(): Result {
        return try {
            val app = SubsTrackApp.getApp(applicationContext)
            checkSubscriptions(app.viewModel)
            Result.success()
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Error checking subscriptions", e)
            // Return failure instead of retry to avoid infinite retry loops
            // The worker will be retried by WorkManager based on its backoff policy
            Result.failure()
        }
    }

    private suspend fun checkSubscriptions(viewModel: SubscriptionViewModel) {
        val subscriptionsNeedingNotification = viewModel.getSubscriptionsNeedingNotification()

        if (subscriptionsNeedingNotification.isEmpty()) return

        android.util.Log.d(TAG,
            "Found ${subscriptionsNeedingNotification.size} subscriptions needing notification")

        // Send notifications in parallel
        coroutineScope {
            subscriptionsNeedingNotification.map { (sub, phase) ->
                async {
                    try {
                        val daysLeft = sub.daysUntilContractExpiry()
                        val channelId = when {
                            daysLeft >= 14 -> com.substrack.data.ReminderNotificationChannels.GENERAL
                            daysLeft >= 3 -> com.substrack.data.ReminderNotificationChannels.URGENT
                            else -> com.substrack.data.ReminderNotificationChannels.FINAL
                        }
                        val phaseDef = com.substrack.data.ReminderPhaseDef(
                            daysLeft,
                            com.substrack.data.ReminderPhase.getLabel(applicationContext, phase),
                            channelId
                        )

                        NotificationHelper.sendReminder(
                            applicationContext,
                            sub,
                            phaseDef
                        )

                        // Mark as sent in DB
                        viewModel.markNotificationSent(sub.id, phase)

                        android.util.Log.d(TAG,
                            "Notification sent: ${sub.name} - phase $phase")
                    } catch (e: Exception) {
                        android.util.Log.e(TAG,
                            "Error sending notification for ${sub.name}", e)
                    }
                }
            }.awaitAll()
        }

        // Send group summary notification
        try {
            NotificationHelper.sendGroupSummaryNotification(
                applicationContext,
                subscriptionsNeedingNotification.size,
                subscriptionsNeedingNotification.map { it.first }
            )
            android.util.Log.d(TAG, "Group summary notification sent for ${subscriptionsNeedingNotification.size} subscriptions")
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Error sending group summary", e)
        }
    }
}
