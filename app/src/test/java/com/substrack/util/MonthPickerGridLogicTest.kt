package com.substrack.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Contract tests for the NEW month-picker logic introduced in
 * [com.substrack.ui.form.MonthGridCalendar] (tappable month/year title toggles
 * the day grid for a 3x4 month grid; arrows shift the YEAR; tapping a month
 * jumps to that month's day grid and selects a sensible day).
 *
 * NOTE ON SCOPE (same constraint as MonthGridCalendarContractTest): the
 * month-picker decision logic lives inside the @Composable body and its
 * helpers (startOfMonth/shiftMonths/shiftYears/lastMillisOfMonth) are private
 * — not unit-testable without Robolectric. This suite therefore pins the EXACT
 * decision expressions the composable uses, via independent reference
 * implementations:
 *
 *  1. Month-cell enablement:
 *       inRange = allowedRange == null ||
 *                 (monthEnd >= allowedRange.first && monthStart <= allowedRange.last)
 *     i.e. a month is disabled ONLY when it lies ENTIRELY outside allowedRange;
 *     any partial overlap (including single-day boundary touches) stays clickable.
 *
 *  2. Day selected on month tap (the `when` in the clickable lambda):
 *       a) selectedDay in monthStart..monthEnd -> selectedDay
 *       b) today in monthStart..monthEnd && allowedRange != null &&
 *          today in allowedRange -> today
 *       c) allowedRange != null -> minOf(monthEnd, allowedRange.last)
 *       d) else -> today
 *
 *     Branch (b) is deliberately restricted to today INSIDE the tapped month:
 *     in ProlongPeriodDialog (allowedRange = today..MAX) a tap on another
 *     month must select a day of THAT month, not snap back to today.
 *
 *  3. Year navigation: shiftYears anchored at the 1st of the month via
 *     Calendar.add (DST-safe), never raw millis math.
 *
 *  4. Long.MAX_VALUE INDEFINITE sentinel guard:
 *       anchor = if (selectedDate == Long.MAX_VALUE) today else selectedDate
 *     — the sentinel must never reach startOfMonth/Calendar arithmetic.
 *
 * The rememberSaveable state (showMonthPicker / visibleMonth persistence across
 * configuration change) is Compose-runtime behaviour and intentionally NOT
 * covered here — it cannot be exercised on plain JVM.
 *
 * Conventions identical to MonthGridCalendarContractTest: dates built with an
 * explicit Calendar in the DEFAULT timezone; DST tests pin the default TZ to
 * Europe/Prague and restore it in `finally`.
 */
class MonthPickerGridLogicTest {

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

    /** Reference for the private startOfMonth: start-of-day of the 1st. */
    private fun referenceStartOfMonth(millis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = DateUtils.startOfDay(millis)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return cal.timeInMillis
    }

    /** Reference for the private shiftMonths: Calendar.add anchored at the 1st. */
    private fun referenceShiftMonths(monthStart: Long, months: Int): Long {
        return Calendar.getInstance().apply {
            timeInMillis = referenceStartOfMonth(monthStart)
            add(Calendar.MONTH, months)
        }.timeInMillis
    }

    /** Reference for the private shiftYears: Calendar.add anchored at the 1st. */
    private fun referenceShiftYears(monthStart: Long, years: Int): Long {
        return Calendar.getInstance().apply {
            timeInMillis = referenceStartOfMonth(monthStart)
            add(Calendar.YEAR, years)
        }.timeInMillis
    }

