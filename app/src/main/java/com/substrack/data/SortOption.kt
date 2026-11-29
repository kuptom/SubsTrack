package com.substrack.data

import java.util.Locale

/**
 * Sort keys available for the subscription list.
 * [EXPIRY_DATE] is the historical default and keeps the current behavior (indefinite contracts always last).
 */
enum class SortKey {
    EXPIRY_DATE,
    NAME,
    PRICE,
    FREQUENCY
}

/**
 * Direction of the active sort (ascending/descending).
 */
enum class SortDirection {
    ASCENDING,
    DESCENDING
}

/**
 * Current sort specification ([SortKey] + [SortDirection]).
 */
data class SortOption(
    val key: SortKey = SortKey.EXPIRY_DATE,
    val direction: SortDirection = SortDirection.ASCENDING
)

/**
 * Convert a subscription to a monthly cost equivalent using only amount + frequency.
 * Used for price sorting; it does not account for contract duration or currency.
 */
fun Subscription.getMonthlyCostEquivalent(): Double = when (paymentFrequency) {
    PaymentFrequency.DAILY -> paymentAmount * 30.0
    PaymentFrequency.WEEKLY -> paymentAmount * 4.33
    PaymentFrequency.MONTHLY -> paymentAmount
    PaymentFrequency.YEARLY -> paymentAmount / 12.0
}

/**
 * Ascending ordinal of the frequency so FREQUENCY sorting goes DAILY -> YEARLY.
 */
private fun PaymentFrequency.sortRank(): Int = when (this) {
    PaymentFrequency.DAILY -> 0
    PaymentFrequency.WEEKLY -> 1
    PaymentFrequency.MONTHLY -> 2
    PaymentFrequency.YEARLY -> 3
}

/**
 * Sorting helper for [SortOption].
 * For [SortKey.EXPIRY_DATE] indefinite contracts always stay at the end regardless of direction.
 */
fun sortSubscriptions(
    subscriptions: List<Subscription>,
    option: SortOption
): List<Subscription> {
    return when (option.key) {
        SortKey.EXPIRY_DATE -> {
            val factor = if (option.direction == SortDirection.ASCENDING) 1 else -1
            subscriptions.sortedWith(
                compareBy<Subscription> { it.contractDurationType == ContractDurationType.INDEFINITE }
                    .thenComparator { a, b ->
                        when {
                            a.contractDurationType == ContractDurationType.INDEFINITE -> 1
                            b.contractDurationType == ContractDurationType.INDEFINITE -> -1
                            else -> factor * a.daysUntilContractExpiry().compareTo(b.daysUntilContractExpiry())
                        }
                    }
            )
        }
        SortKey.NAME -> {
            val ordered = subscriptions.sortedWith(compareBy<Subscription> { it.name.lowercase(Locale.getDefault()) })
            if (option.direction == SortDirection.DESCENDING) ordered.reversed() else ordered
        }
        SortKey.PRICE -> {
            val ordered = subscriptions.sortedWith(compareBy<Subscription> { it.getMonthlyCostEquivalent() })
            if (option.direction == SortDirection.DESCENDING) ordered.reversed() else ordered
        }
        SortKey.FREQUENCY -> {
            val ordered = subscriptions.sortedWith(compareBy<Subscription> { it.paymentFrequency.sortRank() })
            if (option.direction == SortDirection.DESCENDING) ordered.reversed() else ordered
        }
    }
}
