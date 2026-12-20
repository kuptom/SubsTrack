package com.substrack.data

/**
 * Payment/contract-expiry state dimension of the subscription list filter.
 * Independent of [SubscriptionStatus] (lifecycle) and currency.
 */
enum class ExpiryState {
    /** Contract ends within the next 7 days (amber window of ContractPeriodSelector). */
    EXPIRING_SOON,

    /** Contract end date has already passed (expiry day itself still counts as active). */
    EXPIRED
}

/**
 * Active filter for the subscription list.
 *
 * Empty sets mean "no restriction" (all statuses / all currencies / all expiry states).
 * The status, currency and expiry-state filters combine with AND.
 */
data class SubscriptionFilter(
    val statuses: Set<SubscriptionStatus> = emptySet(),  // empty = all statuses
    val currencies: Set<String> = emptySet(),            // empty = all currencies; currency codes
    val expiryStates: Set<ExpiryState> = emptySet()      // empty = no expiry restriction
) {
    /** True when at least one filter constraint is active. */
    val isActive: Boolean get() = statuses.isNotEmpty() || currencies.isNotEmpty() || expiryStates.isNotEmpty()
}

/**
 * Check whether [this] subscription falls into the given [state].
 *
 * INDEFINITE contracts never expire and never "end soon" — [daysUntilContractExpiry]
 * returns -1 for them, so the duration type must be excluded explicitly. Day
 * conventions: the expiry day itself is still active (daysLeft == 0 = ends today,
 * NOT expired), and EXPIRING_SOON covers 0..7 days — the amber window of
 * ContractPeriodSelector.
 */
fun Subscription.matchesExpiryState(state: ExpiryState): Boolean {
    if (contractDurationType == ContractDurationType.INDEFINITE) return false
    return when (state) {
        ExpiryState.EXPIRING_SOON -> daysUntilContractExpiry() in 0..7
        ExpiryState.EXPIRED -> daysUntilContractExpiry() < 0
    }
}

/**
 * Apply [filter] to [subscriptions]. Empty status/currency/expiry-state sets keep everything.
 */
fun filterSubscriptions(
    subscriptions: List<Subscription>,
    filter: SubscriptionFilter
): List<Subscription> {
    return subscriptions.filter { sub ->
        (filter.statuses.isEmpty() || sub.status in filter.statuses) &&
            (filter.currencies.isEmpty() || sub.currency in filter.currencies) &&
            (filter.expiryStates.isEmpty() || filter.expiryStates.any { sub.matchesExpiryState(it) })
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

/** Serialize the expiry-state set for storage (comma-separated enum names). */
fun SubscriptionFilter.storedExpiryStates(): String =
    expiryStates.joinToString(",") { it.name }

/** Parse a stored status string back into a set; unknown names are ignored. */
fun parseStatusFilter(stored: String): Set<SubscriptionStatus> =
    stored.split(",")
        .filter { it.isNotBlank() }
        .mapNotNull { name -> SubscriptionStatus.values().find { it.name == name } }
        .toSet()

/** Parse a stored currency string back into a set; blank entries are ignored. */
fun parseCurrencyFilter(stored: String): Set<String> =
    stored.split(",")
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .toSet()

/** Parse a stored expiry-state string back into a set; unknown/blank names are ignored. */
fun parseExpiryStateFilter(stored: String): Set<ExpiryState> =
    stored.split(",")
        .filter { it.isNotBlank() }
        .mapNotNull { name -> ExpiryState.values().find { it.name == name } }
        .toSet()