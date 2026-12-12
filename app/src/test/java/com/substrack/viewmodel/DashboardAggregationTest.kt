package com.substrack.viewmodel

import com.substrack.data.ContractDurationType
import com.substrack.data.Currency
import com.substrack.data.ExchangeRateCalculator
import com.substrack.data.PaymentFrequency
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class DashboardAggregationTest {

    private fun sub(
        name: String,
        amount: Double,
        currency: String = "CZK",
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
        contractType: ContractDurationType = ContractDurationType.INDEFINITE
    ) = Subscription(
        name = name,
        paymentAmount = amount,
        paymentFrequency = PaymentFrequency.MONTHLY,
        contractDurationType = contractType,
        contractDurationValue = 1,
        startDate = System.currentTimeMillis(),
        status = status,
        currency = currency
    )

    @Test
    fun `monthTotalsInBaseCurrency converts mixed currencies with default rates`() {
        val subs = listOf(
            sub("czk-sub", 100.0, "CZK"),
            sub("eur-sub", 10.0, "EUR"),  // 10 EUR -> 250 CZK
            sub("usd-sub", 10.0, "USD")   // 10 USD -> 230 CZK
        )
        val result = DashboardAggregation.compute(subs, baseCurrency = Currency.CZK)
        assertEquals(580.0, result.monthTotalsInBaseCurrency, 0.001)
        assertEquals(Currency.CZK, result.baseCurrency)
    }

    @Test
    fun `monthTotalsInBaseCurrency with custom base currency and custom rates`() {
        val subs = listOf(
            sub("czk-sub", 100.0, "CZK"),
            sub("eur-sub", 10.0, "EUR")
        )
        val customRates = mapOf(
            Currency.CZK.code to 1.0,
            Currency.EUR.code to 30.0,
            Currency.USD.code to 20.0,
            Currency.GBP.code to 30.0,
            Currency.PLN.code to 5.0,
            Currency.CHF.code to 25.0
        )
        // Target USD: 100 CZK = 100/20 = 5, 10 EUR = 300/20 = 15 -> 20
        val result = DashboardAggregation.compute(subs, baseCurrency = Currency.USD, ratesToCzk = customRates)
        assertEquals(20.0, result.monthTotalsInBaseCurrency, 0.001)
        assertEquals(Currency.USD, result.baseCurrency)
    }

    @Test
    fun `default parameters use CZK and default rates`() {
        val subs = listOf(sub("eur-sub", 10.0, "EUR"))
        val result = DashboardAggregation.compute(subs)
        assertEquals(Currency.CZK, result.baseCurrency)
        assertEquals(250.0, result.monthTotalsInBaseCurrency, 0.001)
    }

    @Test
    fun `existing behavior unchanged - per-currency totals are raw and never mixed`() {
        val subs = listOf(
            sub("czk-1", 100.0, "CZK"),
            sub("czk-2", 50.0, "CZK"),
            sub("eur-1", 10.0, "EUR")
        )
        val result = DashboardAggregation.compute(subs, baseCurrency = Currency.EUR)
        // monthTotalsByCurrency stays in original currencies, unconverted
        assertEquals(150.0, result.monthTotalsByCurrency["CZK"]!!, 0.001)
        assertEquals(10.0, result.monthTotalsByCurrency["EUR"]!!, 0.001)
        // Converted total: 150 CZK = 6 EUR, + 10 EUR = 16 EUR
        assertEquals(16.0, result.monthTotalsInBaseCurrency, 0.001)
    }

    @Test
    fun `suspended subscriptions are excluded from totals`() {
        val subs = listOf(
            sub("active", 100.0, "CZK"),
            sub("suspended", 999.0, "CZK", status = SubscriptionStatus.SUSPENDED)
        )
        val result = DashboardAggregation.compute(subs)
        assertEquals(100.0, result.monthTotalsByCurrency["CZK"]!!, 0.001)
        assertEquals(100.0, result.monthTotalsInBaseCurrency, 0.001)
        assertEquals(1, result.activeSubs.size)
    }

    @Test
    fun `empty subscription list yields zero totals`() {
        val result = DashboardAggregation.compute(emptyList(), baseCurrency = Currency.EUR)
        assertEquals(0.0, result.monthTotalsInBaseCurrency, 0.0)
        assertTrue(result.monthTotalsByCurrency.isEmpty())
        assertTrue(result.activeSubs.isEmpty())
    }

    @Test
    fun `topAnnual picks three highest annualized costs`() {
        val subs = listOf(
            sub("small", 10.0),
            sub("big", 500.0),
            sub("medium", 100.0),
            sub("huge", 1000.0)
        )
        val result = DashboardAggregation.compute(subs)
        assertEquals(listOf("huge", "big", "medium"), result.topAnnual.map { it.first.name })
        assertEquals(12000.0, result.topAnnual[0].second, 0.001)
    }
}