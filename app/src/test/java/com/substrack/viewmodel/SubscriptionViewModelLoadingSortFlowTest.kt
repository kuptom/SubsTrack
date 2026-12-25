package com.substrack.viewmodel

import com.substrack.data.ContractDurationType
import com.substrack.data.Currency
import com.substrack.data.ExchangeRateCalculator
import com.substrack.data.ExchangeRatePreference
import com.substrack.data.PaymentFrequency
import com.substrack.data.SortDirection
import com.substrack.data.SortKey
import com.substrack.data.SortOption
import com.substrack.data.SortPreference
import com.substrack.data.Subscription
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for the cold-start loading gate ([SubscriptionViewModel.isLoading])
 * and the derived [SubscriptionViewModel.sortedSubscriptions] StateFlow
 * (combine of subscriptions + sortOption + baseCurrency + rates).
 *
 * Singleton preference state (SortPreference, ExchangeRatePreference) is reset
 * reflectively between tests — same technique SubscriptionViewModelSortTest uses.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SubscriptionViewModelLoadingSortFlowTest {

    /** Explicit rates: USD->CZK 23.0, EUR->CZK 25.0, CZK->CZK 1.0 (+ rest of enum). */
    private val rates = mapOf(
        "CZK" to 1.0,
        "EUR" to 25.0,
        "USD" to 23.0,
        "GBP" to 29.0,
        "PLN" to 5.5,
        "CHF" to 24.0,
        "HUF" to 0.065
    )

    private fun sub(
        name: String,
        amount: Double = 0.0,
        currency: String = "CZK",
        frequency: PaymentFrequency = PaymentFrequency.MONTHLY
    ) = Subscription(
        name = name,
        paymentAmount = amount,
        paymentFrequency = frequency,
        contractDurationType = ContractDurationType.INDEFINITE,
        contractDurationValue = 1,
        startDate = System.currentTimeMillis(),
        currency = currency
    )

    private fun resetSortPreferenceSingleton() {
        val klass = SortPreference::class.java
        val instance = klass.getDeclaredField("INSTANCE").get(null)

        val prefsInitializedField = klass.getDeclaredField("prefsInitialized")
        prefsInitializedField.isAccessible = true
        prefsInitializedField.set(instance, null)

        @Suppress("UNCHECKED_CAST")
        val flowField = klass.getDeclaredField("_currentSort")
        flowField.isAccessible = true
        val flow = flowField.get(instance) as MutableStateFlow<SortOption>
        flow.value = SortOption() // EXPIRY_DATE / ASCENDING
    }

    private fun resetExchangeRatePreferenceSingleton() {
        val klass = ExchangeRatePreference::class.java
        val instance = klass.getDeclaredField("INSTANCE").get(null)

        val prefsInitializedField = klass.getDeclaredField("prefsInitialized")
        prefsInitializedField.isAccessible = true
        prefsInitializedField.set(instance, null)

        @Suppress("UNCHECKED_CAST")
        val baseField = klass.getDeclaredField("_baseCurrency")
        baseField.isAccessible = true
        val baseFlow = baseField.get(instance) as MutableStateFlow<Currency>
        baseFlow.value = Currency.CZK

        @Suppress("UNCHECKED_CAST")
        val ratesField = klass.getDeclaredField("_ratesToCzk")
        ratesField.isAccessible = true
        val ratesFlow = ratesField.get(instance) as MutableStateFlow<Map<String, Double>>
        ratesFlow.value = ExchangeRateCalculator.DEFAULT_RATES_TO_CZK
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        resetSortPreferenceSingleton()
        resetExchangeRatePreferenceSingleton()
    }

    @After
    fun tearDown() {
        resetSortPreferenceSingleton()
        resetExchangeRatePreferenceSingleton()
        Dispatchers.resetMain()
    }

    /**
     * Subscribes to [SubscriptionViewModel.sortedSubscriptions] on the test's
     * backgroundScope (WhileSubscribed needs an active subscriber) and returns
     * the list of emissions. Call [kotlinx.coroutines.test.runCurrent] after
     * any state change to let the pipeline settle.
     */
    private fun TestScope.collectSorted(vm: SubscriptionViewModel): MutableList<List<Subscription>> {
        val collected = mutableListOf<List<Subscription>>()
        backgroundScope.launch { vm.sortedSubscriptions.collect { collected += it } }
        return collected
    }

    // ==================== isLoading ====================

    @Test
    fun `isLoading is true before the first DAO emission`() = runTest {
        // StandardTestDispatcher: the init-block collector has not run yet.
        val vm = SubscriptionViewModel(StubSubscriptionDao(), StubContext())
        assertTrue(vm.isLoading.value)
    }

    @Test
    fun `isLoading becomes false after the first DAO emission`() = runTest {
        val dao = StubSubscriptionDao(listOf(sub("netflix", amount = 10.0)))
        val vm = SubscriptionViewModel(dao, StubContext())
        assertTrue(vm.isLoading.value)

        runCurrent() // collector delivers the first emission

        assertFalse(vm.isLoading.value)
        assertEquals(1, vm.subscriptions.first().size)
    }

    @Test
    fun `isLoading stays false when subscriptions are emptied later`() = runTest {
        val dao = StubSubscriptionDao(listOf(sub("netflix", amount = 10.0)))
        val vm = SubscriptionViewModel(dao, StubContext())
        runCurrent()
        assertFalse(vm.isLoading.value)

        dao.setSubscriptions(emptyList())
        runCurrent()

        assertFalse(vm.isLoading.value) // must NOT flip back to true
        assertTrue(vm.subscriptions.first().isEmpty())
    }

    // ==================== sortedSubscriptions ====================

    @Test
    fun `sortedSubscriptions emits empty initially then DAO data with default sort`() = runTest {
        val dao = StubSubscriptionDao(listOf(sub("netflix", amount = 10.0)))
        val collected = collectSorted(SubscriptionViewModel(dao, StubContext()))
        runCurrent()

        // First emission is the stateIn initialValue (empty), then DAO data.
        assertTrue(collected.first().isEmpty())
        // Default sort is EXPIRY_DATE ASC; with INDEFINITE subs order is stable.
        assertEquals(1, collected.last().size)
    }

    @Test
    fun `sortedSubscriptions reflects NAME sort option set via view model`() = runTest {
        val dao = StubSubscriptionDao(
            listOf(sub("zeta"), sub("alpha"), sub("mid"))
        )
        val vm = SubscriptionViewModel(dao, StubContext())
        val collected = collectSorted(vm)
        runCurrent()

        // Default sort (EXPIRY_DATE) with all-INDEFINITE subs keeps insertion order.
        assertEquals(listOf("zeta", "alpha", "mid"), collected.last().map { it.name })

        vm.setSortKey(SortKey.NAME) // NAME ASC
        runCurrent()
        assertEquals(listOf("alpha", "mid", "zeta"), collected.last().map { it.name })

        vm.setSortKey(SortKey.NAME) // toggle -> NAME DESC
        runCurrent()
        assertEquals(listOf("zeta", "mid", "alpha"), collected.last().map { it.name })
    }

    @Test
    fun `sortedSubscriptions reacts to DAO updates without re-sorting in UI`() = runTest {
        val dao = StubSubscriptionDao(listOf(sub("zeta"), sub("alpha")))
        val vm = SubscriptionViewModel(dao, StubContext())
        collectSorted(vm)
        runCurrent()
        vm.setSortKey(SortKey.NAME)
        runCurrent()
        assertEquals(listOf("alpha", "zeta"), vm.sortedSubscriptions.value.map { it.name })

        // New subscription inserted into the DAO -> sorted flow must re-sort itself.
        dao.setSubscriptions(listOf(sub("zeta"), sub("alpha"), sub("beta")))
        runCurrent()
        assertEquals(listOf("alpha", "beta", "zeta"), vm.sortedSubscriptions.value.map { it.name })
    }

    @Test
    fun `PRICE sort converts via persisted base currency and rates`() = runTest {
        val ctx = StubContext()
        ExchangeRatePreference.saveRatesToCzk(ctx, rates)
        ExchangeRatePreference.saveBaseCurrency(ctx, Currency.CZK)

        val dao = StubSubscriptionDao(
            listOf(
                sub("usd", amount = 100.0, currency = "USD"), // 100 * 23 = 2300 CZK
                sub("czk", amount = 500.0, currency = "CZK"), // 500 CZK
                sub("eur", amount = 50.0, currency = "EUR")   // 50 * 25 = 1250 CZK
            )
        )
        val vm = SubscriptionViewModel(dao, ctx)
        collectSorted(vm)
        runCurrent()

        vm.setSortKey(SortKey.PRICE) // PRICE ASC, converted to CZK
        runCurrent()
        assertEquals(listOf("czk", "eur", "usd"), vm.sortedSubscriptions.value.map { it.name })
    }

    @Test
    fun `PRICE sort uses non-CZK base currency from preferences`() = runTest {
        val ctx = StubContext()
        ExchangeRatePreference.saveRatesToCzk(ctx, rates)
        ExchangeRatePreference.saveBaseCurrency(ctx, Currency.EUR)

        val dao = StubSubscriptionDao(
            listOf(
                sub("usd", amount = 100.0, currency = "USD"), // 100*23/25 = 92 EUR
                sub("czk", amount = 2000.0, currency = "CZK"), // 2000/25 = 80 EUR
                sub("eur", amount = 50.0, currency = "EUR")   // 50 EUR
            )
        )
        val vm = SubscriptionViewModel(dao, ctx)
        collectSorted(vm)
        runCurrent()

        vm.setSortKey(SortKey.PRICE)
        runCurrent()
        assertEquals(listOf("eur", "czk", "usd"), vm.sortedSubscriptions.value.map { it.name })
    }

    @Test
    fun `sortedSubscriptions uses default rates when none persisted`() = runTest {
        // No saveRatesToCzk call -> defaults apply (USD->CZK 23.0).
        val dao = StubSubscriptionDao(
            listOf(sub("usd", amount = 100.0, currency = "USD"), sub("czk", amount = 3000.0))
        )
        val vm = SubscriptionViewModel(dao, StubContext())
        collectSorted(vm)
        runCurrent()

        vm.setSortKey(SortKey.PRICE)
        runCurrent()
        // usd 100 -> 2300 CZK < 3000 CZK
        assertEquals(listOf("usd", "czk"), vm.sortedSubscriptions.value.map { it.name })
    }
}