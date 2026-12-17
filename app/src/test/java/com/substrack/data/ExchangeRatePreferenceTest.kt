package com.substrack.data

import com.substrack.viewmodel.StubContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Tests for [ExchangeRatePreference].
 *
 * NOTE on the singleton pattern: [ExchangeRatePreference] keeps `prefsInitialized`
 * and the StateFlows as object-level state that is never reset between tests.
 * `ensureLoaded` therefore only runs once per JVM, and a fresh [StubContext]
 * will NOT re-read persisted values. Consequently:
 *  - persistence across "app restarts" (new Context) cannot be tested here;
 *  - every test must explicitly set up the state it asserts on, so tests are
 *    order-independent despite the shared singleton state.
 */
class ExchangeRatePreferenceTest {

    private val allValidRates: Map<String, Double> = mapOf(
        Currency.CZK.code to 1.0,
        Currency.EUR.code to 25.0,
        Currency.USD.code to 23.0,
        Currency.GBP.code to 29.0,
        Currency.PLN.code to 5.5,
        Currency.CHF.code to 24.0,
        Currency.HUF.code to 0.065
    )

    @Test
    fun `save and get base currency`() {
        val ctx = StubContext()
        ExchangeRatePreference.saveBaseCurrency(ctx, Currency.USD)
        assertEquals(Currency.USD, ExchangeRatePreference.getBaseCurrency(ctx))

        ExchangeRatePreference.saveBaseCurrency(ctx, Currency.GBP)
        assertEquals(Currency.GBP, ExchangeRatePreference.getBaseCurrency(ctx))

        // restore a sane default for subsequent tests
        ExchangeRatePreference.saveBaseCurrency(ctx, Currency.CZK)
    }

    @Test
    fun `base currency flow emits current value`() = runBlocking {
        val ctx = StubContext()
        ExchangeRatePreference.saveBaseCurrency(ctx, Currency.EUR)
        assertEquals(Currency.EUR, ExchangeRatePreference.getBaseCurrencyFlow(ctx).first())
        ExchangeRatePreference.saveBaseCurrency(ctx, Currency.CZK)
    }

    @Test
    fun `save valid custom rates`() {
        val ctx = StubContext()
        val custom = mapOf(
            Currency.CZK.code to 1.0,
            Currency.EUR.code to 26.5,
            Currency.USD.code to 24.0,
            Currency.GBP.code to 30.0,
            Currency.PLN.code to 6.0,
            Currency.CHF.code to 25.0,
            Currency.HUF.code to 0.07
        )
        ExchangeRatePreference.saveRatesToCzk(ctx, custom)
        assertEquals(custom, ExchangeRatePreference.getRatesToCzk(ctx))
        // persisted to prefs
        val stored = ctx.getSharedPreferences("exchange_rate_preferences", 0)
            .getString("rates_to_czk", null)
        assertEquals(26.5, com.google.gson.JsonParser.parseString(stored).asJsonObject.get("EUR").asDouble, 0.0)
        // restore defaults
        ExchangeRatePreference.resetRatesToDefaults(ctx)
    }

    @Test
    fun `invalid rates are ignored entirely`() {
        val ctx = StubContext()
        // Establish a known state first (order-independence).
        ExchangeRatePreference.saveRatesToCzk(ctx, allValidRates)
        val before = ExchangeRatePreference.getRatesToCzk(ctx)

        // Missing a currency code
        ExchangeRatePreference.saveRatesToCzk(ctx, allValidRates - Currency.CHF.code)
        assertEquals(before, ExchangeRatePreference.getRatesToCzk(ctx))

        // Zero rate
        ExchangeRatePreference.saveRatesToCzk(ctx, allValidRates + (Currency.EUR.code to 0.0))
        assertEquals(before, ExchangeRatePreference.getRatesToCzk(ctx))

        // Negative rate
        ExchangeRatePreference.saveRatesToCzk(ctx, allValidRates + (Currency.EUR.code to -1.0))
        assertEquals(before, ExchangeRatePreference.getRatesToCzk(ctx))

        // NaN rate
        ExchangeRatePreference.saveRatesToCzk(ctx, allValidRates + (Currency.EUR.code to Double.NaN))
        assertEquals(before, ExchangeRatePreference.getRatesToCzk(ctx))

        // Infinite rate
        ExchangeRatePreference.saveRatesToCzk(ctx, allValidRates + (Currency.EUR.code to Double.POSITIVE_INFINITY))
        assertEquals(before, ExchangeRatePreference.getRatesToCzk(ctx))

        // Completely empty map
        ExchangeRatePreference.saveRatesToCzk(ctx, emptyMap())
        assertEquals(before, ExchangeRatePreference.getRatesToCzk(ctx))
    }

    @Test
    fun `resetRatesToDefaults restores default rates and clears stored json`() {
        val ctx = StubContext()
        val custom = mapOf(
            Currency.CZK.code to 1.0,
            Currency.EUR.code to 99.0,
            Currency.USD.code to 99.0,
            Currency.GBP.code to 99.0,
            Currency.PLN.code to 99.0,
            Currency.CHF.code to 99.0,
            Currency.HUF.code to 99.0
        )
        ExchangeRatePreference.saveRatesToCzk(ctx, custom)
        assertEquals(custom, ExchangeRatePreference.getRatesToCzk(ctx))

        ExchangeRatePreference.resetRatesToDefaults(ctx)

        assertEquals(ExchangeRateCalculator.DEFAULT_RATES_TO_CZK, ExchangeRatePreference.getRatesToCzk(ctx))
        // stored JSON removed from prefs
        val stored = ctx.getSharedPreferences("exchange_rate_preferences", 0)
            .getString("rates_to_czk", null)
        assertNull("rates JSON should be removed from prefs after reset", stored)
    }

    @Test
    fun `rates flow emits current value`() = runBlocking {
        val ctx = StubContext()
        val custom = mapOf(
            Currency.CZK.code to 1.0,
            Currency.EUR.code to 27.0,
            Currency.USD.code to 23.0,
            Currency.GBP.code to 29.0,
            Currency.PLN.code to 5.5,
            Currency.CHF.code to 24.0,
            Currency.HUF.code to 0.065
        )
        ExchangeRatePreference.saveRatesToCzk(ctx, custom)
        assertEquals(custom, ExchangeRatePreference.getRatesFlow(ctx).first())
        ExchangeRatePreference.resetRatesToDefaults(ctx)
        assertEquals(ExchangeRateCalculator.DEFAULT_RATES_TO_CZK, ExchangeRatePreference.getRatesFlow(ctx).first())
    }

    @Test
    fun `default rates are returned when nothing custom was ever saved`() {
        val ctx = StubContext()
        // Ensure a clean state regardless of test ordering.
        ExchangeRatePreference.resetRatesToDefaults(ctx)
        assertSame(
            "defaults should be the DEFAULT_RATES_TO_CZK map instance",
            ExchangeRateCalculator.DEFAULT_RATES_TO_CZK,
            ExchangeRatePreference.getRatesToCzk(ctx)
        )
    }
}