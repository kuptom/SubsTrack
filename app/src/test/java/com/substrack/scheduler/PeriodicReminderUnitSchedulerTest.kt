package com.substrack.scheduler

import com.substrack.data.ContractDurationType
import com.substrack.data.ReminderIntervalUnit
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionStatus
import com.substrack.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * Unit tests for the generalized periodic path of
 * [ReminderScheduler.getReminderTriggerMillis]:
 *  - every [ReminderIntervalUnit] (DAYS/WEEKS/MONTHS/YEARS) produces the
 *    anniversary-minus-lead trigger day at reminderTimeHour;
 *  - the INDEFINITE re-arm contract: when the trigger moment has already
 *    passed (alarm fired), the scheduler advances by WHOLE interval periods
 *    and returns a trigger STRICTLY in the future (no alarm loop);
 *  - dismissal semantics are unit-independent: a dismissal suppresses only
 *    when it extends STRICTLY PAST today's reminder moment (equality is the
 *    snooze-day case and must NOT suppress).
 *
 * Determinism rule (same as PeriodicReminderSchedulerTest): fixtures use
 * either a trigger day clearly in the future, or hour = 0 so "today 00:00"
 * is always <= now.
 *
 * Plain JVM tests, no Robolectric.
 */
class PeriodicReminderUnitSchedulerTest {

    private val DAY_MS = 86_400_000L

    private fun todayStart(): Long = DateUtils.startOfDay(System.currentTimeMillis())

    private fun dayFromToday(days: Int): Long = DateUtils.shiftDays(todayStart(), days)

    private fun atHour(dayMillis: Long, hour: Int): Long =
        Calendar.getInstance().apply {
            timeInMillis = DateUtils.startOfDay(dayMillis)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun periodic(
        startDate: Long,
        value: Int?,
        unit: ReminderIntervalUnit = ReminderIntervalUnit.MONTHS,
        daysBefore: Int = 14,
        hour: Int = 12,
        enabled: Boolean = true,
        dismissedUntil: Long? = null
    ): Subscription = Subscription(
        id = 1L,
        name = "unit-scheduler-test",
        status = SubscriptionStatus.ACTIVE,
        contractDurationType = ContractDurationType.INDEFINITE,
        startDate = startDate,
        remindersEnabled = enabled,
        reminderDaysBefore = daysBefore,
        reminderTimeHour = hour,
        reminderIntervalValue = value,
        reminderIntervalUnit = unit,
        dismissedUntil = dismissedUntil
    )

    // ==================== happy path per unit ====================

    @Test
    fun `WEEKS unit future trigger is anniversary minus lead at reminder hour`() {
        val startDate = dayFromToday(40)
        val s = periodic(startDate, value = 2, unit = ReminderIntervalUnit.WEEKS, daysBefore = 7, hour = 12)
        val expectedDay = DateUtils.shiftDays(DateUtils.startOfDay(startDate), -7)
        assertEquals(atHour(expectedDay, 12), ReminderScheduler.getReminderTriggerMillis(s))
    }

    @Test
    fun `DAYS unit future trigger is anniversary minus lead at reminder hour`() {
        val startDate = dayFromToday(40)
        val s = periodic(startDate, value = 30, unit = ReminderIntervalUnit.DAYS, daysBefore = 5, hour = 9)
        val expectedDay = DateUtils.shiftDays(DateUtils.startOfDay(startDate), -5)
        assertEquals(atHour(expectedDay, 9), ReminderScheduler.getReminderTriggerMillis(s))
    }

    @Test
    fun `MONTHS unit future trigger matches legacy months behavior`() {
        val startDate = dayFromToday(40)
        val s = periodic(startDate, value = 3, unit = ReminderIntervalUnit.MONTHS, daysBefore = 14, hour = 12)
        val expectedDay = DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14)
        assertEquals(atHour(expectedDay, 12), ReminderScheduler.getReminderTriggerMillis(s))
    }

