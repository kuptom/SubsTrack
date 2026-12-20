package com.substrack.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Manages the subscription list sort option using SharedPreferences + StateFlow.
 * Follows the same pattern as [FilterPreference]: lazy load on first access,
 * in-memory StateFlow updated immediately, then persisted to disk.
 */
object SortPreference {

    private const val PREFS_NAME = "sort_preferences"
    private const val KEY_SORT_KEY = "sort_key"
    private const val KEY_SORT_DIRECTION = "sort_direction"

    // Null means not yet loaded; true means successfully initialized.
    private var prefsInitialized: Boolean? = null

    // Starts with the historical default (EXPIRY_DATE, ASCENDING); gets overwritten
    // to the persisted value on first load.
    private val _currentSort = MutableStateFlow(SortOption())

    /**
     * Load the sort option from SharedPreferences if not already loaded.
     * Unparseable values fall back to the defaults (EXPIRY_DATE, ASCENDING).
     */
    @Synchronized
    private fun ensureLoaded(context: Context) {
        if (prefsInitialized == true) return

        prefsInitialized = true
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val storedKey = prefs.getString(KEY_SORT_KEY, "") ?: ""
        val storedDirection = prefs.getString(KEY_SORT_DIRECTION, "") ?: ""

        _currentSort.value = SortOption(
            key = runCatching { SortKey.valueOf(storedKey) }.getOrDefault(SortKey.EXPIRY_DATE),
            direction = runCatching { SortDirection.valueOf(storedDirection) }.getOrDefault(SortDirection.ASCENDING)
        )
    }

    /**
     * Flow of the current sort option.
     * Emits immediately with the persisted value (loaded lazily from SharedPreferences
     * on first call) and on every change.
     */
    fun getSortFlow(context: Context): StateFlow<SortOption> {
        // Lazy load on first access — no explicit initialize() call needed at startup
        ensureLoaded(context)
        return _currentSort
    }

    /**
     * Save the sort option to SharedPreferences and notify all observers.
     * Synchronized against [ensureLoaded] so a concurrent lazy load can never
     * overwrite a just-saved value.
     */
    @Synchronized
    fun saveSort(context: Context, option: SortOption) {
        // Update in-memory StateFlow first for immediate UI feedback,
        // then persist to disk (see ThemePreference for the rationale).
        _currentSort.value = option

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SORT_KEY, option.key.name)
            .putString(KEY_SORT_DIRECTION, option.direction.name)
            .apply()
    }
}