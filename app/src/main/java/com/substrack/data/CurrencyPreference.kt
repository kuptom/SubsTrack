package com.substrack.data

import android.content.Context

/**
 * Persists the user's last-used currency code.
 * Mirrors the lazy-load pattern used by [ThemePreference].
 */
object CurrencyPreference {

    const val PREFS_NAME = "currency_preferences"
    const val KEY_CURRENCY = "last_currency"
    const val DEFAULT_CODE = "CZK"

    @Volatile
    private var cached: String? = null

    /**
     * Returns the last-used currency code, defaulting to "CZK".
     * Never crashes on blank/unknown codes.
     */
    fun getLastCurrency(context: Context): String {
        cached?.let { return it }

        val stored = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CURRENCY, DEFAULT_CODE)

        val code = stored?.takeIf { isValid(it) } ?: DEFAULT_CODE
        cached = code
        return code
    }

    /**
     * Persists the given currency code if it is valid; otherwise ignores it.
     */
    fun saveLastCurrency(context: Context, code: String) {
        if (!isValid(code)) return

        cached = code
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CURRENCY, code)
            .apply()
    }

    private fun isValid(code: String): Boolean = Currency.values().any { it.code == code }
}
