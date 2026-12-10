package com.substrack.viewmodel

import com.substrack.data.ImportCounts
import com.substrack.data.NotificationHistory
import com.substrack.data.NotificationHistoryDao
import com.substrack.data.PhaseCount
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Hand-written in-memory stub of [SubscriptionDao] for unit tests.
 * Only the methods used by the tests are wired to return real (mutable) data;
 * everything else is a harmless no-op so the fake is trivial to extend.
 */
class StubSubscriptionDao(
    subs: List<Subscription> = emptyList()
) : SubscriptionDao {

    @Volatile
    var current: List<Subscription> = subs

    /** Every entity passed to [update], in call order — for write assertions. */
    val updated: MutableList<Subscription> = mutableListOf()

    private val flow = MutableStateFlow(current)

    init {
        flow.value = current
    }

    fun setSubscriptions(newSubs: List<Subscription>) {
        current = newSubs
        flow.value = newSubs
    }

    override fun getAllSubscriptions(): Flow<List<Subscription>> = flow

    override suspend fun insert(subscription: Subscription): Long = 0

    /**
     * Records the update and applies it to [current] (replacing the entry with the
     * same id), so tests can assert both write calls and post-state via getSubscriptionById.
     */
    override suspend fun update(subscription: Subscription) {
        synchronized(updated) { updated += subscription }
        current = current.map { if (it.id == subscription.id) subscription else it }
        flow.value = current
    }

    override suspend fun delete(subscription: Subscription) {}

    override suspend fun getSubscriptionById(id: Long): Subscription? = current.find { it.id == id }

    override fun getActiveSubscriptionsOrderedByExpiry(): Flow<List<Subscription>> = MutableStateFlow(emptyList())

    override fun getSubscriptionsWithinDays(minDays: Int, maxDays: Int): Flow<List<Subscription>> = MutableStateFlow(emptyList())

    override suspend fun deleteAllHistoryForBackup(): Int = 0

    override suspend fun deleteAllSubscriptionsForBackup(): Int = 0

    override suspend fun deleteAllSubscriptionsAndHistoryForBackup() {}

    override suspend fun insertSubscriptionRow(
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
    ): Long = 0

    override suspend fun insertHistoryRow(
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
    ): Long = 0

    override suspend fun replaceAllAndImport(
        subscriptions: List<Subscription>,
        history: List<NotificationHistory>
    ): ImportCounts = ImportCounts(0, 0)

    override suspend fun mergeAllImports(
        subscriptionsToInsert: List<Subscription>,
        historiesToInsert: List<NotificationHistory>
    ): ImportCounts = ImportCounts(0, 0)

    override suspend fun insertSubscriptionWithId(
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
    ): Long = 0
}

/**
 * Hand-written in-memory stub of [NotificationHistoryDao] for unit tests.
 */
class StubNotificationHistoryDao : NotificationHistoryDao {

    @Volatile
    var history: List<NotificationHistory> = emptyList()

    /** Every entry passed to [insert], in call order — for write assertions. */
    val inserted: MutableList<NotificationHistory> = mutableListOf()

    override suspend fun insert(history: NotificationHistory): Long {
        synchronized(inserted) { inserted += history }
        this.history = this.history + history
        return inserted.size.toLong()
    }

    override fun getHistoryBySubscription(subscriptionId: Long): Flow<List<NotificationHistory>> =
        MutableStateFlow(history.filter { it.subscriptionId == subscriptionId })

    override suspend fun getRecentHistory(subscriptionId: Long, limit: Int): List<NotificationHistory> =
        history.filter { it.subscriptionId == subscriptionId }.take(limit)

    override suspend fun clearHistoryForSubscription(subscriptionId: Long) {
        history = history.filter { it.subscriptionId != subscriptionId }
    }

    override suspend fun getAllRecent(limit: Int): List<NotificationHistory> = history.take(limit)

    override fun getAllHistoryFlow(): Flow<List<NotificationHistory>> = MutableStateFlow(history)

    override fun getHistoryByAction(subscriptionId: Long, action: String?, limit: Int): Flow<List<NotificationHistory>> =
        MutableStateFlow(history.filter { it.subscriptionId == subscriptionId && it.userAction?.name == action })

    override suspend fun getPhaseCounts(subscriptionId: Long): List<PhaseCount> = emptyList()

    override suspend fun getAllHistory(): List<NotificationHistory> = history

    override suspend fun getAllHistoryIds(): List<Long> = history.map { it.id }

    override suspend fun insertHistoryWithId(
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
    ): Long = 0
}