    @Test
    fun `YEARS unit future trigger is exact`() {
        val startDate = dayFromToday(365)
        val s = periodic(startDate, value = 1, unit = ReminderIntervalUnit.YEARS, daysBefore = 14, hour = 12)
        val expectedDay = DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14)
        assertEquals(atHour(expectedDay, 12), ReminderScheduler.getReminderTriggerMillis(s))
    }

    // ==================== re-arm: strictly future, no alarm loop ====================

    @Test
    fun `DAYS re-arm advances whole day periods until strictly future`() {
        // Trigger day is TODAY at 00:00 (hour 0 => always already passed).
        // Scheduler must advance by whole 30-day periods.
        val daysBefore = 14
        val startDate = dayFromToday(daysBefore)
        val s = periodic(startDate, value = 30, unit = ReminderIntervalUnit.DAYS, daysBefore = daysBefore, hour = 0)

        val trigger = ReminderScheduler.getReminderTriggerMillis(s)
        assertTrue("re-arm trigger must exist", trigger != null)
        assertTrue("re-arm trigger must be strictly in the future", trigger!! > System.currentTimeMillis())

        // triggerDay = startOfDay(startDate) − 14 = today; +30 days => today+30.
        val triggerDay = DateUtils.shiftDays(DateUtils.startOfDay(startDate), -daysBefore)
        assertEquals(atHour(DateUtils.shiftDays(triggerDay, 30), 0), trigger)
    }

    @Test
    fun `WEEKS re-arm advances by 7x value days until strictly future`() {
        val daysBefore = 7
        val startDate = dayFromToday(daysBefore) // raw trigger day = today, hour 0
        val s = periodic(startDate, value = 2, unit = ReminderIntervalUnit.WEEKS, daysBefore = daysBefore, hour = 0)

        val trigger = ReminderScheduler.getReminderTriggerMillis(s)
        assertTrue("re-arm trigger must be strictly in the future", trigger!! > System.currentTimeMillis())
        // Next period = trigger day + 14 days (2 WEEKS).
        val triggerDay = DateUtils.shiftDays(DateUtils.startOfDay(startDate), -daysBefore)
        assertEquals(atHour(DateUtils.shiftDays(triggerDay, 14), 0), trigger)
    }

    @Test
    fun `YEARS re-arm advances by whole years until strictly future`() {
        val daysBefore = 7
        val startDate = dayFromToday(daysBefore) // raw trigger day = today, hour 0
        val s = periodic(startDate, value = 1, unit = ReminderIntervalUnit.YEARS, daysBefore = daysBefore, hour = 0)

        val trigger = ReminderScheduler.getReminderTriggerMillis(s)
        assertTrue("re-arm trigger must be strictly in the future", trigger!! > System.currentTimeMillis())

        // Next period = trigger day + 1 YEAR (Calendar arithmetic — leap-aware).
        val triggerDay = DateUtils.shiftDays(DateUtils.startOfDay(startDate), -daysBefore)
        val nextYearDay = Calendar.getInstance().apply {
            timeInMillis = triggerDay
            add(Calendar.YEAR, 1)
        }.timeInMillis
        assertEquals(atHour(nextYearDay, 0), trigger)
        assertTrue(trigger > todayStart())
    }

    @Test
    fun `MONTHS re-arm advances repeatedly across several elapsed periods`() {
        // startDate far enough in the past that MULTIPLE periods have elapsed.
        val daysBefore = 7
        val startDate = dayFromToday(-800)
        val s = periodic(startDate, value = 1, unit = ReminderIntervalUnit.MONTHS, daysBefore = daysBefore, hour = 0)

        val trigger = ReminderScheduler.getReminderTriggerMillis(s)
        assertTrue("re-arm trigger must be strictly in the future", trigger!! > System.currentTimeMillis())
        assertTrue(trigger >= todayStart())
        // Independently computed: smallest k >= 0 with
        // shiftDays(anniversary(startDate, k, 1 MONTH), -daysBefore) >= today.
        var k = 0
        while (true) {
            val cal = Calendar.getInstance().apply { timeInMillis = DateUtils.startOfDay(startDate) }
            repeat(k) { cal.add(Calendar.MONTH, 1) }
            val day = DateUtils.shiftDays(cal.timeInMillis, -daysBefore)
            if (day >= todayStart()) {
                assertEquals(atHour(day, 0), trigger)
                break
            }
            k++
        }
    }

    // ==================== dismissal semantics (unit-independent) ====================

    @Test
    fun `dismissal past today reminder moment suppresses for every unit`() {
        for (unit in ReminderIntervalUnit.entries) {
            val startDate = dayFromToday(40)
            val s = periodic(startDate, value = 3, unit = unit, daysBefore = 14, hour = 12, dismissedUntil = todayStart() + DAY_MS)
            assertNull("unit=$unit: dismissal a day out must suppress", ReminderScheduler.getReminderTriggerMillis(s))
        }
    }

    @Test
    fun `dismissal exactly at today reminder moment does NOT suppress (snooze-day case)`() {
        for (unit in ReminderIntervalUnit.entries) {
            val startDate = dayFromToday(40)
            val todayReminderTime = atHour(todayStart(), 12)
            val s = periodic(startDate, value = 3, unit = unit, daysBefore = 14, hour = 12, dismissedUntil = todayReminderTime)
            val expectedDay = DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14)
            assertEquals("unit=$unit", atHour(expectedDay, 12), ReminderScheduler.getReminderTriggerMillis(s))
        }
    }

    @Test
    fun `dismissal in the past does not suppress`() {
        for (unit in ReminderIntervalUnit.entries) {
            val startDate = dayFromToday(40)
            val s = periodic(startDate, value = 3, unit = unit, daysBefore = 14, hour = 12, dismissedUntil = todayStart() - DAY_MS)
            val expectedDay = DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14)
            assertEquals("unit=$unit", atHour(expectedDay, 12), ReminderScheduler.getReminderTriggerMillis(s))
        }
    }

    // ==================== gate / null cases ====================

    @Test
    fun `null value returns null for every unit (legacy INDEFINITE behavior)`() {
        for (unit in ReminderIntervalUnit.entries) {
            assertNull("unit=$unit", ReminderScheduler.getReminderTriggerMillis(periodic(dayFromToday(40), value = null, unit = unit)))
        }
    }

    @Test
    fun `zero and negative values return null for every unit`() {
        for (unit in ReminderIntervalUnit.entries) {
            assertNull(ReminderScheduler.getReminderTriggerMillis(periodic(dayFromToday(40), value = 0, unit = unit)))
            assertNull(ReminderScheduler.getReminderTriggerMillis(periodic(dayFromToday(40), value = -5, unit = unit)))
        }
    }

    @Test
    fun `non-positive reminderDaysBefore returns null on the periodic path`() {
        for (unit in ReminderIntervalUnit.entries) {
            assertNull(ReminderScheduler.getReminderTriggerMillis(periodic(dayFromToday(40), value = 3, unit = unit, daysBefore = 0)))
            assertNull(ReminderScheduler.getReminderTriggerMillis(periodic(dayFromToday(40), value = 3, unit = unit, daysBefore = -5)))
        }
    }

    @Test
    fun `disabled reminders return null for every unit`() {
        for (unit in ReminderIntervalUnit.entries) {
            assertNull(ReminderScheduler.getReminderTriggerMillis(periodic(dayFromToday(40), value = 3, unit = unit, enabled = false)))
        }
    }

    @Test
    fun `non-INDEFINITE contract with interval set stays on the legacy path`() {
        val endDate = dayFromToday(40)
        val s = Subscription(
            id = 2L,
            name = "specific-date",
            status = SubscriptionStatus.ACTIVE,
            contractDurationType = ContractDurationType.SPECIFIC_DATE,
            contractEndDate = endDate,
            startDate = dayFromToday(-90),
            reminderDaysBefore = 14,
            reminderTimeHour = 12,
            reminderIntervalValue = 3,
            reminderIntervalUnit = ReminderIntervalUnit.WEEKS
        )
        val expectedDay = DateUtils.shiftDays(DateUtils.startOfDay(endDate), -14)
        assertEquals(atHour(expectedDay, 12), ReminderScheduler.getReminderTriggerMillis(s))
    }
}