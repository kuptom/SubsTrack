package com.substrack.data

/**
 * Pure conversion logic for the base-currency feature.
 *
 * Design:
 * - Rates are expressed as "how many CZK per 1 unit of currency X"
 *   (CZK itself is always 1.0). The rates map is user-editable and stored
 *   offline in [ExchangeRatePreference]; no network access is required.
 * - Conversion always goes through CZK as the intermediate:
 *   `amount * ratesToCzk[from] / ratesToCzk[to]`.
 *
 * This object has no Android dependencies and is safe to use in unit tests.
 */
object ExchangeRateCalculator {

    /** Default rates: CZK per 1 unit of the given currency. */
    val DEFAULT_RATES_TO_CZK: Map<String, Double> = mapOf(
        Currency.CZK.code to 1.0,
        Currency.EUR.code to 25.0,
        Currency.USD.code to 23.0,
        Currency.GBP.code to 29.0,
        Currency.PLN.code to 5.5,
        Currency.CHF.code to 24.0,
        Currency.HUF.code to 0.065
    )

    /**
     * Convert [amount] from [from] to [to] using the given CZK rates.
     *
     * Missing or invalid rate entries fall back to 1.0 so a partial map
     * never produces a crash; a zero/invalid amount or rate yields 0.0.
     */
    fun convert(
        amount: Double,
        from: Currency,
        to: Currency,
        ratesToCzk: Map<String, Double>
    ): Double {
        if (amount.isNaN() || amount.isInfinite()) return 0.0

        val fromRate = ratesToCzk[from.code]?.takeIf { it > 0.0 && !it.isNaN() && !it.isInfinite() } ?: 1.0
        val toRate = ratesToCzk[to.code]?.takeIf { it > 0.0 && !it.isNaN() && !it.isInfinite() } ?: 1.0

        val result = amount * fromRate / toRate
        return if (result.isNaN() || result.isInfinite()) 0.0 else result
    }

    /**
     * Convert a map of currency-code -> amount into a single total in [target].
     *
     * Unknown currency codes are resolved via [Currency.fromCode] (defaults to CZK),
     * so invalid keys never crash the conversion.
     */
    fun convertAll(
        amounts: Map<String, Double>,
        target: Currency,
        ratesToCzk: Map<String, Double>
    ): Double {
        return amounts.entries.sumOf { (code, amount) ->
            convert(amount, Currency.fromCode(code), target, ratesToCzk)
        }
    }
}