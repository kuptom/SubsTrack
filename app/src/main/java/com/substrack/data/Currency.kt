package com.substrack.data

/**
 * Supported currencies for subscription amounts.
 */
enum class Currency(val symbol: String, val code: String) {
    CZK("Kč", "CZK"),
    EUR("€", "EUR"),
    USD("$", "USD"),
    GBP("£", "GBP"),
    PLN("zł", "PLN"),
    CHF("CHF", "CHF");

    /**
     * Format a monetary amount with this currency's symbol.
     */
    fun format(amount: Double): String {
        return String.format("%.2f %s", amount, code)
    }

    companion object {
        fun fromCode(code: String): Currency = values().find { it.code == code } ?: CZK

        /**
         * Fixed exchange rates to CZK (approximate, for display purposes).
         * In a production app, these would be fetched from an API.
         */
        fun toCZK(amount: Double, currency: Currency): Double {
            return when (currency) {
                CZK -> amount
                EUR -> amount * 25.0
                USD -> amount * 23.0
                GBP -> amount * 29.0
                PLN -> amount * 5.5
                CHF -> amount * 24.0
            }
        }
    }
}
