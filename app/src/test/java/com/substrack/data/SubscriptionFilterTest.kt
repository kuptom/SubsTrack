package com.substrack.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionFilterTest {

    private fun sub(
        name: String,
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
        currency: String = "CZK",
        amount: Double = 100.0,
        frequency: PaymentFrequency = PaymentFrequency.MONTHLY
    ) = Subscription(
        name = name,
        paymentAmount = amount,
        paymentFrequency = frequency,
        contractDurationType = ContractDurationType.MONTHS,
        contractDurationValue = 1,
        startDate = System.currentTimeMillis(),
        status = status,
        currency = currency
    )

    private val subs = listOf(
        sub("active-czk", status = SubscriptionStatus.ACTIVE, currency = "CZK"),
        sub("suspended-eur", status = SubscriptionStatus.SUSPENDED, currency = "EUR"),
        sub("terminated-usd", status = SubscriptionStatus.TERMINATED, currency = "USD"),
        sub("active-eur", status = SubscriptionStatus.ACTIVE, currency = "EUR")
    )

    // 1. Empty filter → all subscriptions unchanged

    @Test
    fun emptyFilterReturnsAllSubscriptions() {
        val result = filterSubscriptions(subs, SubscriptionFilter())
        assertEquals(subs, result)
    }

    // 2. Status filter only

    @Test
    fun statusFilterKeepsOnlyMatchingStatuses() {
        val result = filterSubscriptions(
            subs,
            SubscriptionFilter(statuses = setOf(SubscriptionStatus.ACTIVE))
        )
        assertEquals(listOf("active-czk", "active-eur"), result.map { it.name })
    }

    @Test
    fun emptyStatusSetMeansAllStatuses() {
        val result = filterSubscriptions(
            subs,
            SubscriptionFilter(statuses = emptySet(), currencies = setOf("CZK"))
        )
        assertEquals(listOf("active-czk"), result.map { it.name })
    }

    @Test
    fun multipleStatusesFormUnion() {
        val result = filterSubscriptions(
            subs,
            SubscriptionFilter(
                statuses = setOf(SubscriptionStatus.SUSPENDED, SubscriptionStatus.TERMINATED)
            )
        )
        assertEquals(listOf("suspended-eur", "terminated-usd"), result.map { it.name })
    }

    // 3. Currency filter only

    @Test
    fun currencyFilterKeepsOnlyMatchingCurrencies() {
        val result = filterSubscriptions(
            subs,
            SubscriptionFilter(currencies = setOf("EUR"))
        )
        assertEquals(listOf("suspended-eur", "active-eur"), result.map { it.name })
    }

    @Test
    fun emptyCurrencySetMeansAllCurrencies() {
        val result = filterSubscriptions(
            subs,
            SubscriptionFilter(statuses = setOf(SubscriptionStatus.TERMINATED))
        )
        assertEquals(listOf("terminated-usd"), result.map { it.name })
    }

    // 4. Combined statuses AND currencies

    @Test
    fun combinedStatusAndCurrencyFiltersUseAnd() {
        val result = filterSubscriptions(
            subs,
            SubscriptionFilter(
                statuses = setOf(SubscriptionStatus.ACTIVE),
                currencies = setOf("EUR")
            )
        )
        assertEquals(listOf("active-eur"), result.map { it.name })
    }

    @Test
    fun combinedFilterCanMatchMultipleSubscriptions() {
        val result = filterSubscriptions(
            subs,
            SubscriptionFilter(
                statuses = setOf(SubscriptionStatus.ACTIVE, SubscriptionStatus.SUSPENDED),
                currencies = setOf("CZK", "EUR")
            )
        )
        assertEquals(listOf("active-czk", "suspended-eur", "active-eur"), result.map { it.name })
    }

    // 5. Filter matching nothing → empty list

    @Test
    fun filterMatchingNothingReturnsEmptyList() {
        val result = filterSubscriptions(
            subs,
            SubscriptionFilter(statuses = setOf(SubscriptionStatus.ACTIVE), currencies = setOf("GBP"))
        )
        assertTrue(result.isEmpty())
    }

    // 6. Serialization round-trip

    @Test
    fun storedStatusesRoundTrip() {
        val filter = SubscriptionFilter(
            statuses = setOf(SubscriptionStatus.ACTIVE, SubscriptionStatus.SUSPENDED)
        )
        val stored = filter.storedStatuses()
        assertEquals(2, stored.split(",").size)
        assertEquals(filter.statuses, parseStatusFilter(stored))
    }

    @Test
    fun storedCurrenciesRoundTrip() {
        val filter = SubscriptionFilter(currencies = setOf("CZK", "EUR"))
        val stored = filter.storedCurrencies()
        assertEquals(2, stored.split(",").size)
        assertEquals(filter.currencies, parseCurrencyFilter(stored))
    }

    @Test
    fun emptyFilterSerializesToBlankAndParsesBackToEmpty() {
        val filter = SubscriptionFilter()
        assertEquals("", filter.storedStatuses())
        assertEquals("", filter.storedCurrencies())
        assertEquals(emptySet<SubscriptionStatus>(), parseStatusFilter(""))
        assertEquals(emptySet<String>(), parseCurrencyFilter(""))
    }

    @Test
    fun parseStatusFilterIgnoresUnknownNames() {
        val parsed = parseStatusFilter("ACTIVE,GARBAGE,SUSPENDED")
        assertEquals(
            setOf(SubscriptionStatus.ACTIVE, SubscriptionStatus.SUSPENDED),
            parsed
        )
    }

    @Test
    fun parseCurrencyFilterIgnoresBlankEntries() {
        val parsed = parseCurrencyFilter("CZK,,EUR")
        assertEquals(setOf("CZK", "EUR"), parsed)
    }

    // 7. isActive correctness

    @Test
    fun isActiveFalseWhenBothSetsEmpty() {
        assertFalse(SubscriptionFilter().isActive)
    }

    @Test
    fun isActiveTrueWithStatusesOnly() {
        assertTrue(
            SubscriptionFilter(statuses = setOf(SubscriptionStatus.ACTIVE)).isActive
        )
    }

    @Test
    fun isActiveTrueWithCurrenciesOnly() {
        assertTrue(SubscriptionFilter(currencies = setOf("CZK")).isActive)
    }

    @Test
    fun isActiveTrueWithBothSets() {
        assertTrue(
            SubscriptionFilter(
                statuses = setOf(SubscriptionStatus.ACTIVE),
                currencies = setOf("CZK")
            ).isActive
        )
    }

    // 8. Interaction with sorting (smoke test)

    @Test
    fun filterThenSortProducesExpectedOrder() {
        val mixed = listOf(
            sub("zebra", status = SubscriptionStatus.ACTIVE, currency = "CZK"),
            sub("Apple", status = SubscriptionStatus.SUSPENDED, currency = "EUR"),
            sub("banana", status = SubscriptionStatus.ACTIVE, currency = "CZK"),
            sub("cherry", status = SubscriptionStatus.TERMINATED, currency = "USD")
        )
        val filtered = filterSubscriptions(
            mixed,
            SubscriptionFilter(statuses = setOf(SubscriptionStatus.ACTIVE))
        )
        val sorted = sortSubscriptions(
            filtered,
            SortOption(SortKey.NAME, SortDirection.ASCENDING)
        )
        assertEquals(listOf("Apple", "banana", "zebra"), sorted.map { it.name })
    }
}