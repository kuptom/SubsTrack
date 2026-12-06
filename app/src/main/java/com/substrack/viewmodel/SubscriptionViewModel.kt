package com.substrack.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.substrack.data.NotificationAction
import com.substrack.data.NotificationHistory
import com.substrack.data.NotificationHistoryDao
import com.substrack.data.ReminderConfig
import com.substrack.data.ReminderPhase
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionDao
import com.substrack.data.clearDismissal
import com.substrack.data.daysUntilContractExpiry

import com.substrack.data.dismissUntilTomorrowNoon
import com.substrack.data.getAnnualizedCost
import com.substrack.data.getContractExpirationDate
import com.substrack.data.getReminderConfig
import com.substrack.data.isRemindersEnabled
import com.substrack.data.isWithinCancellationWindow
import com.substrack.data.markAsNotified
import com.substrack.data.prolongedContract
import com.substrack.data.SortKey
import com.substrack.data.SortOption
import com.substrack.data.SortDirection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * ViewModel for managing subscriptions data.
 */
class SubscriptionViewModel(
    private val dao: SubscriptionDao,
    private val historyDao: NotificationHistoryDao,
    private val context: android.content.Context
) : ViewModel() {

    private val _subscriptions = MutableStateFlow<List<Subscription>>(emptyList())

    init {
        viewModelScope.launch {
            dao.getAllSubscriptions().collect { list ->
                _subscriptions.value = list
            }
        }
    }

    val subscriptions: Flow<List<Subscription>> = _subscriptions.asStateFlow()
    
    /**
     * Public flow for background workers to access current subscriptions.
     */
    val subscriptionsFlow: Flow<List<Subscription>> = _subscriptions.asStateFlow()

    // ==================== Sorting ====================

    private val _sortOption = MutableStateFlow(SortOption())

    val sortOption: StateFlow<SortOption> = _sortOption.asStateFlow()

    /**
     * Set the active sort key. Tapping the already-active key toggles its direction.
     */
    fun setSortKey(key: SortKey) {
        _sortOption.value = if (_sortOption.value.key == key) {
            val newDir = if (_sortOption.value.direction == SortDirection.ASCENDING) SortDirection.DESCENDING else SortDirection.ASCENDING
            SortOption(key = key, direction = newDir)
        } else {
            SortOption(key = key, direction = SortDirection.ASCENDING)
        }
    }

    fun setSortDirection(direction: SortDirection) {
        _sortOption.value = _sortOption.value.copy(direction = direction)
    }

    /**
     * Annual cost grouped by currency code (active subscriptions only).
     * Costs are kept per-currency rather than summed, since exchange rates would add complexity and inaccuracy.
     */
    val currencyGroupedTotals: Flow<Map<String, Double>> = _subscriptions.map { list ->
        list.filter { it.isActive }
            .groupBy { it.currency }
            .mapValues { (_, subs) -> subs.sumOf { it.getAnnualizedCost() } }
    }

    /** Number of distinct currencies with active subscriptions. */
    val activeCurrencyCount: Flow<Int> = currencyGroupedTotals.map { it.size }

    /**
     * Pre-computed dashboard aggregates (year/month/week summaries).
     * Derived from [subscriptions]; all filtering/sorting/summing happens here,
     * so the dashboard composables only render.
     */
    val dashboardAggregates: StateFlow<DashboardAggregates> = _subscriptions
        .map { DashboardAggregation.compute(it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DashboardAggregates()
        )

    /**
     * Get subscriptions approaching prolongation (within cancellation window).
     */
    suspend fun getUpcomingProlongations(): List<Subscription> {
        return withContext(Dispatchers.IO) {
            dao.getAllSubscriptions().first()
                .filter { it.isActive && it.isWithinCancellationWindow() }
        }
    }

    /**
     * Get days until prolongation for a specific subscription.
     */
    suspend fun getDaysUntilContractExpiry(subscription: Subscription): Int {
        return withContext(Dispatchers.IO) {
            subscription.daysUntilContractExpiry()
        }
    }

    suspend fun insert(subscription: Subscription): Long {
        return withContext(Dispatchers.IO) {
            dao.insert(subscription)
        }
    }

    suspend fun update(subscription: Subscription) {
        withContext(Dispatchers.IO) {
            dao.update(subscription)
        }
    }

    suspend fun delete(subscription: Subscription) {
        withContext(Dispatchers.IO) {
            dao.delete(subscription)
        }
    }

    /**
     * Get a single subscription by its ID.
     */
    suspend fun getSubscriptionById(id: Long): Subscription? {
        return withContext(Dispatchers.IO) {
            dao.getSubscriptionById(id)
        }
    }

    // ==================== Notification History ====================

    /**
     * Get notification history for a subscription.
     */
    fun getNotificationHistory(subscriptionId: Long): Flow<List<NotificationHistory>> {
        return historyDao.getHistoryBySubscription(subscriptionId)
    }

    /**
     * Get recent notification history for a subscription.
     */
    suspend fun getRecentNotificationHistory(subscriptionId: Long, limit: Int = 50): List<NotificationHistory> {
        return withContext(Dispatchers.IO) {
            historyDao.getRecentHistory(subscriptionId, limit)
        }
    }

    /**
     * Record a notification history entry.
     */
    suspend fun recordNotificationHistory(
        subscriptionId: Long,
        phase: ReminderPhase,
        action: NotificationAction? = null,
        actionDetails: String? = null,
        snoozeUntil: Long? = null,
        dismissDuration: Int? = null
    ) {
        withContext(Dispatchers.IO) {
            val history = NotificationHistory(
                subscriptionId = subscriptionId,
                phase = phase,
                sentAt = System.currentTimeMillis(),
                userAction = action,
                actionDetails = actionDetails,
                snoozeUntil = snoozeUntil,
                dismissDuration = dismissDuration
            )
            try {
                historyDao.insert(history)
            } catch (e: Exception) {
                // ABORT on conflict is fine — skip duplicate entries
            }
        }
    }

    // ==================== Snooze ====================

    /**
     * Snooze notifications for a subscription until tomorrow 12:00 local time.
     * Uses [dismissUntilTomorrowNoon] so dismissedUntil is set to the next noon boundary.
     * @param subscriptionId ID of the subscription to snooze
     */
    suspend fun snoozeUntilTomorrowNoon(subscriptionId: Long) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            val updated = sub.dismissUntilTomorrowNoon()
            dao.update(updated)
            recordNotificationHistory(
                subscriptionId = subscriptionId,
                phase = ReminderPhase.fromDaysLeft(sub.daysUntilContractExpiry()) ?: ReminderPhase.WARN_14,
                action = NotificationAction.SNOOZE,
                actionDetails = context.getString(com.substrack.R.string.action_details_snooze_tomorrow)
            )
        }
    }

    /**
     * Clear snooze — re-enable notifications.
     */
    suspend fun clearSnooze(subscriptionId: Long) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            dao.update(sub.clearDismissal())
        }
    }

    // ==================== Prolongate ====================

    /**
     * Prolong (extend) a subscription by specified months.
     * @param subscriptionId ID of the subscription to prolongate
     * @param extraMonths Number of months to add
     * @return true if the subscription was updated; false for a missing id or
     *         INDEFINITE contract type (no-op).
     */
    suspend fun prolongateSubscription(subscriptionId: Long, extraMonths: Int = 1): Boolean =
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext false
            if (sub.contractDurationType == com.substrack.data.ContractDurationType.INDEFINITE) return@withContext false
            val currentPhase = ReminderPhase.fromDaysLeft(sub.daysUntilContractExpiry()) ?: ReminderPhase.WARN_14
            val updated = sub.prolongedContract(extraMonths)
            dao.update(updated)
            recordNotificationHistory(
                subscriptionId = subscriptionId,
                phase = currentPhase,
                action = NotificationAction.PROLONGATE,
                actionDetails = context.getString(com.substrack.R.string.action_details_prolongated, context.resources.getQuantityString(com.substrack.R.plurals.duration_months, extraMonths, extraMonths))
            )
            true
        }

    // ==================== Terminate ====================

    /**
     * Terminate (deactivate) a subscription.
     * @param subscriptionId ID of the subscription to terminate
     */
    suspend fun terminateSubscription(subscriptionId: Long) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            if (!sub.isActive) return@withContext
            val currentPhase = ReminderPhase.fromDaysLeft(sub.daysUntilContractExpiry()) ?: ReminderPhase.WARN_14
            val updated = sub.copy(isActive = false)
            dao.update(updated)
            recordNotificationHistory(
                subscriptionId = subscriptionId,
                phase = currentPhase,
                action = NotificationAction.TERMINATE,
                actionDetails = context.getString(com.substrack.R.string.action_details_terminated)
            )
        }
    }

    // ==================== Reactivate ====================

    /**
     * Reactivate (restore) a previously terminated subscription.
     * @param subscriptionId ID of the subscription to restore
     */
    suspend fun restoreSubscription(subscriptionId: Long) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            if (sub.isActive) return@withContext
            val updated = sub.copy(isActive = true)
            dao.update(updated)
            recordNotificationHistory(
                subscriptionId = subscriptionId,
                phase = ReminderPhase.fromDaysLeft(sub.daysUntilContractExpiry()) ?: ReminderPhase.WARN_14,
                action = NotificationAction.REACTIVATE,
                actionDetails = context.getString(com.substrack.R.string.action_details_restored)
            )
        }
    }

    // ==================== Worker Helpers ====================

    /**
     * Check which subscriptions need a new notification phase.
     * Used by ProlongationCheckWorker to determine which notifications to send.
     */
    suspend fun getSubscriptionsNeedingNotification(): List<Pair<Subscription, ReminderPhase>> {
        return withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val oneDayMs = 86_400_000L
            val subs = dao.getAllSubscriptions().first()
            subs.filter { it.isActive && it.isRemindersEnabled() }
                .mapNotNull { sub ->
                    val daysLeft = sub.daysUntilContractExpiry()
                    if (daysLeft < 0) return@mapNotNull null
                    val phase = ReminderPhase.fromDaysLeft(daysLeft) ?: return@mapNotNull null
                    if (sub.dismissedUntil?.let { now < it } == true) return@mapNotNull null
                    // Avoid re-sending the same phase on every 12h worker cycle
                    val lastNotified = sub.lastNotifiedDate
                    if (lastNotified != null && (now - lastNotified) < oneDayMs) return@mapNotNull null
                    Pair(sub, phase)
                }
        }
    }

    /**
     * Mark a notification as sent and update the subscription.
     */
    suspend fun markNotificationSent(subscriptionId: Long, phase: ReminderPhase) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            dao.update(sub.markAsNotified())
            recordNotificationHistory(
                subscriptionId = subscriptionId,
                phase = phase,
                action = NotificationAction.NONE
            )
        }
    }

    // ==================== ReminderConfig Management ====================

    /**
     * Update the reminder config for a subscription.
     */
    suspend fun updateReminderConfig(subscriptionId: Long, config: ReminderConfig) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            dao.update(sub.copy(remindersEnabled = config.enabled))
        }
    }

    /**
     * Get the reminder config for a subscription.
     */
    suspend fun getReminderConfig(subscriptionId: Long): ReminderConfig {
        return withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId)
            sub?.getReminderConfig() ?: ReminderConfig.defaultConfig()
        }
    }

    // ==================== Smart Snooze ====================

    /**
     * Toggle reminder enabled/disabled for a subscription.
     */
    suspend fun toggleReminders(subscriptionId: Long, enabled: Boolean) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            dao.update(sub.copy(remindersEnabled = enabled))
            
            if (!enabled) {
                // Clear dismissal when disabling
                dao.update(sub.copy(dismissedUntil = null))
            }
        }
    }

    // ==================== Notification History Aggregation ====================

    /**
     * Get all recent notification history entries across all subscriptions.
     */
    suspend fun getAllRecentNotifications(limit: Int = 100): List<NotificationHistory> {
        return withContext(Dispatchers.IO) {
            historyDao.getAllRecent(limit)
        }
    }

    /**
     * Get notification stats for a subscription.
     */
    suspend fun getNotificationStats(subscriptionId: Long): Map<String, Int> {
        return withContext(Dispatchers.IO) {
            try {
                val counts = historyDao.getPhaseCounts(subscriptionId)
                counts.associate { it.phase to it.count }
            } catch (e: Exception) {
                emptyMap()
            }
        }
    }
}
