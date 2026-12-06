package com.substrack.data

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class CurrencyTest {

    private val originalLocale: Locale = Locale.getDefault()

    @After
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    @Test
    fun `format uses the currency symbol, not the code`() {
        for (currency in Currency.values()) {
            val text = currency.format(1234.56)
            assertTrue("expected symbol '${currency.symbol}' in '$text'", text.contains(currency.symbol))
            // CHF symbol and code are identical, so the "no code" check applies only when they differ
            if (currency.symbol != currency.code) {
                assertFalse("expected no code '${currency.code}' in '$text'", text.contains(currency.code))
            }
        }
    }

    @Test
    fun `format keeps the numeric part and groups thousands`() {
        Locale.setDefault(Locale.US)
        // US: stable plain-comma grouping and dot decimal across JDK versions.
        assertTrue(Currency.CZK.format(1234.56).startsWith("1,234.56 "))

        Locale.setDefault(Locale.forLanguageTag("cs-CZ"))
        val text = Currency.CZK.format(1234.56)
        assertTrue("cs format must end with ',56 Kč' but was '$text'", text.endsWith(",56 Kč"))
        // Strip ALL space-like chars (grouping separator is U+00A0 or U+202F on cs),
        // then the digits must read "1234,56" plus symbol.
        val compact = text.filterNot { it.isWhitespace() || it == '\u00A0' || it == '\u202F' }
        assertTrue("expected digits '1234,56' in '$text' but got compact '$compact'", compact.startsWith("1234,56"))
    }
}
