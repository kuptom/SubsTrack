package com.substrack.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * Tests for [DateUtils.toUtcMillis] — converts a local timestamp to the
 * UTC-midnight millis representing the same calendar day (used to initialize
 * the Compose DatePicker, which expects UTC millis).
 *
 * Conventions (mirroring ContractDateRoundTripTest):
 * - Fixed dates are built with an explicit Calendar; assertions read the result
 *   with a Calendar pinned to an explicit TimeZone, so they are independent of
 *   the machine's default timezone (except the DST test, which temporarily
 *   pins the default TZ to Europe/Prague and restores it afterwards).
 * - [month] parameters are 1-based.
 */
class DateUtilsToUtcMillisTest {

    /** Local-midnight timestamp for a fixed calendar date in the DEFAULT timezone. */
    private fun localMidnight(year: Int, month: Int, day: Int): Long {
        return Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day)
        }.timeInMillis
    }

    /** Local timestamp for a fixed calendar date + time-of-day in the DEFAULT timezone. */
    private fun localTime(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day, hour, minute, 0)
        }.timeInMillis
    }

    /** Read a timestamp as (year, 0-based month, day-of-month, hour, minute, second, millis) in the UTC timezone. */
    private fun utcFields(millis: Long): List<Int> {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }
        return listOf(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH),
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            cal.get(Calendar.SECOND),
            cal.get(Calendar.MILLISECOND)
        )
    }

    // ------------------------------------------------------------------
    // 1. Local midnight -> UTC midnight of the same calendar day
    // ------------------------------------------------------------------

    @Test
    fun localMidnightMapsToUtcMidnightSameDay() {
        val local = localMidnight(2026, 12, 6) // 06.12.2026 00:00 local

        val utc = DateUtils.toUtcMillis(local)

        val fields = utcFields(utc)
        assertEquals("year", 2026, fields[0])
        assertEquals("month (0-based)", Calendar.DECEMBER, fields[1])
        assertEquals("day-of-month", 6, fields[2])
        assertEquals("hour must be 0 in UTC", 0, fields[3])
        assertEquals("minute must be 0 in UTC", 0, fields[4])
        assertEquals("second must be 0 in UTC", 0, fields[5])
        assertEquals("millis must be 0 in UTC", 0, fields[6])
    }

    @Test
    fun localMidnightAcrossYearBoundary() {
        // 31.12.2026 local midnight — exercises year rollover in both zones.
        val local = localMidnight(2026, 12, 31)

        val fields = utcFields(DateUtils.toUtcMillis(local))
        assertEquals(2026, fields[0])
        assertEquals(Calendar.DECEMBER, fields[1])
        assertEquals(31, fields[2])
        assertEquals(0, fields[3])
    }

    // ------------------------------------------------------------------
    // 2. Non-zero time-of-day -> same calendar day preserved
    // ------------------------------------------------------------------

    @Test
    fun afternoonTimestampPreservesCalendarDay() {
        val local = localTime(2026, 3, 15, 14, 35) // 15.03.2026 14:35 local

        val fields = utcFields(DateUtils.toUtcMillis(local))
        assertEquals("year", 2026, fields[0])
        assertEquals("month (0-based)", Calendar.MARCH, fields[1])
        assertEquals("day-of-month", 15, fields[2])
        assertEquals("result must be UTC midnight", 0, fields[3])
        assertEquals(0, fields[4])
        assertEquals(0, fields[5])
        assertEquals(0, fields[6])
    }

    @Test
    fun lateEveningTimestampPreservesCalendarDay() {
        // 23:59 local — the hour closest to midnight; a buggy implementation
        // that rounds to the nearest day would shift this to the next day.
        val local = localTime(2026, 1, 10, 23, 59)

        val fields = utcFields(DateUtils.toUtcMillis(local))
        assertEquals(2026, fields[0])
        assertEquals(Calendar.JANUARY, fields[1])
        assertEquals(10, fields[2])
        assertEquals(0, fields[3])
    }

    // ------------------------------------------------------------------
    // 3. Round-trip: startOfDayFromUtc(toUtcMillis(local)) == startOfDay(local)
    // ------------------------------------------------------------------

    @Test
    fun roundTripWithStartOfDayFromUtc() {
        val dates = listOf(
            Triple(2026, 1, 1),   // year boundary
            Triple(2026, 2, 28),
            Triple(2026, 3, 29),  // EU DST spring-forward day (Prague)
            Triple(2026, 6, 15),
            Triple(2026, 10, 25), // EU DST fall-back day (Prague)
            Triple(2026, 12, 31)
        )

        for ((y, m, d) in dates) {
            // midnight input
            val midnight = localMidnight(y, m, d)
            assertEquals(
                "round-trip for local midnight $d.$m.$y",
                DateUtils.startOfDay(midnight),
                DateUtils.startOfDayFromUtc(DateUtils.toUtcMillis(midnight))
            )

            // mid-day input
            val midday = localTime(y, m, d, 13, 47)
            assertEquals(
                "round-trip for 13:47 on $d.$m.$y",
                DateUtils.startOfDay(midday),
                DateUtils.startOfDayFromUtc(DateUtils.toUtcMillis(midday))
            )
        }
    }

    // ------------------------------------------------------------------
    // 4. DST transition (Europe/Prague) — pinned default TZ, restored after
    // ------------------------------------------------------------------

    /**
     * Runs [block] with the JVM default timezone temporarily set to
     * Europe/Prague, then restores the previous default. This makes the DST
     * assertions deterministic regardless of the machine's timezone; the
     * restore in [finally] keeps other tests unaffected.
     */
    private fun withEuropePragueDefault(block: () -> Unit) {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Prague"))
            block()
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun dstSpringForwardDayPreservesCalendarDay() {
        withEuropePragueDefault {
            // EU DST starts last Sunday of March: 29.03.2026, 02:00 -> 03:00 local.
            // Midnight and 01:xx exist on that day; the offset changes mid-day.
            val midnight = localMidnight(2026, 3, 29)
            val fieldsMidnight = utcFields(DateUtils.toUtcMillis(midnight))
            assertEquals(2026, fieldsMidnight[0])
            assertEquals(Calendar.MARCH, fieldsMidnight[1])
            assertEquals(29, fieldsMidnight[2])
            assertEquals(0, fieldsMidnight[3])

            val earlyMorning = localTime(2026, 3, 29, 1, 30) // before the jump
            val fieldsEarly = utcFields(DateUtils.toUtcMillis(earlyMorning))
            assertEquals(2026, fieldsEarly[0])
            assertEquals(Calendar.MARCH, fieldsEarly[1])
            assertEquals(29, fieldsEarly[2])
            assertEquals(0, fieldsEarly[3])

            // Round-trip must also hold on the DST day itself.
            assertEquals(
                DateUtils.startOfDay(earlyMorning),
                DateUtils.startOfDayFromUtc(DateUtils.toUtcMillis(earlyMorning))
            )
        }
    }

    @Test
    fun dstFallBackDayPreservesCalendarDay() {
        withEuropePragueDefault {
            // EU DST ends last Sunday of October: 25.10.2026, 03:00 -> 02:00 local.
            val lateEvening = localTime(2026, 10, 25, 23, 30)
            val fields = utcFields(DateUtils.toUtcMillis(lateEvening))
            assertEquals(2026, fields[0])
            assertEquals(Calendar.OCTOBER, fields[1])
            assertEquals(25, fields[2])
            assertEquals(0, fields[3])

            assertEquals(
                DateUtils.startOfDay(lateEvening),
                DateUtils.startOfDayFromUtc(DateUtils.toUtcMillis(lateEvening))
            )
        }
    }
}