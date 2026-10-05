package com.substrack.workers

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.substrack.SubsTrackApp
import com.substrack.data.ReminderPhaseDef
import com.substrack.data.Subscription
import com.substrack.data.getReminderConfig
import com.substrack.data.isRemindersEnabled
import com.substrack.data.needsReminderCheck
import com.substrack.util.NotificationHelper
import java.util.concurrent.TimeUnit

/**
 * Periodic worker that checks all subscriptions and fires notifications as needed.
 * Replaces AlarmManager per-phase scheduling with a single WorkManager job.
 */
class ReminderCheckWorker(
    private val context: Context,
    params: androidx.work.WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "ReminderCheckWorker"
        const val WORK_TAG = "reminder_check"

        /** Schedule periodic check (every 6 hours). */
        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<ReminderCheckWorker>(6, TimeUnit.HOURS)
                .addTag(WORK_TAG)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(
                    WORK_TAG,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
            Log.d(TAG, "Periodic reminder check scheduled (every 6h)")
        }

        /** Cancel all pending reminder work. */
        fun cancelAll(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_TAG)
        }
    }

    override suspend fun doWork(): Result {
        return try {
            val app = SubsTrackApp.getApp(applicationContext)
            val subscriptions = app.viewModel.subscriptionsFlow.value ?: emptyList()

            for (sub in subscriptions) {
                if (!sub.isActive) continue
                if (!sub.needsReminderCheck()) continue

                val phase = getPhaseForSubscription(sub)
                if (phase != null) {
                    sendNotificationForPhase(app, sub, phase)
                }
            }

            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Error in reminder check worker", e)
            Result.retry()
        }
    }

    /**
     * Determine which phase should fire for this subscription right now.
     * Returns the highest-priority active phase (most urgent).
     */
    private fun getPhaseForSubscription(sub: Subscription): ReminderPhaseDef? {
        if (!sub.isRemindersEnabled()) return null

        val config = sub.getReminderConfig()
        val daysLeft = sub.daysUntilContractExpiry()
        if (daysLeft < 0) return null

        // Find the most urgent active phase
        return config.phases
            .filter { it.daysBeforeExpiry <= daysLeft }
            .sortedBy { it.daysBeforeExpiry }  // ascending = most urgent first
            .firstOrNull()
    }

    /**
     * Send a notification for the given phase and mark as sent.
     */
    private suspend fun sendNotificationForPhase(
        app: SubsTrackApp,
        sub: Subscription,
        phase: ReminderPhaseDef
    ) {
        try {
            NotificationHelper.sendReminder(
                applicationContext,
                sub,
                phase
            )
            app.viewModel.markReminderSent(sub.id, phase.daysBeforeExpiry)
            Log.d(TAG, "Reminder sent: ${sub.name} - ${phase.label} (${phase.daysBeforeExpiry}d)")
        } catch (e: Exception) {
            Log.e(TAG, "Error sending reminder for ${sub.name}", e)
        }
    }
}
