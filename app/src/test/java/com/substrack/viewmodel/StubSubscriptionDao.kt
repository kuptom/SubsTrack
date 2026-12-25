package com.substrack.viewmodel

import com.substrack.data.ImportCounts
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

    /** Every entity passed to [delete], in call order — for write assertions. */
    val deleted: MutableList<Subscription> = mutableListOf()

    /**
     * Records the delete and applies it to [current], mirroring real DAO semantics,
     * so bulk-action tests can assert both write calls and post-state.
     */
    override suspend fun delete(subscription: Subscription) {
        synchronized(updated) { deleted += subscription }
        current = current.filterNot { it.id == subscription.id }
        flow.value = current
    }

    override suspend fun getSubscriptionById(id: Long): Subscription? = current.find { it.id == id }

    override fun getActiveSubscriptionsOrderedByExpiry(): Flow<List<Subscription>> = MutableStateFlow(emptyList())

    override fun getSubscriptionsWithinDays(minDays: Int, maxDays: Int): Flow<List<Subscription>> = MutableStateFlow(emptyList())

    override suspend fun deleteAllSubscriptionsForBackup(): Int = 0

    override suspend fun insertSubscriptionRow(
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
    ): Long = 0

    override suspend fun replaceAllAndImport(
        subscriptions: List<Subscription>
    ): ImportCounts = ImportCounts(subscriptions = 0)

    override suspend fun mergeAllImports(
        subscriptionsToInsert: List<Subscription>
    ): ImportCounts = ImportCounts(subscriptions = 0)
}