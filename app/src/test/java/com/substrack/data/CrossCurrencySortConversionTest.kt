package com.substrack.data

import com.substrack.viewmodel.DashboardAggregation
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Tests for the cross-currency sorting/conversion behavior:
 * - [sortSubscriptions] with [SortKey.PRICE] converts each subscription's
 *   monthly cost equivalent into [baseCurrency] before comparing.
 * - [DashboardAggregation.compute] ranks topAnnual by CONVERTED annualized cost.
 *
 * Style mirrors SortOptionTest / DashboardAggregationTest (plain JUnit, no Android deps).
 */
class CrossCurrencySortConversionTest {

    /** Explicit rates: USD->CZK 23.0, EUR->CZK 25.0, CZK->CZK 1.0. */
    private val rates = mapOf(
        "CZK" to 1.0,
        "EUR" to 25.0,
        "USD" to 23.0
    )

    private fun sub(
        name: String,
        amount: Double,
        currency: String,
        frequency: PaymentFrequency = PaymentFrequency.MONTHLY,
        contractType: ContractDurationType = ContractDurationType.INDEFINITE,
        contractValue: Int = 1
    ) = Subscription(
        name = name,
        paymentAmount = amount,
        paymentFrequency = frequency,
        contractDurationType = contractType,
        contractDurationValue = contractValue,
        startDate = System.currentTimeMillis(),
        currency = currency
    )

    // ==================== sortSubscriptions PRICE ====================

    @Test
    fun priceAscendingConvertsMixedCurrenciesBeforeComparing() {
        val subs = listOf(
            sub("usd", 100.0, "USD"),  // 100 * 23 = 2300 CZK
            sub("czk", 500.0, "CZK"),  // 500 CZK
            sub("eur", 50.0, "EUR")    // 50 * 25 = 1250 CZK
        )
        val result = sortSubscriptions(
            subs,
            SortOption(SortKey.PRICE, SortDirection.ASCENDING),
            baseCurrency = Currency.CZK,
            ratesToCzk = rates
        )
        assertEquals(listOf("czk", "eur", "usd"), result.map { it.name })
    }

    @Test
    fun priceDescendingIsReverseOfConvertedAscending() {
        val subs = listOf(
            sub("usd", 100.0, "USD"),
            sub("czk", 500.0, "CZK"),
            sub("eur", 50.0, "EUR")
        )
        val result = sortSubscriptions(
            subs,
            SortOption(SortKey.PRICE, SortDirection.DESCENDING),
            baseCurrency = Currency.CZK,
            ratesToCzk = rates
        )
        assertEquals(listOf("usd", "eur", "czk"), result.map { it.name })
    }

    @Test
    fun convertedOrderWinsOverRawAmountOrder() {
        // Raw amounts: 100 (USD) < 2000 (CZK), but converted: 100*23 = 2300 > 2000.
        // Converted order must win: CZK first, USD last.
        val subs = listOf(
            sub("usd", 100.0, "USD"),
            sub("czk", 2000.0, "CZK")
        )
        val result = sortSubscriptions(
            subs,
            SortOption(SortKey.PRICE, SortDirection.ASCENDING),
            baseCurrency = Currency.CZK,
            ratesToCzk = rates
        )
        assertEquals(listOf("czk", "usd"), result.map { it.name })
    }

    @Test
    fun singleCurrencyListSortsByRawMonthlyEquivalent() {
        // Regression guard: with one currency, conversion is identity and the
        // raw monthly-equivalent ordering must be preserved.
        val subs = listOf(
            sub("big", 100.0, "CZK"),
            sub("small", 10.0, "CZK"),
            sub("medium", 50.0, "CZK")
        )
        val result = sortSubscriptions(
            subs,
            SortOption(SortKey.PRICE, SortDirection.ASCENDING),
            baseCurrency = Currency.CZK,
            ratesToCzk = rates
        )
        assertEquals(listOf("small", "medium", "big"), result.map { it.name })
    }

    @Test
    fun unknownCurrencyCodeFallsBackToCzkWithoutCrash() {
        // Unknown code -> Currency.fromCode defaults to CZK, so the raw amount
        // is compared 1:1 against CZK amounts.
        val subs = listOf(
            sub("usd", 100.0, "USD"),   // 2300 CZK converted
            sub("xyz", 1500.0, "XYZ"),  // unknown -> CZK: 1500
            sub("czk", 2000.0, "CZK")   // 2000 CZK
        )
        val result = sortSubscriptions(
            subs,
            SortOption(SortKey.PRICE, SortDirection.ASCENDING),
            baseCurrency = Currency.CZK,
            ratesToCzk = rates
        )
        assertEquals(listOf("xyz", "czk", "usd"), result.map { it.name })
    }

