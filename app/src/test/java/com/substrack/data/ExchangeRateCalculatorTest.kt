package com.substrack.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ExchangeRateCalculatorTest {

    private val defaults = ExchangeRateCalculator.DEFAULT_RATES_TO_CZK

    @Test
    fun `default rates match documented values`() {
        assertEquals(1.0, defaults[Currency.CZK.code]!!, 0.0)
        assertEquals(25.0, defaults[Currency.EUR.code]!!, 0.0)
        assertEquals(23.0, defaults[Currency.USD.code]!!, 0.0)
        assertEquals(29.0, defaults[Currency.GBP.code]!!, 0.0)
        assertEquals(5.5, defaults[Currency.PLN.code]!!, 0.0)
        assertEquals(24.0, defaults[Currency.CHF.code]!!, 0.0)
    }

    @Test
    fun `convert to CZK with default rates`() {
        assertEquals(2300.0, ExchangeRateCalculator.convert(100.0, Currency.USD, Currency.CZK, defaults), 0.001)
        assertEquals(2500.0, ExchangeRateCalculator.convert(100.0, Currency.EUR, Currency.CZK, defaults), 0.001)
        assertEquals(2900.0, ExchangeRateCalculator.convert(100.0, Currency.GBP, Currency.CZK, defaults), 0.001)
        assertEquals(550.0, ExchangeRateCalculator.convert(100.0, Currency.PLN, Currency.CZK, defaults), 0.001)
        assertEquals(2400.0, ExchangeRateCalculator.convert(100.0, Currency.CHF, Currency.CZK, defaults), 0.001)
    }

    @Test
    fun `convert cross-currency goes through CZK`() {
        // 100 EUR = 2500 CZK; 2500 / 23 = 108.6956... USD
        assertEquals(100.0 * 25.0 / 23.0, ExchangeRateCalculator.convert(100.0, Currency.EUR, Currency.USD, defaults), 0.001)
        // 100 USD -> GBP: 2300 / 29
        assertEquals(100.0 * 23.0 / 29.0, ExchangeRateCalculator.convert(100.0, Currency.USD, Currency.GBP, defaults), 0.001)
    }

    @Test
    fun `identity conversion CZK to CZK`() {
        assertEquals(123.45, ExchangeRateCalculator.convert(123.45, Currency.CZK, Currency.CZK, defaults), 0.0)
        assertEquals(0.0, ExchangeRateCalculator.convert(0.0, Currency.CZK, Currency.CZK, defaults), 0.0)
    }

    @Test
    fun `missing rate key falls back to 1`() {
        val partial = mapOf(Currency.CZK.code to 1.0) // USD/GBP absent
        // fromRate fallback 1.0, toRate 1.0 -> identity
        assertEquals(50.0, ExchangeRateCalculator.convert(50.0, Currency.USD, Currency.GBP, partial), 0.0)
        // USD missing -> fromRate 1.0, to CZK 1.0
        assertEquals(70.0, ExchangeRateCalculator.convert(70.0, Currency.USD, Currency.CZK, partial), 0.0)
        // CZK -> missing GBP: toRate 1.0
        assertEquals(70.0, ExchangeRateCalculator.convert(70.0, Currency.CZK, Currency.GBP, partial), 0.0)
    }

    @Test
    fun `empty rates map behaves as identity`() {
        assertEquals(42.0, ExchangeRateCalculator.convert(42.0, Currency.EUR, Currency.USD, emptyMap()), 0.0)
    }

    @Test
    fun `NaN and infinite amounts yield zero`() {
        assertEquals(0.0, ExchangeRateCalculator.convert(Double.NaN, Currency.USD, Currency.CZK, defaults), 0.0)
        assertEquals(0.0, ExchangeRateCalculator.convert(Double.POSITIVE_INFINITY, Currency.USD, Currency.CZK, defaults), 0.0)
        assertEquals(0.0, ExchangeRateCalculator.convert(Double.NEGATIVE_INFINITY, Currency.USD, Currency.CZK, defaults), 0.0)
    }

    @Test
    fun `zero and negative amounts convert normally`() {
        assertEquals(0.0, ExchangeRateCalculator.convert(0.0, Currency.USD, Currency.CZK, defaults), 0.0)
        assertEquals(-2300.0, ExchangeRateCalculator.convert(-100.0, Currency.USD, Currency.CZK, defaults), 0.001)
    }

    @Test
    fun `invalid rate values fall back to 1`() {
        val bad = mapOf(
            Currency.CZK.code to 1.0,
            Currency.USD.code to 0.0,        // zero -> invalid
            Currency.EUR.code to -5.0,       // negative -> invalid
            Currency.GBP.code to Double.NaN, // NaN -> invalid
            Currency.PLN.code to Double.POSITIVE_INFINITY // infinite -> invalid
        )
        // All invalid rates -> 1.0 fallbacks -> identity
        assertEquals(10.0, ExchangeRateCalculator.convert(10.0, Currency.USD, Currency.GBP, bad), 0.0)
        assertEquals(10.0, ExchangeRateCalculator.convert(10.0, Currency.EUR, Currency.PLN, bad), 0.0)
        // Valid target still applies: USD invalid (1.0) -> CZK 1.0
        assertEquals(10.0, ExchangeRateCalculator.convert(10.0, Currency.USD, Currency.CZK, bad), 0.0)
    }

    @Test
    fun `convertAll sums converted values across currencies`() {
        val amounts = mapOf(
            Currency.CZK.code to 100.0, // -> 100 CZK
            Currency.EUR.code to 10.0,  // -> 250 CZK
            Currency.USD.code to 10.0   // -> 230 CZK
        )
        assertEquals(580.0, ExchangeRateCalculator.convertAll(amounts, Currency.CZK, defaults), 0.001)

        // Target USD: 100 CZK = 100/23, 10 EUR = 250/23, 10 USD = 10 -> (100+250)/23 + 10
        assertEquals((100.0 + 250.0) / 23.0 + 10.0, ExchangeRateCalculator.convertAll(amounts, Currency.USD, defaults), 0.001)
    }

    @Test
    fun `convertAll with empty map is zero`() {
        assertEquals(0.0, ExchangeRateCalculator.convertAll(emptyMap(), Currency.CZK, defaults), 0.0)
        assertEquals(0.0, ExchangeRateCalculator.convertAll(emptyMap(), Currency.EUR, emptyMap()), 0.0)
    }

    @Test
    fun `convertAll resolves unknown currency codes as CZK`() {
        val amounts = mapOf("XYZ" to 100.0, Currency.CZK.code to 50.0)
        // XYZ unknown -> fromCode defaults to CZK -> 100 + 50 = 150 CZK
        assertEquals(150.0, ExchangeRateCalculator.convertAll(amounts, Currency.CZK, defaults), 0.001)
    }

    @Test
    fun `convertAll with invalid amounts yields zero for those entries`() {
        val amounts = mapOf(
            Currency.USD.code to Double.NaN,
            Currency.EUR.code to 10.0
        )
        assertEquals(250.0, ExchangeRateCalculator.convertAll(amounts, Currency.CZK, defaults), 0.001)
    }
}