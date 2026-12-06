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
import com.substrack.data.PredefinedService
import com.substrack.data.ReminderPhaseDef
import com.substrack.data.Subscription
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.formatContractExpiryDate
import java.util.Calendar
import java.util.concurrent.TimeUnit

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

    // Per-(subscription, action) PendingIntent request-code bases. request code =
    // base + subscriptionId.toInt() * 16 + actionIndex for broadcast actions,
    // base + subscriptionId.toInt() for single-intent cases.
    private const val BROADCAST_REQUEST_CODE_BASE = 10_000_000
    private const val OPEN_REQUEST_CODE_BASE = 20_000_000
    private const val RESTORE_REQUEST_CODE_BASE = 30_000_000

    /** Stable action index per action constant (must stay < 16). */
    private fun actionIndex(action: String): Int = when (action) {
        ACTION_OPEN -> 0
        ACTION_SNOOZE -> 1
        ACTION_DISMISS_7D -> 2
        ACTION_DISMISS_30D -> 3
        ACTION_PROLONGATE -> 4
        ACTION_TERMINATE -> 5
        ACTION_RESTORE -> 6
        else -> 15
    }

    // Group key for all reminder notifications (and their summary).
    private const val REMINDER_GROUP_KEY = "subscription_reminders"

    // Summary notification id: no subscription id (as reminder id) can collide with it.
    private const val SUMMARY_NOTIFICATION_ID = 100_000_000

    // Undo notification id base: never equals a reminder id (< 100_000_000), the
    // summary id (100_000_000), or any open pending-intent request-code range.
    private const val UNDO_NOTIFICATION_ID_BASE = 200_000_000

    /** Stable notification id for the termination undo notification. */
    fun undoNotificationId(subscriptionId: Long): Int = UNDO_NOTIFICATION_ID_BASE + subscriptionId.toInt()

    /**
     * Cancel the reminder notification for a subscription.
     * Also cancels the group summary if no other reminders remain in the group.
     * The termination undo notification is NOT part of the group and is not affected.
     */
    fun cancelReminderNotification(context: Context, subscriptionId: Long) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.cancel(subscriptionId.toInt())

        val reminderId = subscriptionId.toInt()
        val groupSummaryStillNeeded = manager.activeNotifications.any {
            it.notification?.group == REMINDER_GROUP_KEY &&
                it.id != SUMMARY_NOTIFICATION_ID &&
                it.id != reminderId
        }
        if (!groupSummaryStillNeeded) {
            manager.cancel(SUMMARY_NOTIFICATION_ID)
        }
    }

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

        // Build title and content based on phase
        val (title, contentText) = buildPhaseMessage(context, subscription, phase, daysLeft)
        val channelId = phase.channelId

        // === Open action (content intent) — opens the app to the subscription ===
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("OPEN_SUBSCRIPTION_ID", subscription.id)
        }
        val openPendingIntent = PendingIntent.getActivity(
            context, OPEN_REQUEST_CODE_BASE + subscription.id.toInt(), openIntent, pendingIntentFlags()
        )

        // === Action button PendingIntents — use getBroadcast for BroadcastReceiver ===
        fun buildBroadcastIntent(action: String): PendingIntent {
            val intent = Intent(context, com.substrack.receiver.NotificationActionReceiver::class.java).apply {
                this.action = action
                putExtra("SUBSCRIPTION_ID", subscription.id)
            }
            return PendingIntent.getBroadcast(
                context,
                BROADCAST_REQUEST_CODE_BASE + subscription.id.toInt() * 16 + actionIndex(action),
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
            .setContentTitle(title)
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setAutoCancel(true)
            .setContentIntent(openPendingIntent)
            .setPriority(priority)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true)
            .setGroup(REMINDER_GROUP_KEY)
            .setGroupSummary(false)
            .setWhen(System.currentTimeMillis())

        // Add sound and vibration for non-general channels
        if (channelId != ReminderNotificationChannels.GENERAL) {
            builder.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            builder.setVibrate(longArrayOf(0, 250, 100, 250))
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
        if (count <= 1) return
        createAllNotificationChannels(context)

        val title = context.resources.getQuantityString(R.plurals.notification_group_title, count, count)

        val summaryText = subs.take(3).joinToString("\n") {
            val prefix = PredefinedService.notificationIcon(it.icon)
            if (prefix.isNotEmpty()) "$prefix ${it.name}" else it.name
        } +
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
            .setGroup(REMINDER_GROUP_KEY)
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
        val mapped = PredefinedService.notificationIcon(sub.icon)
        val icon = if (mapped.isNotBlank()) "$mapped " else ""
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

    /**
     * Send an undo notification confirming the cancellation of a service.
     * The user can tap "Obnovit" to reactivate the subscription, or tap the
     * notification body to open the app. The notification auto-dismisses
     * after 5 minutes.
     */
    fun sendTerminationUndoNotification(context: Context, subscription: Subscription) {
        val id = undoNotificationId(subscription.id)
        val intent = Intent(context, com.substrack.receiver.NotificationActionReceiver::class.java).apply {
            this.action = ACTION_RESTORE
            putExtra("SUBSCRIPTION_ID", subscription.id)
        }
        val restorePendingIntent = PendingIntent.getBroadcast(
            context, RESTORE_REQUEST_CODE_BASE + subscription.id.toInt(), intent, pendingIntentFlags()
        )

        // Content intent: tapping the notification body opens the app and cancels
        // the notification (autoCancel). Request code uses OPEN_REQUEST_CODE_BASE
        // (no collision with broadcast/restore codes or the summary's hardcoded 100).
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val openPendingIntent = PendingIntent.getActivity(
            context, OPEN_REQUEST_CODE_BASE + subscription.id.toInt(), openIntent, pendingIntentFlags()
        )

        val name = subscription.name
        val mapped = PredefinedService.notificationIcon(subscription.icon)
        val icon = if (mapped.isNotBlank()) "$mapped " else ""

        val notification = NotificationCompat.Builder(context, ReminderNotificationChannels.GENERAL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("$icon${context.getString(R.string.notification_undo_title)}")
            .setContentText(name)
            .setAutoCancel(true)
            .setContentIntent(openPendingIntent)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(TimeUnit.MINUTES.toMillis(5))
            .addAction(
                android.R.drawable.ic_menu_recent_history,
                context.getString(R.string.notification_action_restore),
                restorePendingIntent
            )
            .build()

        context.getSystemService(NotificationManager::class.java)?.notify(id, notification)
    }
}
