package com.substrack.data

import android.app.NotificationManager

/**
 * Simplified reminder configuration.
 * Just a toggle for reminders with basic sound/vibration options.
 */
data class ReminderConfig(
    val enabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true
) {
    companion object {
        /** Default config — reminders enabled. */
        fun defaultConfig(): ReminderConfig = ReminderConfig()
    }
}

/**
 * Notification channels for reminders.
 */
object ReminderNotificationChannels {
    const val GENERAL = "reminder_general"
    const val GENERAL_NAME = "Připomínky k předplatným"
    const val GENERAL_DESC = "Běžné připomínky před vypršením"

    const val URGENT = "reminder_urgent"
    const val URGENT_NAME = "Naléhavé připomínky"
    const val URGENT_DESC = "Naléhavé připomínky (7 a 3 dny)"

    const val FINAL = "reminder_final"
    const val FINAL_NAME = "Poslední šance"
    const val FINAL_DESC = "Kritické připomínky — vypršení dnes nebo brzy"
}
