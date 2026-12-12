package com.substrack.data

/**
 * Active filter for the subscription list.
 *
 * Empty sets mean "no restriction" (all statuses / all currencies).
 * The status and currency filters combine with AND.
 */
data class SubscriptionFilter(
    val statuses: Set<SubscriptionStatus> = emptySet(), // empty = all statuses
    val currencies: Set<String> = emptySet()            // empty = all currencies; currency codes
) {
    /** True when at least one filter constraint is active. */
    val isActive: Boolean get() = statuses.isNotEmpty() || currencies.isNotEmpty()
}

/**
 * Apply [filter] to [subscriptions]. Empty status/currency sets keep everything.
 */
fun filterSubscriptions(
    subscriptions: List<Subscription>,
    filter: SubscriptionFilter
): List<Subscription> {
    return subscriptions.filter { sub ->
        (filter.statuses.isEmpty() || sub.status in filter.statuses) &&
            (filter.currencies.isEmpty() || sub.currency in filter.currencies)
    }
}

// ==================== SharedPreferences serialization ====================
// Stored as comma-separated enum names / currency codes. Blank → empty set;
// unknown values are ignored so a stale stored value can never crash the app.

/** Serialize the status set for storage (comma-separated enum names). */
fun SubscriptionFilter.storedStatuses(): String =
    statuses.joinToString(",") { it.name }

/** Serialize the currency set for storage (comma-separated currency codes). */
fun SubscriptionFilter.storedCurrencies(): String =
    currencies.joinToString(",")

/** Parse a stored status string back into a set; unknown names are ignored. */
fun parseStatusFilter(stored: String): Set<SubscriptionStatus> =
    stored.split(",")
        .mapNotNull { name -> name.takeIf { it.isNotBlank() }?.let { SubscriptionStatus.values().find { s -> s.name == it } } }
        .toSet()

/** Parse a stored currency string back into a set; blank entries are ignored. */
fun parseCurrencyFilter(stored: String): Set<String> =
    stored.split(",")
        .mapNotNull { code -> code.takeIf { it.isNotBlank() } }
        .toSet()