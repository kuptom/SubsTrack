package com.substrack.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persists the user's base currency and editable exchange rates.
 *
 * Rates are stored as "CZK per 1 unit of currency X" (JSON map via Gson,
 * same serialization style as [Money.toJson]). The user can edit rates offline;
 * when unset or invalid, the defaults from [ExchangeRateCalculator.DEFAULT_RATES_TO_CZK]
 * apply. This is the source of truth for dashboard conversion —
 * [Currency.toCZK] is kept only for legacy display purposes.
 *
 * Mirrors the lazy-load + StateFlow pattern used by [ThemePreference].
 */
object ExchangeRatePreference {

    private const val PREFS_NAME = "exchange_rate_preferences"
    private const val KEY_BASE_CURRENCY = "base_currency"
    private const val KEY_RATES_TO_CZK = "rates_to_czk"
    private const val KEY_RATES_LAST_MODIFIED = "rates_last_modified"

    // Null means not yet loaded; true means successfully initialized.
    private var prefsInitialized: Boolean? = null

    private val _baseCurrency = MutableStateFlow(Currency.CZK)
    private val _ratesToCzk = MutableStateFlow(ExchangeRateCalculator.DEFAULT_RATES_TO_CZK)

    private val GSON = Gson()

    /**
     * Load persisted values from SharedPreferences if not already loaded.
     * Never crashes on missing or malformed data — falls back to defaults.
     */
    @Synchronized
    private fun ensureLoaded(context: Context) {
        if (prefsInitialized == true) return

        prefsInitialized = true
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        val storedCode = prefs.getString(KEY_BASE_CURRENCY, null)
        _baseCurrency.value = storedCode
            ?.let { Currency.values().find { c -> c.code == it } }
            ?: Currency.CZK

        val storedJson = prefs.getString(KEY_RATES_TO_CZK, null)
        _ratesToCzk.value = parseRates(storedJson) ?: ExchangeRateCalculator.DEFAULT_RATES_TO_CZK
    }

    /**
     * Returns the user's base currency (default CZK).
     */
    fun getBaseCurrency(context: Context): Currency {
        ensureLoaded(context)
        return _baseCurrency.value
    }

    /**
     * Persists the base currency and notifies observers.
     */
    fun saveBaseCurrency(context: Context, currency: Currency) {
        ensureLoaded(context)
        _baseCurrency.value = currency
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BASE_CURRENCY, currency.code)
            .apply()
    }

    /**
     * Returns the current rates (CZK per 1 unit of each currency).
     * Defaults apply when nothing valid has been stored.
     */
    fun getRatesToCzk(context: Context): Map<String, Double> {
        ensureLoaded(context)
        return _ratesToCzk.value
    }

    /**
     * Persists custom rates if valid: every [Currency] code must be present
     * and every value must be finite and > 0. Invalid input is ignored entirely.
     *
     * @return true if the rates were valid and persisted, false otherwise.
     */
    fun saveRatesToCzk(context: Context, rates: Map<String, Double>): Boolean {
        ensureLoaded(context)

        val valid = Currency.values().all { currency ->
            val rate = rates[currency.code]
            rate != null && rate > 0.0 && !rate.isNaN() && !rate.isInfinite()
        }
        if (!valid) return false

        _ratesToCzk.value = rates.toMap()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RATES_TO_CZK, GSON.toJson(rates))
            .putString(KEY_RATES_LAST_MODIFIED, System.currentTimeMillis().toString())
            .apply()
        return true
    }

    /**
     * Clears custom rates so the defaults apply again.
     */
    fun resetRatesToDefaults(context: Context) {
        ensureLoaded(context)
        _ratesToCzk.value = ExchangeRateCalculator.DEFAULT_RATES_TO_CZK
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_RATES_TO_CZK)
            .remove(KEY_RATES_LAST_MODIFIED)
            .apply()
    }

    /**
     * Timestamp (epoch millis) of the last custom-rates save, or null when the
     * defaults are in effect (nothing custom has been stored). Used only to
     * label the rates as user-maintained in the Settings UI.
     */
    fun getRatesLastModified(context: Context): Long? {
        ensureLoaded(context)
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RATES_LAST_MODIFIED, null)
            ?.toLongOrNull()
    }

    /**
     * Flow of the current rates. Emits immediately with the persisted value
     * (lazily loaded from SharedPreferences on first access) and on every change.
     */
    fun getRatesFlow(context: Context): Flow<Map<String, Double>> {
        ensureLoaded(context)
        return _ratesToCzk.asStateFlow()
    }

    /**
     * Flow of the current base currency. Emits immediately with the persisted
     * value (lazily loaded from SharedPreferences on first access) and on every change.
     */
    fun getBaseCurrencyFlow(context: Context): Flow<Currency> {
        ensureLoaded(context)
        return _baseCurrency.asStateFlow()
    }

    /**
     * Parse stored JSON into a rates map. Returns null if the JSON is missing,
     * malformed, or does not cover all currencies with positive finite values.
     */
    private fun parseRates(json: String?): Map<String, Double>? {
        if (json.isNullOrBlank()) return null

        return runCatching {
            val type = object : TypeToken<Map<String, Double>>() {}.type
            val map: Map<String, Double>? = GSON.fromJson(json, type)
            map?.takeIf { parsed ->
                Currency.values().all { currency ->
                    val rate = parsed[currency.code]
                    rate != null && rate > 0.0 && !rate.isNaN() && !rate.isInfinite()
                }
            }
        }.getOrNull()
    }
}