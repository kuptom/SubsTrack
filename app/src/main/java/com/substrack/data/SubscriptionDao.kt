package com.substrack.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for subscriptions table.
 */
@Dao
interface SubscriptionDao {

    @Query("SELECT * FROM subscriptions ORDER BY name ASC")
    fun getAllSubscriptions(): Flow<List<Subscription>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(subscription: Subscription): Long

    @Update
    suspend fun update(subscription: Subscription)

    @Delete
    suspend fun delete(subscription: Subscription)

    @Query("SELECT * FROM subscriptions WHERE id = :id")
    suspend fun getSubscriptionById(id: Long): Subscription?

    /** Get all active subscriptions that are within their cancellation window. */
    @Query("SELECT * FROM subscriptions WHERE is_active = 1 AND contract_duration_type != 'INDEFINITE' AND contract_duration_type != 'SPECIFIC_DATE' ORDER BY (contract_end_date - (SELECT CAST(strftime('%s', 'now') AS INTEGER) * 1000)) ASC")
    fun getActiveSubscriptionsOrderedByExpiry(): Flow<List<Subscription>>

    /** Get subscriptions approaching expiry within a specific number of days. */
    @Query("SELECT * FROM subscriptions WHERE is_active = 1 AND contract_duration_type != 'INDEFINITE' AND ((contract_end_date - (SELECT CAST(strftime('%s', 'now') AS INTEGER) * 1000)) / 86400000) BETWEEN :minDays AND :maxDays ORDER BY contract_end_date ASC")
    fun getSubscriptionsWithinDays(minDays: Int, maxDays: Int): Flow<List<Subscription>>

    // ────────────────────────────────────────────────────────────────
    // Backup/restore DAO methods (added for BackupManager). Existing
    // signatures are intentionally untouched.
    // ────────────────────────────────────────────────────────────────

    /** Delete every notification history row. */
    @Query("DELETE FROM notification_history")
    suspend fun deleteAllHistoryForBackup(): Int

    /** Delete every subscription row. */
    @Query("DELETE FROM subscriptions")
    suspend fun deleteAllSubscriptionsForBackup(): Int

    /** Delete all subscriptions and all notification history atomically. */
    @Transaction
    suspend fun deleteAllSubscriptionsAndHistoryForBackup() {
        deleteAllHistoryForBackup()
        deleteAllSubscriptionsForBackup()
    }

    /**
     * Plain INSERT of a subscription row with an explicit id (no OR REPLACE).
     * Used inside the atomic import transactions; a conflict rolls the transaction back.
     */
    @Query(
        """
        INSERT INTO subscriptions
            (id, name, payment_amount, is_active, start_date, payment_frequency,
             contract_duration_type, contract_duration_value, contract_end_date,
             icon, currency, dismissed_until, last_notified_date,
             reminders_enabled, reminder_type, custom_reminder_days)
        VALUES
            (:id, :name, :paymentAmount, :isActive, :startDate, :paymentFrequency,
             :contractDurationType, :contractDurationValue, :contractEndDate,
             :icon, :currency, :dismissedUntil, :lastNotifiedDate,
             :remindersEnabled, :reminderType, :customReminderDays)
        """
    )
    suspend fun insertSubscriptionRow(
        id: Long,
        name: String,
        paymentAmount: Double,
        isActive: Boolean,
        startDate: Long,
        paymentFrequency: String,
        contractDurationType: String,
        contractDurationValue: Int,
        contractEndDate: Long?,
        icon: String,
        currency: String,
        dismissedUntil: Long?,
        lastNotifiedDate: Long?,
        remindersEnabled: Boolean,
        reminderType: String,
        customReminderDays: Int?
    ): Long

    /**
     * Plain INSERT of a notification history row with an explicit id (no OR REPLACE).
     * Used inside the atomic import transactions; a conflict rolls the transaction back.
     */
    @Query(
        """
        INSERT INTO notification_history
            (id, subscription_id, phase, sent_at, acknowledged, user_action,
             snooze_until, action_details, dismiss_duration, channel_id)
        VALUES
            (:id, :subscriptionId, :phase, :sentAt, :acknowledged, :userAction,
             :snoozeUntil, :actionDetails, :dismissDuration, :channelId)
        """
    )
    suspend fun insertHistoryRow(
        id: Long,
        subscriptionId: Long,
        phase: String,
        sentAt: Long,
        acknowledged: Boolean,
        userAction: String?,
        snoozeUntil: Long?,
        actionDetails: String?,
        dismissDuration: Int?,
        channelId: String?
    ): Long

