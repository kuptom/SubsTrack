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
    }
}
