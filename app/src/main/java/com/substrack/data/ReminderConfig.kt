package com.substrack.data

/**
 * Reminder type presets for subscription prolongation notifications.
 */
enum class ReminderType {
    ONE_WEEK,
    TWO_WEEKS,
    THIRTY_DAYS,
    SIXTY_DAYS,
    CUSTOM;

    /** Returns the number of days before expiry for this reminder type. */
    fun getReminderDays(customDays: Int?): Int = when (this) {
        ONE_WEEK -> 7
        TWO_WEEKS -> 14
        THIRTY_DAYS -> 30
        SIXTY_DAYS -> 60
        CUSTOM -> customDays ?: 0 // require explicit custom days; 0 signals not set
    }

    companion object {
        /**
         * Preset (non-custom) reminder options, shared by all reminder UIs
         * (reminder settings dialog and Add/Edit wizard) so they can never drift.
         */
        val presets: List<ReminderType>
            get() = entries.filter { it != CUSTOM }
    }
}

/**
 * Simplified reminder configuration.
 * Just a toggle for reminders.
 *
 * Note: soundEnabled/vibrationEnabled were removed — they were never persisted
 * (no Room columns; only `enabled` is stored via Subscription.remindersEnabled),
 * so the UI switches were misleading. Wiring them up would require a Room schema
 * migration plus NotificationHelper plumbing; revisit when that is scheduled.
 */
data class ReminderConfig(
    val enabled: Boolean = true
) {
    companion object {
        /** Default config — reminders enabled. */
        fun defaultConfig(): ReminderConfig = ReminderConfig()
    }
}

/**
 * Notification channels for reminders.
 *
 * The single-trigger reminder model uses one general channel only — the legacy
 * phase-based channels (reminder_urgent / reminder_final) were removed.
 */
object ReminderNotificationChannels {
    const val GENERAL = "reminder_general"
}