    /**
     * Atomically replace all subscriptions and notification history with the backup.
     * Any failure rolls the whole transaction back — no partial data.
     */
    @Transaction
    suspend fun replaceAllAndImport(
        subscriptions: List<Subscription>,
        history: List<NotificationHistory>
    ): ImportCounts {
        deleteAllHistoryForBackup()
        deleteAllSubscriptionsForBackup()
        var subCount = 0
        for (sub in subscriptions) {
            insertSubscriptionRow(
                id = sub.id,
                name = sub.name,
                paymentAmount = sub.paymentAmount,
                isActive = sub.isActive,
                startDate = sub.startDate,
                paymentFrequency = sub.paymentFrequency.name,
                contractDurationType = sub.contractDurationType.name,
                contractDurationValue = sub.contractDurationValue,
                contractEndDate = sub.contractEndDate,
                icon = sub.icon,
                currency = sub.currency,
                dismissedUntil = sub.dismissedUntil,
                lastNotifiedDate = sub.lastNotifiedDate,
                remindersEnabled = sub.remindersEnabled,
                reminderType = sub.reminderType.name,
                customReminderDays = sub.customReminderDays
            )
            subCount++
        }
        var histCount = 0
        for (h in history) {
            insertHistoryRow(
                id = h.id,
                subscriptionId = h.subscriptionId,
                phase = h.phase.name,
                sentAt = h.sentAt,
                acknowledged = h.acknowledged,
                userAction = h.userAction?.name,
                snoozeUntil = h.snoozeUntil,
                actionDetails = h.actionDetails,
                dismissDuration = h.dismissDuration,
                channelId = h.channelId
            )
            histCount++
        }
        return ImportCounts(subscriptions = subCount, history = histCount)
    }

    /**
     * Atomically merge backup rows into the existing database.
     * Only plain INSERTs happen here — callers must pre-flight skip rows that
     * already exist locally, so no local-only rows are overwritten or deleted.
     */
    @Transaction
    suspend fun mergeAllImports(
        subscriptionsToInsert: List<Subscription>,
        historiesToInsert: List<NotificationHistory>
    ): ImportCounts {
        var subCount = 0
        for (sub in subscriptionsToInsert) {
            insertSubscriptionRow(
                id = sub.id,
                name = sub.name,
                paymentAmount = sub.paymentAmount,
                isActive = sub.isActive,
                startDate = sub.startDate,
                paymentFrequency = sub.paymentFrequency.name,
                contractDurationType = sub.contractDurationType.name,
                contractDurationValue = sub.contractDurationValue,
                contractEndDate = sub.contractEndDate,
                icon = sub.icon,
                currency = sub.currency,
                dismissedUntil = sub.dismissedUntil,
                lastNotifiedDate = sub.lastNotifiedDate,
                remindersEnabled = sub.remindersEnabled,
                reminderType = sub.reminderType.name,
                customReminderDays = sub.customReminderDays
            )
            subCount++
        }
        var histCount = 0
        for (h in historiesToInsert) {
            insertHistoryRow(
                id = h.id,
                subscriptionId = h.subscriptionId,
                phase = h.phase.name,
                sentAt = h.sentAt,
                acknowledged = h.acknowledged,
                userAction = h.userAction?.name,
                snoozeUntil = h.snoozeUntil,
                actionDetails = h.actionDetails,
                dismissDuration = h.dismissDuration,
                channelId = h.channelId
            )
            histCount++
        }
        return ImportCounts(subscriptions = subCount, history = histCount)
    }

    /**
     * Insert a subscription with an explicit id (used by backup/restore).
     * INSERT OR REPLACE keeps re-imports idempotent and preserves ids so that
     * notification_history.subscription_id foreign keys stay valid.
     */
    @Query(
        """
        INSERT OR REPLACE INTO subscriptions
            (id, name, payment_amount, is_active, start_date, payment_frequency,
             contract_duration_type, contract_duration_value, contract_end_date,
             icon, currency, dismissed_until, last_notified_date,
             reminders_enabled, reminder_type, custom_reminder_days)
        VALUES
            (:id, :name, :paymentAmount, :isActive, :startDate, :paymentFrequency,
             :contractDurationType, :contractDurationValue, :contractEndDate,
             :icon, :currency, :dismissedUntil, :lastNotifiedDate,
             :remindersEnabled, :reminderType, :customReminderDays)
        """
    )
    suspend fun insertSubscriptionWithId(
        id: Long,
        name: String,
        paymentAmount: Double,
        isActive: Boolean,
        startDate: Long,
        paymentFrequency: String,
        contractDurationType: String,
        contractDurationValue: Int,
        contractEndDate: Long?,
        icon: String,
        currency: String,
        dismissedUntil: Long?,
        lastNotifiedDate: Long?,
        remindersEnabled: Boolean,
        reminderType: String,
        customReminderDays: Int?
    ): Long

}

