package com.substrack.data

import com.substrack.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

/**
 * Regression tests for the day-granularity, inclusive, local-calendar contract date
 * convention (DateUtils + Subscription.getContractExpirationDate /
 * daysUntilContractExpiry).
 *
 * All fixed dates are constructed with an explicit Calendar (local start-of-day) so
 * the assertions do not depend on "now" except where the code under test itself uses
 * System.currentTimeMillis (daysUntil / daysUntilContractExpiry), where we assert the
 * relative behavior instead.
 */
class ContractDateRoundTripTest {

    /** Local start-of-day for a fixed calendar date. [month] is 1-based. */
    private fun localMidnight(year: Int, month: Int, day: Int): Long {
        return Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day)
        }.timeInMillis
    }

    /**
     * Locale-aware short date of [millis] — mirrors the convention of
     * Subscription.formatContractExpiryDate (DateFormat.SHORT, default locale),
     * so assertions don't pin a hardcoded dd.MM.yyyy pattern.
     */
    private fun shortDate(millis: Long): String =
        java.text.DateFormat.getDateInstance(
            java.text.DateFormat.SHORT, java.util.Locale.getDefault()
        ).format(java.util.Date(millis))

    /** Local start-of-day of the day [daysFromToday] days after today. */
    private fun localMidnightTodayPlus(days: Int): Long {
        return DateUtils.startOfDay(
            Calendar.getInstance().apply {
                timeInMillis = System.currentTimeMillis()
                add(Calendar.DAY_OF_MONTH, days)
            }.timeInMillis
        )
    }

    private fun subscription(
        startDate: Long,
        type: ContractDurationType,
        value: Int,
        endDate: Long? = null
    ) = Subscription(
        name = "round-trip",
        startDate = startDate,
        contractDurationType = type,
        contractDurationValue = value,
        contractEndDate = endDate
    )

    // ------------------------------------------------------------------
    // 1. DAYS round-trip: 06.12.2026 -> 11.12.2026
    // ------------------------------------------------------------------

    @Test
    fun daysRoundTripDecToElevenDec() {
        val start = localMidnight(2026, 12, 6)
        val end = localMidnight(2026, 12, 11)

        val result = DateUtils.endDateToContractParams(start, end)
        val (type, value) = result.first
        val contractEndDate = result.second

        assertEquals(ContractDurationType.DAYS, type)
        assertEquals(5, value)
        assertEquals(end, contractEndDate)

        // Inverse conversion must return the exact picked end date (local midnight).
        val expiry = DateUtils.contractParamsToEndDate(start, type, value, contractEndDate)
        assertEquals(end, expiry)

        // Same round-trip through the Subscription entity API.
        val sub = subscription(start, type, value, contractEndDate)
        assertEquals(end, sub.getContractExpirationDate())
        assertEquals(shortDate(end), sub.formatContractExpiryDate())
    }

    // ------------------------------------------------------------------
    // 2. MONTHS round-trips
    // ------------------------------------------------------------------

    @Test
    fun monthsRoundTripJanToMarSameDayOfMonth() {
        val start = localMidnight(2026, 1, 6)
        val end = localMidnight(2026, 3, 6)

        val result = DateUtils.endDateToContractParams(start, end)
        val (type, value) = result.first
        val contractEndDate = result.second

        assertEquals(ContractDurationType.MONTHS, type)
        assertEquals(2, value)
        assertEquals(end, contractEndDate)
        assertEquals(end, DateUtils.contractParamsToEndDate(start, type, value, contractEndDate))

        val sub = subscription(start, type, value, contractEndDate)
        assertEquals(end, sub.getContractExpirationDate())
        assertEquals(shortDate(end), sub.formatContractExpiryDate())
    }

    @Test
    fun monthsRoundTripCrossesYearBoundary() {
        // Bug-scenario style: 06.12.2026 -> 06.01.2027 must be exactly 1 month.
        val start = localMidnight(2026, 12, 6)
        val end = localMidnight(2027, 1, 6)

        val result = DateUtils.endDateToContractParams(start, end)
        val (type, value) = result.first
        val contractEndDate = result.second

        assertEquals(ContractDurationType.MONTHS, type)
        assertEquals(1, value)
        assertEquals(end, contractEndDate)
        assertEquals(end, DateUtils.contractParamsToEndDate(start, type, value, contractEndDate))

        val sub = subscription(start, type, value, contractEndDate)
        assertEquals(end, sub.getContractExpirationDate())
        assertEquals(shortDate(end), sub.formatContractExpiryDate())
    }

    // ------------------------------------------------------------------
    // 3. SPECIFIC_DATE
    // ------------------------------------------------------------------

    @Test
    fun specificDateReturnsExactlyPickedDay() {
        val start = localMidnight(2026, 5, 1)
        val picked = localMidnight(2026, 12, 25)

        val sub = subscription(start, ContractDurationType.SPECIFIC_DATE, 0, picked)

        assertEquals(picked, sub.getContractExpirationDate())
        assertEquals(shortDate(picked), sub.formatContractExpiryDate())
    }

    // ------------------------------------------------------------------
    // 4. Non-month-aligned fallbacks (DAYS < 30, else SPECIFIC_DATE)
    // ------------------------------------------------------------------

    @Test
    fun nonAlignedShortSpanFallsBackToDays() {
        // 06.12.2026 -> 25.12.2026 = 19 calendar days (day-of-month not aligned)
        val start = localMidnight(2026, 12, 6)
        val end = localMidnight(2026, 12, 25)

        val result = DateUtils.endDateToContractParams(start, end)
        val (type, value) = result.first
        val contractEndDate = result.second

        assertEquals(ContractDurationType.DAYS, type)
        assertEquals(19, value)
        assertEquals(end, DateUtils.contractParamsToEndDate(start, type, value, contractEndDate))

        val sub = subscription(start, type, value, contractEndDate)
        assertEquals(end, sub.getContractExpirationDate())
        assertEquals(shortDate(end), sub.formatContractExpiryDate())
    }

    @Test
    fun nonAlignedLongSpanFallsBackToSpecificDate() {
        // 06.12.2026 -> 20.01.2027 = 45 calendar days, day-of-month not aligned -> SPECIFIC_DATE
        val start = localMidnight(2026, 12, 6)
        val end = localMidnight(2027, 1, 20)
        assertEquals(45L, DateUtils.daysBetween(start, end))

        val result = DateUtils.endDateToContractParams(start, end)
        val (type, value) = result.first
        val contractEndDate = result.second

        assertEquals(ContractDurationType.SPECIFIC_DATE, type)
        assertEquals(end, contractEndDate)
        assertEquals(end, DateUtils.contractParamsToEndDate(start, type, value, contractEndDate))

        val sub = subscription(start, type, value, contractEndDate)
        assertEquals(end, sub.getContractExpirationDate())
        assertEquals(shortDate(end), sub.formatContractExpiryDate())
    }

    // ------------------------------------------------------------------
    // 5. Inclusive day-count semantics
    // ------------------------------------------------------------------

    @Test
    fun daysBetweenIsInclusiveCalendarDayCount() {
        val from = localMidnight(2026, 12, 6)
        val to = localMidnight(2026, 12, 11)
        assertEquals(5L, DateUtils.daysBetween(from, to))
        // Signed in both directions.
        assertEquals(-5L, DateUtils.daysBetween(to, from))
        // Same day -> 0.
        assertEquals(0L, DateUtils.daysBetween(from, from))
        // Non-normalized inputs are normalized first.
        assertEquals(5L, DateUtils.daysBetween(from + 13 * 3600_000L, to + 7 * 3600_000L))
    }

    @Test
    fun daysUntilTomorrowMidnightIsOne() {
        // daysUntil contract: expiry tomorrow = 1 calendar day.
        val tomorrowMidnight = localMidnightTodayPlus(1)
        assertEquals(1, DateUtils.daysUntil(tomorrowMidnight))
        // Expiry today (local start-of-day) = 0.
        assertEquals(0, DateUtils.daysUntil(DateUtils.startOfDay(System.currentTimeMillis())))
    }

    @Test
    fun subscriptionExpiringTomorrowCountsOneDay() {
        // Subscription whose expiry lands on tomorrow's local midnight.
        val today = DateUtils.startOfDay(System.currentTimeMillis())
        val sub = subscription(
            startDate = today,
            type = ContractDurationType.DAYS,
            value = 1
        )
        assertEquals(localMidnightTodayPlus(1), sub.getContractExpirationDate())
        assertEquals(1, sub.daysUntilContractExpiry())
    }

    // ------------------------------------------------------------------
    // 6. INDEFINITE regression
    // ------------------------------------------------------------------

    @Test
    fun indefiniteHasNoExpirationAndNoDaysUntil() {
        val sub = subscription(
            startDate = localMidnight(2026, 12, 6),
            type = ContractDurationType.INDEFINITE,
            value = 0,
            endDate = null
        )
        assertEquals(Long.MAX_VALUE, sub.getContractExpirationDate())
        assertEquals(-1, sub.daysUntilContractExpiry())
    }
}