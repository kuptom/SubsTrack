package com.substrack.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * History of sent notifications for subscriptions.
 */
@Entity(
    tableName = "notification_history",
    foreignKeys = [
        ForeignKey(
            entity = com.substrack.data.Subscription::class,
            parentColumns = ["id"],
            childColumns = ["subscription_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(
            value = ["subscription_id"]
        )
    ]
)
data class NotificationHistory(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "subscription_id")
    val subscriptionId: Long,
    @ColumnInfo(name = "phase")
    val phase: ReminderPhase,
    @ColumnInfo(name = "sent_at")
    val sentAt: Long,
    @ColumnInfo(name = "acknowledged")
    val acknowledged: Boolean = false,
    @ColumnInfo(name = "user_action")
    val userAction: NotificationAction? = null,
    @ColumnInfo(name = "snooze_until")
    val snoozeUntil: Long? = null,
    @ColumnInfo(name = "action_details")
    val actionDetails: String? = null, // e.g., "prolonged by 1 month"
    @ColumnInfo(name = "dismiss_duration")
    val dismissDuration: Int? = null, // days of dismiss (for DISMISS_7D etc.)
    @ColumnInfo(name = "channel_id")
    val channelId: String? = null // which channel was used
)
