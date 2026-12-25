package com.substrack.data

/**
 * Supported currencies for subscription amounts.
 */
enum class Currency(val symbol: String, val code: String, val flag: String) {
    CZK("CZK", "CZK", "🇨🇿"),
    EUR("EUR", "EUR", "🇪🇺"),
    USD("USD", "USD", "🇺🇸"),
    GBP("GBP", "GBP", "🇬🇧"),
    PLN("PLN", "PLN", "🇵🇱"),
    CHF("CHF", "CHF", "🇨🇭"),
    HUF("HUF", "HUF", "🇭🇺");

    /**
     * Format a monetary amount with this currency's symbol (locale-aware number format).
     */
    fun format(amount: Double): String = Money(amount, this).format()

    /**
     * Format an amount WITHOUT the currency symbol (locale-aware, 2 decimals).
     * For contexts where the currency is stated once elsewhere in the same line
     * (e.g. "32 054 Kč / 32 631" — second figure omits the symbol).
     */
    fun formatNumber(amount: Double): String =
        java.text.NumberFormat.getInstance(java.util.Locale.getDefault()).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }.format(amount)

    companion object {
        fun fromCode(code: String): Currency = values().find { it.code == code } ?: CZK

        /**
         * Fixed exchange rates to CZK (approximate, for display purposes).
         * In a production app, these would be fetched from an API.
         *
         * Note: [ExchangeRatePreference] is the source of truth for dashboard
         * conversion; this method is kept for legacy display purposes only.
         */
        fun toCZK(amount: Double, currency: Currency): Double {
            return when (currency) {
                CZK -> amount
                EUR -> amount * 25.0
                USD -> amount * 23.0
                GBP -> amount * 29.0
                PLN -> amount * 5.5
                CHF -> amount * 24.0
                HUF -> amount * 0.065
            }
        }
    }
}
