package com.substrack.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow


/**
 * Theme mode setting for the app.
 * SYSTEM — follow device dark mode
 * LIGHT  — always light mode
 * DARK   — always dark mode
 */
enum class ThemeSetting {
    SYSTEM, LIGHT, DARK
}

/**
 * Manages app theme preferences using SharedPreferences + StateFlow.
 * Provides a simple reactive store for the theme setting.
 *
 * The flow is lazily loaded from SharedPreferences on first access,
 * so no explicit initialization at app startup is required.
 */
object ThemePreference {

    private const val PREFS_NAME = "theme_preferences"
    private const val KEY_THEME = "theme_mode"

    // Explicit string values — avoid empty string which can cause ambiguity
    private const val VALUE_SYSTEM = "SYSTEM"
    private const val VALUE_LIGHT = "LIGHT"
    private const val VALUE_DARK = "DARK"

    // Null means not yet loaded; true means successfully initialized.
    private var prefsInitialized: Boolean? = null

    // MutableStateFlow holds the current theme setting across all consumers.
    // Starts as SYSTEM; gets overwritten to the persisted value on first load.
    private val _currentSetting = MutableStateFlow(ThemeSetting.SYSTEM)
    val currentSetting: Flow<ThemeSetting> = _currentSetting.asStateFlow()

    /**
     * Load theme from SharedPreferences if not already loaded.
     */
    @Synchronized
    private fun ensureLoaded(context: Context) {
        if (prefsInitialized == true) return

        prefsInitialized = true
        val stored = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_THEME, VALUE_SYSTEM)

        _currentSetting.value = when (stored) {
            VALUE_DARK -> ThemeSetting.DARK
            VALUE_LIGHT -> ThemeSetting.LIGHT
            else -> ThemeSetting.SYSTEM
        }
    }

    /**
     * Flow of the current theme setting.
     * Emits immediately with the persisted value (loaded lazily from SharedPreferences
     * on first call) and on every change.
     *
     * @param context Required for lazy loading from SharedPreferences on first access.
     */
    fun getThemeSettingFlow(context: Context): Flow<ThemeSetting> {
        // Lazy load on first access — no explicit initialize() call needed at startup
        ensureLoaded(context)
        return _currentSetting
    }

    /**
     * Save theme setting to SharedPreferences and notify all observers.
     */
    suspend fun saveThemeSetting(context: Context, setting: ThemeSetting) {
        val value = when (setting) {
            ThemeSetting.DARK -> VALUE_DARK
            ThemeSetting.LIGHT -> VALUE_LIGHT
            ThemeSetting.SYSTEM -> VALUE_SYSTEM
        }

        // Update in-memory StateFlow first for immediate UI feedback,
        // then persist to disk. If the app crashes after the flow update
        // but before the disk write, at least the current session is correct.
        _currentSetting.value = setting

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME, value)
            .apply()
    }

    /**
     * Determine if dark mode should be active based on the current setting.
     */
    fun shouldBeDark(context: Context, isSystemDark: Boolean): Boolean {
        return when (_currentSetting.value) {
            ThemeSetting.DARK -> true
            ThemeSetting.LIGHT -> false
            ThemeSetting.SYSTEM -> isSystemDark
        }
    }

    /**
     * @deprecated No longer needed — getThemeSettingFlow(context) now handles
     * lazy loading from SharedPreferences automatically. Kept for backwards compatibility.
     */
    @Deprecated(
        message = "No longer needed — getThemeSettingFlow(context) handles lazy loading.",
        replaceWith = ReplaceWith("getThemeSettingFlow(context)")
    )
    fun initialize(context: Context) {
        ensureLoaded(context)
    }
}
