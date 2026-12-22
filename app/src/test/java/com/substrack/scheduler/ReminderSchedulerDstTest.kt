package com.substrack.scheduler

import com.substrack.data.ContractDurationType
import com.substrack.data.ReminderIntervalUnit
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionStatus
import com.substrack.data.getReminderTriggerDayMillis
import com.substrack.data.getPeriodicReminderTriggerDayMillis
import com.substrack.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * DST and timezone tests for [ReminderScheduler.getReminderTriggerMillis] and
 * the trigger-day helpers in Subscription.kt.
 *
 * Determinism strategy:
 * - The JVM default timezone is pinned per test and restored afterwards.
 * - DST transition days (23 h = spring forward, 25 h = fall back) are found by
 *   scanning real day lengths from TODAY onward, so the fixtures always land on
 *   genuine transition days that are strictly in the FUTURE. That keeps the
 *   "trigger already passed" branch of [ReminderScheduler.getReminderTriggerMillis]
 *   from interfering, no matter when the suite runs.
 * - EU zones jump 02:00 -> 03:00 (spring) / 03:00 -> 02:00 (fall); Sydney does
 *   the same on opposite calendar dates. Hour 2 is intentionally never used —
 *   it is the ambiguous/gap hour in both models.
 */
class ReminderSchedulerDstTest {

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private fun withTz(tzId: String, block: () -> Unit) {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(tzId))
            block()
        } finally {
            TimeZone.setDefault(original)
        }
    }

    private fun dayLengthMillis(dayMillis: Long): Long {
        val start = DateUtils.startOfDay(dayMillis)
        return DateUtils.startOfDay(DateUtils.shiftDays(start, 1)) - start
    }

    private val H23 = 23L * 60 * 60 * 1000
    private val H25 = 25L * 60 * 60 * 1000

    /**
     * First 23h (spring-forward) and 25h (fall-back) day that are strictly in
     * the future (at least [minDaysOut] days from today), scanning up to
     * [maxDays] days ahead. Both kinds are asserted present.
     */
    private fun futureTransitionDays(minDaysOut: Int = 10, maxDays: Int = 800): Pair<Long, Long> {
        var spring = 0L
        var fall = 0L
        var day = DateUtils.shiftDays(DateUtils.startOfDay(System.currentTimeMillis()), minDaysOut)
        val limit = DateUtils.shiftDays(DateUtils.startOfDay(System.currentTimeMillis()), maxDays)
        while (day <= limit && (spring == 0L || fall == 0L)) {
            when (dayLengthMillis(day)) {
                H23 -> if (spring == 0L) spring = day
                H25 -> if (fall == 0L) fall = day
                24L * 60 * 60 * 1000 -> { /* normal day */ }
                else -> throw AssertionError("unexpected day length for $day")
            }
            day = DateUtils.startOfDay(DateUtils.shiftDays(day, 1))
        }
        assertTrue("no future 23h (spring-forward) day found", spring != 0L)
        assertTrue("no future 25h (fall-back) day found", fall != 0L)
        return spring to fall
    }

    /** Local [hour]:00.000 on the day containing [dayMillis] (current default TZ). */
    private fun atHour(dayMillis: Long, hour: Int): Long =
        Calendar.getInstance().apply {
            timeInMillis = DateUtils.startOfDay(dayMillis)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun finiteSub(
        endMillis: Long,
        daysBefore: Int,
        hour: Int
    ) = Subscription(
        id = 1,
        name = "dst-finite",
        paymentAmount = 100.0,
        status = SubscriptionStatus.ACTIVE,
        startDate = DateUtils.shiftDays(endMillis, -30),
        contractDurationType = ContractDurationType.SPECIFIC_DATE,
        contractEndDate = endMillis,
        remindersEnabled = true,
        reminderDaysBefore = daysBefore,
        reminderTimeHour = hour,
        currency = "CZK"
    )

    private fun periodicSub(
        startMillis: Long,
        daysBefore: Int,
        hour: Int,
        intervalValue: Int = 1,
        intervalUnit: ReminderIntervalUnit = ReminderIntervalUnit.MONTHS
    ) = Subscription(
        id = 2,
        name = "dst-periodic",
        paymentAmount = 100.0,
        status = SubscriptionStatus.ACTIVE,
        startDate = startMillis,
        contractDurationType = ContractDurationType.INDEFINITE,
        remindersEnabled = true,
        reminderDaysBefore = daysBefore,
        reminderTimeHour = hour,
        reminderIntervalValue = intervalValue,
        reminderIntervalUnit = intervalUnit,
        currency = "CZK"
    )

    // ------------------------------------------------------------------
    // 1. Finite (SPECIFIC_DATE) reminders landing on DST days
    // ------------------------------------------------------------------

    @Test
    fun `finite reminder fires at the exact hour on a spring-forward day`() {
        withTz("Europe/Prague") {
            val (spring, _) = futureTransitionDays()
            for (hour in listOf(0, 1, 12, 23)) {
                // Trigger day = spring-forward day itself; end date 3 days later.
                val end = DateUtils.shiftDays(spring, 3)
                val sub = finiteSub(end, daysBefore = 3, hour = hour)
                val trigger = requireNotNull(ReminderScheduler.getReminderTriggerMillis(sub)) {
                    "trigger must be in the future for hour $hour"
                }
                assertEquals("hour $hour", atHour(spring, hour), trigger)
                assertTrue(trigger > System.currentTimeMillis())
            }
        }
    }

    @Test
    fun `finite reminder fires at the exact hour on a fall-back day`() {
        withTz("Europe/Prague") {
            val (_, fall) = futureTransitionDays()
            for (hour in listOf(0, 1, 12, 23)) {
                val end = DateUtils.shiftDays(fall, 3)
                val sub = finiteSub(end, daysBefore = 3, hour = hour)
                val trigger = requireNotNull(ReminderScheduler.getReminderTriggerMillis(sub)) {
                    "trigger must be in the future for hour $hour"
                }
                assertEquals("hour $hour", atHour(fall, hour), trigger)
                assertTrue(trigger > System.currentTimeMillis())
            }
        }
    }

    @Test
    fun `trigger day lead time is calendar-exact across a transition`() {
        withTz("Europe/Prague") {
            val (spring, fall) = futureTransitionDays()
            // daysBefore measured in CALENDAR days: the gap between trigger day
            // and expiry day must be exactly daysBefore even though one of the
            // days is 23 h or 25 h long.
            assertEquals(3L, DateUtils.daysBetween(spring, DateUtils.shiftDays(spring, 3)))
            assertEquals(3L, DateUtils.daysBetween(fall, DateUtils.shiftDays(fall, 3)))
            val subSpring = finiteSub(DateUtils.shiftDays(spring, 3), 3, 12)
            assertEquals(spring, subSpring.getReminderTriggerDayMillis())
            val subFall = finiteSub(DateUtils.shiftDays(fall, 3), 3, 12)
            assertEquals(fall, subFall.getReminderTriggerDayMillis())
        }
    }

    @Test
    fun `southern hemisphere DST days fire at the exact hour`() {
        withTz("Australia/Sydney") {
            val (spring, fall) = futureTransitionDays()
            // Sydney DST starts the first Sunday of October (02:00 -> 03:00)
            // and ends the first Sunday of April (03:00 -> 02:00) — opposite
            // calendar dates to Europe, identical contract.
            for (hour in listOf(0, 12, 23)) {
                val endSpring = DateUtils.shiftDays(spring, 3)
                assertEquals(atHour(spring, hour), ReminderScheduler.getReminderTriggerMillis(finiteSub(endSpring, 3, hour)))
                val endFall = DateUtils.shiftDays(fall, 3)
                assertEquals(atHour(fall, hour), ReminderScheduler.getReminderTriggerMillis(finiteSub(endFall, 3, hour)))
            }
        }
    }

    // ------------------------------------------------------------------
    // 2. Periodic (INDEFINITE + interval) reminders across transitions
    // ------------------------------------------------------------------

    @Test
    fun `periodic reminder anniversary landing on a DST day fires at the exact hour`() {
        withTz("Europe/Prague") {
            val (spring, fall) = futureTransitionDays()
            // NOTE: the periodic path rejects reminderDaysBefore <= 0, so the
            // lead is 1 day: anniversary = DST day + 1 -> trigger day = DST day.
            // startDate is far enough in the future that the anniversary loop
            // returns it immediately.
            for (hour in listOf(0, 12, 23)) {
                val subSpring = periodicSub(DateUtils.shiftDays(spring, 1), daysBefore = 1, hour = hour)
                assertEquals(spring, subSpring.getPeriodicReminderTriggerDayMillis())
                assertEquals(atHour(spring, hour), ReminderScheduler.getReminderTriggerMillis(subSpring))

                val subFall = periodicSub(DateUtils.shiftDays(fall, 1), daysBefore = 1, hour = hour)
                assertEquals(fall, subFall.getPeriodicReminderTriggerDayMillis())
                assertEquals(atHour(fall, hour), ReminderScheduler.getReminderTriggerMillis(subFall))
            }
        }
    }

    @Test
    fun `periodic reminder with lead days spanning a transition stays calendar-exact`() {
        withTz("Europe/Prague") {
            val (spring, _) = futureTransitionDays()
            // Anniversary 5 days after the 23 h day; lead 5 days -> trigger day
            // IS the spring-forward day.
            val anniversary = DateUtils.shiftDays(spring, 5)
            val sub = periodicSub(anniversary, daysBefore = 5, hour = 12)
            assertEquals(spring, sub.getPeriodicReminderTriggerDayMillis())
            val trigger = requireNotNull(ReminderScheduler.getReminderTriggerMillis(sub))
            assertEquals(atHour(spring, 12), trigger)
            assertTrue(trigger > System.currentTimeMillis())
        }
    }

    // ------------------------------------------------------------------
    // 3. Timezone changes between computations (device travel scenario)
    // ------------------------------------------------------------------

    @Test
    fun `same subscription fires at the exact local hour under any device timezone`() {
        // Device-travel scenario: the SAME subscription millis are re-evaluated
        // under two different default timezones. The reminder hour must always
        // be interpreted as LOCAL wall-clock time in the device's current zone
        // (catches UTC or fixed-offset implementations), and the trigger must
        // stay ~30 days out, so the past-trigger branch cannot interfere in
        // either zone (±1 day zone shift is irrelevant at that distance).
        val today = DateUtils.startOfDay(System.currentTimeMillis())
        val sub = finiteSub(DateUtils.shiftDays(today, 30), daysBefore = 3, hour = 23)

        for (tz in listOf("Europe/Prague", "Pacific/Kiritimati", "America/New_York")) {
            withTz(tz) {
                val trigger = requireNotNull(ReminderScheduler.getReminderTriggerMillis(sub)) {
                    "trigger must exist in $tz"
                }
                assertTrue("trigger must be in the future in $tz", trigger > System.currentTimeMillis())
                val c = Calendar.getInstance().apply { timeInMillis = trigger }
                assertEquals("local hour in $tz", 23, c.get(Calendar.HOUR_OF_DAY))
                assertEquals("local minute in $tz", 0, c.get(Calendar.MINUTE))
                assertEquals("local second in $tz", 0, c.get(Calendar.SECOND))
                assertEquals("local millis in $tz", 0, c.get(Calendar.MILLISECOND))
            }
        }
    }

    @Test
    fun `half-hour-offset timezone fires at the exact local hour`() {
        withTz("Asia/Kolkata") {
            // IST = UTC+5:30, no DST. Trigger day = today + 30, hour 12.
            val end = DateUtils.shiftDays(DateUtils.startOfDay(System.currentTimeMillis()), 30)
            val sub = finiteSub(end, daysBefore = 0, hour = 12)
            val trigger = requireNotNull(ReminderScheduler.getReminderTriggerMillis(sub))
            assertEquals(atHour(end, 12), trigger)
            assertTrue(trigger > System.currentTimeMillis())
        }
    }

    // ------------------------------------------------------------------
    // 4. Past-trigger branch stays null even around transitions
    // ------------------------------------------------------------------

    @Test
    fun `expired contract near a transition still returns null`() {
        withTz("Europe/Prague") {
            val (_, fall) = futureTransitionDays()
            // Expiry 3 days in the PAST -> trigger day also in the past.
            val today = DateUtils.startOfDay(System.currentTimeMillis())
            val end = DateUtils.shiftDays(today, -3)
            val sub = finiteSub(end, daysBefore = 3, hour = 12)
            assertNull("past trigger must not fire", ReminderScheduler.getReminderTriggerMillis(sub))
            // Sanity: the fall-back fixture day is unrelated to the expired one.
            assertTrue(dayLengthMillis(fall) == H25)
        }
    }
}