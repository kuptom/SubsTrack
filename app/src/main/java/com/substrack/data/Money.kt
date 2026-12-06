package com.substrack.data

import androidx.room.TypeConverter
import com.google.gson.Gson

/**
 * Unified monetary value combining amount and currency.
 */
data class Money(
    val amount: Double = 0.0,
    val currency: Currency = Currency.CZK
) {
    /** Format as "1 234,56 Kč" (locale-aware grouping, always 2 decimals + currency symbol). */
    fun format(): String {
        val formatter = java.text.NumberFormat.getInstance(java.util.Locale.getDefault()).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        return "${formatter.format(amount)} ${currency.symbol}"
    }

    companion object {
        /** Parse a raw numeric string into Money with the given currency. */
        fun fromString(input: String, currency: Currency = Currency.CZK): Money {
            return Money(
                amount = input.toDoubleOrNull() ?: 0.0,
                currency = currency
            )
        }

        private val GSON = Gson()

        /** DTO matching the stored JSON shape: {"amount":..., "currency":"CODE"}. */
        private data class MoneyDto(
            val amount: Double? = null,
            val currency: String? = null
        )

        /** Create Money from JSON string stored in the database. */
        fun fromJson(json: String): Money {
            if (json.isBlank() || json == "{}") return Money()

            return runCatching {
                val dto = GSON.fromJson(json, MoneyDto::class.java)
                Money(
                    amount = dto?.amount ?: 0.0,
                    currency = dto?.currency?.let { Currency.fromCode(it) } ?: Currency.CZK
                )
            }.getOrDefault(Money())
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
