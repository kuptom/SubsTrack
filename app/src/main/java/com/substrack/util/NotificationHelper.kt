package com.substrack.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.substrack.MainActivity
import com.substrack.R
import com.substrack.data.DismissDuration
import com.substrack.data.ReminderNotificationChannels
import com.substrack.data.ReminderPhaseDef
import com.substrack.data.SnoozeDuration
import com.substrack.data.Subscription
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.formatContractExpiryDate

/** PendingIntent flags compatible with API 21+ (FLAG_IMMUTABLE available since API 23). */
private fun pendingIntentFlags(): Int = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
} else {
    PendingIntent.FLAG_UPDATE_CURRENT
}

object NotificationHelper {

    /** Action constants for notification buttons */
    const val ACTION_OPEN = "ACTION_OPEN"
    const val ACTION_SNOOZE = "ACTION_SNOOZE"
    const val ACTION_DISMISS_7D = "ACTION_DISMISS_7D"
    const val ACTION_DISMISS_30D = "ACTION_DISMISS_30D"
    const val ACTION_PROLONGATE = "ACTION_PROLONGATE"
    const val ACTION_TERMINATE = "ACTION_TERMINATE"

    private const val OPEN_REQUEST_CODE = 0
    private const val SNOOZE_REQUEST_CODE = 1
    private const val DISMISS_7D_REQUEST_CODE = 2
    private const val DISMISS_30D_REQUEST_CODE = 3
    private const val PROLONGATE_REQUEST_CODE = 4
    private const val TERMINATE_REQUEST_CODE = 5
    private const val SUMMARY_NOTIFICATION_ID = 9999

    // ==================== Channel Management ====================

