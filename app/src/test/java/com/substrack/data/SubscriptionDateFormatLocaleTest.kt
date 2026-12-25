package com.substrack.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Sanity tests for the locale-aware date formatting introduced by the
 * SimpleDateFormat("dd.MM.yyyy") -> DateFormat.getDateInstance(SHORT, default)
 * migration in Subscription.formatContractExpiryDate / formatNextPaymentDate.
 *
 * Asserts:
 *  - output always equals the platform short-date for the CURRENT default locale
 *    (i.e. formatting is locale-driven, not pattern-driven);
 *  - switching the default locale changes the output accordingly (proves it is
 *    not pinned to a hardcoded dd.MM.yyyy pattern);
 *  - the US short format ("12/31/27") is never produced under a non-US locale
 *    and vice versa — a regression guard against the old hardcoded pattern.
 *
 * The default locale is restored in @After so the global change cannot leak
 * into other test classes.
 */
class SubscriptionDateFormatLocaleTest {

    private val originalLocale: Locale = Locale.getDefault()

    @After
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    private fun localMidnight(year: Int, month: Int, day: Int): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day)
        }.timeInMillis

    private fun subscription(
        startDate: Long,
        type: ContractDurationType,
        value: Int,
        endDate: Long? = null
    ) = Subscription(
        name = "locale-check",
        startDate = startDate,
        contractDurationType = type,
        contractDurationValue = value,
        contractEndDate = endDate
    )

    private fun shortDate(millis: Long, locale: Locale): String =
        DateFormat.getDateInstance(DateFormat.SHORT, locale).format(Date(millis))

    @Test
    fun `formatContractExpiryDate matches platform short date for default locale`() {
        val end = localMidnight(2027, 12, 31)
        val sub = subscription(localMidnight(2026, 12, 6), ContractDurationType.SPECIFIC_DATE, 0, end)

        val formatted = sub.formatContractExpiryDate()

        assertEquals(shortDate(end, Locale.getDefault()), formatted)
        // Non-empty guard (SHORT may use a 2-digit year, e.g. "12/31/27").
        assertTrue("Expected non-empty date in '$formatted'", formatted.isNotBlank())
    }

    @Test
    fun `formatNextPaymentDate matches platform short date for default locale`() {
        // MONTHLY from a fixed start: next payment is deterministic relative to start
        // only if computed from start; instead assert against the function's own source
        // of truth (getNextPaymentDate) formatted the same way.
        val sub = subscription(
            startDate = localMidnight(2026, 1, 15),
            type = ContractDurationType.INDEFINITE,
            value = 0
        )

        val expected = shortDate(sub.getNextPaymentDate(), Locale.getDefault())
        assertEquals(expected, sub.formatNextPaymentDate())
    }

    @Test
    fun `US locale produces M-dd-yy style short date, not dd-MM-yyyy`() {
        Locale.setDefault(Locale.US)
        val end = localMidnight(2027, 12, 31)
        val sub = subscription(localMidnight(2026, 12, 6), ContractDurationType.SPECIFIC_DATE, 0, end)

        val formatted = sub.formatContractExpiryDate()

        // US SHORT is e.g. "12/31/27" — slashes, 2-digit year.
        assertEquals("12/31/27", formatted)
        assertNotEquals("12.12.2026", formatted) // old hardcoded pattern would differ
    }

    @Test
    fun `czech locale short date differs from US rendering of same instant`() {
        val end = localMidnight(2027, 12, 31)
        val sub = subscription(localMidnight(2026, 12, 6), ContractDurationType.SPECIFIC_DATE, 0, end)

        Locale.setDefault(Locale.US)
        val us = sub.formatContractExpiryDate()
        Locale.setDefault(Locale("cs", "CZ"))
        val cs = sub.formatContractExpiryDate()

        assertEquals(shortDate(end, Locale.US), us)
        assertEquals(shortDate(end, Locale("cs", "CZ")), cs)
        // The two locales must render the same instant differently — proves the
        // output is locale-aware rather than a fixed pattern.
        assertNotEquals(us, cs)
    }

    @Test
    fun `formatting does not crash across several locales`() {
        val end = localMidnight(2027, 1, 5)
        val sub = subscription(localMidnight(2026, 12, 6), ContractDurationType.SPECIFIC_DATE, 0, end)

        for (locale in listOf(Locale.US, Locale.UK, Locale.GERMANY, Locale("cs", "CZ"), Locale("en", "IN"))) {
            Locale.setDefault(locale)
            val formatted = sub.formatContractExpiryDate()
            assertEquals(shortDate(end, locale), formatted)
        }
    }
}