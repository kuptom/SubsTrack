package com.substrack.data

import android.content.Context
import androidx.core.os.LocaleListCompat
import androidx.appcompat.app.AppCompatDelegate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages the app language setting using SharedPreferences + StateFlow.
 * Mirrors the lazy-load pattern used by [ThemePreference].
 */
object LanguagePreference {

    private const val PREFS_NAME = "language_preferences"
    private const val KEY_LANGUAGE = "app_language"

    // Null means not yet loaded; true means successfully initialized.
    @Volatile
    private var prefsInitialized: Boolean? = null

    // Starts as SYSTEM; gets overwritten to the persisted value on first load.
    private val _currentLanguage = MutableStateFlow(AppLanguage.SYSTEM)
    val currentLanguage: Flow<AppLanguage> = _currentLanguage.asStateFlow()

    @Synchronized
    private fun ensureLoaded(context: Context) {
        if (prefsInitialized == true) return

        prefsInitialized = true
        val stored = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, "system")

        _currentLanguage.value = AppLanguage.fromStoredValue(stored)
    }

    /**
     * Flow of the current language setting (persisted value loaded lazily on first access).
     */
    fun getLanguageFlow(context: Context): Flow<AppLanguage> {
        ensureLoaded(context)
        return _currentLanguage
    }

    /**
     * Load and apply the persisted locale to the app (application context + activities).
     * Must be called early — typically in Application.onCreate().
     */
    fun applyPersistedLocale(context: Context) {
        ensureLoaded(context)
        applyLanguage(context, _currentLanguage.value)
    }

    /**
     * Save the given language setting and apply it to the app.
     */
    suspend fun saveLanguageSetting(context: Context, language: AppLanguage) {
        _currentLanguage.value = language

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, AppLanguage.storedValue(language))
            .apply()

        applyLanguage(context, language)
    }

    /** Apply the locale to the app via AppCompat Delegate. */
    fun applyLanguage(context: Context, language: AppLanguage) {
        AppCompatDelegate.setApplicationLocales(language.localeList())
    }

    /** The effective java.util.Locale for the current setting (null = system default). */
    fun currentLocale(context: Context): java.util.Locale? {
        ensureLoaded(context)
        return _currentLanguage.value.locale()
    }
}
