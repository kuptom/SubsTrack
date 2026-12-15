package com.substrack.workers

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.substrack.R
import com.substrack.SubsTrackApp
import com.substrack.data.ContractDurationType
import com.substrack.data.daysUntilContractExpiry
import com.substrack.util.DateUtils
import com.substrack.util.NotificationHelper
import com.substrack.viewmodel.SubscriptionViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.util.Calendar

/**
 * Worker that checks all active subscriptions and sends notifications
 * for those approaching prolongation.
 *
 * Fallback safety net for the new single-trigger reminder model
 * (Subscription.reminderDaysBefore / reminderTimeHour): the primary path is
 * the per-subscription alarm handled by NotificationActionReceiver
 * (ACTION_SEND_NOTIFICATION). This worker runs every 12h to catch alarms lost
 * to reboot, Doze, or denied exact-alarm permission. Its gating mirrors the
 * receiver exactly: within the reminderDaysBefore window, current time at or
 * past today's reminderTimeHour, not snoozed, and not already notified today.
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
        val subscriptions = viewModel.getActiveSubscriptionsForReminders()

        if (subscriptions.isEmpty()) return

        android.util.Log.d(TAG,
            "Checking ${subscriptions.size} active subscriptions with reminders enabled")

        val now = System.currentTimeMillis()

        // Send notifications in parallel; collect the ones actually sent.
        val sent = coroutineScope {
            subscriptions.map { sub ->
                async {
                    try {
                        if (!shouldSendReminder(sub, now)) {
                            return@async null
                        }
                        // Mirror NotificationActionReceiver's ACTION_SEND_NOTIFICATION:
                        // send on the single general channel, then mark as sent.
                        val daysLeft = sub.daysUntilContractExpiry()
                        NotificationHelper.sendReminder(
                            applicationContext,
                            sub,
                            applicationContext.getString(R.string.notification_label_reminder)
                        )

                        // Mark as sent in DB (records REMINDER_SENT history)
                        viewModel.markNotificationSent(sub.id)

                        android.util.Log.d(TAG,
                            "Reminder sent: ${sub.name} (${daysLeft} days left)")
                        sub
                    } catch (e: Exception) {
                        android.util.Log.e(TAG,
                            "Error sending notification for ${sub.name}", e)
                        null
                    }
                }
            }.awaitAll().filterNotNull()
        }

        if (sent.isEmpty()) {
            android.util.Log.d(TAG, "No reminders due")
            return
        }

        // Send group summary notification for the reminders actually sent
        try {
            NotificationHelper.sendGroupSummaryNotification(
                applicationContext,
                sent.size,
                sent
            )
            android.util.Log.d(TAG, "Group summary notification sent for ${sent.size} subscriptions")
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Error sending group summary", e)
        }
    }

    /**
     * Gate checks for the new single-trigger model — mirrors
     * NotificationActionReceiver's ACTION_SEND_NOTIFICATION handling:
     *  - skip INDEFINITE contracts and non-positive reminderDaysBefore
     *  - skip while dismissed (dismissedUntil strictly past today's reminder
     *    moment; a dismissal exactly at it is the snooze-day case and does not
     *    suppress)
     *  - skip if already notified today (same calendar day)
     *  - skip expired contracts and anything outside the reminderDaysBefore window
     *  - skip until today's reminderTimeHour has passed
     */
    private fun shouldSendReminder(
        sub: com.substrack.data.Subscription,
        now: Long
    ): Boolean {
        if (sub.contractDurationType == ContractDurationType.INDEFINITE) return false
        if (sub.reminderDaysBefore <= 0) return false
        val reminderMoment = reminderMomentToday(sub, now)
        // New dismissal semantics (mirrors NotificationActionReceiver and
        // ReminderScheduler): a snooze/dismissal suppresses today's reminder
        // only when it extends STRICTLY PAST today's reminder moment. A snooze
        // re-arms the alarm at exactly dismissedUntil == reminderMoment (the
        // snooze day), so equality must NOT suppress.
        val dismissedUntil = sub.dismissedUntil
        if (dismissedUntil != null && dismissedUntil > reminderMoment) return false
        val lastNotified = sub.lastNotifiedDate
        if (lastNotified != null &&
            DateUtils.daysBetween(lastNotified, now) == 0L
        ) return false
        val daysLeft = sub.daysUntilContractExpiry()
        if (daysLeft < 0) return false
        if (daysLeft > sub.reminderDaysBefore) return false
        // The worker runs every 12h; this check ensures it never fires before
        // the configured reminder time.
        return now >= reminderMoment
    }

    /**
     * Start of today plus the subscription's reminderTimeHour — the moment the
     * reminder should fire. DST-safe: [DateUtils.startOfDay] anchors the day,
     * then the hour components are set directly.
     */
    private fun reminderMomentToday(sub: com.substrack.data.Subscription, nowMillis: Long): Long {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = DateUtils.startOfDay(nowMillis)
            set(Calendar.HOUR_OF_DAY, sub.reminderTimeHour.coerceIn(0, 23))
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return calendar.timeInMillis
    }
}