package com.substrack.util

import com.substrack.data.Currency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.Locale

/**
 * Tests for the pure math behind the Settings exchange-rate editor:
 * display rates relative to the base currency and entered-value
 * conversion back to the canonical "CZK per 1 unit" form.
 */
class RateConversionTest {

    private val defaults = mapOf(
        "CZK" to 1.0,
        "EUR" to 25.0,
        "USD" to 23.0,
        "GBP" to 29.0,
        "PLN" to 5.5,
        "CHF" to 24.0
    )

    // ---- displayRateTexts ----

    @Test
    fun `display rate equals rates X divided by rates base`() {
        val texts = RateConversion.displayRateTexts(defaults, Currency.CZK)
        // CZK base: displayed value is the canonical rate itself.
        assertEquals("23.00", texts["USD"])
        assertEquals("25.00", texts["EUR"])
        assertEquals("29.00", texts["GBP"])
        assertEquals("5.50", texts["PLN"])
        assertEquals("24.00", texts["CHF"])
    }

    @Test
    fun `display rate is relative to non-CZK base`() {
        val texts = RateConversion.displayRateTexts(defaults, Currency.EUR)
        // 1 EUR = 23/25 USD = 0.92
        assertEquals("0.92", texts["USD"])
        // 1 EUR = 29/25 GBP = 1.16
        assertEquals("1.16", texts["GBP"])
        // 1 EUR = 5.5/25 PLN = 0.22
        assertEquals("0.22", texts["PLN"])
        // 1 EUR = 24/25 CHF = 0.96
        assertEquals("0.96", texts["CHF"])
        // 1 EUR = 1/25 CZK = 0.04
        assertEquals("0.04", texts["CZK"])
    }

    @Test
    fun `base currency is excluded from display map`() {
        val texts = RateConversion.displayRateTexts(defaults, Currency.EUR)
        assertFalse("base currency must not appear in display map", texts.containsKey("EUR"))
        assertEquals(Currency.entries.size - 1, texts.size)
    }

    @Test
    fun `formatting uses Locale US dot decimal regardless of default locale`() {
        val original = Locale.getDefault()
        try {
            // Locales that normally format decimals with a comma.
            Locale.setDefault(Locale.GERMANY)
            var texts = RateConversion.displayRateTexts(defaults, Currency.CZK)
            assertEquals("23.00", texts["USD"])
            assertFalse(texts.values.any { it.contains(',') })

            Locale.setDefault(Locale.forLanguageTag("cs-CZ"))
            texts = RateConversion.displayRateTexts(defaults, Currency.CZK)
            assertEquals("23.00", texts["USD"])
            assertFalse(texts.values.any { it.contains(',') })
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun `missing base rate falls back to 1 dot 0`() {
        // Base rate absent from the map: baseRate = FALLBACK_RATE (1.0),
        // so displayed values equal the raw canonical rates.
        val rates = mapOf("CZK" to 1.0, "USD" to 23.0, "EUR" to 25.0)
        val texts = RateConversion.displayRateTexts(rates, Currency.GBP)
        assertEquals("23.00", texts["USD"])
        assertEquals("25.00", texts["EUR"])
        // Currency missing from the map also falls back to 1.0.
        assertEquals("1.00", texts["PLN"])
    }

    @Test
    fun `missing individual rate falls back to 1 dot 0`() {
        val rates = mapOf("CZK" to 1.0, "USD" to 23.0)
        val texts = RateConversion.displayRateTexts(rates, Currency.CZK)
        assertEquals("1.00", texts["EUR"])
    }

    // ---- enteredToCanonical ----

    @Test
    fun `entered value is multiplied by base rate`() {
        // Base CZK (rate 1.0): entered value is already canonical.
        var canonical = RateConversion.enteredToCanonical(defaults, Currency.CZK, mapOf("USD" to 24.0))
        assertEquals(24.0, canonical["USD"]!!, 0.0)

        // Base EUR (rate 25.0): 1 EUR = 0.92 USD entered -> canonical USD = 0.92 * 25 = 23.0
        canonical = RateConversion.enteredToCanonical(defaults, Currency.EUR, mapOf("USD" to 0.92))
        assertEquals(23.0, canonical["USD"]!!, 1e-9)
    }

    @Test
    fun `only edited entries are overwritten`() {
        val canonical = RateConversion.enteredToCanonical(
            defaults,
            Currency.CZK,
            mapOf("USD" to 30.0)
        )
        assertEquals(30.0, canonical["USD"]!!, 0.0)
        // Untouched currencies keep their exact canonical values.
        assertEquals(25.0, canonical["EUR"]!!, 0.0)
        assertEquals(29.0, canonical["GBP"]!!, 0.0)
        assertEquals(5.5, canonical["PLN"]!!, 0.0)
        assertEquals(24.0, canonical["CHF"]!!, 0.0)
        assertEquals(1.0, canonical["CZK"]!!, 0.0)
    }

    @Test
    fun `entered conversion falls back when base rate missing`() {
        val rates = mapOf("CZK" to 1.0, "USD" to 23.0)
        val canonical = RateConversion.enteredToCanonical(rates, Currency.GBP, mapOf("USD" to 2.5))
        // baseRate = FALLBACK_RATE (1.0) -> entered value passes through unchanged.
        assertEquals(2.5, canonical["USD"]!!, 0.0)
    }

    @Test
    fun `empty edit map leaves canonical rates untouched`() {
        val canonical = RateConversion.enteredToCanonical(defaults, Currency.EUR, emptyMap())
        assertEquals(defaults, canonical)
    }

    @Test
    fun `round trip display then entered conversion is stable`() {
        // With CZK base, displayed "23.00" converts back to exactly 23.0.
        val texts = RateConversion.displayRateTexts(defaults, Currency.CZK)
        val entered = texts.mapValues { it.value.toDouble() }
        val canonical = RateConversion.enteredToCanonical(defaults, Currency.CZK, entered)
        defaults.forEach { (code, rate) ->
            assertEquals(rate, canonical[code]!!, 0.0)
        }
    }
}