    @Test
    fun priceSortWithNonCzkBaseCurrency() {
        // Base EUR: USD 100 -> 100*23/25 = 92 EUR, EUR 50 -> 50, CZK 2000 -> 80 EUR.
        val subs = listOf(
            sub("usd", 100.0, "USD"),
            sub("czk", 2000.0, "CZK"),
            sub("eur", 50.0, "EUR")
        )
        val result = sortSubscriptions(
            subs,
            SortOption(SortKey.PRICE, SortDirection.ASCENDING),
            baseCurrency = Currency.EUR,
            ratesToCzk = rates
        )
        assertEquals(listOf("eur", "czk", "usd"), result.map { it.name })
    }

    // ==================== DashboardAggregation topAnnual ====================

    @Test
    fun topAnnualRanksByConvertedAnnualizedCost() {
        // Indefinite contracts: annualized = monthly * 12.
        val subs = listOf(
            sub("usd", 100.0, "USD"),  // 100*23 = 2300 CZK/mo -> 27600 CZK/yr
            sub("czk", 500.0, "CZK"),  // 500 CZK/mo -> 6000 CZK/yr
            sub("eur", 50.0, "EUR")    // 50*25 = 1250 CZK/mo -> 15000 CZK/yr
        )
        val result = DashboardAggregation.compute(subs, baseCurrency = Currency.CZK, ratesToCzk = rates)
        assertEquals(listOf("usd", "eur", "czk"), result.topAnnual.map { it.first.name })
        assertEquals(27600.0, result.topAnnual[0].second, 0.001)
        assertEquals(15000.0, result.topAnnual[1].second, 0.001)
        assertEquals(6000.0, result.topAnnual[2].second, 0.001)
    }

    @Test
    fun topAnnualPairValuesAreConvertedNotRaw() {
        // Raw ranking would be czk(500) > usd(100) > eur(50); converted ranking flips.
        val subs = listOf(
            sub("usd", 100.0, "USD"),
            sub("czk", 500.0, "CZK"),
            sub("eur", 50.0, "EUR")
        )
        val result = DashboardAggregation.compute(subs, baseCurrency = Currency.CZK, ratesToCzk = rates)
        // Pair second value must be the CONVERTED cost, not the raw monthly amount.
        assertEquals(27600.0, result.topAnnual.first { it.first.name == "usd" }.second, 0.001)
        assertEquals(6000.0, result.topAnnual.first { it.first.name == "czk" }.second, 0.001)
        assertEquals(15000.0, result.topAnnual.first { it.first.name == "eur" }.second, 0.001)
    }

    @Test
    fun topAnnualWithUnknownCurrencyCodeDoesNotCrash() {
        // Unknown code -> treated as CZK (fromCode default), ranked by raw amount.
        val subs = listOf(
            sub("usd", 100.0, "USD"),   // 27600 CZK/yr
            sub("xyz", 300.0, "XYZ"),   // unknown -> CZK: 3600 CZK/yr
            sub("czk", 500.0, "CZK")    // 6000 CZK/yr
        )
        val result = DashboardAggregation.compute(subs, baseCurrency = Currency.CZK, ratesToCzk = rates)
        assertEquals(listOf("usd", "czk", "xyz"), result.topAnnual.map { it.first.name })
        assertEquals(3600.0, result.topAnnual.last().second, 0.001)
    }

    @Test
    fun topAnnualWithNonCzkBaseCurrency() {
        // Base EUR: usd 100 -> 92 EUR/mo -> 1104/yr; czk 500 -> 20 EUR/mo -> 240/yr;
        // eur 50 -> 600/yr.
        val subs = listOf(
            sub("usd", 100.0, "USD"),
            sub("czk", 500.0, "CZK"),
            sub("eur", 50.0, "EUR")
        )
        val result = DashboardAggregation.compute(subs, baseCurrency = Currency.EUR, ratesToCzk = rates)
        assertEquals(listOf("usd", "eur", "czk"), result.topAnnual.map { it.first.name })
        assertEquals(1104.0, result.topAnnual[0].second, 0.001)
    }
}