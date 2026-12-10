package com.substrack.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A single entry in the unified event history ("Historie událostí").
 *
 * Supersedes the old notification-history system: it records reminder
 * notifications and actions PLUS the subscription lifecycle (created,
 * edited, suspended, resumed, terminated, restored, deleted).
 *
 * Unlike [NotificationHistory], this entity deliberately has NO foreign key
 * to [Subscription]: events must survive the subscription being deleted
 * (smazání = odstranění chyby). [subscriptionName] keeps a snapshot of the
 * name so the event can still be rendered after the subscription is gone.
 */
@Entity(
    tableName = "subscription_events",
    indices = [
        Index(value = ["subscription_id"]),
        Index(value = ["timestamp"])
    ]
)
data class SubscriptionEvent(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "subscription_id")
    val subscriptionId: Long? = null,
    @ColumnInfo(name = "subscription_name")
    val subscriptionName: String = "",
    @ColumnInfo(name = "event_type")
    val eventType: SubscriptionEventType,
    @ColumnInfo(name = "timestamp")
    val timestamp: Long = System.currentTimeMillis(),
    @ColumnInfo(name = "details")
    val details: String? = null
)

/**
 * The kind of a [SubscriptionEvent].
 */
enum class SubscriptionEventType {
    /** Subscription was created. */
    CREATED,

    /** Subscription was edited (generic "Upraveno"). */
    EDITED,

    /** Subscription was suspended (time-interrupted, resumable). */
    SUSPENDED,

    /** Subscription was resumed from a suspended state. */
    RESUMED,

    /** Subscription was terminated (cancelled). */
    TERMINATED,

    /** A terminated subscription was restored. */
    RESTORED,

    /** Subscription was deleted (error removal). */
    DELETED,

    /** A reminder notification was sent. */
    REMINDER_SENT,

    /** User acted on a reminder (snooze / prolong / dismiss). */
    REMINDER_ACTION,

    /** Reminder settings changed (hidden by the default filter). */
    REMINDER_CONFIG
}