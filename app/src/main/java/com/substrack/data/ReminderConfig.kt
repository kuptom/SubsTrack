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
 * Definition of a single reminder phase (days before expiry).
 */
data class ReminderPhaseDef(
    val daysBeforeExpiry: Int,
    val label: String,
    val channelId: String
)

/**
 * Notification channels for reminders.
 */
object ReminderNotificationChannels {
    const val GENERAL = "reminder_general"

    const val URGENT = "reminder_urgent"

    const val FINAL = "reminder_final"
}
