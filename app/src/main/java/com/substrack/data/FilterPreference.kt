package com.substrack.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Manages the subscription list filter using SharedPreferences + StateFlow.
 * Follows the same pattern as [ThemePreference]: lazy load on first access,
 * in-memory StateFlow updated immediately, then persisted to disk.
 */
object FilterPreference {

    private const val PREFS_NAME = "filter_preferences"
    private const val KEY_STATUSES = "filter_statuses"
    private const val KEY_CURRENCIES = "filter_currencies"
    private const val KEY_EXPIRY_STATES = "filter_expiry_states"

    // Null means not yet loaded; true means successfully initialized.
    private var prefsInitialized: Boolean? = null

    // Starts empty (= no filter); gets overwritten to the persisted value on first load.
    private val _currentFilter = MutableStateFlow(SubscriptionFilter())

    /**
     * Load the filter from SharedPreferences if not already loaded.
     */
    @Synchronized
    private fun ensureLoaded(context: Context) {
        if (prefsInitialized == true) return

        prefsInitialized = true
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val storedStatuses = prefs.getString(KEY_STATUSES, "") ?: ""
        val storedCurrencies = prefs.getString(KEY_CURRENCIES, "") ?: ""
        // Missing/blank key (e.g. filters stored by an older app version) => emptySet = no restriction.
        val storedExpiryStates = prefs.getString(KEY_EXPIRY_STATES, "") ?: ""

        _currentFilter.value = SubscriptionFilter(
            statuses = parseStatusFilter(storedStatuses),
            currencies = parseCurrencyFilter(storedCurrencies),
            expiryStates = parseExpiryStateFilter(storedExpiryStates)
        )
    }

    /**
     * Flow of the current filter.
     * Emits immediately with the persisted value (loaded lazily from SharedPreferences
     * on first call) and on every change.
     */
    fun getFilterFlow(context: Context): StateFlow<SubscriptionFilter> {
        // Lazy load on first access — no explicit initialize() call needed at startup
        ensureLoaded(context)
        return _currentFilter
    }

    /**
     * Save the filter to SharedPreferences and notify all observers.
     * Synchronized against [ensureLoaded] so a concurrent lazy load can never
     * overwrite a just-saved value.
     */
    @Synchronized
    fun saveFilter(context: Context, filter: SubscriptionFilter) {
        // Update in-memory StateFlow first for immediate UI feedback,
        // then persist to disk (see ThemePreference for the rationale).
        _currentFilter.value = filter

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STATUSES, filter.storedStatuses())
            .putString(KEY_CURRENCIES, filter.storedCurrencies())
            .putString(KEY_EXPIRY_STATES, filter.storedExpiryStates())
            .apply()
    }
}