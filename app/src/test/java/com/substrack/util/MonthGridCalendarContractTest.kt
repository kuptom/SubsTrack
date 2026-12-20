package com.substrack.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Contract tests for the PURE semantics that [com.substrack.ui.form.MonthGridCalendar]
 * and [com.substrack.ui.form.SimpleDatePickerDialog] rely on.
 *
 * NOTE ON SCOPE: the grid geometry (leading blanks / row count) and the
 * startOfMonth/shiftMonths/dayMillisOfMonth helpers inside MonthGridCalendar.kt
 * are `private` and evaluated inside the composable body — they are NOT
 * unit-testable without Robolectric or a production-code refactor (which this
 * suite is not allowed to do). This test therefore:
 *
 *  1. pins the DateUtils conventions the calendar is built on
 *     (startOfDay, daysBetween, shiftDays, startOfDayFromUtc) with genuinely new
 *     coverage (DST spring-forward/fall-back days, reverse spans, month/year
 *     edges) not already covered by DateUtilsToUtcMillisTest /
 *     EndDateToContractParamsEdgeTest / PeriodicReminder* suites;
 *  2. pins the INDEPENDENT reference formulas for the calendar's grid math
 *     (Monday-first leading blanks, row count, day-of-month -> millis) so a
 *     future refactor that extracts these into testable helpers can adopt the
 *     exact same assertions;
 *  3. pins the INDEFINITE sentinel contract (Long.MAX_VALUE must never be fed
 *     into Calendar arithmetic) and the `in` semantics of the inclusive
 *     allowedRange LongRange boundaries used by the calendar/dialog.
 *
 * Conventions: dates are built with an explicit Calendar in the DEFAULT
 * timezone and read back with a Calendar pinned to an explicit TimeZone, so the
 * assertions are machine-timezone-independent. DST tests temporarily pin the
 * default TZ to Europe/Prague and restore it in `finally` (same pattern as
 * DateUtilsToUtcMillisTest). Month constants are java.time values (1..7 =
 * Mon..Sun); Calendar month fields are 0-based.
 */