    /** Create all reminder notification channels. */
    fun createAllNotificationChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)

        manager?.createNotificationChannel(
            NotificationChannel(
                ReminderNotificationChannels.GENERAL,
                ReminderNotificationChannels.GENERAL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = ReminderNotificationChannels.GENERAL_DESC
                enableVibration(true)
                enableLights(true)
            }
        )

        manager?.createNotificationChannel(
            NotificationChannel(
                ReminderNotificationChannels.URGENT,
                ReminderNotificationChannels.URGENT_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = ReminderNotificationChannels.URGENT_DESC
                enableVibration(true)
                enableLights(true)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            }
        )

        manager?.createNotificationChannel(
            NotificationChannel(
                ReminderNotificationChannels.FINAL,
                ReminderNotificationChannels.FINAL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = ReminderNotificationChannels.FINAL_DESC
                enableVibration(true)
                enableLights(true)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }
        )
    }

    // ==================== Notification Sending ====================

    /**
     * Send a simplified reminder notification for a given phase definition.
     */
    fun sendReminder(
        context: Context,
        subscription: Subscription,
        phase: ReminderPhaseDef
    ) {
        createAllNotificationChannels(context)

        val daysLeft = subscription.daysUntilContractExpiry()
        val nextDate = subscription.formatContractExpiryDate()
        val icon = if (subscription.icon.isNotBlank()) "${subscription.icon} " else ""
        val name = subscription.name

        // Build title and content based on phase
        val (title, contentText) = buildPhaseMessage(subscription, phase, daysLeft)
        val channelId = phase.channelId

        // Open action — opens the app to the subscription
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("OPEN_SUBSCRIPTION_ID", subscription.id)
        }
        val openPendingIntent = PendingIntent.getActivity(
            context, OPEN_REQUEST_CODE, openIntent, pendingIntentFlags()
        )

        // Snooze action
        val snoozeIntent = Intent(context, MainActivity::class.java).apply {
            this.action = ACTION_SNOOZE
            putExtra("SUBSCRIPTION_ID", subscription.id)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val snoozePendingIntent = PendingIntent.getActivity(
            context, SNOOZE_REQUEST_CODE, snoozeIntent, pendingIntentFlags()
        )

        // Prolongate action
        val prolongateIntent = Intent(context, MainActivity::class.java).apply {
            this.action = ACTION_PROLONGATE
            putExtra("SUBSCRIPTION_ID", subscription.id)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val prolongatePendingIntent = PendingIntent.getActivity(
            context, PROLONGATE_REQUEST_CODE, prolongateIntent, pendingIntentFlags()
        )

        // Terminate action
        val terminateIntent = Intent(context, MainActivity::class.java).apply {
            this.action = ACTION_TERMINATE
            putExtra("SUBSCRIPTION_ID", subscription.id)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val terminatePendingIntent = PendingIntent.getActivity(
            context, TERMINATE_REQUEST_CODE, terminateIntent, pendingIntentFlags()
        )

        // Determine priority based on days remaining
        val priority = when {
            phase.daysBeforeExpiry >= 14 -> NotificationManager.IMPORTANCE_DEFAULT
            phase.daysBeforeExpiry >= 3 -> NotificationManager.IMPORTANCE_HIGH
            else -> NotificationManager.IMPORTANCE_HIGH
        }

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("$icon$title")
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setAutoCancel(true)
            .setContentIntent(openPendingIntent)
            .setPriority(priority)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true)
            .setGroup("subscription_reminders_${subscription.id}")
            .setGroupSummary(false)

        // Add actions based on urgency
        when {
            phase.daysBeforeExpiry >= 14 -> {
                // Low urgency: snooze + dismiss 30d
                builder.addAction(
                    android.R.drawable.ic_menu_send,
                    context.getString(R.string.notification_action_snooze),
                    snoozePendingIntent
                )
                builder.addAction(
                    android.R.drawable.ic_menu_slideshow,
                    context.getString(R.string.notification_action_dismiss_30d),
                    PendingIntent.getActivity(
                        context, DISMISS_30D_REQUEST_CODE,
                        buildDismissIntent(context, subscription.id, ACTION_DISMISS_30D),
                        pendingIntentFlags()
                    )
                )
            }
            phase.daysBeforeExpiry >= 3 -> {
                // Medium urgency: snooze + dismiss 7d
                builder.addAction(
                    android.R.drawable.ic_menu_send,
                    context.getString(R.string.notification_action_snooze),
                    snoozePendingIntent
                )
                builder.addAction(
                    android.R.drawable.ic_menu_slideshow,
                    context.getString(R.string.notification_action_dismiss_7d),
                    PendingIntent.getActivity(
                        context, DISMISS_7D_REQUEST_CODE,
                        buildDismissIntent(context, subscription.id, ACTION_DISMISS_7D),
                        pendingIntentFlags()
                    )
                )
            }
            else -> {
                // High urgency: snooze + prolongate + terminate
                builder.addAction(
                    android.R.drawable.ic_menu_send,
                    context.getString(R.string.notification_action_snooze),
                    snoozePendingIntent
                )
                builder.addAction(
                    android.R.drawable.ic_menu_recent_history,
                    context.getString(R.string.notification_action_prolongate),
                    prolongatePendingIntent
                )
                builder.addAction(
                    android.R.drawable.ic_menu_delete,
                    context.getString(R.string.notification_action_terminate),
                    terminatePendingIntent
                )
            }
        }

        val notification = builder.build()
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        notificationManager?.notify(subscription.id.toInt(), notification)
    }

    /** Build a group summary notification showing count of pending reminders. */
    fun sendGroupSummaryNotification(context: Context, count: Int, subs: List<Subscription>) {
        createAllNotificationChannels(context)

        val title = if (count == 1) {
            "1 připomínka k předplatnému"
        } else {
            "Připomínky k $count předplatným"
        }

        val summaryText = subs.take(3).joinToString("\n") { "${it.icon} ${it.name}" } +
            if (subs.size > 3) "\n+${subs.size - 3} další" else ""

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val openPendingIntent = PendingIntent.getActivity(
            context, 100, openIntent, pendingIntentFlags()
        )

        val notification = NotificationCompat.Builder(context, ReminderNotificationChannels.GENERAL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(summaryText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summaryText))
            .setAutoCancel(true)
            .setContentIntent(openPendingIntent)
            .setGroup("subscription_reminders")
            .setGroupSummary(true)
            .setPriority(NotificationManager.IMPORTANCE_HIGH)
            .build()

        context.getSystemService(NotificationManager::class.java)?.notify(SUMMARY_NOTIFICATION_ID, notification)
    }

    /** Build title and content text for a given phase. */
    private fun buildPhaseMessage(
        sub: Subscription,
        phase: ReminderPhaseDef,
        daysLeft: Int
    ): Pair<String, String> {
        val icon = if (sub.icon.isNotBlank()) "${sub.icon} " else ""
        val name = sub.name
        val nextDate = sub.formatContractExpiryDate()

        return when {
            daysLeft >= 30 -> Pair(
                "$icon$name: ${phase.label}",
                "$name končí za $daysLeft dní ($nextDate).\nMáte čas na zrušení nebo prodloužení."
            )
            daysLeft >= 14 -> Pair(
                "$icon$name: ${phase.label}",
                "$name: zbývá $daysLeft dní. Zvažte zrušení nebo prodloužení."
            )
            daysLeft >= 7 -> Pair(
                "$icon$name: ${phase.label}!",
                "$name končí za $daysLeft dní! Poslední šance na výpověď."
            )
            daysLeft >= 3 -> Pair(
                "$icon$name: ${phase.label}!",
                "Zbývají pouze $daysLeft dny! Okamžitě zvažte prodloužení nebo ukončení."
            )
            else -> Pair(
                "$icon$name: ${phase.label}!",
                "$name končí dnes ($nextDate)!\nSlužba se automaticky prodlouží, pokud nezasáhnete."
            )
        }
    }

    /** Build an intent for dismiss actions. */
    private fun buildDismissIntent(context: Context, subscriptionId: Long, action: String): Intent {
        return Intent(context, MainActivity::class.java).apply {
            this.action = action
            putExtra("SUBSCRIPTION_ID", subscriptionId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
    }
}
