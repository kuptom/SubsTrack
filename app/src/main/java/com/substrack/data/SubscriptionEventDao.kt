package com.substrack.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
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
}