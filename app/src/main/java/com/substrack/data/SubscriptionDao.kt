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
    @Query("SELECT * FROM subscriptions WHERE status = 'ACTIVE' AND contract_duration_type != 'INDEFINITE' AND contract_duration_type != 'SPECIFIC_DATE' ORDER BY (contract_end_date - (SELECT CAST(strftime('%s', 'now') AS INTEGER) * 1000)) ASC")
    fun getActiveSubscriptionsOrderedByExpiry(): Flow<List<Subscription>>

    /** Get subscriptions approaching expiry within a specific number of days. */
    @Query("SELECT * FROM subscriptions WHERE status = 'ACTIVE' AND contract_duration_type != 'INDEFINITE' AND ((contract_end_date - (SELECT CAST(strftime('%s', 'now') AS INTEGER) * 1000)) / 86400000) BETWEEN :minDays AND :maxDays ORDER BY contract_end_date ASC")
    fun getSubscriptionsWithinDays(minDays: Int, maxDays: Int): Flow<List<Subscription>>

    // ────────────────────────────────────────────────────────────────
    // Backup/restore DAO methods (added for BackupManager). Existing
    // signatures are intentionally untouched.
    // ────────────────────────────────────────────────────────────────

    /** Delete every subscription row. */
    @Query("DELETE FROM subscriptions")
    suspend fun deleteAllSubscriptionsForBackup(): Int

    /**
     * Plain INSERT of a subscription row with an explicit id (no OR REPLACE).
     * Used inside the atomic import transactions; a conflict rolls the transaction back.
     */
    @Query(
        """
        INSERT INTO subscriptions
            (id, name, payment_amount, status, start_date, payment_frequency,
             contract_duration_type, contract_duration_value, contract_end_date,
             icon, currency, dismissed_until, last_notified_date,
             reminders_enabled, reminder_type, custom_reminder_days,
             reminder_days_before, reminder_time_hour, reminder_time_minutes,
             reminder_interval_months, reminder_interval_value,
             reminder_interval_unit)
        VALUES
            (:id, :name, :paymentAmount, :status, :startDate, :paymentFrequency,
             :contractDurationType, :contractDurationValue, :contractEndDate,
             :icon, :currency, :dismissedUntil, :lastNotifiedDate,
             :remindersEnabled, :reminderType, :customReminderDays,
             :reminderDaysBefore, :reminderTimeHour, :reminderTimeMinutes,
             :reminderIntervalMonths, :reminderIntervalValue,
             :reminderIntervalUnit)
        """
    )
    suspend fun insertSubscriptionRow(
        id: Long,
        name: String,
        paymentAmount: Double,
        status: String,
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
        customReminderDays: Int?,
        reminderDaysBefore: Int,
        reminderTimeHour: Int,
        reminderTimeMinutes: Int,
        reminderIntervalMonths: Int?,
        reminderIntervalValue: Int?,
        reminderIntervalUnit: String
    ): Long

    /**
     * Atomically replace all subscriptions with the backup.
     * Any failure rolls the whole transaction back — no partial data.
     */
    @Transaction
    suspend fun replaceAllAndImport(
        subscriptions: List<Subscription>
    ): ImportCounts {
        deleteAllSubscriptionsForBackup()
        var subCount = 0
        for (sub in subscriptions) {
            insertSubscriptionRow(
                id = sub.id,
                name = sub.name,
                paymentAmount = sub.paymentAmount,
                status = sub.status.name,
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
                customReminderDays = sub.customReminderDays,
                reminderDaysBefore = sub.reminderDaysBefore,
                reminderTimeHour = sub.reminderTimeHour,
                reminderTimeMinutes = sub.reminderTimeMinutes,
                // Deprecated alias — kept in sync for UI/backward compatibility.
                reminderIntervalMonths = sub.reminderIntervalMonths,
                reminderIntervalValue = sub.reminderIntervalValue,
                reminderIntervalUnit = sub.reminderIntervalUnit.name
            )
            subCount++
        }
        return ImportCounts(subscriptions = subCount)
    }

    /**
     * Atomically merge backup rows into the existing database.
     * Only plain INSERTs happen here — callers must pre-flight skip rows that
     * already exist locally, so no local-only rows are overwritten or deleted.
     */
    @Transaction
    suspend fun mergeAllImports(
        subscriptionsToInsert: List<Subscription>
    ): ImportCounts {
        var subCount = 0
        for (sub in subscriptionsToInsert) {
            insertSubscriptionRow(
                id = sub.id,
                name = sub.name,
                paymentAmount = sub.paymentAmount,
                status = sub.status.name,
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
                customReminderDays = sub.customReminderDays,
                reminderDaysBefore = sub.reminderDaysBefore,
                reminderTimeHour = sub.reminderTimeHour,
                reminderTimeMinutes = sub.reminderTimeMinutes,
                // Deprecated alias — kept in sync for UI/backward compatibility.
                reminderIntervalMonths = sub.reminderIntervalMonths,
                reminderIntervalValue = sub.reminderIntervalValue,
                reminderIntervalUnit = sub.reminderIntervalUnit.name
            )
            subCount++
        }
        return ImportCounts(subscriptions = subCount)
    }

}

/** Result of an atomic backup import transaction. */
data class ImportCounts(
    val subscriptions: Int
)
