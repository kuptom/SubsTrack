package com.substrack.data

import android.content.Context

/**
 * Persists dashboard UI state (collapsed/expanded and the selected dashboard
 * page) to SharedPreferences.
 *
 * `rememberSaveable` alone only survives configuration changes and process
 * death; this store additionally survives a full app restart (swipe away from
 * recents, force stop), so the dashboard reopens exactly as the user left it.
 *
 * Simple synchronous get/set — no StateFlow needed: the values are read once
 * when the dashboard state is initialized and written whenever it changes.
 */
object DashboardPreference {

    private const val PREFS_NAME = "dashboard_preferences"
    private const val KEY_COLLAPSED = "dashboard_collapsed"
    private const val KEY_SELECTED_PAGE = "dashboard_selected_page"

    /** Whether the dashboard was collapsed on the last run. Defaults to false. */
    fun isCollapsed(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_COLLAPSED, false)

    fun setCollapsed(context: Context, collapsed: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_COLLAPSED, collapsed)
            .apply()
    }

    /** Index of the selected dashboard page (DashboardPage ordinal). Defaults to 0. */
    fun getSelectedPage(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_SELECTED_PAGE, 0)

    fun setSelectedPage(context: Context, page: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_SELECTED_PAGE, page)
            .apply()
    }
}