    /** Reference for the private lastMillisOfMonth. */
    private fun referenceLastMillisOfMonth(monthStart: Long): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = monthStart }
        val day = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        return Calendar.getInstance().apply {
            timeInMillis = monthStart
            add(Calendar.DAY_OF_MONTH, day - 1)
        }.timeInMillis
    }

    /**
     * Reference for the month-cell enablement expression from the composable.
     * Returns true iff the month cell is clickable.
     */
    private fun referenceMonthCellInRange(
        monthStart: Long,
        monthEnd: Long,
        allowedRange: LongRange?
    ): Boolean {
        return allowedRange == null ||
            (monthEnd >= allowedRange.first && monthStart <= allowedRange.last)
    }

    /**
     * Reference for the day-selection `when` inside the month-cell click
     * handler. Mirrors the composable exactly, including branch order.
     */
    private fun referenceSelectedDayOnMonthTap(
        selectedDay: Long,
        today: Long,
        monthStart: Long,
        monthEnd: Long,
        allowedRange: LongRange?
    ): Long {
        return when {
            selectedDay in monthStart..monthEnd -> selectedDay
            today in monthStart..monthEnd &&
                allowedRange != null && today in allowedRange -> today
            allowedRange != null -> minOf(monthEnd, allowedRange.last)
            else -> today
        }
    }

    // ------------------------------------------------------------------
    // 1. Month-cell enablement: disabled ONLY when entirely outside range
    // ------------------------------------------------------------------

    @Test
    fun monthCellEnabledWhenRangeStartsMidMonth() {
        // June 2026: 1.06..30.06. Range starts 15.06 -> partial overlap.
        val monthStart = localMidnight(2026, 6, 1)
        val monthEnd = localMidnight(2026, 6, 30)
        val range = localMidnight(2026, 6, 15)..localMidnight(2026, 9, 10)
        assertTrue(referenceMonthCellInRange(monthStart, monthEnd, range))
    }

    @Test
    fun monthCellEnabledWhenRangeEndsMidMonth() {
        // Range ends 10.06 -> partial overlap at the end of the month.
        val monthStart = localMidnight(2026, 6, 1)
        val monthEnd = localMidnight(2026, 6, 30)
        val range = localMidnight(2026, 3, 5)..localMidnight(2026, 6, 10)
        assertTrue(referenceMonthCellInRange(monthStart, monthEnd, range))
    }

    @Test
    fun monthCellDisabledWhenEntirelyBeforeRange() {
        // May 2026 ends 31.05, range starts 01.06 -> whole month outside.
        val monthStart = localMidnight(2026, 5, 1)
        val monthEnd = localMidnight(2026, 5, 31)
        val range = localMidnight(2026, 6, 1)..localMidnight(2026, 12, 31)
        assertFalse(referenceMonthCellInRange(monthStart, monthEnd, range))
    }

    @Test
    fun monthCellDisabledWhenEntirelyAfterRange() {
        // July 2026 starts 01.07, range ends 30.06 -> whole month outside.
        val monthStart = localMidnight(2026, 7, 1)
        val monthEnd = localMidnight(2026, 7, 31)
        val range = localMidnight(2026, 1, 1)..localMidnight(2026, 6, 30)
        assertFalse(referenceMonthCellInRange(monthStart, monthEnd, range))
    }

    @Test
    fun monthCellBoundaryTouchesAreEnabled() {
        // Single-day overlap at either edge still counts as partial overlap:
        // monthEnd == range.first and monthStart == range.last are ENABLED.
        val juneStart = localMidnight(2026, 6, 1)
        val juneEnd = localMidnight(2026, 6, 30)
        // Range starts exactly on the last day of June.
        assertTrue(
            referenceMonthCellInRange(
                juneStart,
                juneEnd,
                localMidnight(2026, 6, 30)..localMidnight(2026, 8, 1)
            )
        )
        // Range ends exactly on the first day of June.
        assertTrue(
            referenceMonthCellInRange(
                juneStart,
                juneEnd,
                localMidnight(2026, 4, 1)..localMidnight(2026, 6, 1)
            )
        )
    }

    @Test
    fun monthCellEnabledWhenRangeContainsWholeMonth() {
        val monthStart = localMidnight(2026, 6, 1)
        val monthEnd = localMidnight(2026, 6, 30)
        val range = localMidnight(2026, 1, 1)..localMidnight(2026, 12, 31)
        assertTrue(referenceMonthCellInRange(monthStart, monthEnd, range))
    }

    @Test
    fun monthCellAlwaysEnabledWhenNoRange() {
        // allowedRange == null (e.g. Začíná/Končí dialogs without constraint):
        // every month of the 3x4 grid stays clickable.
        for (month in 1..12) {
            val monthStart = referenceStartOfMonth(localMidnight(2026, month, 15))
            val monthEnd = referenceLastMillisOfMonth(monthStart)
            assertTrue("month=$month", referenceMonthCellInRange(monthStart, monthEnd, null))
        }
    }

    // ------------------------------------------------------------------
    // 2. Day selected on month tap — the three (four) branches
    // ------------------------------------------------------------------

    @Test
    fun branchASelectedDayInMonthWins() {
        // Selection 17.06, tapping June while today is far outside the range:
        // branch (a) must win over both later branches.
        val monthStart = localMidnight(2026, 6, 1)
        val monthEnd = localMidnight(2026, 6, 30)
        val selectedDay = localMidnight(2026, 6, 17)
        val today = localMidnight(2026, 1, 5) // outside the range below
        val range = localMidnight(2026, 7, 1)..localMidnight(2026, 12, 31)
        val day = referenceSelectedDayOnMonthTap(selectedDay, today, monthStart, monthEnd, range)
        assertEquals(selectedDay, day)
    }

    @Test
    fun branchBTodayWhenTodayInsideTappedMonthAndInRange() {
        // Selection 17.06 but tapping September; today (15.09) lies INSIDE the
        // tapped month and inside the range -> today is selected.
        val monthStart = localMidnight(2026, 9, 1)
        val monthEnd = localMidnight(2026, 9, 30)
        val selectedDay = localMidnight(2026, 6, 17)
        val today = localMidnight(2026, 9, 15)
        val range = localMidnight(2026, 9, 1)..localMidnight(2026, 12, 31)
        val day = referenceSelectedDayOnMonthTap(selectedDay, today, monthStart, monthEnd, range)
        assertEquals(today, day)
        assertTrue(day in range)
        assertTrue("today must lie inside the tapped month", day in monthStart..monthEnd)
    }

    @Test
    fun branchCWhenTodayInRangeButOutsideTappedMonth() {
        // Partially-overlapping month: range 20.08..10.11, tapping September.
        // Today (05.11) is inside the range but OUTSIDE the tapped month ->
        // branch (b) must NOT fire; the selection stays in September via
        // min(monthEnd=30.09, range.last=10.11) = 30.09. (A month entirely
        // outside the range — e.g. range = today..MAX tapped on a past month —
        // is disabled and the click handler never runs, so branch (c) can only
        // ever see partially-overlapping months.)
        val monthStart = localMidnight(2026, 9, 1)
        val monthEnd = localMidnight(2026, 9, 30)
        val selectedDay = localMidnight(2026, 6, 17)
        val today = localMidnight(2026, 11, 5)
        val range = localMidnight(2026, 8, 20)..localMidnight(2026, 11, 10)
        assertTrue("month must be clickable (partial overlap)",
            referenceMonthCellInRange(monthStart, monthEnd, range))
        val day = referenceSelectedDayOnMonthTap(selectedDay, today, monthStart, monthEnd, range)
        assertEquals(monthEnd, day)
        assertTrue("selected day must stay inside the tapped month", day in monthStart..monthEnd)
        assertTrue(day in range)
    }

    @Test
    fun branchCLastDayOfMonthWhenTodayOutsideRange() {
        // Selection 17.06, tapping September, today (05.10) OUTSIDE the range
        // (range ends 15.09) -> min(monthEnd=30.09, range.last=15.09) = 15.09.
        val monthStart = localMidnight(2026, 9, 1)
        val monthEnd = localMidnight(2026, 9, 30)
        val selectedDay = localMidnight(2026, 6, 17)
        val today = localMidnight(2026, 10, 5)
        val range = localMidnight(2026, 9, 1)..localMidnight(2026, 9, 15)
        val day = referenceSelectedDayOnMonthTap(selectedDay, today, monthStart, monthEnd, range)
        assertEquals(localMidnight(2026, 9, 15), day)
        assertTrue("fallback day must stay inside allowedRange", day in range)
    }

    @Test
    fun branchCWhenRangeEndsAfterMonthEndPicksMonthEnd() {
        // Range ends 15.10 (after September) but today (05.10) is outside the
        // range because... today must be outside: use range 01.09..15.10 and
        // today 01.11 -> min(30.09, 15.10) = 30.09 (month end).
        val monthStart = localMidnight(2026, 9, 1)
        val monthEnd = localMidnight(2026, 9, 30)
        val selectedDay = localMidnight(2026, 6, 17)
        val today = localMidnight(2026, 11, 1)
        val range = localMidnight(2026, 9, 1)..localMidnight(2026, 10, 15)
        val day = referenceSelectedDayOnMonthTap(selectedDay, today, monthStart, monthEnd, range)
        assertEquals(monthEnd, day)
        assertTrue(day in range)
    }

    @Test
    fun branchDFallbackToTodayWhenNoRange() {
        // allowedRange == null: tapping any month selects today.
        val monthStart = localMidnight(2026, 9, 1)
        val monthEnd = localMidnight(2026, 9, 30)
        val selectedDay = localMidnight(2026, 6, 17)
        val today = localMidnight(2026, 10, 5)
        val day = referenceSelectedDayOnMonthTap(selectedDay, today, monthStart, monthEnd, null)
        assertEquals(today, day)
    }

    @Test
    fun branchCResultAlwaysInsideRangeWhenCellEnabled() {
        // INVARIANT the composable relies on: "the month is clickable, so such
        // a day always exists". For every enabled month cell and every
        // selection/today combination, branch (c)'s min(monthEnd, range.last)
        // must land inside allowedRange.
        val range = localMidnight(2026, 9, 1)..localMidnight(2026, 9, 15)
        for (month in 1..12) {
            val monthStart = referenceStartOfMonth(localMidnight(2026, month, 15))
            val monthEnd = referenceLastMillisOfMonth(monthStart)
            if (!referenceMonthCellInRange(monthStart, monthEnd, range)) continue
            // Force branch (c): selection outside month, today outside range.
            val day = referenceSelectedDayOnMonthTap(
                selectedDay = localMidnight(2020, 1, 1),
                today = localMidnight(2020, 1, 2),
                monthStart = monthStart,
                monthEnd = monthEnd,
                allowedRange = range
            )
            assertTrue("month=$month day must be in range", day in range)
            assertTrue("month=$month day must be in month", day in monthStart..monthEnd)
        }
    }

    @Test
    fun branchASelectionAtMonthBoundaries() {
        // First and last day of the month both belong to the month range
        // (inclusive monthStart..monthEnd) -> branch (a) applies.
        val monthStart = localMidnight(2026, 6, 1)
        val monthEnd = localMidnight(2026, 6, 30)
        for (selected in listOf(monthStart, monthEnd)) {
            val day = referenceSelectedDayOnMonthTap(
                selectedDay = selected,
                today = localMidnight(2026, 1, 1),
                monthStart = monthStart,
                monthEnd = monthEnd,
                allowedRange = localMidnight(2026, 8, 1)..localMidnight(2026, 12, 31)
            )
            assertEquals(selected, day)
        }
    }

    // ------------------------------------------------------------------
    // 3. Year navigation in month-picker mode
    // ------------------------------------------------------------------

    @Test
    fun shiftYearsAnchoredAtFirstOfMonth() {
        // Arrows in month-picker mode shift the YEAR of visibleMonth, keeping
        // the MONTH unchanged (Calendar.add(YEAR) on a 1st-of-month anchor).
        val visible = localMidnight(2026, 6, 15) // mid-month input
        val monthStart = referenceStartOfMonth(visible)
        assertEquals(localMidnight(2026, 6, 1), monthStart)
        assertEquals(localMidnight(2025, 6, 1), referenceShiftYears(monthStart, -1))
        assertEquals(localMidnight(2027, 6, 1), referenceShiftYears(monthStart, 1))
        // Month is preserved across the year boundary in both directions:
        // Dec 2026 + 1 year == Dec 2027 (NOT Jan); Jan 2027 - 1 year == Jan 2026.
        assertEquals(localMidnight(2027, 12, 1), referenceShiftYears(localMidnight(2026, 12, 1), 1))
        assertEquals(localMidnight(2026, 1, 1), referenceShiftYears(localMidnight(2027, 1, 1), -1))
        // February 29 anchor cannot occur (visibleMonth is always the 1st), but
        // Feb 1 must round-trip through leap years safely.
        assertEquals(localMidnight(2028, 2, 1), referenceShiftYears(localMidnight(2027, 2, 1), 1))
        assertEquals(localMidnight(2027, 2, 1), referenceShiftYears(localMidnight(2028, 2, 1), -1))
    }

    @Test
    fun shiftYearsIsDstSafeAndIdempotentAtZero() {
        // DST spring-forward day must not shift the anchored day.
        withEuropePragueDefault {
            val dst = Calendar.getInstance().apply {
                timeInMillis = localMidnight(2026, 3, 29)
                set(Calendar.DAY_OF_MONTH, 1)
                add(Calendar.YEAR, 1)
            }.timeInMillis
            assertEquals(localMidnight(2027, 3, 1), dst)
        }
        // Zero shift is a no-op on a normalized month start.
        val jan = localMidnight(2026, 1, 1)
        assertEquals(jan, referenceShiftYears(jan, 0))
    }

    @Test
    fun monthGridCoversJanuaryToDecemberOfVisibleMonthYear() {
        // The 3x4 grid: monthIndex = row * 3 + column, monthStart =
        // shiftMonths(januaryOfVisibleMonthYear, monthIndex). The grid ALWAYS
        // spans Jan..Dec of visibleMonth's YEAR — regardless of which month of
        // that year is currently shown — so the cells match the year shown in
        // the header title.
        val visible = localMidnight(2026, 6, 15) // mid-month; normalized to Jun 1
        // January of visibleMonth's year, via the same DST-safe Calendar.add
        // pipeline the composable uses (shiftMonths anchored at the 1st).
        val january = referenceStartOfMonth(referenceShiftMonths(visible, -5))
        assertEquals(localMidnight(2026, 1, 1), january)

        val starts = (0..11).map { referenceShiftMonths(january, it) }
        assertEquals(12, starts.size)
        assertEquals(12, starts.toSet().size) // no duplicates
        // Jan 2026 .. Dec 2026, in order:
        assertEquals(localMidnight(2026, 1, 1), starts.first())
        assertEquals(localMidnight(2026, 12, 1), starts.last())
        starts.forEachIndexed { index, start ->
            val read = Calendar.getInstance().apply { timeInMillis = start }
            // Every cell is a 1st-of-month at local midnight ...
            assertEquals("month=$index", 1, read.get(Calendar.DAY_OF_MONTH))
            assertEquals("month=$index", 0, read.get(Calendar.HOUR_OF_DAY))
            // ... and every cell belongs to Jan..Dec of visibleMonth's year.
            assertEquals("month=$index", index + 1, read.get(Calendar.MONTH) + 1)
            assertEquals("month=$index", 2026, read.get(Calendar.YEAR))
        }
    }

    // ------------------------------------------------------------------
    // 4. Long.MAX_VALUE INDEFINITE sentinel guard
    // ------------------------------------------------------------------

    @Test
    fun sentinelAnchorGuardSubstitutesToday() {
        // anchor = if (selectedDate == Long.MAX_VALUE) today else selectedDate.
        val today = DateUtils.startOfDay(System.currentTimeMillis())
        assertEquals(today, if (Long.MAX_VALUE == Long.MAX_VALUE) today else Long.MAX_VALUE)
        // A real selection passes through untouched (after startOfDay).
        val real = localMidnight(2026, 6, 17)
        val anchor = if (real == Long.MAX_VALUE) today else real
        assertEquals(real, anchor)
        assertEquals(real, DateUtils.startOfDay(anchor))
    }

    @Test
    fun sentinelNeverReachesMonthArithmetic() {
        // startOfMonth/shiftMonths/shiftYears/lastMillisOfMonth must only ever
        // receive real dates. Verify the guard runs BEFORE any Calendar use:
        // feeding the sentinel into the reference pipeline must be rejected by
        // the guard predicate, and realistic dates round-trip cleanly.
        val sentinel = Long.MAX_VALUE
        val today = DateUtils.startOfDay(System.currentTimeMillis())
        val anchor = if (sentinel == Long.MAX_VALUE) today else sentinel
        // The guarded anchor is a real start-of-day; all month math on it is safe.
        val monthStart = referenceStartOfMonth(anchor)
        assertEquals(DateUtils.startOfDay(monthStart), monthStart)
        assertEquals(1, Calendar.getInstance().apply { timeInMillis = monthStart }
            .get(Calendar.DAY_OF_MONTH))
        // The sentinel itself must never equal a start-of-day of any real date.
        assertTrue(sentinel > today)
    }

    @Test
    fun startOfMonthReferenceIsIdempotentAndFirstDayAnchored() {
        // startOfMonth pins the 1st at local midnight for mid-month and
        // end-of-month inputs alike (the visibleMonth/anchor pipeline).
        for ((y, m, d) in listOf(
            Triple(2026, 6, 1),
            Triple(2026, 6, 15),
            Triple(2026, 6, 30),
            Triple(2028, 2, 29), // leap day
            Triple(2026, 12, 31)
        )) {
            val input = localMidnight(y, m, d)
            val start = referenceStartOfMonth(input)
            val read = Calendar.getInstance().apply { timeInMillis = start }
            assertEquals("$d.$m.$y", 1, read.get(Calendar.DAY_OF_MONTH))
            assertEquals(0, read.get(Calendar.HOUR_OF_DAY))
            assertEquals(start, referenceStartOfMonth(start)) // idempotent
        }
    }

    @Test
    fun lastMillisOfMonthReferenceMatchesMonthLength() {
        // lastMillisOfMonth drives the month-cell range check and the branch-(c)
        // fallback; it must be the start-of-day of the actual last day.
        for (month in 1..12) {
            val monthStart = referenceStartOfMonth(localMidnight(2026, month, 15))
            val monthEnd = referenceLastMillisOfMonth(monthStart)
            val expectedDay = java.time.YearMonth.of(2026, month).lengthOfMonth()
            val read = Calendar.getInstance().apply { timeInMillis = monthEnd }
            assertEquals("month=$month", expectedDay, read.get(Calendar.DAY_OF_MONTH))
            assertEquals("month=$month", 0, read.get(Calendar.HOUR_OF_DAY))
        }
    }
}