/**
 * Data Access Object for notification history table.
 */
@Dao
interface NotificationHistoryDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(history: NotificationHistory): Long

    @Query("SELECT * FROM notification_history WHERE subscription_id = :subscriptionId ORDER BY sent_at DESC")
    fun getHistoryBySubscription(subscriptionId: Long): Flow<List<NotificationHistory>>

    @Query("SELECT * FROM notification_history WHERE subscription_id = :subscriptionId ORDER BY sent_at DESC LIMIT :limit")
    suspend fun getRecentHistory(subscriptionId: Long, limit: Int = 50): List<NotificationHistory>

    @Query("DELETE FROM notification_history WHERE subscription_id = :subscriptionId")
    suspend fun clearHistoryForSubscription(subscriptionId: Long)

    /** Get all notification history entries across all subscriptions, ordered by sent_at. */
    @Query("SELECT * FROM notification_history ORDER BY sent_at DESC LIMIT :limit")
    suspend fun getAllRecent(limit: Int = 100): List<NotificationHistory>

    /**
     * Observe the most recent notification history entries across all subscriptions,
     * newest first (bounded to the latest 500 rows; ties broken by id DESC so the
     * order is deterministic). Distinct name from the suspend [getAllHistory] (backup)
     * below — Kotlin does not allow two members with identical parameters and
     * different return types.
     */
    @Query("SELECT * FROM notification_history ORDER BY sent_at DESC, id DESC LIMIT 500")
    fun getAllHistoryFlow(): Flow<List<NotificationHistory>>

    /** Get notification history filtered by user action. */
    @Query("SELECT * FROM notification_history WHERE subscription_id = :subscriptionId AND user_action = :action ORDER BY sent_at DESC LIMIT :limit")
    fun getHistoryByAction(subscriptionId: Long, action: String?, limit: Int = 50): Flow<List<NotificationHistory>>

    /** Get count of notifications by phase. */
    @Query("SELECT phase, COUNT(*) as count FROM notification_history WHERE subscription_id = :subscriptionId GROUP BY phase")
    suspend fun getPhaseCounts(subscriptionId: Long): List<PhaseCount>

    // ────────────────────────────────────────────────────────────────
    // Backup/restore DAO methods (added for BackupManager). Existing
    // signatures are intentionally untouched.
    // ────────────────────────────────────────────────────────────────

    /** Get every notification history row, newest first. */
    @Query("SELECT * FROM notification_history ORDER BY sent_at DESC")
    suspend fun getAllHistory(): List<NotificationHistory>

    /** Get every local notification history id (for merge-mode dedup). */
    @Query("SELECT id FROM notification_history")
    suspend fun getAllHistoryIds(): List<Long>

    /**
     * Insert a history row with an explicit id (used by backup/restore).
     * INSERT OR REPLACE keeps re-imports idempotent and preserves ids.
     */
    @Query(
        """
        INSERT OR REPLACE INTO notification_history
            (id, subscription_id, phase, sent_at, acknowledged, user_action,
             snooze_until, action_details, dismiss_duration, channel_id)
        VALUES
            (:id, :subscriptionId, :phase, :sentAt, :acknowledged, :userAction,
             :snoozeUntil, :actionDetails, :dismissDuration, :channelId)
        """
    )
    suspend fun insertHistoryWithId(
        id: Long,
        subscriptionId: Long,
        phase: String,
        sentAt: Long,
        acknowledged: Boolean,
        userAction: String?,
        snoozeUntil: Long?,
        actionDetails: String?,
        dismissDuration: Int?,
        channelId: String?
    ): Long

}

/**
 * Simple data class for phase count aggregation.
 * Uses @ColumnInfo for Room query result mapping.
 */
data class PhaseCount(
    val phase: String,
    val count: Int
)

/** Result of an atomic backup import transaction. */
data class ImportCounts(
    val subscriptions: Int,
    val history: Int
)
