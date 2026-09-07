package com.substrack.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.substrack.SubsTrackApp
import com.substrack.data.Subscription
import com.substrack.data.isWithinCancellationWindow
import com.substrack.util.NotificationHelper
import com.substrack.viewmodel.SubscriptionViewModel
import kotlinx.coroutines.flow.first

/**
 * Worker that checks all active subscriptions and sends notifications
 * for those approaching prolongation.
 */
class ProlongationCheckWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            val app = SubsTrackApp.getApp(applicationContext)
            checkSubscriptions(app.viewModel)
            Result.success()
        } catch (e: Exception) {
            // If there's an error, retry
            Result.retry()
        }
    }

    private suspend fun checkSubscriptions(viewModel: SubscriptionViewModel) {
        val subscriptions = viewModel.subscriptionsFlow.first() ?: return
        
        for (subscription in subscriptions) {
            if (subscription.isActive && subscription.isWithinCancellationWindow()) {
                NotificationHelper.sendProlongationReminder(
                    applicationContext,
                    subscription
                )
            }
        }
    }
}
