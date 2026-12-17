package com.substrack.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class MoneyTest {

    private val originalLocale: Locale = Locale.getDefault()

    @After
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    /**
     * Accepted thousands-grouping separators for the cs locale across JDK versions:
     * U+00A0 (no-break space, older CLDR data / this JDK 25) and U+202F (narrow
     * no-break space, newer CLDR data).
     */
    private val acceptableCsGroupSeparators = setOf('\u00A0', '\u202F')

    private fun setLocale(tag: String) {
        Locale.setDefault(Locale.forLanguageTag(tag))
    }

    // ---------- fromJson ----------

    @Test
    fun `fromJson parses valid JSON with explicit currency`() {
        val money = Money.fromJson("""{"amount":149.0,"currency":"CZK"}""")
        assertEquals(149.0, money.amount, 0.0001)
        assertEquals(Currency.CZK, money.currency)

        val eur = Money.fromJson("""{"amount":9.99,"currency":"EUR"}""")
        assertEquals(9.99, eur.amount, 0.0001)
        assertEquals(Currency.EUR, eur.currency)

        val usd = Money.fromJson("""{"amount":12.5,"currency":"USD"}""")
        assertEquals(12.5, usd.amount, 0.0001)
        assertEquals(Currency.USD, usd.currency)
    }

    @Test
    fun `fromJson with blank string returns default Money`() {
        assertEquals(Money(), Money.fromJson(""))
        assertEquals(Money(), Money.fromJson("   "))
    }

    @Test
    fun `fromJson with empty object returns default Money`() {
        assertEquals(Money(), Money.fromJson("{}"))
    }

    @Test
    fun `fromJson with malformed JSON does not crash and returns default Money`() {
        val malformed = listOf(
            "not json at all",
            "{\"amount\":",
            """{"amount":149,"currency":}""",
            "]]]["
        )
        for (json in malformed) {
            assertEquals("expected default Money for input '$json'", Money(), Money.fromJson(json))
        }
    }

    @Test
    fun `fromJson accepts Gson-lenient unquoted keys (documented Gson behavior)`() {
        // Gson is lenient: unquoted keys are valid input, so this does NOT return Money().
        val money = Money.fromJson("{amount:149}")
        assertEquals(149.0, money.amount, 0.0001)
        assertEquals(Currency.CZK, money.currency)
    }

    @Test
    fun `fromJson with unknown currency code falls back to CZK`() {
        val money = Money.fromJson("""{"amount":50.0,"currency":"XYZ"}""")
        assertEquals(50.0, money.amount, 0.0001)
        assertEquals(Currency.CZK, money.currency)
    }

    @Test
    fun `fromJson with amount only, no currency key, defaults to CZK`() {
        val money = Money.fromJson("""{"amount":250.0}""")
        assertEquals(250.0, money.amount, 0.0001)
        assertEquals(Currency.CZK, money.currency)
    }

    @Test
    fun `fromJson with null fields returns default values`() {
        val money = Money.fromJson("""{"amount":null,"currency":null}""")
        assertEquals(0.0, money.amount, 0.0001)
        assertEquals(Currency.CZK, money.currency)
    }

    // ---------- toJson -> fromJson round-trip ----------

    @Test
    fun `toJson round-trip preserves amount and currency for every Currency entry`() {
        for (currency in Currency.values()) {
            val original = Money(1234.56, currency)
            val json = Money.toJson(original)
            val restored = Money.fromJson(json)
            assertEquals("round-trip amount for ${currency.code}", original.amount, restored.amount, 0.0001)
            assertEquals("round-trip currency for ${currency.code}", original.currency, restored.currency)
        }
    }

    @Test
    fun `toJson produces expected shape`() {
        val json = Money.toJson(Money(99.0, Currency.EUR))
        assertEquals("""{"amount":99.0,"currency":"EUR"}""", json)
    }

    @Test
    fun `fromJson handles extra unknown fields in JSON`() {
        val money = Money.fromJson("""{"amount":10.0,"currency":"GBP","legacy":42}""")
        assertEquals(10.0, money.amount, 0.0001)
        assertEquals(Currency.GBP, money.currency)
    }

    // ---------- fromString ----------

    @Test
    fun `fromString parses numeric input`() {
        val money = Money.fromString("199.99")
        assertEquals(199.99, money.amount, 0.0001)
        assertEquals(Currency.CZK, money.currency)

        val eur = Money.fromString("-25.5", Currency.EUR)
        assertEquals(-25.5, eur.amount, 0.0001)
        assertEquals(Currency.EUR, eur.currency)
    }

    @Test
    fun `fromString with garbage input returns zero amount`() {
        assertEquals(0.0, Money.fromString("abc").amount, 0.0001)
        assertEquals(0.0, Money.fromString("").amount, 0.0001)
        assertEquals(0.0, Money.fromString("12,34").amount, 0.0001)
    }

    // ---------- format ----------

    @Test
    fun `format in cs locale groups thousands and uses comma decimal`() {
        setLocale("cs-CZ")
        val money = Money(29952.0, Currency.CZK)
        val formatted = money.format()

        // Decimal part: cs always uses comma + exactly 2 digits.
        assertTrue("cs format must end with ',00 CZK' but was '$formatted'", formatted.endsWith(",00 CZK"))

        // Grouping: cs uses a non-breaking space (U+00A0 on this JDK) or narrow
        // no-break space (U+202F on newer CLDR data) as thousands separator.
        val numericPart = formatted.removeSuffix(" CZK") // "29<sep>952,00"
        val separator = numericPart[2] // char between "29" and "952"
        assertTrue(
            "cs grouping separator must be U+00A0 or U+202F but was U+${
                separator.code.toString(16).uppercase()
            } in '$formatted'",
            separator in acceptableCsGroupSeparators
        )
        assertEquals("29${separator}952,00 CZK", formatted)
    }

    @Test
    fun `format in en locale groups thousands with comma and dot decimal`() {
        setLocale("en-US")
        // US formatting is stable across JDK versions: plain comma grouping, dot decimal.
        assertEquals("29,952.00 CZK", Money(29952.0, Currency.CZK).format())
        assertEquals("29,952.00 USD", Money(29952.0, Currency.USD).format())
    }

    @Test
    fun `format always uses exactly two decimals for small values`() {
        setLocale("cs-CZ")
        assertTrue(Money(99.5).format().endsWith(",50 CZK"))
        assertTrue(Money(0.0).format().startsWith("0,00"))

        setLocale("en-US")
        assertTrue(Money(99.5).format().endsWith(".50 CZK"))
        assertTrue(Money(0.0).format().startsWith("0.00"))
        assertTrue(Money(1234.5, Currency.EUR).format().endsWith(".50 EUR"))
    }

    @Test
    fun `format groups all currencies via Money and Currency consistently under cs locale`() {
        setLocale("cs-CZ")
        for (currency in Currency.values()) {
            val viaMoney = Money(29952.0, currency).format()
            val viaCurrency = currency.format(29952.0)
            assertEquals(
                "Currency.format and Money.format must match for ${currency.code}",
                viaMoney,
                viaCurrency
            )
            assertTrue("cs format must group thousands for ${currency.code}", viaMoney.contains('9'))
            assertTrue("cs format must end with ',00 ${currency.code}' for ${currency.code}", viaMoney.endsWith(",00 ${currency.code}"))
        }
    }

    @Test
    fun `Currency format is byte-identical to Money format`() {
        for (currency in Currency.values()) {
            val amount = 4242.42
            val viaCurrency = currency.format(amount)
            val viaMoney = Money(amount, currency).format()
            assertEquals(
                "Currency.format and Money.format must produce identical output for ${currency.code}",
                viaCurrency,
                viaMoney
            )
        }
    }

    @Test
    fun `Money and Currency format are not degenerate (differ per currency)`() {
        val czk = Money(10.0, Currency.CZK).format()
        val eur = Money(10.0, Currency.EUR).format()
        assertNotEquals(czk, eur)
        assertTrue(czk.endsWith("CZK"))
        assertTrue(eur.endsWith("EUR"))
    }
}