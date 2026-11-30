package com.substrack.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import com.substrack.MainActivity
import com.substrack.R
import com.substrack.data.ReminderNotificationChannels
import com.substrack.data.ReminderPhaseDef
import com.substrack.data.Subscription
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.formatContractExpiryDate
import java.util.Calendar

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
    const val ACTION_RESTORE = "ACTION_RESTORE"

    private const val OPEN_REQUEST_CODE = 0
    private const val SNOOZE_REQUEST_CODE = 1
    private const val DISMISS_7D_REQUEST_CODE = 2
    private const val DISMISS_30D_REQUEST_CODE = 3
    private const val PROLONGATE_REQUEST_CODE = 4
    private const val TERMINATE_REQUEST_CODE = 5
    private const val RESTORE_REQUEST_CODE = 6
    private const val SUMMARY_NOTIFICATION_ID = 9999
    private const val UNDO_TERMINATION_REQUEST_BASE = 2000

    /** Stable notification id for the termination undo notification. */
    fun undoNotificationId(subscriptionId: Long): Int = UNDO_TERMINATION_REQUEST_BASE + (subscriptionId % 1000).toInt()

    // ==================== Channel Management ====================

    /** Create all reminder notification channels. */
    fun createAllNotificationChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)

        manager?.createNotificationChannel(
            NotificationChannel(
                ReminderNotificationChannels.GENERAL,
                context.getString(R.string.channel_general),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.channel_general_desc)
                enableVibration(true)
                enableLights(true)
            }
        )

        manager?.createNotificationChannel(
            NotificationChannel(
                ReminderNotificationChannels.URGENT,
                context.getString(R.string.channel_urgent),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_urgent_desc)
                enableVibration(true)
                enableLights(true)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
            }
        )

        manager?.createNotificationChannel(
            NotificationChannel(
                ReminderNotificationChannels.FINAL,
                context.getString(R.string.channel_final),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_final_desc)
                enableVibration(true)
                enableLights(true)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }
        )
    }

    // ==================== Notification Sending ====================

    /**
     * Send a reminder notification with full system integration.
     * Uses broadcast PendingIntents for action buttons and full-screen intent for critical notifications.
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
        val (title, contentText) = buildPhaseMessage(context, subscription, phase, daysLeft)
        val channelId = phase.channelId
        val isFinal = daysLeft < 3

        // === Open action (content intent) — opens the app to the subscription ===
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("OPEN_SUBSCRIPTION_ID", subscription.id)
        }
        val openPendingIntent = PendingIntent.getActivity(
            context, OPEN_REQUEST_CODE, openIntent, pendingIntentFlags()
        )

        // === Action button PendingIntents — use getBroadcast for BroadcastReceiver ===
        fun buildBroadcastIntent(action: String): PendingIntent {
            val intent = Intent(context, com.substrack.receiver.NotificationActionReceiver::class.java).apply {
                this.action = action
                putExtra("SUBSCRIPTION_ID", subscription.id)
            }
            return PendingIntent.getBroadcast(
                context,
                action.hashCode() and 0xFFFF,
                intent,
                pendingIntentFlags()
            )
        }

        val snoozePendingIntent = buildBroadcastIntent(ACTION_SNOOZE)
        val dismiss7DPendingIntent = buildBroadcastIntent(ACTION_DISMISS_7D)
        val dismiss30DPendingIntent = buildBroadcastIntent(ACTION_DISMISS_30D)
        val prolongatePendingIntent = buildBroadcastIntent(ACTION_PROLONGATE)
        val terminatePendingIntent = buildBroadcastIntent(ACTION_TERMINATE)

        // === Priority and sound/vibration based on urgency ===
        val priority = when {
            daysLeft >= 14 -> NotificationManager.IMPORTANCE_DEFAULT
            daysLeft >= 3 -> NotificationManager.IMPORTANCE_HIGH
            else -> NotificationManager.IMPORTANCE_MAX
        }

        // === Build the notification ===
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
            .setGroup("subscription_reminders")
            .setGroupSummary(false)
            .setWhen(System.currentTimeMillis())

        // Add sound and vibration for non-general channels
        if (channelId != ReminderNotificationChannels.GENERAL) {
            builder.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            builder.setVibrate(longArrayOf(0, 250, 100, 250))
        }

        // Full-screen intent for FINAL phase (missed call behavior)
        if (isFinal) {
            val fullScreenIntent = PendingIntent.getActivity(
                context,
                (subscription.id + 1000).toInt(),
                openIntent,
                pendingIntentFlags()
            )
            builder.setFullScreenIntent(fullScreenIntent, true)
        }

        // === Add actions based on urgency ===
        when {
            daysLeft >= 14 -> {
                builder.addAction(
                    android.R.drawable.ic_menu_send,
                    context.getString(R.string.notification_action_snooze),
                    snoozePendingIntent
                )
                builder.addAction(
                    android.R.drawable.ic_menu_slideshow,
                    context.getString(R.string.notification_action_dismiss_30d),
                    dismiss30DPendingIntent
                )
            }
            daysLeft >= 7 -> {
                builder.addAction(
                    android.R.drawable.ic_menu_send,
                    context.getString(R.string.notification_action_snooze),
                    snoozePendingIntent
                )
                builder.addAction(
                    android.R.drawable.ic_menu_slideshow,
                    context.getString(R.string.notification_action_dismiss_7d),
                    dismiss7DPendingIntent
                )
            }
            else -> {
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

        val title = context.resources.getQuantityString(R.plurals.notification_group_title, count, count)

        val summaryText = subs.take(3).joinToString("\n") { "${it.icon} ${it.name}" } +
            if (subs.size > 3) "\n" + context.resources.getString(R.string.notification_more_count, subs.size - 3) else ""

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
        context: Context,
        sub: Subscription,
        phase: ReminderPhaseDef,
        daysLeft: Int
    ): Pair<String, String> {
        val icon = if (sub.icon.isNotBlank()) "${sub.icon} " else ""
        val name = sub.name
        val nextDate = sub.formatContractExpiryDate()
        val resources = context.resources

        return when {
            daysLeft >= 30 -> Pair(
                "$icon$name: ${phase.label}",
                resources.getString(R.string.notification_message_general, name, daysLeft, nextDate)
            )
            daysLeft >= 14 -> Pair(
                "$icon$name: ${phase.label}",
                resources.getString(R.string.notification_message_14, name, daysLeft)
            )
            daysLeft >= 7 -> Pair(
                "$icon$name: ${phase.label}!",
                resources.getString(R.string.notification_message_7, name, daysLeft)
            )
            daysLeft >= 3 -> Pair(
                "$icon$name: ${phase.label}!",
                resources.getString(R.string.notification_message_3, daysLeft)
            )
            else -> Pair(
                "$icon$name: ${phase.label}!",
                resources.getString(R.string.notification_message_final, name, nextDate)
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

    /**
     * Send a 5-minute undo notification confirming the cancellation of a service.
     * The user can tap "Obnovit" to reactivate the subscription.
     */
    fun sendTerminationUndoNotification(context: Context, subscription: Subscription) {
        val id = undoNotificationId(subscription.id)
        val intent = Intent(context, com.substrack.receiver.NotificationActionReceiver::class.java).apply {
            this.action = ACTION_RESTORE
            putExtra("SUBSCRIPTION_ID", subscription.id)
        }
        val restorePendingIntent = PendingIntent.getBroadcast(
            context, RESTORE_REQUEST_CODE, intent, pendingIntentFlags()
        )

        val name = subscription.name
        val icon = if (subscription.icon.isNotBlank()) "${subscription.icon} " else ""

        val notification = NotificationCompat.Builder(context, ReminderNotificationChannels.GENERAL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("$icon${context.getString(R.string.notification_undo_title)}")
            .setContentText(name)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .addAction(
                android.R.drawable.ic_menu_recent_history,
                context.getString(R.string.notification_action_restore),
                restorePendingIntent
            )
            .build()

        context.getSystemService(NotificationManager::class.java)?.notify(id, notification)
    }
}