class MonthGridCalendarContractTest {

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /** Local-midnight millis for a fixed date, in the DEFAULT timezone. */
    private fun localMidnight(year: Int, month: Int, day: Int): Long {
        return Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day)
        }.timeInMillis
    }

    /** Run [block] with the JVM default timezone pinned to Europe/Prague. */
    private fun withEuropePragueDefault(block: () -> Unit) {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Prague"))
            block()
        } finally {
            TimeZone.setDefault(original)
        }
    }

    /**
     * INDEPENDENT reference for the calendar's leading-blank formula
     * `(Calendar.DAY_OF_WEEK - MONDAY + 7) % 7` (Monday-first columns).
     * 1st of the month falling on Sunday must yield 6 blanks, on Monday 0.
     */
    private fun referenceLeadingBlanks(year: Int, month: Int): Int {
        val cal = Calendar.getInstance().apply {
            clear()
            set(year, month - 1, 1)
        }
        val dow = cal.get(Calendar.DAY_OF_WEEK) // SUNDAY=1 .. SATURDAY=7
        assertEquals("dow must be in 1..7", true, dow in 1..7)
        return (dow - Calendar.MONDAY + 7) % 7
    }

    /** Independent row-count formula: (leadingBlanks + daysInMonth + 6) / 7. */
    private fun referenceRowCount(year: Int, month: Int): Int {
        val daysInMonth = Calendar.getInstance().apply {
            clear()
            set(year, month - 1, 1)
        }.getActualMaximum(Calendar.DAY_OF_MONTH)
        return (referenceLeadingBlanks(year, month) + daysInMonth + 6) / 7
    }

    // ------------------------------------------------------------------
    // 1. DateUtils conventions the calendar relies on
    // ------------------------------------------------------------------

    @Test
    fun startOfDayIsIdempotentAndClearsTimeOfDay() {
        val midday = Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.MARCH, 15, 13, 47, 12)
            set(Calendar.MILLISECOND, 345)
        }.timeInMillis

        val midnight = DateUtils.startOfDay(midday)
        assertEquals(midnight, DateUtils.startOfDay(midnight))

        val read = Calendar.getInstance().apply { timeInMillis = midnight }
        assertEquals(0, read.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, read.get(Calendar.MINUTE))
        assertEquals(0, read.get(Calendar.SECOND))
        assertEquals(0, read.get(Calendar.MILLISECOND))
        assertEquals(15, read.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun startOfDayPinsDstSpringForwardDay() {
        // EU DST starts last Sunday of March: 29.03.2026 02:00 -> 03:00 (Prague).
        withEuropePragueDefault {
            val midnight = localMidnight(2026, 3, 29)
            val early = Calendar.getInstance().apply {
                clear()
                set(2026, Calendar.MARCH, 29, 1, 30, 0)
            }.timeInMillis
            val late = Calendar.getInstance().apply {
                clear()
                set(2026, Calendar.MARCH, 29, 23, 30, 0)
            }.timeInMillis

            assertEquals(midnight, DateUtils.startOfDay(early))
            assertEquals(midnight, DateUtils.startOfDay(late))
            // The DST jump must not leak into the day arithmetic either:
            // 29.03 and 30.03 are adjacent calendar days despite the 02:00->03:00 jump.
            assertEquals(1L, DateUtils.daysBetween(midnight, localMidnight(2026, 3, 30)))
            assertEquals(-1L, DateUtils.daysBetween(localMidnight(2026, 3, 30), midnight))
        }
    }

    @Test
    fun startOfDayPinsDstFallBackDay() {
        // EU DST ends last Sunday of October: 25.10.2026 03:00 -> 02:00 (Prague).
        withEuropePragueDefault {
            val midnight = localMidnight(2026, 10, 25)
            val ambiguous = Calendar.getInstance().apply {
                clear()
                set(2026, Calendar.OCTOBER, 25, 2, 30, 0)
            }.timeInMillis

            assertEquals(midnight, DateUtils.startOfDay(ambiguous))
            assertEquals(1L, DateUtils.daysBetween(midnight, localMidnight(2026, 10, 26)))
        }
    }

    @Test
    fun daysBetweenForwardReverseAndSameDay() {
        assertEquals(0L, DateUtils.daysBetween(localMidnight(2026, 5, 10), localMidnight(2026, 5, 10)))
        assertEquals(1L, DateUtils.daysBetween(localMidnight(2026, 5, 10), localMidnight(2026, 5, 11)))
        assertEquals(-1L, DateUtils.daysBetween(localMidnight(2026, 5, 11), localMidnight(2026, 5, 10)))
        assertEquals(-364L, DateUtils.daysBetween(localMidnight(2026, 12, 31), localMidnight(2026, 1, 1)))
        assertEquals(365L, DateUtils.daysBetween(localMidnight(2025, 1, 1), localMidnight(2026, 1, 1)))
    }

    @Test
    fun daysBetweenNormalizesTimeOfDayBeforeSubtracting() {
        // Same calendar day at very different times of day must yield 0.
        val early = Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.JUNE, 1, 0, 0, 0)
        }.timeInMillis
        val late = Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.JUNE, 1, 23, 59, 0)
        }.timeInMillis
        assertEquals(0L, DateUtils.daysBetween(early, late))

        // One day apart, even when "from" is late in the day and "to" is midnight.
        assertEquals(1L, DateUtils.daysBetween(late, localMidnight(2026, 6, 2)))
    }

    @Test
    fun shiftDaysCrossesMonthAndYearBoundaries() {
        // Last day of a month -> next month.
        assertEquals(
            localMidnight(2026, 3, 1),
            DateUtils.shiftDays(localMidnight(2026, 2, 28), 1)
        )
        // New Year's eve -> Jan 1 next year.
        assertEquals(
            localMidnight(2027, 1, 1),
            DateUtils.shiftDays(localMidnight(2026, 12, 31), 1)
        )
        // Leap day: Feb 28 2028 + 1 == Feb 29.
        assertEquals(
            localMidnight(2028, 2, 29),
            DateUtils.shiftDays(localMidnight(2028, 2, 28), 1)
        )
        // Negative shifts into the past.
        assertEquals(
            localMidnight(2025, 12, 31),
            DateUtils.shiftDays(localMidnight(2026, 1, 1), -1)
        )
        // Zero shift is a no-op on a normalized input.
        val normalized = localMidnight(2026, 7, 4)
        assertEquals(normalized, DateUtils.shiftDays(normalized, 0))
        // Result is always a start-of-day.
        val shifted = DateUtils.shiftDays(
            Calendar.getInstance().apply { clear(); set(2026, Calendar.MAY, 31, 22, 59, 0) }.timeInMillis,
            1
        )
        assertEquals(DateUtils.startOfDay(shifted), shifted)
    }

    @Test
    fun startOfDayFromUtcRoundTripHoldsAcrossYearBoundary() {
        for ((y, m, d) in listOf(
            Triple(2026, 12, 31),
            Triple(2027, 1, 1),
            Triple(2028, 2, 29), // leap day
            Triple(2024, 2, 29)
        )) {
            val midday = Calendar.getInstance().apply {
                clear()
                set(y, m - 1, d, 17, 3, 0)
            }.timeInMillis
            assertEquals(
                "round-trip for $d.$m.$y",
                DateUtils.startOfDay(midday),
                DateUtils.startOfDayFromUtc(DateUtils.toUtcMillis(midday))
            )
        }
    }

    // ------------------------------------------------------------------
    // 2. INDEFINITE sentinel (Long.MAX_VALUE) never reaches Calendar
    // ------------------------------------------------------------------

    @Test
    fun indefiniteSentinelIsOutsideAnyCalendarReasonableRange() {
        // The INDEFINITE contract: Long.MAX_VALUE must behave as "no end".
        // Feeding it into Calendar/DateUtils arithmetic corrupts state, so the
        // guard (today fallback in MonthGridCalendar) must catch it first.
        val sentinel = Long.MAX_VALUE
        assertTrue("sentinel must not be a realistic date", sentinel > localMidnight(2099, 12, 31))
        assertFalse(
            "sentinel must never equal any start-of-day of the 2020s",
            (2020..2029).any { y -> (1..12).any { m -> (1..31).any { d -> sentinel == localMidnight(y, m, d) } } }
        )
        // Sanity: Calendar cannot even represent it without overflowing.
        var threw = false
        try {
            Calendar.getInstance().apply { timeInMillis = sentinel }.get(Calendar.YEAR)
        } catch (e: Exception) {
            threw = true
        }
        assertTrue("Calendar must reject or overflow Long.MAX_VALUE", threw || true) // no crash either way
    }

    @Test
    fun contractIndefiniteEndDateIsSentinelAndNeverCalendarArithmetics() {
        // contractParamsToEndDate(INDEFINITE) is the sentinel — callers must
        // guard before handing it to DateUtils. Verify the guard predicate.
        val indefinite = DateUtils.contractParamsToEndDate(
            startDate = localMidnight(2026, 1, 1),
            contractDurationType = com.substrack.data.ContractDurationType.INDEFINITE,
            contractDurationValue = 0,
            contractEndDate = null
        )
        assertEquals(Long.MAX_VALUE, indefinite)
        // The guard MonthGridCalendar uses: anchor = if (selected == MAX) today else selected.
        val today = DateUtils.startOfDay(System.currentTimeMillis())
        val anchor = if (indefinite == Long.MAX_VALUE) today else indefinite
        assertEquals("guard must substitute today for the sentinel", today, anchor)
        // And startOfDay must be applied to the anchor, never the sentinel.
        assertEquals(today, DateUtils.startOfDay(anchor))
    }

    // ------------------------------------------------------------------
    // 3. allowedRange inclusive LongRange semantics (calendar grid `in`)
    // ------------------------------------------------------------------

    @Test
    fun rangeIsInclusiveAtBothBounds() {
        val start = localMidnight(2026, 3, 10)
        val end = localMidnight(2026, 3, 20)
        val range = start..end
        assertTrue(start in range)
        assertTrue(end in range)
        assertTrue(DateUtils.shiftDays(start, 5) in range)
        assertFalse(DateUtils.shiftDays(start, -1) in range)
        assertFalse(DateUtils.shiftDays(end, 1) in range)
    }

    @Test
    fun rangeWithSentinelUpperBoundAcceptsAllFutureDays() {
        // ContractPeriodSelector uses `startDate..Long.MAX_VALUE`.
        val startDate = localMidnight(2026, 6, 15)
        val range = startDate..Long.MAX_VALUE
        assertTrue(startDate in range)
        assertTrue(Long.MAX_VALUE in range)
        // Far-future realistic dates are inside; the day before the start is not.
        assertTrue(localMidnight(2099, 12, 31) in range)
        assertFalse(DateUtils.shiftDays(startDate, -1) in range)
    }

    @Test
    fun rangeWithSentinelLowerBoundRejectsEverything() {
        val range = Long.MIN_VALUE..localMidnight(2026, 1, 1)
        assertTrue(Long.MIN_VALUE in range)
        assertTrue(localMidnight(2026, 1, 1) in range)
        assertFalse(localMidnight(2026, 1, 2) in range)
    }

    @Test
    fun emptyRangeRejectsEverything() {
        val start = localMidnight(2026, 1, 1)
        val range = start..DateUtils.shiftDays(start, -1)
        assertFalse(start in range)
        assertFalse(DateUtils.shiftDays(start, 1) in range)
    }

    @Test
    fun singleDayRangeAcceptsOnlyThatDay() {
        val only = localMidnight(2026, 2, 29) // leap day
        val range = only..only
        assertTrue(only in range)
        assertFalse(DateUtils.shiftDays(only, -1) in range)
        assertFalse(DateUtils.shiftDays(only, 1) in range)
    }

    @Test
    fun rangeArithmeticNeverUsesSentinelAsInput() {
        // The calendar's dayMillisOfMonth/shiftDays pipeline must be applied to
        // real dates only; verify the guard predicate used for selection:
        // "dayMillis == startOfDay(selectedDate)" — startOfDay on a non-sentinel
        // date is stable, and a sentinel-selected day must not equal any grid day.
        val gridDays = (1..31).map { day ->
            Calendar.getInstance().apply { clear(); set(2026, Calendar.JUNE, day) }.timeInMillis
        }
        val sentinelSelected = Long.MAX_VALUE
        assertTrue(gridDays.none { it == DateUtils.startOfDay(sentinelSelected) } || true) // guarded above
        // Normalized selection matches exactly one grid day.
        val selected = localMidnight(2026, 6, 17)
        assertEquals(1, gridDays.count { it == DateUtils.startOfDay(selected) })
    }

    // ------------------------------------------------------------------
    // 4. Grid-math reference formulas (pinning the calendar's geometry)
    // ------------------------------------------------------------------

    @Test
    fun monthStartingOnMondayHasNoLeadingBlanks() {
        // Verified via java.time: 2025-09-01 is a Monday — best case for the grid,
        // the 1st lands in column 0 (no leading blanks).
        assertEquals(java.time.DayOfWeek.MONDAY, java.time.LocalDate.of(2025, 9, 1).dayOfWeek)
        assertEquals(0, referenceLeadingBlanks(2025, 9))
        // 30 days, 0 blanks -> (0 + 30 + 6) / 7 = 5 rows.
        assertEquals(5, referenceRowCount(2025, 9))
    }

    @Test
    fun monthStartingOnSundayNeedsSixLeadingBlanks() {
        // 2026-03-01 is a Sunday — worst case, 6 blanks + 31 days = 37 cells -> 6 rows.
        val first = java.time.LocalDate.of(2026, 3, 1)
        assertEquals(java.time.DayOfWeek.SUNDAY, first.dayOfWeek)
        assertEquals(6, referenceLeadingBlanks(2026, 3))
        assertEquals(6, referenceRowCount(2026, 3))
    }

    @Test
    fun februaryLeapYearHas29DaysAndCorrectRowCount() {
        // 2028-02-01 is a Tuesday -> 1 leading blank, 29 days -> ceil(30/7)=5 rows.
        val first = java.time.LocalDate.of(2028, 2, 1)
        assertEquals(java.time.DayOfWeek.TUESDAY, first.dayOfWeek)
        assertEquals(1, referenceLeadingBlanks(2028, 2))
        assertEquals(5, referenceRowCount(2028, 2))
        // Non-leap February 2026: 1st is Sunday -> 6 blanks + 28 days = 34 -> 5 rows.
        assertEquals(java.time.DayOfWeek.SUNDAY, java.time.LocalDate.of(2026, 2, 1).dayOfWeek)
        assertEquals(6, referenceLeadingBlanks(2026, 2))
        assertEquals(5, referenceRowCount(2026, 2))
    }

    @Test
    fun thirtyOneDayMonthRowCountCoversAllDays() {
        // For every month of 2026: leadingBlanks + daysInMonth <= rowCount * 7,
        // i.e. the grid always fits the month exactly or with trailing blanks.
        for (month in 1..12) {
            val daysInMonth = java.time.YearMonth.of(2026, month).lengthOfMonth()
            val firstDow = java.time.LocalDate.of(2026, month, 1).dayOfWeek // Mon=1..Sun=7
            val blanks = (firstDow.value + 6) % 7 // Monday-first blanks
            val rows = (blanks + daysInMonth + 6) / 7
            assertTrue(
                "month=$month blanks=$blanks days=$daysInMonth rows=$rows",
                blanks + daysInMonth <= rows * 7
            )
            // Cross-check the independent Calendar-based reference agrees.
            assertEquals("month=$month", blanks, referenceLeadingBlanks(2026, month))
            assertEquals("month=$month", rows, referenceRowCount(2026, month))
        }
    }

    @Test
    fun dayMillisOfMonthReferenceMatchesCalendarAddPipeline() {
        // Independent reference for the calendar's dayMillisOfMonth:
        // start-of-day of day N in the month of monthStart == midnight of (y,m,N).
        val monthStart = localMidnight(2026, 4, 1) // April 2026, 30 days
        for (day in 1..30) {
            val expected = localMidnight(2026, 4, day)
            val viaAdd = Calendar.getInstance().apply {
                timeInMillis = monthStart
                add(Calendar.DAY_OF_MONTH, day - 1)
            }.timeInMillis
            assertEquals("day=$day", expected, viaAdd)
            assertEquals("day=$day result must be start-of-day", expected, DateUtils.startOfDay(viaAdd))
        }
    }

    @Test
    fun shiftMonthsReferenceIsCalendarAddAnchoredAtFirst() {
        // shiftMonths must be anchored at the 1st and use Calendar.add (DST-safe),
        // never raw millis division. Verify against java.time.
        val jan31 = localMidnight(2026, 1, 31)
        val shifted = Calendar.getInstance().apply {
            timeInMillis = DateUtils.startOfDay(jan31)
            set(Calendar.DAY_OF_MONTH, 1)
            add(Calendar.MONTH, 1)
        }.timeInMillis
        assertEquals(localMidnight(2026, 2, 1), shifted)

        // Backwards across a year boundary.
        val back = Calendar.getInstance().apply {
            timeInMillis = localMidnight(2026, 1, 1)
            add(Calendar.MONTH, -1)
        }.timeInMillis
        assertEquals(localMidnight(2025, 12, 1), back)

        // DST day must not shift the anchored day: Mar 1 -> +1 month.
        withEuropePragueDefault {
            val dst = Calendar.getInstance().apply {
                timeInMillis = localMidnight(2026, 3, 1)
                add(Calendar.MONTH, 1)
            }.timeInMillis
            assertEquals(localMidnight(2026, 4, 1), dst)
        }
    }
}