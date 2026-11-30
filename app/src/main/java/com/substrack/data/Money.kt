package com.substrack.data

import androidx.room.TypeConverter

/**
 * Unified monetary value combining amount and currency.
 */
data class Money(
    val amount: Double = 0.0,
    val currency: Currency = Currency.CZK
) {
    /** Format as "1 234,56 Kč" (locale-aware number format + currency symbol). */
    fun format(): String {
        val formattedAmount = String.format(java.util.Locale.getDefault(), "%.2f", amount)
        return "$formattedAmount ${currency.symbol}"
    }

    companion object {
        /** Parse a raw numeric string into Money with the given currency. */
        fun fromString(input: String, currency: Currency = Currency.CZK): Money {
            return Money(
                amount = input.toDoubleOrNull() ?: 0.0,
                currency = currency
            )
        }

        private val QUOTE = "\""

        /** Create Money from JSON string stored in the database. */
        fun fromJson(json: String): Money {
            if (json.isBlank() || json == "{}") return Money()

            val amountKey = QUOTE + "amount" + QUOTE
            val amountStart = json.indexOf(amountKey)
            if (amountStart == -1) return Money()

            val amountColon = json.indexOf(':', amountStart + amountKey.length)
            var amountEnd = json.indexOf(',', amountColon + 1)
            if (amountEnd == -1) amountEnd = json.length
            val amountStr = json.substring(amountColon + 1, amountEnd).trim()
            val amount = amountStr.toDoubleOrNull() ?: 0.0

            val currencyKey = QUOTE + "currency" + QUOTE
            val currencyStart = json.indexOf(currencyKey)
            if (currencyStart == -1) return Money(amount = amount)

            val currencyColon = json.indexOf(':', currencyStart + currencyKey.length)
            val currencyQuoteStart = json.indexOf(QUOTE, currencyColon + 1)
            val currencyQuoteEnd = json.indexOf(QUOTE, currencyQuoteStart + 1)
            if (currencyQuoteStart == -1 || currencyQuoteEnd == -1) return Money(amount = amount)

            val code = json.substring(currencyQuoteStart + 1, currencyQuoteEnd)
            return Money(
                amount = amount,
                currency = Currency.fromCode(code)
            )
        }

        /** Convert Money to JSON string for database storage. */
        fun toJson(money: Money): String {
            return "{\"amount\":${money.amount},\"currency\":\"${money.currency.code}\"}"
        }
    }
}

/** Room type converter for persisting Money as JSON in a TEXT column. */
class MoneyTypeConverter {
    @TypeConverter
    fun fromMoney(money: Money): String = Money.toJson(money)

    @TypeConverter
    fun toMoney(json: String): Money = Money.fromJson(json)
}
