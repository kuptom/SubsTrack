package com.substrack.util

import com.substrack.data.ContractDurationType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * Edge-case coverage for [DateUtils.endDateToContractParams] (the new
 * prolongation flow's date -> contract-parameter conversion), plus the new
 * [DateUtils.formatDate] helper.
 *
 * Convention under test (see DateUtils KDoc):
 * - endDate == null -> INDEFINITE.
 * - Day-of-month aligned positive whole-month/year span -> MONTHS/YEARS.
 * - 1..29 calendar days -> DAYS.
 * - Otherwise -> SPECIFIC_DATE.
 *
 * NOTE: tests marked "DOCUMENTS CURRENT BEHAVIOR" pin behaviour that deviates
 * from the KDoc / from a sane round-trip; they are reported as bugs in the test
 * report rather than silently asserted as correct. See BUG-1/BUG-2/BUG-3 notes.
 */
class EndDateToContractParamsEdgeTest {

    /** Local start-of-day for a fixed calendar date. [month] is 1-based. */
    private fun localMidnight(year: Int, month: Int, day: Int): Long {
        return Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day)
        }.timeInMillis
    }

    private fun params(start: Long, end: Long?) = DateUtils.endDateToContractParams(start, end)

    // ────────────────────────────────────────────────────────────
    // Null / degenerate inputs
    // ────────────────────────────────────────────────────────────

    @Test
    fun `null end date yields INDEFINITE with null contract end`() {
        val (type, value) = params(localMidnight(2026, 1, 6), null).first
        assertEquals(ContractDurationType.INDEFINITE, type)
        assertEquals(0, value)
        assertNull(params(localMidnight(2026, 1, 6), null).second)
    }

    @Test
    fun `end date equal to start date yields SPECIFIC_DATE zero`() {
        // DOCUMENTS CURRENT BEHAVIOR (BUG-2): the KDoc says "1..29 calendar days
        // -> DAYS", but a zero-day span (daysDiff == 0) falls through to
        // SPECIFIC_DATE(0). prolongateUntil with "today" therefore stores a
        // SPECIFIC_DATE contract ending today. Reported, not patched.
        val start = localMidnight(2026, 6, 15)
        val (type, value) = params(start, start).first
        assertEquals(ContractDurationType.SPECIFIC_DATE, type)
        assertEquals(0, value)
        assertEquals(start, params(start, start).second)
    }

    @Test
    fun `end date before start date yields SPECIFIC_DATE with past end`() {
        // DOCUMENTS CURRENT BEHAVIOR (BUG-3): prolongateUntil performs no
        // validation that the picked date is in the future; a past date is
        // stored as SPECIFIC_DATE with a past contractEndDate.
        val start = localMidnight(2026, 12, 20)
        val past = localMidnight(2026, 11, 1)
        val (type, value) = params(start, past).first
        assertEquals(ContractDurationType.SPECIFIC_DATE, type)
        assertEquals(0, value)
        assertEquals(past, params(start, past).second)
        assertTrue("end must be before start", past < start)
    }

    // ────────────────────────────────────────────────────────────
    // DAYS window boundaries
    // ────────────────────────────────────────────────────────────

    @Test
    fun `twenty nine day span is DAYS twenty nine`() {
        val start = localMidnight(2026, 12, 1)
        val end = localMidnight(2026, 12, 30) // 29 calendar days
        assertEquals(29L, DateUtils.daysBetween(start, end))
        val (type, value) = params(start, end).first
        assertEquals(ContractDurationType.DAYS, type)
        assertEquals(29, value)
    }

    @Test
    fun `thirty day span falls back to SPECIFIC_DATE`() {
        val start = localMidnight(2026, 12, 1)
        val end = localMidnight(2026, 12, 31) // 30 calendar days, day-of-month not aligned
        assertEquals(30L, DateUtils.daysBetween(start, end))
        val (type, value) = params(start, end).first
        assertEquals(ContractDurationType.SPECIFIC_DATE, type)
        assertEquals(0, value)
        assertEquals(end, params(start, end).second)
    }

    // ────────────────────────────────────────────────────────────
    // MONTHS / YEARS alignment
    // ────────────────────────────────────────────────────────────

    @Test
    fun `eleven aligned months is MONTHS eleven not YEARS`() {
        val start = localMidnight(2026, 1, 6)
        val end = localMidnight(2026, 12, 6) // 11 months
        val (type, value) = params(start, end).first
        assertEquals(ContractDurationType.MONTHS, type)
        assertEquals(11, value)
    }

    @Test
    fun `twelve aligned months is exactly one year`() {
        val start = localMidnight(2026, 1, 6)
        val end = localMidnight(2027, 1, 6)
        val (type, value) = params(start, end).first
        assertEquals(ContractDurationType.YEARS, type)
        assertEquals(1, value)
        assertEquals(end, DateUtils.contractParamsToEndDate(start, type, value, end))
    }

    @Test
    fun `very distant aligned date ten years is YEARS ten`() {
        val start = localMidnight(2026, 1, 6)
        val end = localMidnight(2036, 1, 6)
        val (type, value) = params(start, end).first
        assertEquals(ContractDurationType.YEARS, type)
        assertEquals(10, value)
        assertEquals(end, DateUtils.contractParamsToEndDate(start, type, value, end))
    }

    @Test
    fun `thirteen aligned months truncates to one year - round trip broken`() {
        // DOCUMENTS CURRENT BEHAVIOR (BUG-1): totalMonths >= 12 is converted with
        // integer division (totalMonths / 12), silently dropping the remainder
        // months. 13 aligned months -> YEARS(1), whose inverse
        // (contractParamsToEndDate) returns start + 1 year — NOT the picked end.
        // The same applies to 23 months -> YEARS(1), etc. Reported, not patched.
        val start = localMidnight(2026, 1, 6)
        val end = localMidnight(2027, 2, 6) // 13 months
        val (type, value) = params(start, end).first
        assertEquals(ContractDurationType.YEARS, type)
        assertEquals(1, value) // truncation: 13 / 12 == 1

        val back = DateUtils.contractParamsToEndDate(start, type, value, end)
        assertTrue(
            "round-trip is broken: inverse returns $back but picked end was $end",
            back != end
        )
    }

    @Test
    fun `twenty three aligned months truncates to one year`() {
        // Same BUG-1 family: 23 months -> YEARS(1).
        val start = localMidnight(2026, 1, 6)
        val end = localMidnight(2027, 12, 6) // 23 months
        val (type, value) = params(start, end).first
        assertEquals(ContractDurationType.YEARS, type)
        assertEquals(1, value)
    }

    // ────────────────────────────────────────────────────────────
    // Day-of-month alignment edge cases (31st of the month)
    // ────────────────────────────────────────────────────────────

    @Test
    fun `jan 31 to feb 28 is DAYS twenty eight`() {
        // 2026 is not a leap year: Jan 31 -> Feb 28 = 28 days, day-of-month
        // not aligned (31 vs 28) -> DAYS window applies.
        val start = localMidnight(2026, 1, 31)
        val end = localMidnight(2026, 2, 28)
        assertEquals(28L, DateUtils.daysBetween(start, end))
        val (type, value) = params(start, end).first
        assertEquals(ContractDurationType.DAYS, type)
        assertEquals(28, value)
        assertEquals(end, DateUtils.contractParamsToEndDate(start, type, value, end))
    }

    @Test
    fun `jan 31 to mar 31 is MONTHS two and round trips`() {
        // Calendar.add(MONTH, 2) on Jan 31 lands on Mar 31 directly (no
        // intermediate-month clamping), so the inverse is exact here.
        val start = localMidnight(2026, 1, 31)
        val end = localMidnight(2026, 3, 31)
        val (type, value) = params(start, end).first
        assertEquals(ContractDurationType.MONTHS, type)
        assertEquals(2, value)
        assertEquals(end, DateUtils.contractParamsToEndDate(start, type, value, end))
    }

    @Test
    fun `jan 31 plus one month clamps to mar 3 and is SPECIFIC_DATE`() {
        // Calendar.add(MONTH, 1) on Jan 31 -> Feb 31 -> clamped to Mar 3 (2026).
        // Mar 3 is 31 days after Jan 31 -> outside the 1..29 DAYS window and
        // day-of-month not aligned -> SPECIFIC_DATE.
        val start = localMidnight(2026, 1, 31)
        val clamped = localMidnight(2026, 3, 3)
        assertEquals(31L, DateUtils.daysBetween(start, clamped))
        val (type, value) = params(start, clamped).first
        assertEquals(ContractDurationType.SPECIFIC_DATE, type)
        assertEquals(0, value)
        assertEquals(clamped, DateUtils.contractParamsToEndDate(start, type, value, clamped))
    }

    @Test
    fun `non normalized inputs are normalized before conversion`() {
        // Both inputs carry a time-of-day component; conversion must normalize
        // to local start-of-day first (DST-safe convention).
        val start = localMidnight(2026, 12, 6) + 13 * 3600_000L
        val end = localMidnight(2026, 12, 25) + 7 * 3600_000L
        val (type, value) = params(start, end).first
        assertEquals(ContractDurationType.DAYS, type)
        assertEquals(19, value)
        assertEquals(localMidnight(2026, 12, 25), params(start, end).second)
    }

    // ────────────────────────────────────────────────────────────
    // formatDate / formatDateTime (new + existing helpers)
    // ────────────────────────────────────────────────────────────

    @Test
    fun `formatDate renders dd dot MM dot yyyy`() {
        // Locale-independent structural check (pattern uses ASCII digits/dots;
        // only non-ASCII-digit locales could differ, which the regex allows via
        // \d matching the locale's own digits).
        val millis = localMidnight(2026, 3, 9)
        val formatted = DateUtils.formatDate(millis)
        assertTrue(
            "expected dd.MM.yyyy shape but got '$formatted'",
            Regex("^\\d{2}\\.\\d{2}\\.\\d{4}$").matches(formatted)
        )
        assertEquals(10, formatted.length)
    }

    @Test
    fun `formatDateTime renders dd dot MM dot yyyy space HH dot mm`() {
        val millis = localMidnight(2026, 3, 9) + 13 * 3600_000L + 5 * 60_000L
        val formatted = DateUtils.formatDateTime(millis)
        assertTrue(
            "expected dd.MM.yyyy HH:mm shape but got '$formatted'",
            Regex("^\\d{2}\\.\\d{2}\\.\\d{4} \\d{2}:\\d{2}$").matches(formatted)
        )
    }
}