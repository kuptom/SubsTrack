package com.substrack.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Data access for the unified event history ([SubscriptionEvent]).
 */
@Dao
interface SubscriptionEventDao {

    /** All events, newest first. */
    @Query("SELECT * FROM subscription_events ORDER BY timestamp DESC")
    fun getAllEvents(): Flow<List<SubscriptionEvent>>

    /** Events for a single subscription, newest first. */
    @Query("SELECT * FROM subscription_events WHERE subscription_id = :subscriptionId ORDER BY timestamp DESC")
    fun getEventsBySubscription(subscriptionId: Long): Flow<List<SubscriptionEvent>>

    @Insert
    suspend fun insert(event: SubscriptionEvent)

    /** Remove all events (for a future "clear history" action). */
    @Query("DELETE FROM subscription_events")
    suspend fun deleteAll()

    // ── Backup support ─────────────────────────────────────────────
    // Named differently from the Flow variants on purpose: Kotlin forbids
    // same-JVM-signature overloads differing only by suspend/return type.

    /** All events, newest first — snapshot variant for backup export. */
    @Query("SELECT * FROM subscription_events ORDER BY timestamp DESC")
    suspend fun getAllEventsForBackup(): List<SubscriptionEvent>

    /** All event ids — cheap pre-flight check for merge imports. */
    @Query("SELECT id FROM subscription_events")
    suspend fun getAllEventIds(): List<Long>

    /** Delete every event row (backup replace). */
    @Query("DELETE FROM subscription_events")
    suspend fun deleteAllEventsForBackup(): Int

    /**
     * Insert a single event with an explicit id (backup restore).
     * INSERT OR REPLACE so a re-import of the same file is idempotent.
     * Returns the row id.
     */
    @Query(
        "INSERT OR REPLACE INTO subscription_events " +
            "(id, subscription_id, subscription_name, event_type, timestamp, details) " +
            "VALUES (:id, :subscriptionId, :subscriptionName, :eventType, :timestamp, :details)"
    )
    suspend fun insertEventRow(
        id: Long,
        subscriptionId: Long?,
        subscriptionName: String,
        eventType: String,
        timestamp: Long,
        details: String?
    ): Long

    /**
     * Backup replace: delete all events, then insert the backup events
     * preserving their original ids. Returns the number of imported rows.
     */
    @Transaction
    suspend fun replaceAllEventsAndImport(events: List<SubscriptionEvent>): Int {
        deleteAllEventsForBackup()
        var count = 0
        for (event in events) {
            insertEventRow(
                id = event.id,
                subscriptionId = event.subscriptionId,
                subscriptionName = event.subscriptionName,
                eventType = event.eventType.name,
                timestamp = event.timestamp,
                details = event.details
            )
            count++
        }
        return count
    }

    /**
     * Backup merge: insert only (callers pre-flight skip existing ids,
     * so same-id rows are never overwritten). Returns the number of
     * imported rows.
     */
    @Transaction
    suspend fun mergeEventsImport(events: List<SubscriptionEvent>): Int {
        var count = 0
        for (event in events) {
            insertEventRow(
                id = event.id,
                subscriptionId = event.subscriptionId,
                subscriptionName = event.subscriptionName,
                eventType = event.eventType.name,
                timestamp = event.timestamp,
                details = event.details
            )
            count++
        }
        return count
    }
}