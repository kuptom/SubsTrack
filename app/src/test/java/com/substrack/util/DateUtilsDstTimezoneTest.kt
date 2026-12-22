package com.substrack.util

import com.substrack.data.ContractDurationType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * DST and timezone tests for [DateUtils].
 *
 * Determinism strategy:
 * - Every test that depends on a DST transition pins the JVM default timezone
 *   via [withTz] and restores the previous one in a finally block (same pattern
 *   as DateUtilsToUtcMillisTest).
 * - Transition days are NOT hardcoded: [findTransitionDays] scans a window of
 *   days and classifies each day by its real length (23 h = spring forward,
 *   25 h = fall back, 24 h = normal). The scan asserts that both kinds exist,
 *   so a tzdata change can never turn a DST assertion into a silent no-op.
 * - Day-length assertions use explicit midnight-to-midnight millis, so they are
 *   independent of the machine's wall clock.
 *
 * Conventions: [month] parameters are 0-based (java.util.Calendar).
 */
class DateUtilsDstTimezoneTest {

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    /** Run [block] with the JVM default timezone pinned to [tzId], then restore. */
    private fun withTz(tzId: String, block: () -> Unit) {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(tzId))
            block()
        } finally {
            TimeZone.setDefault(original)
        }
    }

    /** Local midnight Calendar for a fixed date in the CURRENT default timezone. */
    private fun cal(y: Int, month: Int, d: Int, hour: Int = 0, minute: Int = 0): Calendar =
        Calendar.getInstance().apply {
            clear()
            set(y, month, d, hour, minute, 0)
        }

    /** Local midnight millis for a fixed date in the CURRENT default timezone. */
    private fun midnight(y: Int, month: Int, d: Int): Long = cal(y, month, d).timeInMillis

    /** Length of the calendar day containing [millis], in milliseconds. */
    private fun dayLengthMillis(dayMillis: Long): Long {
        val start = DateUtils.startOfDay(dayMillis)
        return DateUtils.startOfDay(DateUtils.shiftDays(start, 1)) - start
    }

    private val H24 = 24L * 60 * 60 * 1000
    private val H23 = 23L * 60 * 60 * 1000
    private val H25 = 25L * 60 * 60 * 1000

    /**
     * Scan [days] consecutive days starting at [from] (local midnight) and
     * classify each by length. Returns (springForwardDays23h, fallBackDays25h).
     * Asserts both kinds are present so the callers can rely on real DST days.
     */
    private fun findTransitionDays(from: Long, days: Int): Pair<Long, Long> {
        var spring = 0L
        var fall = 0L
        var day = DateUtils.startOfDay(from)
        repeat(days) {
            when (dayLengthMillis(day)) {
                H23 -> if (spring == 0L) spring = day
                H25 -> if (fall == 0L) fall = day
                H24 -> { /* normal day */ }
                else -> throw AssertionError(
                    "unexpected day length ${dayLengthMillis(day)} for $day"
                )
            }
            day = DateUtils.startOfDay(DateUtils.shiftDays(day, 1))
        }
        assertTrue("no 23h (spring-forward) day found in scanned window", spring != 0L)
        assertTrue("no 25h (fall-back) day found in scanned window", fall != 0L)
        return spring to fall
    }

    /** First 23h/25h day pair within [days] days from today, in the current default TZ. */
    private fun transitionsNearToday(days: Int = 400): Pair<Long, Long> =
        findTransitionDays(DateUtils.startOfDay(System.currentTimeMillis()), days)

    /** Assert [millis] is exactly local [hour]:00.000 on the calendar day of [expectedDay]. */
    private fun assertAtHour(millis: Long, expectedDay: Long, hour: Int) {
        val c = Calendar.getInstance().apply { timeInMillis = millis }
        assertEquals("expected day", DateUtils.startOfDay(expectedDay), DateUtils.startOfDay(millis))
        assertEquals("hour", hour, c.get(Calendar.HOUR_OF_DAY))
        assertEquals("minute", 0, c.get(Calendar.MINUTE))
        assertEquals("second", 0, c.get(Calendar.SECOND))
        assertEquals("millisecond", 0, c.get(Calendar.MILLISECOND))
    }

    // ------------------------------------------------------------------
    // 1. startOfDay on DST transition days
    // ------------------------------------------------------------------

    @Test
    fun `startOfDay normalizes every existing wall-clock time on a spring-forward day`() {
        withTz("Europe/Prague") {
            val (spring, _) = transitionsNearToday()
            // Hours 0 and 1 exist on the EU spring-forward day (jump is 02:00 -> 03:00).
            for (hour in listOf(0, 1, 12, 23)) {
                val t = cal(
                    Calendar.getInstance().apply { timeInMillis = spring }.get(Calendar.YEAR),
                    Calendar.getInstance().apply { timeInMillis = spring }.get(Calendar.MONTH),
                    Calendar.getInstance().apply { timeInMillis = spring }.get(Calendar.DAY_OF_MONTH),
                    hour
                ).timeInMillis
                assertEquals("hour $hour", spring, DateUtils.startOfDay(t))
            }
            assertEquals("day is 23h long", H23, dayLengthMillis(spring))
        }
    }

    @Test
    fun `startOfDay normalizes every existing wall-clock time on a fall-back day`() {
        withTz("Europe/Prague") {
            val (_, fall) = transitionsNearToday()
            val c = Calendar.getInstance().apply { timeInMillis = fall }
            // On the EU fall-back day (jump 03:00 -> 02:00) hours 0, 1, 12, 23 exist
            // unambiguously; hour 2 occurs twice, so it is intentionally not asserted.
            for (hour in listOf(0, 1, 12, 23)) {
                val t = cal(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH), hour).timeInMillis
                assertEquals("hour $hour", fall, DateUtils.startOfDay(t))
            }
            assertEquals("day is 25h long", H25, dayLengthMillis(fall))
        }
    }

    // ------------------------------------------------------------------
    // 2. daysBetween across DST boundaries
    // ------------------------------------------------------------------

    @Test
    fun `daysBetween counts calendar days across a 23h spring-forward day`() {
        withTz("Europe/Prague") {
            val (spring, _) = transitionsNearToday()
            assertEquals(1L, DateUtils.daysBetween(spring, DateUtils.shiftDays(spring, 1)))
            assertEquals(1L, DateUtils.daysBetween(DateUtils.shiftDays(spring, -1), spring))
            assertEquals(2L, DateUtils.daysBetween(DateUtils.shiftDays(spring, -1), DateUtils.shiftDays(spring, 1)))
            // Same day, different times: 0 days even though the day is short.
            val c = Calendar.getInstance().apply { timeInMillis = spring }
            val noon = cal(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH), 12).timeInMillis
            assertEquals(0L, DateUtils.daysBetween(spring, noon))
            assertEquals(0L, DateUtils.daysBetween(noon, spring))
        }
    }

    @Test
    fun `daysBetween counts calendar days across a 25h fall-back day`() {
        withTz("Europe/Prague") {
            val (_, fall) = transitionsNearToday()
            assertEquals(1L, DateUtils.daysBetween(fall, DateUtils.shiftDays(fall, 1)))
            assertEquals(1L, DateUtils.daysBetween(DateUtils.shiftDays(fall, -1), fall))
            assertEquals(2L, DateUtils.daysBetween(DateUtils.shiftDays(fall, -1), DateUtils.shiftDays(fall, 1)))
        }
    }

    @Test
    fun `daysBetween is symmetric and negative in the backward direction`() {
        withTz("Europe/Prague") {
            val (spring, fall) = transitionsNearToday()
            val dayAfter = DateUtils.shiftDays(spring, 1)
            assertEquals(1L, DateUtils.daysBetween(spring, dayAfter))
            assertEquals(-1L, DateUtils.daysBetween(dayAfter, spring))
            // A window spanning BOTH transitions is still an exact day count.
            assertEquals(
                DateUtils.daysBetween(fall, DateUtils.shiftDays(fall, 10)),
                10L
            )
        }
    }

    // ------------------------------------------------------------------
    // 3. shiftDays across DST boundaries
    // ------------------------------------------------------------------

    @Test
    fun `shiftDays lands on local midnight across a spring-forward day`() {
        withTz("Europe/Prague") {
            val (spring, _) = transitionsNearToday()
            val next = DateUtils.shiftDays(spring, 1)
            assertEquals(DateUtils.startOfDay(next), next) // result is local midnight
            val c = Calendar.getInstance().apply { timeInMillis = next }
            assertEquals(0, c.get(Calendar.HOUR_OF_DAY))
            // Shifting from a non-midnight input also normalizes to midnight.
            val lateEvening = cal(
                c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH) - 1, 23, 30
            ).timeInMillis
            val shifted = DateUtils.shiftDays(lateEvening, 1)
            assertEquals(DateUtils.startOfDay(shifted), shifted)
        }
    }

    @Test
    fun `shiftDays lands on local midnight across a fall-back day`() {
        withTz("Europe/Prague") {
            val (_, fall) = transitionsNearToday()
            val prev = DateUtils.shiftDays(fall, -1)
            assertEquals(DateUtils.startOfDay(prev), prev)
            val next = DateUtils.shiftDays(fall, 1)
            assertEquals(DateUtils.startOfDay(next), next)
        }
    }

    @Test
    fun `shiftDays handles month and year boundaries together with DST`() {
        withTz("Europe/Prague") {
            // Year boundary: 31.12 -> 01.01 and back.
            val newYearEve = midnight(2026, Calendar.DECEMBER, 31)
            val newYear = DateUtils.shiftDays(newYearEve, 1)
            val ny = Calendar.getInstance().apply { timeInMillis = newYear }
            assertEquals(2027, ny.get(Calendar.YEAR))
            assertEquals(Calendar.JANUARY, ny.get(Calendar.MONTH))
            assertEquals(1, ny.get(Calendar.DAY_OF_MONTH))
            assertEquals(0, ny.get(Calendar.HOUR_OF_DAY))

            // Month boundary inside a DST-rich period: 28.03 -> 29.03 (2026 EU
            // spring-forward day is 29.03, but the assertion only relies on
            // midnight normalization, not on the exact transition date).
            val mar28 = midnight(2026, Calendar.MARCH, 28)
            val mar29 = DateUtils.shiftDays(mar28, 1)
            val m = Calendar.getInstance().apply { timeInMillis = mar29 }
            assertEquals(29, m.get(Calendar.DAY_OF_MONTH))
            assertEquals(0, m.get(Calendar.HOUR_OF_DAY))

            // Leap day: 28.02.2024 + 1 = 29.02.2024, +2 = 01.03.2024.
            val feb28 = midnight(2024, Calendar.FEBRUARY, 28)
            val feb29 = DateUtils.shiftDays(feb28, 1)
            val f = Calendar.getInstance().apply { timeInMillis = feb29 }
            assertEquals(29, f.get(Calendar.DAY_OF_MONTH))
            val mar1 = DateUtils.shiftDays(feb29, 1)
            val mm = Calendar.getInstance().apply { timeInMillis = mar1 }
            assertEquals(Calendar.MARCH, mm.get(Calendar.MONTH))
            assertEquals(1, mm.get(Calendar.DAY_OF_MONTH))
        }
    }

    // ------------------------------------------------------------------
    // 4. Southern-hemisphere DST (opposite calendar dates)
    // ------------------------------------------------------------------

    @Test
    fun `southern hemisphere DST days behave identically under shiftDays and daysBetween`() {
        withTz("Australia/Sydney") {
            val (spring, fall) = transitionsNearToday()
            // Both transition kinds exist in the scanned window regardless of
            // which calendar dates they fall on in the southern hemisphere.
            assertEquals(H23, dayLengthMillis(spring))
            assertEquals(H25, dayLengthMillis(fall))
            assertEquals(1L, DateUtils.daysBetween(spring, DateUtils.shiftDays(spring, 1)))
            assertEquals(1L, DateUtils.daysBetween(fall, DateUtils.shiftDays(fall, 1)))
            assertEquals(DateUtils.startOfDay(DateUtils.shiftDays(spring, 1)), DateUtils.shiftDays(spring, 1))
            assertEquals(DateUtils.startOfDay(DateUtils.shiftDays(fall, -1)), DateUtils.shiftDays(fall, -1))
        }
    }

    // ------------------------------------------------------------------
    // 5. Timezone changes between calls (device travel scenario)
    // ------------------------------------------------------------------

    @Test
    fun `startOfDay follows the CURRENT default timezone after a change`() {
        // One instant, two device timezones: the normalized midnight differs by
        // a full calendar day because the instant falls on different local days.
        val instant = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.JUNE, 15, 23, 30, 0)
        }.timeInMillis // 2026-06-15T23:30:00Z

        withTz("Europe/Prague") {
            // CEST = UTC+2 in June -> local 2026-06-16 01:30
            val prague = DateUtils.startOfDay(instant)
            val pc = Calendar.getInstance().apply { timeInMillis = prague }
            assertEquals(16, pc.get(Calendar.DAY_OF_MONTH))
            assertEquals(Calendar.JUNE, pc.get(Calendar.MONTH))
            assertEquals(0, pc.get(Calendar.HOUR_OF_DAY))
        }
        withTz("Pacific/Honolulu") {
            // HST = UTC-10 (no DST) -> local 2026-06-15 13:30
            val honolulu = DateUtils.startOfDay(instant)
            val hc = Calendar.getInstance().apply { timeInMillis = honolulu }
            assertEquals(15, hc.get(Calendar.DAY_OF_MONTH))
            assertEquals(Calendar.JUNE, hc.get(Calendar.MONTH))
            assertEquals(0, hc.get(Calendar.HOUR_OF_DAY))
        }
    }

    @Test
    fun `half-hour-offset timezone normalizes midnight correctly`() {
        withTz("Asia/Kolkata") {
            // IST = UTC+5:30, no DST. Midnight must still be exact local 00:00.
            val morning = cal(2026, Calendar.MARCH, 10, 6, 30).timeInMillis
            val sod = DateUtils.startOfDay(morning)
            val c = Calendar.getInstance().apply { timeInMillis = sod }
            assertEquals(0, c.get(Calendar.HOUR_OF_DAY))
            assertEquals(0, c.get(Calendar.MINUTE))
            assertEquals(10, c.get(Calendar.DAY_OF_MONTH))
            assertEquals(1L, DateUtils.daysBetween(sod, DateUtils.shiftDays(sod, 1)))
        }
    }

    // ------------------------------------------------------------------
    // 6. daysUntil and contract-param helpers around transitions
    // ------------------------------------------------------------------

    @Test
    fun `daysUntil is relative to today and unaffected by time of day`() {
        val today = DateUtils.startOfDay(System.currentTimeMillis())
        assertEquals(0, DateUtils.daysUntil(today))
        assertEquals(1, DateUtils.daysUntil(DateUtils.shiftDays(today, 1)))
        assertEquals(-1, DateUtils.daysUntil(DateUtils.shiftDays(today, -1)))
        // Late evening today still counts as 0 days.
        val lateTonight = cal(
            Calendar.getInstance().apply { timeInMillis = today }.get(Calendar.YEAR),
            Calendar.getInstance().apply { timeInMillis = today }.get(Calendar.MONTH),
            Calendar.getInstance().apply { timeInMillis = today }.get(Calendar.DAY_OF_MONTH),
            23, 59
        ).timeInMillis
        // daysUntil normalizes both ends to start-of-day, so the result is 0
        // regardless of the time of day.
        assertEquals(0, DateUtils.daysUntil(lateTonight))
    }

    @Test
    fun `endDateToContractParams and contractParamsToEndDate stay DST-safe`() {
        withTz("Europe/Prague") {
            val (spring, fall) = transitionsNearToday()

            // DAYS span that starts on the 23h day: 3 calendar days, inclusive
            // convention -> daysBetween(start, end) = 2 -> DAYS 2.
            val end = DateUtils.shiftDays(spring, 2)
            val params = DateUtils.endDateToContractParams(spring, end)
            assertEquals(ContractDurationType.DAYS, params.first.first)
            assertEquals(2, params.first.second)
            assertEquals(end, params.second)

            // MONTHS span starting the day before the fall-back day: Calendar.add
            // must land on local midnight of the target day, preserving the
            // day-of-month (clamped only when the target month is shorter).
            val start = DateUtils.shiftDays(fall, -1)
            val startCal = Calendar.getInstance().apply { timeInMillis = start }
            val monthEnd = DateUtils.contractParamsToEndDate(
                start, ContractDurationType.MONTHS, 1, null
            )
            assertEquals(DateUtils.startOfDay(monthEnd), monthEnd)
            val mc = Calendar.getInstance().apply { timeInMillis = monthEnd }
            assertEquals(
                "next calendar month",
                (startCal.get(Calendar.MONTH) + 1) % 12,
                mc.get(Calendar.MONTH)
            )
            assertEquals(
                "day-of-month preserved or clamped to target month length",
                minOf(startCal.get(Calendar.DAY_OF_MONTH), mc.getActualMaximum(Calendar.DAY_OF_MONTH)),
                mc.get(Calendar.DAY_OF_MONTH)
            )

            // Round-trip: contract params derived from (start, end) reproduce end.
            val roundTrip = DateUtils.contractParamsToEndDate(
                spring, params.first.first, params.first.second, params.second
            )
            assertEquals(end, roundTrip)
        }
    }
}