package com.substrack.util

import com.substrack.data.Currency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.Locale

/**
 * Tests for the pure math behind the Settings exchange-rate editor.
 *
 * Canonical rates are "CZK per 1 unit of currency X". The editor label reads
 * "1 BASE = ? X", so the displayed value for currency X is "X per 1 base":
 * displayed[X] = rates[base] / rates[X], and entered[X] = "X per 1 base"
 * converts back via canonical[X] = rates[base] / entered[X].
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
    fun `display rate is base rate divided by rate X`() {
        val texts = RateConversion.displayRateTexts(defaults, Currency.CZK)
        // CZK base (rate 1.0): displayed value = 1.0 / rates[X].
        assertEquals("0.04", texts["USD"]) // 1/23
        assertEquals("0.04", texts["EUR"]) // 1/25
        assertEquals("0.03", texts["GBP"]) // 1/29
        assertEquals("0.18", texts["PLN"]) // 1/5.5
        assertEquals("0.04", texts["CHF"]) // 1/24
    }

    @Test
    fun `display rate is relative to non-CZK base`() {
        val texts = RateConversion.displayRateTexts(defaults, Currency.EUR)
        // Label "1 EUR = ? CZK": 1 EUR = 25/1 CZK = 25.00
        assertEquals("25.00", texts["CZK"])
        // 1 EUR = 25/23 USD = 1.09
        assertEquals("1.09", texts["USD"])
        // 1 EUR = 25/29 GBP = 0.86
        assertEquals("0.86", texts["GBP"])
        // 1 EUR = 25/5.5 PLN = 4.55
        assertEquals("4.55", texts["PLN"])
        // 1 EUR = 25/24 CHF = 1.04
        assertEquals("1.04", texts["CHF"])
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
            assertEquals("0.04", texts["USD"])
            assertFalse(texts.values.any { it.contains(',') })

            Locale.setDefault(Locale.forLanguageTag("cs-CZ"))
            texts = RateConversion.displayRateTexts(defaults, Currency.CZK)
            assertEquals("0.04", texts["USD"])
            assertFalse(texts.values.any { it.contains(',') })
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun `missing base rate falls back to 1 dot 0`() {
        // Base rate absent from the map: baseRate = FALLBACK_RATE (1.0),
        // so displayed values equal 1.0 / rates[X].
        val rates = mapOf("CZK" to 1.0, "USD" to 23.0, "EUR" to 25.0)
        val texts = RateConversion.displayRateTexts(rates, Currency.GBP)
        assertEquals("0.04", texts["USD"]) // 1/23
        assertEquals("0.04", texts["EUR"]) // 1/25
        // Currency missing from the map also falls back to 1.0 -> 1/1 = 1.00
        assertEquals("1.00", texts["PLN"])
    }

    @Test
    fun `missing individual rate falls back to 1 dot 0`() {
        val rates = mapOf("CZK" to 1.0, "USD" to 23.0)
        val texts = RateConversion.displayRateTexts(rates, Currency.CZK)
        assertEquals("1.00", texts["EUR"])
    }

    @Test
    fun `non positive rate falls back to 1 dot 0`() {
        val rates = mapOf("CZK" to 1.0, "USD" to 0.0, "EUR" to -25.0)
        val texts = RateConversion.displayRateTexts(rates, Currency.CZK)
        assertEquals("1.00", texts["USD"])
        assertEquals("1.00", texts["EUR"])
    }

    // ---- enteredToCanonical ----

    @Test
    fun `entered value divides base rate`() {
        // Base CZK (rate 1.0): canonical[X] = 1.0 / entered.
        var canonical = RateConversion.enteredToCanonical(defaults, Currency.CZK, mapOf("USD" to 24.0))
        assertEquals(1.0 / 24.0, canonical["USD"]!!, 1e-9)

        // Base EUR (rate 25.0): entered "1 EUR = 1.09 USD" -> canonical USD = 25 / 1.09
        canonical = RateConversion.enteredToCanonical(defaults, Currency.EUR, mapOf("USD" to 1.09))
        assertEquals(25.0 / 1.09, canonical["USD"]!!, 1e-9)
    }

    @Test
    fun `only edited entries are overwritten`() {
        val canonical = RateConversion.enteredToCanonical(
            defaults,
            Currency.CZK,
            mapOf("USD" to 30.0)
        )
        assertEquals(1.0 / 30.0, canonical["USD"]!!, 1e-9)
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
        // baseRate = FALLBACK_RATE (1.0) -> canonical = 1.0 / 2.5 = 0.4.
        assertEquals(0.4, canonical["USD"]!!, 1e-9)
    }

    @Test
    fun `non positive entered value is ignored`() {
        val canonical = RateConversion.enteredToCanonical(
            defaults,
            Currency.EUR,
            mapOf("USD" to 0.0, "GBP" to -1.0)
        )
        // Non-positive entries would make the division undefined; they are skipped.
        assertEquals(23.0, canonical["USD"]!!, 0.0)
        assertEquals(29.0, canonical["GBP"]!!, 0.0)
    }

    @Test
    fun `empty edit map leaves canonical rates untouched`() {
        val canonical = RateConversion.enteredToCanonical(defaults, Currency.EUR, emptyMap())
        assertEquals(defaults, canonical)
    }

    @Test
    fun `round trip display then entered conversion is stable`() {
        // With rates chosen so the displayed values are exact, entering the
        // displayed value converts back to exactly the original canonical rate.
        val rates = mapOf(
            "CZK" to 1.0,
            "EUR" to 25.0,
            "USD" to 25.0,
            "GBP" to 25.0,
            "PLN" to 5.0,
            "CHF" to 25.0
        )
        val texts = RateConversion.displayRateTexts(rates, Currency.EUR)
        // "1 EUR = ? X" -> CZK 25.00, USD/GBP/CHF 1.00, PLN 5.00
        assertEquals("25.00", texts["CZK"])
        assertEquals("1.00", texts["USD"])
        assertEquals("5.00", texts["PLN"])
        val entered = texts.mapValues { it.value.toDouble() }
        val canonical = RateConversion.enteredToCanonical(rates, Currency.EUR, entered)
        rates.forEach { (code, rate) ->
            assertEquals(rate, canonical[code]!!, 1e-9)
        }
    }
}