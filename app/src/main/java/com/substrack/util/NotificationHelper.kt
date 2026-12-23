package com.substrack.util

import android.app.NotificationChannel
import androidx.annotation.VisibleForTesting
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.substrack.MainActivity
import com.substrack.R
import com.substrack.data.ReminderNotificationChannels
import com.substrack.data.PredefinedService
import com.substrack.data.Subscription
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.formatContractExpiryDate
import com.substrack.data.hasPeriodicReminders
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
    const val ACTION_TERMINATE = "ACTION_TERMINATE"
    const val ACTION_RESTORE = "ACTION_RESTORE"
    const val ACTION_CONFIRM_TERMINATE = "ACTION_CONFIRM_TERMINATE"
    const val ACTION_KEEP = "ACTION_KEEP"

    /**
     * Alarm-fired action: the reminder alarm targets NotificationActionReceiver
     * with this action, which sends the notification directly from the receiver
     * (no app opening). See ReminderScheduler.buildSendNotificationPendingIntent.
     */
    const val ACTION_SEND_NOTIFICATION = "ACTION_SEND_NOTIFICATION"

    /**
     * "Cancel" button on the new reminder notification: permanently disables
     * reminders for the subscription (remindersEnabled = false) and cancels its
     * alarm. Replaces the old fixed-duration dismiss buttons.
     */
    const val ACTION_DISABLE_REMINDERS = "ACTION_DISABLE_REMINDERS"

    // Per-(subscription, action) PendingIntent request-code scheme:
    // request code = BROADCAST_REQUEST_CODE_BASE + subscriptionId.toInt() * 16 +
    // actionIndex. Used for both broadcast actions and the app-opening content
    // intent (getActivity vs getBroadcast are distinct PendingIntent types, so
    // the shared numeric space cannot collide). The former 20M (open) / 30M
    // (restore) bases were removed together with the legacy phase actions.
    private const val BROADCAST_REQUEST_CODE_BASE = 10_000_000

    /** Stable action index per action constant (must stay < 16). */
    private fun actionIndex(action: String): Int = when (action) {
        ACTION_OPEN -> 0
        ACTION_SNOOZE -> 1
        ACTION_TERMINATE -> 5
        ACTION_RESTORE -> 6
        ACTION_CONFIRM_TERMINATE -> 7
        ACTION_KEEP -> 8
        ACTION_SEND_NOTIFICATION -> 9
        ACTION_DISABLE_REMINDERS -> 10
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
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        manager.cancel(subscriptionId.toInt())
        cleanupReminderGroupSummaryIfNeeded(manager, excludedId = subscriptionId.toInt())
    }

    /**
     * Cancel the terminate-confirmation notification for a subscription.
     * The confirmation lives in the reminder group, so the same group-summary
     * cleanup logic applies (excluding the just-cancelled id to stay snapshot-safe).
     */
    fun cancelTerminateConfirmationNotification(context: Context, subscriptionId: Long) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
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
        // activeNotifications requires API 23; below that there is no group-summary
        // support, so skipping the cleanup is acceptable.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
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

    /** Create the reminder notification channel(s). */
    fun createAllNotificationChannels(context: Context) {
        // NotificationChannel requires API 26; below that channels do not exist.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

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
    }

    // ==================== Notification Sending ====================

    /**
     * Send a reminder notification with full system integration.
     * Uses broadcast PendingIntents for action buttons.
     *
     * Action buttons are offered ONLY while the subscription's reminder is active
     * ([Subscription.isReminderActive] — the same shared gate as the actions sheet).
     * When the reminder is inactive (reminders disabled, or a finite contract
     * expired/outside its reminder window) the notification carries no action
     * buttons; the content intent still opens the app to the subscription.
     * Periodic INDEFINITE subscriptions are always "active" per the shared gate
     * (their trigger day is re-armed), so they always get the buttons.
     *
     * New single-trigger model — two direct broadcast actions:
     *  - Snooze: dismiss until tomorrow at the subscription's reminderTimeHour
     *    (handled by NotificationActionReceiver).
     *  - Cancel: permanently disable reminders for this subscription and cancel
     *    its alarm (ACTION_DISABLE_REMINDERS).
     *
     * [label] is the localized content label shown in the notification title
     * (e.g. "Reminder" / "Připomínka") — the phase-based labels were removed
     * together with the 5-phase reminder system.
     */
    fun sendReminder(
        context: Context,
        subscription: Subscription,
        label: String
    ) {
        createAllNotificationChannels(context)

        val daysLeft = subscription.daysUntilContractExpiry()

        // Build title and content
        val (title, contentText) = buildReminderMessage(context, subscription, label, daysLeft)
        val channelId = ReminderNotificationChannels.GENERAL

        // === Open action (content intent) — opens the app to the subscription ===
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("OPEN_SUBSCRIPTION_ID", subscription.id)
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            BROADCAST_REQUEST_CODE_BASE + subscription.id.toInt() * 16 + actionIndex(ACTION_OPEN),
            openIntent,
            pendingIntentFlags()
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

        // Snooze is now a direct broadcast action: the receiver dismisses until
        // tomorrow at the subscription's reminderTimeHour and re-arms the alarm.
        val snoozePendingIntent = buildBroadcastIntent(ACTION_SNOOZE)
        val disableRemindersPendingIntent = buildBroadcastIntent(ACTION_DISABLE_REMINDERS)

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

        // === Action set for the new single-trigger model, gated by the shared
        // reminderActive gate (same gate as the actions sheet — see
        // Subscription.isReminderActive). When inactive, the notification has no
        // action buttons; the content intent still opens the app.
        //
        //   Snooze — remind again tomorrow at reminderTimeHour
        //   Cancel — permanently disable reminders for this subscription
        if (subscription.isReminderActive()) {
            builder.addAction(
                android.R.drawable.ic_menu_send,
                context.getString(R.string.notification_action_snooze),
                snoozePendingIntent
            )
            builder.addAction(
                android.R.drawable.ic_menu_delete,
                context.getString(R.string.notification_action_cancel_reminders),
                disableRemindersPendingIntent
            )
        }

        val notification = builder.build()
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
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

        (context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.notify(SUMMARY_NOTIFICATION_ID, notification)
    }

    /**
     * Build title and content text for the single-trigger reminder.
     * [label] is the localized content label shown in the title (e.g.
     * "Reminder" / "Připomínka").
     *
     * The PERIODIC model takes precedence over the day-range branches: if the
     * subscription is on the periodic path ([Subscription.hasPeriodicReminders]:
     * INDEFINITE contract with a positive reminder interval), it never ends and
     * the body is the fixed `notification_message_periodic` string (no date,
     * no countdown). This branch MUST come first — INDEFINITE contracts report
     * daysLeft == -1 from [daysUntilContractExpiry], which would otherwise hit
     * the ENDED branch and claim the contract has already ended.
     *
     * For FINITE contracts the body adapts to the days left:
     *
     *  - [daysLeft] < 0  — contract already ended: `notification_message_ended`
     *    (finite contracts only — see the periodic note above).
     *  - [daysLeft] == 0 — contract ends TODAY (the only branch that says so):
     *    `notification_message_final` ("ends today (%2$s)!").
     *  - daysLeft 1..6   — `notification_message_soon` plural ("ends in N days (%3$s)").
     *  - daysLeft 7..13  — `notification_message_7` plural.
     *  - daysLeft 14..29 — `notification_message_14` plural.
     *  - daysLeft >= 30  — `notification_message_general` plural.
     *
     * Title convention: "!" is appended for urgent branches (1..6, == 0, 7..13);
     * >= 14, the ended branch, and the periodic branch use the plain label
     * without "!" (the periodic reminder is a neutral recurring notice, not an
     * expiry warning).
     */
    private fun buildReminderMessage(
        context: Context,
        sub: Subscription,
        label: String,
        daysLeft: Int
    ): Pair<String, String> {
        val mapped = PredefinedService.notificationIcon(sub.icon)
        val icon = if (mapped.isNotBlank()) "$mapped " else ""
        val name = sub.name
        val resources = context.resources

        // Periodic (INDEFINITE) subscriptions never end — never fall through to
        // ENDED/FINAL. Their daysLeft is -1 by definition, so this must be
        // checked before the day-range table.
        if (sub.hasPeriodicReminders()) {
            return Pair(
                "$icon$name: $label",
                resources.getString(R.string.notification_message_periodic, name)
            )
        }

        val nextDate = sub.formatContractExpiryDate()

        return when (reminderTemplateFor(daysLeft)) {
            ReminderTemplate.ENDED -> Pair(
                "$icon$name: $label",
                resources.getString(R.string.notification_message_ended, name, nextDate)
            )
            ReminderTemplate.FINAL -> Pair(
                "$icon$name: $label!",
                resources.getString(R.string.notification_message_final, name, nextDate)
            )
            ReminderTemplate.SOON -> Pair(
                "$icon$name: $label!",
                resources.getQuantityString(R.plurals.notification_message_soon, daysLeft, name, daysLeft, nextDate)
            )
            ReminderTemplate.WEEK_7 -> Pair(
                "$icon$name: $label!",
                resources.getQuantityString(R.plurals.notification_message_7, daysLeft, name, daysLeft)
            )
            ReminderTemplate.FORTNIGHT_14 -> Pair(
                "$icon$name: $label",
                resources.getQuantityString(R.plurals.notification_message_14, daysLeft, name, daysLeft)
            )
            ReminderTemplate.GENERAL -> Pair(
                "$icon$name: $label",
                resources.getQuantityString(R.plurals.notification_message_general, daysLeft, name, daysLeft, nextDate)
            )
        }
    }

    /**
     * Body template selected by [reminderTemplateFor] from the days left until
     * the contract expires. See [buildReminderMessage] for the full branch table.
     */
    internal enum class ReminderTemplate {
        /** Contract already ended (daysLeft < 0). */
        ENDED,

        /** Contract ends today (daysLeft == 0) — the only branch saying so. */
        FINAL,

        /** Contract ends in 1..6 days. */
        SOON,

        /** Contract ends in 7..13 days. */
        WEEK_7,

        /** Contract ends in 14..29 days. */
        FORTNIGHT_14,

        /** Contract ends in 30 or more days. */
        GENERAL
    }

    /**
     * Pure decision table of [buildReminderMessage]: maps [daysLeft] to the body
     * template (and thus the string resource). Extracted so JVM unit tests can pin
     * the day-range boundaries without an Android [Context]; the mapping itself
     * (and therefore the notification behaviour) is unchanged.
     */
    @VisibleForTesting
    internal fun reminderTemplateFor(daysLeft: Int): ReminderTemplate = when {
        daysLeft < 0 -> ReminderTemplate.ENDED
        daysLeft == 0 -> ReminderTemplate.FINAL
        daysLeft <= 6 -> ReminderTemplate.SOON
        daysLeft <= 13 -> ReminderTemplate.WEEK_7
        daysLeft <= 29 -> ReminderTemplate.FORTNIGHT_14
        else -> ReminderTemplate.GENERAL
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
            context,
            BROADCAST_REQUEST_CODE_BASE + subscription.id.toInt() * 16 + actionIndex(ACTION_RESTORE),
            intent,
            pendingIntentFlags()
        )

        // Content intent: tapping the notification body opens the app and cancels
        // the notification (autoCancel). Request code uses the shared 10M scheme
        // (getActivity vs getBroadcast are distinct PendingIntent types, so there
        // is no collision with the summary's hardcoded 100).
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            BROADCAST_REQUEST_CODE_BASE + subscription.id.toInt() * 16 + actionIndex(ACTION_OPEN),
            openIntent,
            pendingIntentFlags()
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

        (context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.notify(id, notification)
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
            context,
            BROADCAST_REQUEST_CODE_BASE + subscription.id.toInt() * 16 + actionIndex(ACTION_OPEN),
            openIntent,
            pendingIntentFlags()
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

        (context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.notify(id, notification)
    }
}
