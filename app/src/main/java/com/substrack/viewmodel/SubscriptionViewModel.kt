package com.substrack.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.substrack.data.NotificationAction
import com.substrack.data.NotificationHistory
import com.substrack.data.NotificationHistoryDao
import com.substrack.data.ReminderConfig
import com.substrack.data.ReminderPhase
import com.substrack.data.ReminderType
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionDao
import com.substrack.data.SubscriptionEvent
import com.substrack.data.SubscriptionEventDao
import com.substrack.data.SubscriptionEventType
import com.substrack.data.SubscriptionStatus
import com.substrack.data.clearDismissal
import com.substrack.data.clampDismissalUntil
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.dismissForDays
import com.substrack.data.tomorrowNoonMillis
import com.substrack.util.DateUtils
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
import kotlinx.coroutines.flow.flowOf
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
    private val context: android.content.Context,
    // Optional event-history DAO ("Historie událostí"). Production always supplies it
    // (see SubsTrackApp); unit tests may omit it, in which case event recording is a
    // no-op and the existing notification-history behaviour is unaffected.
    private val eventDao: SubscriptionEventDao? = null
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

    /** All subscription events, newest first (Historie událostí). Empty when no event DAO is supplied (unit tests). */
    val allEvents: Flow<List<SubscriptionEvent>> = eventDao?.getAllEvents() ?: flowOf(emptyList())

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
            val id = dao.insert(subscription)
            recordEvent(
                subscriptionId = id,
                subscriptionName = subscription.name,
                type = SubscriptionEventType.CREATED
            )
            id
        }
    }

    suspend fun update(subscription: Subscription) {
        withContext(Dispatchers.IO) {
            dao.update(subscription)
        }
    }

    /**
     * Update a subscription as a user edit (from the edit dialog) and record an
     * EDITED event in the unified history. The generic [update] deliberately does
     * NOT record events — it is also used by undo paths and internal mutations.
     */
    suspend fun editSubscription(subscription: Subscription) {
        withContext(Dispatchers.IO) {
            dao.update(subscription)
            recordEvent(
                subscriptionId = subscription.id,
                subscriptionName = subscription.name,
                type = SubscriptionEventType.EDITED
            )
        }
    }

    suspend fun delete(subscription: Subscription) {
        withContext(Dispatchers.IO) {
            dao.delete(subscription)
            // Record DELETED inside delete: the event has no FK, so it survives the
            // subscription row being removed (smazání = odstranění chyby). The name
            // snapshot keeps the event renderable after deletion.
            recordEvent(
                subscriptionId = subscription.id,
                subscriptionName = subscription.name,
                type = SubscriptionEventType.DELETED
            )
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

    /** Every notification history entry across all subscriptions, newest first. */
    val allHistory: Flow<List<NotificationHistory>> = historyDao.getAllHistoryFlow()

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

    // ==================== Event History (Historie událostí) ====================

    /**
     * Record an entry in the unified event history ("Historie událostí").
     * No-op when no [eventDao] was supplied (unit tests construct the ViewModel
     * without one, leaving the existing notification-history behaviour intact).
     */
    private suspend fun recordEvent(
        subscriptionId: Long?,
        subscriptionName: String,
        type: SubscriptionEventType,
        details: String? = null
    ) {
        val dao = eventDao ?: return
        withContext(Dispatchers.IO) {
            runCatching {
                dao.insert(
                    SubscriptionEvent(
                        subscriptionId = subscriptionId,
                        subscriptionName = subscriptionName,
                        eventType = type,
                        details = details
                    )
                )
            }
        }
    }

    // ==================== Snooze / Dismiss ====================

    /**
     * Generic snooze: dismiss notifications for a subscription until [untilMillis]
     * and record a SNOOZE history entry whose action details mention the target date.
     *
     * The timestamp is clamped to the contract expiry (start of the contract's last
     * day) via [Subscription.clampDismissalUntil], so a snooze longer than the
     * remaining contract can never swallow the FINAL reminder or leave the snooze
     * alarm armed past expiry. INDEFINITE contracts are not clamped (they have no
     * expiry and raise no reminders).
     *
     * Callers are responsible for re-arming the reminder alarm afterwards (see
     * ReminderScheduler.scheduleReminderAfterSnooze) so the reminder re-fires when
     * the snooze ends — they must use the RETURNED (clamped) timestamp.
     *
     * When the clamp lands on an expiry day that has already elapsed (a snooze
     * tapped on the expiry day itself), the dismissal is cleared instead and null
     * is returned: the FINAL reminder stays visible to the worker and no stale
     * alarm is armed for an expired contract.
     *
     * @return the persisted (clamped) dismissal timestamp, or null when the
     *         subscription does not exist or the clamped dismissal would already
     *         be in the past (no-op — callers must not re-arm an alarm).
     */
    suspend fun snoozeUntil(subscriptionId: Long, untilMillis: Long): Long? =
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext null
            val dismissedUntil = sub.clampDismissalUntil(untilMillis)
            if (dismissedUntil <= System.currentTimeMillis()) {
                // Clamp landed on the (already elapsed) expiry day — keep the
                // dismissal cleared so the FINAL reminder can fire and no stale
                // alarm is armed for an expired contract.
                dao.update(sub.copy(dismissedUntil = null, lastNotifiedDate = null))
                return@withContext null
            }
            // Clear lastNotifiedDate so the reminder can re-fire promptly once the snooze
            // ends — otherwise the worker's 24h re-notify guard would suppress the
            // re-notification for up to 24h after a short snooze expires.
            val updated = sub.copy(dismissedUntil = dismissedUntil, lastNotifiedDate = null)
            dao.update(updated)
            // Only record history when the subscription has a real reminder phase; an
            // expired subscription (daysUntilContractExpiry < 0) has no phase and must
            // not fabricate WARN_14.
            val phase = ReminderPhase.fromDaysLeft(sub.daysUntilContractExpiry())
            if (phase != null) {
                val snoozeDetails: String? = context.getString(
                    com.substrack.R.string.action_details_snooze_until,
                    DateUtils.formatDateTime(dismissedUntil)
                )
                recordNotificationHistory(
                    subscriptionId = subscriptionId,
                    phase = phase,
                    action = NotificationAction.SNOOZE,
                    snoozeUntil = dismissedUntil,
                    actionDetails = snoozeDetails
                )
                recordEvent(
                    subscriptionId = subscriptionId,
                    subscriptionName = sub.name,
                    type = SubscriptionEventType.REMINDER_ACTION,
                    details = snoozeDetails
                )
            }
            dismissedUntil
        }

    /**
     * Snooze notifications for a subscription until tomorrow 12:00 local time
     * (notification "snooze" action / sheet "Zítra v poledne" option). Delegates to
     * [snoozeUntil] with the tomorrow-noon timestamp, so the result is clamped to
     * the contract expiry like any other snooze.
     *
     * @return the persisted (clamped) dismissal timestamp, or null when the subscription
     *         does not exist or the clamped dismissal would already be in the past
     *         (no-op — callers reschedule the reminder alarm with the returned value).
     */
    suspend fun snoozeUntilTomorrowNoon(subscriptionId: Long): Long? =
        snoozeUntil(subscriptionId, tomorrowNoonMillis())

    /**
     * Dismiss notifications for [days] days ("hide for N days"): sets dismissedUntil
     * and records a DISMISS history entry carrying the dismissal duration.
     *
     * The dismissal is clamped to the contract expiry (see
     * [Subscription.clampDismissalUntil]) so a dismissal longer than the remaining
     * contract can never swallow the FINAL reminder or leave the re-armed alarm
     * firing after the contract has ended. INDEFINITE contracts are not clamped.
     *
     * Callers are responsible for re-arming the reminder alarm afterwards (see
     * ReminderScheduler.scheduleReminderAfterSnooze) so the reminder re-fires when
     * the dismissal ends — they must use the RETURNED (clamped) timestamp.
     *
     * When the clamp lands on an expiry day that has already elapsed (a dismiss
     * tapped on the expiry day itself, or an already-expired contract), the
     * dismissal is cleared instead and null is returned: the FINAL reminder stays
     * visible to the worker and no stale alarm is armed.
     *
     * @return the persisted (clamped) dismissal timestamp, or null when the
     *         subscription does not exist or the clamped dismissal would already
     *         be in the past (no-op — callers must not re-arm an alarm).
     */
    suspend fun dismissForDays(subscriptionId: Long, days: Int): Long? =
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext null
            // Clear lastNotifiedDate so the reminder can re-fire promptly once the
            // dismissal ends (see snoozeUntil for rationale).
            val updated = sub.dismissForDays(days).copy(lastNotifiedDate = null)
            val dismissedUntil = updated.dismissedUntil
            if (dismissedUntil == null || dismissedUntil <= System.currentTimeMillis()) {
                // Clamp landed on the (already elapsed) expiry day — keep the
                // dismissal cleared so the FINAL reminder can fire and no stale
                // alarm is armed for an expired contract.
                dao.update(updated.copy(dismissedUntil = null))
                return@withContext null
            }
            dao.update(updated)
            val phase = ReminderPhase.fromDaysLeft(sub.daysUntilContractExpiry())
            if (phase != null) {
                // The generic "%1$d days" string needs the day count as a format arg —
                // passing no arg would render the literal "%1$d" placeholder.
                // Declared nullable: Context.getString is a platform type and JVM unit
                // tests (unmocked android.jar) get null — a non-null val would insert a
                // checkNotNull and crash the history-recording path in tests.
                val actionDetails: String? = when (days) {
                    7 -> context.getString(com.substrack.R.string.action_details_snooze_7d)
                    30 -> context.getString(com.substrack.R.string.action_details_snooze_30d)
                    else -> context.getString(com.substrack.R.string.action_details_snooze_days, days)
                }
                recordNotificationHistory(
                    subscriptionId = subscriptionId,
                    phase = phase,
                    action = NotificationAction.DISMISS,
                    snoozeUntil = updated.dismissedUntil,
                    actionDetails = actionDetails,
                    dismissDuration = days
                )
                recordEvent(
                    subscriptionId = subscriptionId,
                    subscriptionName = sub.name,
                    type = SubscriptionEventType.REMINDER_ACTION,
                    details = actionDetails
                )
            }
            updated.dismissedUntil
        }

    /**
     * Cancel an active snooze/dismissal: clears dismissedUntil so reminders fire
     * again, and records a SNOOZE history entry noting the cancellation. No-op
     * (no DB write, no history) when there is no active dismissal.
     */
    suspend fun cancelSnooze(subscriptionId: Long) = withContext(Dispatchers.IO) {
        val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
        val dismissedUntil = sub.dismissedUntil
        if (dismissedUntil == null || dismissedUntil <= System.currentTimeMillis()) {
            // Nothing active to cancel — keep the DB untouched.
            return@withContext
        }
        // Also clear lastNotifiedDate so the reminder can re-fire promptly after
        // cancellation (covers snoozes recorded before lastNotifiedDate was cleared).
        dao.update(sub.clearDismissal().copy(lastNotifiedDate = null))
        val phase = ReminderPhase.fromDaysLeft(sub.daysUntilContractExpiry())
        if (phase != null) {
            val cancelDetails: String? = context.getString(com.substrack.R.string.action_details_snooze_cancelled)
            recordNotificationHistory(
                subscriptionId = subscriptionId,
                phase = phase,
                action = NotificationAction.SNOOZE,
                actionDetails = cancelDetails
            )
            recordEvent(
                subscriptionId = subscriptionId,
                subscriptionName = sub.name,
                type = SubscriptionEventType.REMINDER_ACTION,
                details = cancelDetails
            )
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
            // Only ACTIVE subscriptions can be prolonged (SUSPENDED/TERMINATED are no-ops).
            if (!sub.isActive) return@withContext false
            if (sub.contractDurationType == com.substrack.data.ContractDurationType.INDEFINITE) return@withContext false
            val currentPhase = ReminderPhase.fromDaysLeft(sub.daysUntilContractExpiry()) ?: ReminderPhase.WARN_14
            val updated = sub.prolongedContract(extraMonths)
            dao.update(updated)
            val prolongDetails: String? = context.getString(
                com.substrack.R.string.action_details_prolongated,
                context.resources.getQuantityString(com.substrack.R.plurals.duration_months, extraMonths, extraMonths)
            )
            recordNotificationHistory(
                subscriptionId = subscriptionId,
                phase = currentPhase,
                action = NotificationAction.PROLONGATE,
                actionDetails = prolongDetails
            )
            recordEvent(
                subscriptionId = subscriptionId,
                subscriptionName = sub.name,
                type = SubscriptionEventType.REMINDER_ACTION,
                details = prolongDetails
            )
            true
        }

    // ==================== Terminate ====================

    /**
     * Terminate (permanently end) a subscription. Transitions from ACTIVE or
     * SUSPENDED (a paused subscription can be cancelled directly); already
     * TERMINATED subscriptions are left untouched.
     * Any snooze ([Subscription.dismissedUntil]) is deliberately left as-is —
     * reminders are cancelled for terminated subscriptions anyway, and a later
     * restore clears it.
     * @param subscriptionId ID of the subscription to terminate
     */
    suspend fun terminateSubscription(subscriptionId: Long) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            if (sub.status != SubscriptionStatus.ACTIVE && sub.status != SubscriptionStatus.SUSPENDED) return@withContext
            val currentPhase = ReminderPhase.fromDaysLeft(sub.daysUntilContractExpiry()) ?: ReminderPhase.WARN_14
            val updated = sub.copy(status = SubscriptionStatus.TERMINATED)
            dao.update(updated)
            recordNotificationHistory(
                subscriptionId = subscriptionId,
                phase = currentPhase,
                action = NotificationAction.TERMINATE,
                actionDetails = context.getString(com.substrack.R.string.action_details_terminated)
            )
            recordEvent(
                subscriptionId = subscriptionId,
                subscriptionName = sub.name,
                type = SubscriptionEventType.TERMINATED
            )
        }
    }

    // ==================== Reactivate ====================

    /**
     * Restore a previously terminated subscription back to ACTIVE.
     * Only transitions from TERMINATED; ACTIVE and SUSPENDED are left untouched.
     * Any leftover snooze ([Subscription.dismissedUntil]) is cleared so reminders
     * re-arm immediately after the restore.
     * @param subscriptionId ID of the subscription to restore
     */
    suspend fun restoreSubscription(subscriptionId: Long) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            if (sub.status != SubscriptionStatus.TERMINATED) return@withContext
            val updated = sub.copy(status = SubscriptionStatus.ACTIVE, dismissedUntil = null)
            dao.update(updated)
            recordNotificationHistory(
                subscriptionId = subscriptionId,
                phase = ReminderPhase.fromDaysLeft(sub.daysUntilContractExpiry()) ?: ReminderPhase.WARN_14,
                action = NotificationAction.RESTORE,
                actionDetails = context.getString(com.substrack.R.string.action_details_restored)
            )
            recordEvent(
                subscriptionId = subscriptionId,
                subscriptionName = sub.name,
                type = SubscriptionEventType.RESTORED
            )
        }
    }

    // ==================== Suspend / Resume ====================

    /**
     * Suspend a subscription (time-interrupted, resumable). Only transitions from
     * ACTIVE; SUSPENDED and TERMINATED subscriptions are left untouched.
     * Any active snooze ([Subscription.dismissedUntil]) is cleared so it cannot
     * silently suppress reminders after a later resume.
     * A SUSPENDED event is recorded in the unified history (no notification-history
     * row is written for suspend/resume).
     * @param subscriptionId ID of the subscription to suspend
     */
    suspend fun suspendSubscription(subscriptionId: Long) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            if (sub.status != SubscriptionStatus.ACTIVE) return@withContext
            dao.update(sub.copy(status = SubscriptionStatus.SUSPENDED, dismissedUntil = null))
            recordEvent(
                subscriptionId = subscriptionId,
                subscriptionName = sub.name,
                type = SubscriptionEventType.SUSPENDED
            )
        }
    }

    /**
     * Resume a suspended subscription back to ACTIVE. Only transitions from
     * SUSPENDED; ACTIVE and TERMINATED subscriptions are left untouched.
     * A RESUMED event is recorded in the unified history (no notification-history
     * row is written for suspend/resume).
     * @param subscriptionId ID of the subscription to resume
     */
    suspend fun resumeSubscription(subscriptionId: Long) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            if (sub.status != SubscriptionStatus.SUSPENDED) return@withContext
            dao.update(sub.copy(status = SubscriptionStatus.ACTIVE))
            recordEvent(
                subscriptionId = subscriptionId,
                subscriptionName = sub.name,
                type = SubscriptionEventType.RESUMED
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
                    val phase = ReminderPhase.phaseForLeadTime(
                            sub.reminderType.getReminderDays(sub.customReminderDays),
                            daysLeft
                        ) ?: return@mapNotNull null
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
            recordEvent(
                subscriptionId = subscriptionId,
                subscriptionName = sub.name,
                type = SubscriptionEventType.REMINDER_SENT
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
            recordEvent(
                subscriptionId = subscriptionId,
                subscriptionName = sub.name,
                type = SubscriptionEventType.REMINDER_CONFIG
            )
        }
    }

    /**
     * Update the reminder lead-time (reminderType) for a subscription.
     * Presets carry no custom day count, so customReminderDays is cleared
     * (same semantics as the preset chips in the add/edit form).
     */
    suspend fun updateReminderType(subscriptionId: Long, reminderType: ReminderType) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            dao.update(sub.copy(reminderType = reminderType, customReminderDays = null))
            recordEvent(
                subscriptionId = subscriptionId,
                subscriptionName = sub.name,
                type = SubscriptionEventType.REMINDER_CONFIG
            )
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
