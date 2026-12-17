package com.substrack.data

import androidx.core.os.LocaleListCompat
import java.util.Locale

/**
 * Supported languages for the app.
 *
 * To add a new language in the future:
 *  1. Add a new entry to this enum (e.g. SPANISH).
 *  2. Add its resource directory (e.g. res/values-es/strings.xml).
 *  3. Add an entry to [supportedLocales], [displayName] and [flag].
 *
 * SYSTEM means "use the device locale" and is not a language on its own.
 */
enum class AppLanguage(
    val tag: String?,      // BCP-47 tag, or null for SYSTEM
    val displayName: String, // name shown in the language picker (always in the language's own script)
    val flag: String       // emoji flag shown in the language picker
) {
    SYSTEM(null, "System (default)", "🌐"),
    EN("en", "English", "🇬🇧"),
    CS("cs", "Čeština", "🇨🇿"),
    DE("de", "Deutsch", "🇩🇪"),
    PL("pl", "Polski", "🇵🇱"),
    HU("hu", "Magyar", "🇭🇺"),
    IT("it", "Italiano", "🇮🇹");

    /** The Locale for this language, or null for SYSTEM (device locale). */
    fun locale(): Locale? = when (this) {
        SYSTEM -> null
        EN -> Locale.ENGLISH
        CS -> Locale("cs", "CZ")
        DE -> Locale("de", "DE")
        PL -> Locale("pl", "PL")
        HU -> Locale("hu", "HU")
        IT -> Locale("it", "IT")
    }

    /** LocaleList for AppCompat Delegate. SYSTEM → device locales. */
    fun localeList(): LocaleListCompat {
        return when (this) {
            SYSTEM -> LocaleListCompat.getEmptyLocaleList() // empty = system locales
            EN -> LocaleListCompat.forLanguageTags("en")
            CS -> LocaleListCompat.forLanguageTags("cs")
            DE -> LocaleListCompat.forLanguageTags("de")
            PL -> LocaleListCompat.forLanguageTags("pl")
            HU -> LocaleListCompat.forLanguageTags("hu")
            IT -> LocaleListCompat.forLanguageTags("it")
        }
    }

    companion object {
        /** Languages available for manual selection in the UI. */
        val selectable: List<AppLanguage> = listOf(SYSTEM, EN, CS, DE, PL, HU, IT)

        /** Parse a stored string back into an AppLanguage. Unknown values → SYSTEM. */
        fun fromStoredValue(stored: String?): AppLanguage {
            return when (stored) {
                "en" -> EN
                "cs" -> CS
                "de" -> DE
                "pl" -> PL
                "hu" -> HU
                "it" -> IT
                else -> SYSTEM
            }
        }

        /** Stored string representation (used in SharedPreferences). */
        fun storedValue(language: AppLanguage): String = when (language) {
            SYSTEM -> "system"
            EN -> "en"
            CS -> "cs"
            DE -> "de"
            PL -> "pl"
            HU -> "hu"
            IT -> "it"
        }
    }
}
