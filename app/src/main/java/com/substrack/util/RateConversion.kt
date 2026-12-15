package com.substrack.util

import com.substrack.data.Currency
import java.util.Locale

/**
 * Pure math for the exchange-rate editor in Settings.
 *
 * Canonical rates (stored by [com.substrack.data.ExchangeRatePreference]) are
 * "CZK per 1 unit of currency X". The editor displays rates relative to the
 * currently selected base currency and converts entered values back to the
 * canonical form on save.
 */
object RateConversion {

    /** Fallback rate used when a currency has no stored rate. */
    const val FALLBACK_RATE = 1.0

    /**
     * Express canonical "CZK per 1 unit" rates relative to [base]:
     * displayed value for currency X = rates[X] / rates[base].
     * The base currency itself is excluded.
     * Formatted with [Locale.US] so decimals always use a dot separator,
     * regardless of the device locale.
     */
    fun displayRateTexts(rates: Map<String, Double>, base: Currency): Map<String, String> {
        val baseRate = rates[base.code] ?: FALLBACK_RATE
        return Currency.entries
            .filter { it != base }
            .associate { it.code to String.format(Locale.US, "%.2f", (rates[it.code] ?: FALLBACK_RATE) / baseRate) }
    }

    /**
     * Convert entered display rates back to the canonical "CZK per 1 unit"
     * form: canonical[X] = entered * rates[base], using [FALLBACK_RATE] when
     * the base rate is missing. Only the entries in [edited] are overwritten;
     * untouched currencies keep their exact canonical values.
     */
    fun enteredToCanonical(
        rates: Map<String, Double>,
        base: Currency,
        edited: Map<String, Double>
    ): Map<String, Double> {
        val baseRate = rates[base.code] ?: FALLBACK_RATE
        val canonical = rates.toMutableMap()
        edited.forEach { (code, entered) ->
            canonical[code] = entered * baseRate
        }
        return canonical
    }
}