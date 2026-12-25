package com.substrack.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.substrack.data.ReminderConfig
import com.substrack.data.ReminderIntervalUnit
import com.substrack.data.ReminderType
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionDao
import com.substrack.data.SubscriptionEvent
import com.substrack.data.ExchangeRateCalculator
import com.substrack.data.ExchangeRatePreference
import com.substrack.data.SubscriptionEventDao
import com.substrack.data.SubscriptionEventType
import com.substrack.data.SubscriptionStatus
import com.substrack.data.clearDismissal
import com.substrack.data.clampDismissalUntil
import com.substrack.data.daysUntilContractExpiry
import com.substrack.util.DateUtils
import com.substrack.data.getAnnualizedCost
import com.substrack.data.getContractExpirationDate
import com.substrack.data.getReminderConfig
import com.substrack.data.isRemindersEnabled
import com.substrack.data.isWithinCancellationWindow
import com.substrack.data.markAsNotified
import com.substrack.data.sortSubscriptions
import com.substrack.data.prolongedByContractPeriod
import com.substrack.data.FilterPreference
import com.substrack.data.SortKey
import com.substrack.data.SortOption
import com.substrack.data.SortPreference
import com.substrack.data.SortDirection
import com.substrack.data.ExpiryState
import com.substrack.data.SubscriptionFilter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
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
    private val context: android.content.Context,
    // Optional event-history DAO ("Historie událostí"). Production always supplies it
    // (see SubsTrackApp); unit tests may omit it, in which case event recording is a no-op.
    private val eventDao: SubscriptionEventDao? = null
) : ViewModel() {

    private val _subscriptions = MutableStateFlow<List<Subscription>>(emptyList())

    // True until the first DAO emission arrives — lets the UI suppress the
    // "no subscriptions" empty-state flash on cold start.
    private val _isLoading = MutableStateFlow(true)

    init {
        viewModelScope.launch {
            dao.getAllSubscriptions().collect { list ->
                _subscriptions.value = list
                if (_isLoading.value) {
                    // Race-free loading gate: clear isLoading only once the UI can
                    // no longer render stale/pre-data state. sortedSubscriptions
                    // (stateIn + combine) recomputes asynchronously, so flipping the
                    // flag here could expose isLoading=false while the derived flow
                    // still held its empty initialValue — one frame of EmptyState.
                    if (list.isEmpty()) {
                        // Empty database: the derived flow starts empty and Room's
                        // first emission reflects the real (empty) contents, so
                        // showing the empty state immediately is correct.
                        _isLoading.value = false
                    } else {
                        // Wait until the derived sorted/converted flow has emitted
                        // this data before dropping the gate.
                        sortedSubscriptions.first { it.isNotEmpty() }
                        _isLoading.value = false
                    }
                }
            }
        }
    }

    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    val subscriptions: Flow<List<Subscription>> = _subscriptions.asStateFlow()
    
    /**
     * Public flow for background workers to access current subscriptions.
     */
    val subscriptionsFlow: Flow<List<Subscription>> = _subscriptions.asStateFlow()

    /** All subscription events, newest first (Historie událostí). Empty when no event DAO is supplied (unit tests). */
    val allEvents: Flow<List<SubscriptionEvent>> = eventDao?.getAllEvents() ?: flowOf(emptyList())

    // ==================== Sorting ====================

    // Sort state is persisted via SortPreference (SharedPreferences + StateFlow),
    // lazily loaded on first access — same pattern as FilterPreference.
    val sortOption: StateFlow<SortOption> = SortPreference.getSortFlow(context)

    /**
     * Subscriptions sorted by the active [sortOption], with PRICE comparisons
     * converted into the user's base currency (same source of truth the
     * dashboard uses). The UI layer only renders this list — conversion and
     * sorting live here (MVVM consistency).
     */
    val sortedSubscriptions: StateFlow<List<Subscription>> = combine(
        _subscriptions,
        sortOption,
        ExchangeRatePreference.getBaseCurrencyFlow(context),
        ExchangeRatePreference.getRatesFlow(context)
    ) { list, option, baseCurrency, ratesToCzk ->
        sortSubscriptions(list, option, baseCurrency, ratesToCzk)
    }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    /**
     * Set the active sort key. Tapping the already-active key toggles its direction.
     */
    fun setSortKey(key: SortKey) {
        val current = sortOption.value
        val newOption = if (current.key == key) {
            val newDir = if (current.direction == SortDirection.ASCENDING) SortDirection.DESCENDING else SortDirection.ASCENDING
            SortOption(key = key, direction = newDir)
        } else {
            SortOption(key = key, direction = SortDirection.ASCENDING)
        }
        SortPreference.saveSort(context, newOption)
    }

    fun setSortDirection(direction: SortDirection) {
        SortPreference.saveSort(context, sortOption.value.copy(direction = direction))
    }

    // ==================== Filtering ====================

    // Filter state is persisted via FilterPreference (SharedPreferences + StateFlow),
    // lazily loaded on first access — same pattern as ThemePreference.
    val filterOption: StateFlow<SubscriptionFilter> = FilterPreference.getFilterFlow(context)

    /**
     * Add/remove a status from the filter. An empty set means "all statuses".
     */
    fun toggleStatusFilter(status: SubscriptionStatus) {
        val current = filterOption.value
        val newStatuses = if (status in current.statuses) {
            current.statuses - status
        } else {
            current.statuses + status
        }
        FilterPreference.saveFilter(context, current.copy(statuses = newStatuses))
    }

    /**
     * Add/remove a currency code from the filter. An empty set means "all currencies".
     */
    fun toggleCurrencyFilter(code: String) {
        val current = filterOption.value
        val newCurrencies = if (code in current.currencies) {
            current.currencies - code
        } else {
            current.currencies + code
        }
        FilterPreference.saveFilter(context, current.copy(currencies = newCurrencies))
    }

    /**
     * Add/remove an expiry state from the filter. An empty set means "no
     * expiry restriction".
     */
    fun toggleExpiryFilter(state: ExpiryState) {
        val current = filterOption.value
        val newStates = if (state in current.expiryStates) {
            current.expiryStates - state
        } else {
            current.expiryStates + state
        }
        FilterPreference.saveFilter(context, current.copy(expiryStates = newStates))
    }

    /**
     * Clear the status filter only (keeps any currency constraints).
     * Used by the "Vše" chip in the status filter row.
     */
    fun clearStatusFilter() {
        val current = filterOption.value
        FilterPreference.saveFilter(context, current.copy(statuses = emptySet()))
    }

    /**
     * Clear all filter constraints (statuses, currencies, and expiry states).
     * Used by the reset button in the filtered-empty state.
     */
    fun resetFilters() {
        FilterPreference.saveFilter(context, SubscriptionFilter())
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
    val dashboardAggregates: StateFlow<DashboardAggregates> = combine(
        _subscriptions,
        ExchangeRatePreference.getBaseCurrencyFlow(context),
        ExchangeRatePreference.getRatesFlow(context)
    ) { list, baseCurrency, ratesToCzk ->
        DashboardAggregation.compute(list, baseCurrency = baseCurrency, ratesToCzk = ratesToCzk)
    }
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
            val id = dao.insert(subscription.withPeriodicIntervalNormalized())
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
            dao.update(subscription.withPeriodicIntervalNormalized())
        }
    }

    /**
     * Update a subscription as a user edit (from the edit dialog) and record an
     * EDITED event in the unified history. The generic [update] deliberately does
     * NOT record events — it is also used by undo paths and internal mutations.
     */
    suspend fun editSubscription(subscription: Subscription) {
        withContext(Dispatchers.IO) {
            dao.update(subscription.withPeriodicIntervalNormalized())
            recordEvent(
                subscriptionId = subscription.id,
                subscriptionName = subscription.name,
                type = SubscriptionEventType.EDITED
            )
        }
    }

    /**
     * Transitional bridge for the deprecated [Subscription.reminderIntervalMonths]
     * alias: when ONLY the alias is set (the UI forms still write it) and the new
     * fields are absent, mirror the value into [Subscription.reminderIntervalValue]
     * (unit MONTHS) so persistence goes through the new fields. When both are set,
     * the new fields win and this is a no-op.
     */
    @Suppress("DEPRECATION")
    private fun Subscription.withPeriodicIntervalNormalized(): Subscription {
        if (reminderIntervalValue != null || reminderIntervalMonths == null) return this
        return copy(
            reminderIntervalValue = reminderIntervalMonths,
            reminderIntervalUnit = ReminderIntervalUnit.MONTHS
        )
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

    // ==================== Event History (Historie událostí) ====================

    /**
     * Record an entry in the unified event history ("Historie událostí").
     * No-op when no [eventDao] was supplied (unit tests construct the ViewModel
     * without one).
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

    /**
     * Clear the entire event history ("Historie událostí"). The [allEvents] flow
     * re-emits automatically after the delete — no manual refresh needed.
     * No-op when no [eventDao] was supplied (unit tests construct the ViewModel
     * without one).
     */
    suspend fun clearEventHistory() {
        val dao = eventDao ?: return
        withContext(Dispatchers.IO) {
            runCatching { dao.deleteAll() }
        }
    }

    // ==================== Snooze / Dismiss ====================

    /**
     * Generic snooze: dismiss notifications for a subscription until [untilMillis]
     * and record a REMINDER_ACTION event whose details mention the target date.
     *
     * The timestamp is clamped to the contract expiry (start of the contract's last
     * day) via [Subscription.clampDismissalUntil], so a snooze longer than the
     * remaining contract can never swallow the reminder or leave the snooze alarm
     * armed past expiry. INDEFINITE contracts are not clamped (they have no expiry
     * and raise no reminders).
     *
     * Callers are responsible for re-arming the reminder alarm afterwards (see
     * ReminderScheduler.scheduleReminderAfterSnooze) so the reminder re-fires when
     * the snooze ends — they must use the RETURNED (clamped) timestamp.
     *
     * When the clamp lands on an expiry day that has already elapsed (a snooze
     * tapped on the expiry day itself), the dismissal is cleared instead and null
     * is returned: the reminder stays visible to the worker and no stale alarm is
     * armed for an expired contract.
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
                // dismissal cleared so the reminder can fire and no stale alarm
                // is armed for an expired contract.
                dao.update(sub.copy(dismissedUntil = null, lastNotifiedDate = null))
                return@withContext null
            }
            // Clear lastNotifiedDate so the reminder can re-fire promptly once the snooze
            // ends — otherwise the worker's 24h re-notify guard would suppress the
            // re-notification for up to 24h after a short snooze expires.
            val updated = sub.copy(dismissedUntil = dismissedUntil, lastNotifiedDate = null)
            dao.update(updated)
            // Only record the event for a non-expired subscription (an expired
            // contract has no meaningful reminder action).
            if (sub.daysUntilContractExpiry() >= 0) {
                val snoozeDetails: String? = context.getString(
                    com.substrack.R.string.action_details_snooze_until,
                    DateUtils.formatDateTime(dismissedUntil)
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
     * Snooze notifications for a subscription until tomorrow at the
     * subscription's configured [Subscription.reminderTimeHour] (new
     * single-trigger model — replaces the hardcoded noon snooze). Delegates to
     * [snoozeUntil], so the result is clamped to the contract expiry like any
     * other snooze.
     *
     * @return the persisted (clamped) dismissal timestamp, or null when the
     *         subscription does not exist or the clamped dismissal would already
     *         be in the past (no-op — callers reschedule the reminder alarm with
     *         the returned value).
     */
    suspend fun snoozeUntilTomorrow(subscriptionId: Long): Long? {
        val sub = dao.getSubscriptionById(subscriptionId) ?: return null
        return snoozeUntil(subscriptionId, tomorrowAtReminderTime(sub.reminderTimeHour, sub.reminderTimeMinutes))
    }

    /**
     * Tomorrow at [hour]:[minutes] local time — the target of the new snooze
     * semantics ("remind again tomorrow at the configured reminder time").
     * DST-safe: shifts by whole calendar days, then sets the time components
     * (each clamped safely).
     */
    private fun tomorrowAtReminderTime(hour: Int, minutes: Int): Long {
        val calendar = java.util.Calendar.getInstance().apply {
            timeInMillis = DateUtils.shiftDays(System.currentTimeMillis(), 1)
            set(java.util.Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(java.util.Calendar.MINUTE, minutes.coerceIn(0, 59))
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        return calendar.timeInMillis
    }

    /**
     * Cancel an active snooze/dismissal: clears dismissedUntil so reminders fire
     * again, and records a REMINDER_ACTION event noting the cancellation. No-op
     * (no DB write, no event) when there is no active dismissal.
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
        // Only record the event for a non-expired subscription.
        if (sub.daysUntilContractExpiry() >= 0) {
            val cancelDetails: String? = context.getString(com.substrack.R.string.action_details_snooze_cancelled)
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
     * Prolong (extend) a subscription by ONE FULL CONTRACT PERIOD. The added
     * amount is the contract's own duration (DAYS(n) -> +n days, MONTHS(n) ->
     * +n months, YEARS(n) -> +n years, SPECIFIC_DATE -> shifted by the
     * contract's length in days); see [Subscription.prolongedByContractPeriod].
     *
     * Currently no production caller — the in-app dialog flow uses
     * [prolongateUntil]; this method is kept as the programmatic API for a
     * future notification PROLONGATE action.
     *
     * @param subscriptionId ID of the subscription to prolongate
     * @return true if the subscription was updated; false for a missing id or
     *         INDEFINITE contract type (no-op).
     *
     * History entry ("Prolonged by %s") uses the duration_months plural with
     * the period expressed in months: MONTHS(n) -> n, YEARS(n) -> n * 12.
     * DAYS/SPECIFIC_DATE have no natural month count, so they are reported as
     * 1 month (coerceAtLeast(1) semantics) — a deliberately coarse fallback.
     */
    suspend fun prolongateSubscription(subscriptionId: Long): Boolean =
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext false
            // Only ACTIVE subscriptions can be prolonged (SUSPENDED/TERMINATED are no-ops).
            if (!sub.isActive) return@withContext false
            if (sub.contractDurationType == com.substrack.data.ContractDurationType.INDEFINITE) return@withContext false
            val updated = sub.prolongedByContractPeriod()
            dao.update(updated)
            // Period length expressed in months for the duration_months plural.
            val months = when (sub.contractDurationType) {
                com.substrack.data.ContractDurationType.MONTHS -> sub.contractDurationValue
                com.substrack.data.ContractDurationType.YEARS -> sub.contractDurationValue * 12
                // DAYS/SPECIFIC_DATE: no natural month count — coarse 1-month fallback.
                else -> 1
            }
            val prolongDetails: String? = context.getString(
                com.substrack.R.string.action_details_prolongated,
                context.resources.getQuantityString(com.substrack.R.plurals.duration_months, months, months)
            )
            recordEvent(
                subscriptionId = subscriptionId,
                subscriptionName = sub.name,
                type = SubscriptionEventType.REMINDER_ACTION,
                details = prolongDetails
            )
            true
        }

    /**
     * Prolong the contract to a specific end date chosen by the user (the
     * "Prolong by 1 period" dialog flow in [com.substrack.SubscriptionActionsSheet]).
     *
     * Unlike [prolongateSubscription] (which adds one full period), the
     * new end date is authoritative: the contract duration parameters are
     * recomputed from [Subscription.startDate] to [newEndDateMillis] via
     * [DateUtils.endDateToContractParams], which falls back to SPECIFIC_DATE
     * when the span is not a whole-month/year alignment or falls outside the
     * 1..29-day DAYS window. Dismissal and the last-notified marker are cleared
     * so a fresh reminder cycle starts, mirroring
     * [Subscription.prolongedByContractPeriod].
     *
     * @param subscriptionId ID of the subscription to prolongate
     * @param newEndDateMillis user-picked end date (normalized to local start-of-day)
     * @return true if the subscription was updated; false for a missing id,
     *         non-ACTIVE status, or INDEFINITE contract type (no-op).
     */
    suspend fun prolongateUntil(subscriptionId: Long, newEndDateMillis: Long): Boolean =
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext false
            // Same guards as prolongateSubscription — only ACTIVE, non-INDEFINITE.
            if (!sub.isActive) return@withContext false
            if (sub.contractDurationType == com.substrack.data.ContractDurationType.INDEFINITE) return@withContext false
            val end = DateUtils.startOfDay(newEndDateMillis)
            // Reject past dates — prolonging to a date before today is a no-op
            // (no write, no history entry). The dialog's MonthGridCalendar
            // already disables days before today via its allowedRange, this is
            // the data-layer guard.
            if (end < DateUtils.startOfDay(System.currentTimeMillis())) return@withContext false
            val (params, normalizedEnd) = DateUtils.endDateToContractParams(sub.startDate, end)
            val updated = sub.copy(
                contractDurationType = params.first,
                contractDurationValue = params.second,
                contractEndDate = normalizedEnd,
                lastNotifiedDate = null,
                dismissedUntil = null
            )
            dao.update(updated)
            // History entry mirrors the prolongateSubscription format ("Prolonged by %s"),
            // expressed in the actual number of extra days from today.
            val extraDays = DateUtils.daysBetween(System.currentTimeMillis(), end).toInt()
            val prolongDetails: String? = context.getString(
                com.substrack.R.string.action_details_prolongated,
                context.resources.getQuantityString(com.substrack.R.plurals.prolong_extra_days, extraDays, extraDays)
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
            val updated = sub.copy(status = SubscriptionStatus.TERMINATED)
            dao.update(updated)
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
     * A SUSPENDED event is recorded in the unified history.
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
     * A RESUMED event is recorded in the unified history.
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
     * All active subscriptions with reminders enabled — the input for the new
     * single-trigger reminder model. Used by ProlongationCheckWorker (fallback
     * safety net for lost alarms); the reminder-window / reminder-time /
     * snooze / already-notified-today gating is applied by the caller.
     */
    suspend fun getActiveSubscriptionsForReminders(): List<Subscription> {
        return withContext(Dispatchers.IO) {
            dao.getAllSubscriptions().first()
                .filter { it.isActive && it.isRemindersEnabled() }
        }
    }

    /**
     * Mark a notification as sent and update the subscription.
     */
    suspend fun markNotificationSent(subscriptionId: Long) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            dao.update(sub.markAsNotified())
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
     *
     * The legacy reminderType/customReminderDays columns are kept for backward
     * compatibility only — [Subscription.reminderDaysBefore] is the single
     * source of truth for reminder lead time, so this also writes the mapped
     * reminderDaysBefore value (CUSTOM without explicit days maps to 0, which
     * disables the reminder).
     */
    suspend fun updateReminderType(subscriptionId: Long, reminderType: ReminderType) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            dao.update(
                sub.copy(
                    reminderType = reminderType,
                    customReminderDays = null,
                    reminderDaysBefore = reminderType.getReminderDays(null)
                )
            )
            recordEvent(
                subscriptionId = subscriptionId,
                subscriptionName = sub.name,
                type = SubscriptionEventType.REMINDER_CONFIG
            )
        }
    }

    /**
     * Update how many days before contract expiry the reminder fires
     * (new single-trigger model). Persistence only — scheduling wiring is added
     * in a later phase (same pattern as [updateReminderType]).
     */
    suspend fun setReminderDaysBefore(subscriptionId: Long, days: Int) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            dao.update(sub.copy(reminderDaysBefore = days))
            recordEvent(
                subscriptionId = subscriptionId,
                subscriptionName = sub.name,
                type = SubscriptionEventType.REMINDER_CONFIG
            )
        }
    }

    /**
     * Update the hour of day (0–23) at which the reminder notification is sent
     * (new single-trigger model). Persistence only — scheduling wiring is added
     * in a later phase (same pattern as [updateReminderType]).
     */
    suspend fun setReminderTimeHour(subscriptionId: Long, hour: Int) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            dao.update(sub.copy(reminderTimeHour = hour.coerceIn(0, 23)))
            recordEvent(
                subscriptionId = subscriptionId,
                subscriptionName = sub.name,
                type = SubscriptionEventType.REMINDER_CONFIG
            )
        }
    }

    /**
     * Update the single-trigger reminder settings for a subscription:
     * how many days before contract expiry the reminder fires and the time of
     * day (hour 0–23 + minute component, valid values 0 or 30) it is sent.
     * Persistence only — scheduling wiring is added in a later phase.
     */
    suspend fun updateReminderSettings(subscriptionId: Long, daysBefore: Int, timeHour: Int, timeMinutes: Int = 0) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            dao.update(
                sub.copy(
                    reminderDaysBefore = daysBefore,
                    reminderTimeHour = timeHour.coerceIn(0, 23),
                    // The dial snaps to 30-minute steps: anything >= 30 means
                    // the :30 slot, anything below means :00.
                    reminderTimeMinutes = if (timeMinutes >= 30) 30 else 0
                )
            )
            recordEvent(
                subscriptionId = subscriptionId,
                subscriptionName = sub.name,
                type = SubscriptionEventType.REMINDER_CONFIG
            )
        }
    }

    /**
     * Update the periodic reminder interval for INDEFINITE contracts.
     * The reminder fires [Subscription.reminderDaysBefore] days before each
     * anniversary of startDate. A null (or non-positive) value clears the
     * periodic setting — legacy behavior (no reminder for INDEFINITE).
     *
     * Generalized overload: [value] is expressed in [unit]
     * (DAYS/WEEKS/MONTHS/YEARS); the deprecated months alias is kept in sync
     * (value when unit == MONTHS, null otherwise). Persistence only — callers
     * are responsible for rescheduling.
     */
    suspend fun updateReminderInterval(subscriptionId: Long, value: Int?, unit: ReminderIntervalUnit) {
        withContext(Dispatchers.IO) {
            val sub = dao.getSubscriptionById(subscriptionId) ?: return@withContext
            val v = value?.takeIf { it > 0 }
            @Suppress("DEPRECATION")
            dao.update(
                sub.copy(
                    reminderIntervalValue = v,
                    reminderIntervalUnit = unit,
                    reminderIntervalMonths = if (unit == ReminderIntervalUnit.MONTHS) v else null
                )
            )
            recordEvent(
                subscriptionId = subscriptionId,
                subscriptionName = sub.name,
                type = SubscriptionEventType.REMINDER_CONFIG
            )
        }
    }

    /**
     * Legacy months-only overload (kept for existing callers/tests): delegates
     * to the generalized [updateReminderInterval] with unit MONTHS.
     */
    suspend fun updateReminderInterval(subscriptionId: Long, months: Int?) {
        updateReminderInterval(subscriptionId, months, ReminderIntervalUnit.MONTHS)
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


}
