package com.substrack.data

import com.substrack.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * Unit tests for the generalized periodic-reminder interval model
 * (reminderIntervalValue + reminderIntervalUnit):
 *
 *  - [ReminderIntervalUnit.addTo] calendar semantics per unit
 *    (DAYS = day add, WEEKS = value × 7 days, MONTHS = MONTH add,
 *    YEARS = YEAR add incl. leap-day normalization);
 *  - [Subscription.getPeriodicReminderTriggerDayMillis] for every unit,
 *    including the WEEKS = ×7-days contract and exact YEARS arithmetic;
 *  - re-arm invariants across a wide sweep (year boundaries, month-length
 *    edges, DST transitions): the result is always a local start-of-day and
 *    never before today.
 *
 * Plain JVM tests, no Robolectric. Fixtures are relative to
 * System.currentTimeMillis() (start-of-day aligned) so they never go stale.
 */
class ReminderIntervalUnitTest {

    private fun todayStart(): Long = DateUtils.startOfDay(System.currentTimeMillis())

    private fun dayFromToday(days: Int): Long = DateUtils.shiftDays(todayStart(), days)

    /** INDEFINITE subscription with the new value/unit pair. */
    private fun sub(
        startDate: Long,
        value: Int?,
        unit: ReminderIntervalUnit = ReminderIntervalUnit.MONTHS,
        daysBefore: Int = 14,
        enabled: Boolean = true
    ): Subscription = Subscription(
        id = 1L,
        name = "interval-unit-test",
        contractDurationType = ContractDurationType.INDEFINITE,
        startDate = startDate,
        remindersEnabled = enabled,
        reminderDaysBefore = daysBefore,
        reminderIntervalValue = value,
        reminderIntervalUnit = unit
    )

