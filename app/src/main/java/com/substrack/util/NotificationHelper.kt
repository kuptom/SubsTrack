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
import com.substrack.data.isReminderActive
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
    const val ACTION_CONFIRM_TERMINATE = "ACTION_CONFIRM_TERMINATE"
    const val ACTION_KEEP = "ACTION_KEEP"

    // Per-(subscription, action) PendingIntent request-code bases. request code =
    // base + subscriptionId.toInt() * 16 + actionIndex for broadcast actions,
    // base + subscriptionId.toInt() for single-intent cases.
    private const val BROADCAST_REQUEST_CODE_BASE = 10_000_000
    private const val OPEN_REQUEST_CODE_BASE = 20_000_000
    private const val RESTORE_REQUEST_CODE_BASE = 30_000_000

    // Request-code base for the snooze deep-link (activity) PendingIntent that
    // opens the in-app actions sheet. Distinct from the broadcast (10M), open
    // (20M) and restore (30M) bases so it never collides with them.
    private const val SNOOZE_DEEPLINK_REQUEST_CODE_BASE = 40_000_000

    /** Stable action index per action constant (must stay < 16). */
    private fun actionIndex(action: String): Int = when (action) {
        ACTION_OPEN -> 0
        ACTION_SNOOZE -> 1
        ACTION_DISMISS_7D -> 2
        ACTION_DISMISS_30D -> 3
        ACTION_PROLONGATE -> 4
        ACTION_TERMINATE -> 5
        ACTION_RESTORE -> 6
        ACTION_CONFIRM_TERMINATE -> 7
        ACTION_KEEP -> 8
        else -> 15
    }

    // Group key for all reminder notifications (and their summary).
    private const val REMINDER_GROUP_KEY = "subscription_reminders"

    // Summary notification id: no subscription id (as reminder id) can collide with it.
    private const val SUMMARY_NOTIFICATION_ID = 100_000_000

    // Undo notification id base: never equals a reminder id (< 100_000_000), the
    // summary id (100_000_000), or any open pending-intent request-code range.
    private const val UNDO_NOTIFICATION_ID_BASE = 200_000_000

    // Terminate-confirmation notification id base: distinct from reminder ids
    // (< 100_000_000), the summary id (100_000_000) and undo ids (200_000_000+).
    private const val CONFIRM_NOTIFICATION_ID_BASE = 300_000_000

    // Test notification id: distinct from reminder ids (< 100_000_000), the summary id
    // (100_000_000), undo ids (200_000_000+id) and confirm ids (300_000_000+id).
    private const val TEST_NOTIFICATION_ID = 400_000_000

    /** Stable notification id for the termination undo notification. */
    fun undoNotificationId(subscriptionId: Long): Int = UNDO_NOTIFICATION_ID_BASE + subscriptionId.toInt()

    /** Stable notification id for the terminate-confirmation notification. */
    fun terminateConfirmationNotificationId(subscriptionId: Long): Int =
        CONFIRM_NOTIFICATION_ID_BASE + subscriptionId.toInt()

    /**
     * Cancel the reminder notification for a subscription.
     * Also cancels the group summary if no other reminders remain in the group.
     * The termination undo notification is NOT part of the group and is not affected.
     */
    fun cancelReminderNotification(context: Context, subscriptionId: Long) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.cancel(subscriptionId.toInt())
        cleanupReminderGroupSummaryIfNeeded(manager, excludedId = subscriptionId.toInt())
    }

    /**
     * Cancel the terminate-confirmation notification for a subscription.
     * The confirmation lives in the reminder group, so the same group-summary
     * cleanup logic applies (excluding the just-cancelled id to stay snapshot-safe).
     */
    fun cancelTerminateConfirmationNotification(context: Context, subscriptionId: Long) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val confirmId = terminateConfirmationNotificationId(subscriptionId)
        manager.cancel(confirmId)
        cleanupReminderGroupSummaryIfNeeded(manager, excludedId = confirmId)
    }

    /**
     * Cancel the group summary notification when no other non-summary notifications
     * remain in the reminder group. [excludedId] is the id already cancelled above;
     * it is excluded so the check is snapshot-safe (activeNotifications may be stale).
     */
    private fun cleanupReminderGroupSummaryIfNeeded(
        manager: NotificationManager,
        excludedId: Int
    ) {
        val groupSummaryStillNeeded = manager.activeNotifications.any {
            it.notification?.group == REMINDER_GROUP_KEY &&
                it.id != SUMMARY_NOTIFICATION_ID &&
                it.id != excludedId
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
     *
     * Action buttons are offered ONLY while the subscription's reminder is active
     * ([Subscription.isReminderActive] — the same shared gate as the actions sheet).
     * When the reminder is inactive (reminders disabled, INDEFINITE contract, or
     * contract expired) the notification carries no action buttons; the content
     * intent still opens the app to the subscription.
     *
     * Snooze strategy: the snooze button DEEP-LINKS into the in-app actions sheet
     * (MainActivity with the OPEN_SUBSCRIPTION_ID extra, already supported) instead
     * of performing a one-tap "snooze until tomorrow noon". This keeps snooze
     * semantics identical to the actions sheet, where the user picks the duration
     * (tomorrow noon / 7 days / 30 days). The dismiss 7d/30d and prolong buttons
     * remain direct broadcast actions with fixed durations, matching the sheet's
     * fixed-duration options.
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

        // Snooze deep-links into the in-app actions sheet (user picks the duration
        // there — identical semantics to the sheet). Activity PendingIntent with its
        // own request-code base so it never collides with the content intent.
        val snoozeDeepLinkIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("OPEN_SUBSCRIPTION_ID", subscription.id)
        }
        val snoozePendingIntent = PendingIntent.getActivity(
            context,
            SNOOZE_DEEPLINK_REQUEST_CODE_BASE + subscription.id.toInt(),
            snoozeDeepLinkIntent,
            pendingIntentFlags()
        )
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

        // === Unified action set (max 3 buttons), gated by the shared reminderActive gate ===
        // Buttons are offered ONLY while the reminder is active (same gate as the
        // actions sheet — see Subscription.isReminderActive). When inactive, the
        // notification has no action buttons; the content intent still opens the app.
        //
        // While active, Snooze + Prolongate are always the first two actions
        // regardless of phase; the third slot depends on urgency:
        //   daysLeft >= 14     -> "Hide 30 days" (ACTION_DISMISS_30D)
        //   7 <= daysLeft < 14 -> "Hide 7 days"  (ACTION_DISMISS_7D)
        //   daysLeft < 7       -> "Cancel"       (ACTION_TERMINATE, destructive, final phase)
        // NOTE: the addAction slot indexes below are presentation-only; PendingIntent
        // request codes use the stable actionIndex mapping (unchanged).
        if (subscription.isReminderActive()) {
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
            when {
                daysLeft >= 14 -> builder.addAction(
                    android.R.drawable.ic_menu_slideshow,
                    context.getString(R.string.notification_action_dismiss_30d),
                    dismiss30DPendingIntent
                )
                daysLeft >= 7 -> builder.addAction(
                    android.R.drawable.ic_menu_slideshow,
                    context.getString(R.string.notification_action_dismiss_7d),
                    dismiss7DPendingIntent
                )
                else -> builder.addAction(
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

    /**
     * Send a plain test notification from Settings, clearly marked as a test.
     * Has NO action buttons and is NOT part of the reminder group — it is only a
     * visual/functional check of the notification system.
     */
    fun sendTestNotification(context: Context) {
        createAllNotificationChannels(context)

        val notification = NotificationCompat.Builder(context, ReminderNotificationChannels.GENERAL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.settings_test_notification_title))
            .setContentText(context.getString(R.string.settings_test_notification_body))
            .setAutoCancel(true)
            .build()

        context.getSystemService(NotificationManager::class.java)?.notify(TEST_NOTIFICATION_ID, notification)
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

    /**
     * Send a two-step terminate confirmation notification. Tapping "CANCEL SERVICE"
     * on a reminder shows this confirmation instead of terminating immediately;
     * CONFIRM performs the termination, KEEP dismisses the confirmation only.
     * The confirmation is a child of the reminder group; FLAG_UPDATE_CURRENT makes
     * repeat taps overwrite the previous confirmation for the same subscription.
     */
    fun sendTerminateConfirmationNotification(context: Context, subscription: Subscription) {
        val id = terminateConfirmationNotificationId(subscription.id)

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

        val confirmPendingIntent = buildBroadcastIntent(ACTION_CONFIRM_TERMINATE)
        val keepPendingIntent = buildBroadcastIntent(ACTION_KEEP)

        // Content intent: tapping the notification body opens the app to the subscription.
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("OPEN_SUBSCRIPTION_ID", subscription.id)
        }
        val openPendingIntent = PendingIntent.getActivity(
            context, OPEN_REQUEST_CODE_BASE + subscription.id.toInt(), openIntent, pendingIntentFlags()
        )

        val mapped = PredefinedService.notificationIcon(subscription.icon)
        val icon = if (mapped.isNotBlank()) "$mapped " else ""
        val title = "$icon" + context.getString(R.string.notification_confirm_terminate_title, subscription.name)

        val notification = NotificationCompat.Builder(context, ReminderNotificationChannels.GENERAL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(context.getString(R.string.notification_confirm_terminate_message))
            .setAutoCancel(true)
            .setContentIntent(openPendingIntent)
            .setOnlyAlertOnce(true)
            .setGroup(REMINDER_GROUP_KEY)
            .setGroupSummary(false)
            .addAction(
                android.R.drawable.ic_menu_delete,
                context.getString(R.string.notification_action_confirm_cancel),
                confirmPendingIntent
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                context.getString(R.string.notification_action_keep),
                keepPendingIntent
            )
            .build()

        context.getSystemService(NotificationManager::class.java)?.notify(id, notification)
    }
}