    /** Reference implementation: advance [anchor] by [k] × [value] periods of [unit]. */
    private fun anniversary(anchor: Long, k: Int, value: Int, unit: ReminderIntervalUnit): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = DateUtils.startOfDay(anchor) }
        repeat(k) { unit.addTo(cal, value) }
        return cal.timeInMillis
    }

    /** Smallest k >= 0 with trigger day (anniversary − daysBefore) >= today. */
    private fun firstFutureTriggerDay(anchor: Long, value: Int, unit: ReminderIntervalUnit, daysBefore: Int): Long {
        var k = 0
        while (DateUtils.shiftDays(anniversary(anchor, k, value, unit), -daysBefore) < todayStart()) k++
        return DateUtils.shiftDays(anniversary(anchor, k, value, unit), -daysBefore)
    }

    // ==================== ReminderIntervalUnit.addTo semantics ====================

    @Test
    fun `WEEKS addTo advances exactly value times 7 days`() {
        val base = todayStart()
        for (value in listOf(1, 2, 4, 52)) {
            val cal = Calendar.getInstance().apply { timeInMillis = base }
            ReminderIntervalUnit.WEEKS.addTo(cal, value)
            assertEquals(
                "WEEKS($value) must equal ${value * 7} days",
                DateUtils.shiftDays(base, value * 7), cal.timeInMillis
            )
        }
    }

    @Test
    fun `DAYS addTo advances exactly value days`() {
        val base = todayStart()
        val cal = Calendar.getInstance().apply { timeInMillis = base }
        ReminderIntervalUnit.DAYS.addTo(cal, 30)
        assertEquals(DateUtils.shiftDays(base, 30), cal.timeInMillis)
    }

    @Test
    fun `MONTHS addTo advances calendar months with month-length normalization`() {
        // Jan 31 + 1 month => Feb 28/29 (Calendar semantics), not a raw day count.
        val cal = Calendar.getInstance().apply {
            set(2024, Calendar.JANUARY, 31, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        ReminderIntervalUnit.MONTHS.addTo(cal, 1)
        assertEquals(Calendar.FEBRUARY, cal.get(Calendar.MONTH))
        assertEquals(29, cal.get(Calendar.DAY_OF_MONTH)) // 2024 is a leap year
    }

    @Test
    fun `YEARS addTo normalizes Feb 29 to Feb 28 on non-leap target year`() {
        val cal = Calendar.getInstance().apply {
            set(2024, Calendar.FEBRUARY, 29, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        ReminderIntervalUnit.YEARS.addTo(cal, 1)
        assertEquals(2025, cal.get(Calendar.YEAR))
        assertEquals(Calendar.FEBRUARY, cal.get(Calendar.MONTH))
        assertEquals(28, cal.get(Calendar.DAY_OF_MONTH))
    }

    // ==================== getPeriodicReminderTriggerDayMillis per unit ====================

    @Test
    fun `DAYS unit future anniversary is used as-is minus lead time`() {
        val startDate = dayFromToday(40)
        val s = sub(startDate, value = 10, unit = ReminderIntervalUnit.DAYS, daysBefore = 5)
        assertEquals(DateUtils.shiftDays(DateUtils.startOfDay(startDate), -5), s.getPeriodicReminderTriggerDayMillis())
    }

    @Test
    fun `DAYS unit re-arms by whole day periods until trigger is today or later`() {
        // startDate = today + 13, lead 14 => raw trigger day is yesterday.
        // Re-arm must advance by whole 10-day periods until trigger >= today.
        val startDate = dayFromToday(13)
        val s = sub(startDate, value = 10, unit = ReminderIntervalUnit.DAYS, daysBefore = 14)
        assertEquals(firstFutureTriggerDay(startDate, 10, ReminderIntervalUnit.DAYS, 14), s.getPeriodicReminderTriggerDayMillis())
        assertTrue(s.getPeriodicReminderTriggerDayMillis()!! >= todayStart())
    }

    @Test
    fun `WEEKS unit trigger is anniversary minus lead with WEEKS equal to 7x days`() {
        // 2 WEEKS interval, 7-day lead, future anchor: first anniversary already
        // ahead, so the trigger is simply startOfDay(startDate) − 7.
        val startDate = dayFromToday(40)
        val s = sub(startDate, value = 2, unit = ReminderIntervalUnit.WEEKS, daysBefore = 7)
        assertEquals(DateUtils.shiftDays(DateUtils.startOfDay(startDate), -7), s.getPeriodicReminderTriggerDayMillis())
    }

    @Test
    fun `WEEKS unit re-arms in exact 7-day steps (14-day periods for value 2)`() {
        // startDate 30 days ago, 2-week interval, 7-day lead: anniversaries are
        // start+14k days; trigger must land on the first one >= today.
        val startDate = dayFromToday(-30)
        val s = sub(startDate, value = 2, unit = ReminderIntervalUnit.WEEKS, daysBefore = 7)
        val expected = firstFutureTriggerDay(startDate, 2, ReminderIntervalUnit.WEEKS, 7)
        assertEquals(expected, s.getPeriodicReminderTriggerDayMillis())
        // The step between successive anniversaries is exactly 14 days.
        assertEquals(DateUtils.shiftDays(DateUtils.startOfDay(startDate), 14), anniversary(startDate, 1, 2, ReminderIntervalUnit.WEEKS))
    }

    @Test
    fun `MONTHS unit behaves like the legacy months interval`() {
        val startDate = dayFromToday(40)
        val s = sub(startDate, value = 3, unit = ReminderIntervalUnit.MONTHS, daysBefore = 14)
        assertEquals(DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14), s.getPeriodicReminderTriggerDayMillis())

        val past = sub(dayFromToday(-100), value = 3, unit = ReminderIntervalUnit.MONTHS, daysBefore = 14)
        assertEquals(firstFutureAnniversaryMonths(-100 + 0, 3, 14), past.getPeriodicReminderTriggerDayMillis())
    }

    @Test
    fun `YEARS unit future anniversary is exact minus lead time`() {
        // 1-year interval, 14-day lead, anchor 365 days out: no advancing.
        val startDate = dayFromToday(365)
        val s = sub(startDate, value = 1, unit = ReminderIntervalUnit.YEARS, daysBefore = 14)
        assertEquals(DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14), s.getPeriodicReminderTriggerDayMillis())
    }

    @Test
    fun `YEARS unit re-arms by whole years with leap-day normalization`() {
        // Anchor just over a year ago; the raw anniversary trigger is in the
        // past, so the next anniversary (Calendar YEAR add — leap-aware) must be
        // used. Compare against an independently computed YEAR-add anniversary.
        val startDate = dayFromToday(-400)
        val s = sub(startDate, value = 1, unit = ReminderIntervalUnit.YEARS, daysBefore = 14)
        val trigger = s.getPeriodicReminderTriggerDayMillis()!!
        assertTrue(trigger >= todayStart())
        assertEquals(DateUtils.startOfDay(trigger), trigger)
        // The trigger day must be exactly one YEAR-add anniversary minus 14 days.
        assertEquals(firstFutureTriggerDay(startDate, 1, ReminderIntervalUnit.YEARS, 14), trigger)
    }

    private fun firstFutureAnniversaryMonths(offset: Int, interval: Int, daysBefore: Int): Long {
        val startDate = dayFromToday(offset)
        var k = 0
        while (true) {
            val cal = Calendar.getInstance().apply { timeInMillis = DateUtils.startOfDay(startDate) }
            repeat(k) { cal.add(Calendar.MONTH, interval) }
            val trigger = DateUtils.shiftDays(cal.timeInMillis, -daysBefore)
            if (trigger >= todayStart()) return trigger
            k++
        }
    }

    // ==================== invariants across a unit/offset sweep ====================

    @Test
    fun `all units sweep - result is start-of-day normalized and never before today`() {
        val units = ReminderIntervalUnit.entries
        for (unit in units) {
            for (startOffset in -400..400 step 13) {
                for (value in listOf(1, 2, 3, 7, 12)) {
                    for (daysBefore in listOf(0, 1, 7, 14, 30)) {
                        val s = sub(dayFromToday(startOffset), value = value, unit = unit, daysBefore = daysBefore)
                        val trigger = s.getPeriodicReminderTriggerDayMillis()!!
                        assertEquals(
                            "unit=$unit offset=$startOffset value=$value daysBefore=$daysBefore: result must be start-of-day",
                            DateUtils.startOfDay(trigger), trigger
                        )
                        assertTrue(
                            "unit=$unit offset=$startOffset value=$value daysBefore=$daysBefore: result must be >= today",
                            trigger >= todayStart()
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `all units sweep - result matches independent anniversary arithmetic`() {
        val units = ReminderIntervalUnit.entries
        for (unit in units) {
            for (startOffset in -400..400 step 29) {
                for (value in listOf(1, 2, 3, 52)) {
                    for (daysBefore in listOf(0, 3, 7, 14)) {
                        val startDate = dayFromToday(startOffset)
                        val s = sub(startDate, value = value, unit = unit, daysBefore = daysBefore)
                        assertEquals(
                            "unit=$unit offset=$startOffset value=$value daysBefore=$daysBefore",
                            firstFutureTriggerDay(startDate, value, unit, daysBefore),
                            s.getPeriodicReminderTriggerDayMillis()
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `startDate with arbitrary time-of-day is normalized for every unit`() {
        for (unit in ReminderIntervalUnit.entries) {
            val startDate = dayFromToday(40) + 17L * 3_600_000L + 43L * 60_000L
            val s = sub(startDate, value = 2, unit = unit, daysBefore = 14)
            assertNotNull(s.getPeriodicReminderTriggerDayMillis())
            assertEquals(DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14), s.getPeriodicReminderTriggerDayMillis())
        }
    }

    // ==================== gate cases (unchanged semantics, new fields) ====================

    @Test
    fun `null value returns null regardless of unit`() {
        for (unit in ReminderIntervalUnit.entries) {
            assertNull(sub(dayFromToday(40), value = null, unit = unit).getPeriodicReminderTriggerDayMillis())
        }
    }

    @Test
    fun `zero and negative values return null regardless of unit`() {
        for (unit in ReminderIntervalUnit.entries) {
            assertNull(sub(dayFromToday(40), value = 0, unit = unit).getPeriodicReminderTriggerDayMillis())
            assertNull(sub(dayFromToday(40), value = -3, unit = unit).getPeriodicReminderTriggerDayMillis())
        }
    }

    @Test
    fun `disabled reminders return null regardless of unit`() {
        for (unit in ReminderIntervalUnit.entries) {
            assertNull(sub(dayFromToday(40), value = 3, unit = unit, enabled = false).getPeriodicReminderTriggerDayMillis())
        }
    }

    @Test
    fun `non-INDEFINITE contracts return null even with interval set`() {
        val days = Subscription(
            contractDurationType = ContractDurationType.DAYS,
            contractDurationValue = 30,
            startDate = todayStart(),
            reminderIntervalValue = 3,
            reminderIntervalUnit = ReminderIntervalUnit.DAYS
        )
        assertNull(days.getPeriodicReminderTriggerDayMillis())
    }
}