package com.substrack.scheduler

import com.substrack.data.ContractDurationType
import com.substrack.data.Subscription
import com.substrack.data.ReminderIntervalUnit
import com.substrack.data.SubscriptionStatus
import com.substrack.ui.reminder.ReminderFormState
import com.substrack.ui.reminder.computeReminderPreviewMillis
import com.substrack.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * Focused tests proving that reminders configured at a given wall-clock hour
 * (in particular 12:00 — NOON, not midnight) fire at exactly that hour.
 *
 * Determinism rule (same as PeriodicReminderSchedulerTest): fixtures use
 * trigger days clearly in the FUTURE (e.g. endDate = today + 60 days with a
 * 14-day lead ⇒ trigger day = today + 46), so the "trigger already passed"
 * re-arm/null branches cannot interfere with any wall-clock time of day.
 *
 * Each test asserts BOTH:
 *  - the exact timestamp equals local [hour]:00 on the expected calendar day,
 *  - the Calendar fields HOUR_OF_DAY/MINUTE/SECOND/MILLISECOND of the result.
 */
class ReminderTimeOfDayTest {

    private fun todayStart(): Long = DateUtils.startOfDay(System.currentTimeMillis())

    private fun dayFromToday(days: Int): Long = DateUtils.shiftDays(todayStart(), days)

    /** Local [hour]:00 on the calendar day containing [dayMillis]. */
    private fun atHour(dayMillis: Long, hour: Int): Long =
        Calendar.getInstance().apply {
            timeInMillis = DateUtils.startOfDay(dayMillis)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    /** Assert [millis] is exactly local [hour]:00.000 on the day of [expectedDay]. */
    private fun assertAtHour(millis: Long, expectedDay: Long, hour: Int) {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        assertEquals("expected day", DateUtils.startOfDay(expectedDay), DateUtils.startOfDay(millis))
        assertEquals("hour", hour, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals("minute", 0, cal.get(Calendar.MINUTE))
        assertEquals("second", 0, cal.get(Calendar.SECOND))
        assertEquals("millisecond", 0, cal.get(Calendar.MILLISECOND))
        assertEquals("exact timestamp", atHour(expectedDay, hour), millis)
    }

    /** Finite SPECIFIC_DATE subscription ending [daysFromToday(days)] from today. */
    private fun finite(daysUntilEnd: Int, hour: Int, dismissedUntil: Long? = null): Subscription =
        Subscription(
            id = 1L,
            name = "time-of-day-test",
            status = SubscriptionStatus.ACTIVE,
            contractDurationType = ContractDurationType.SPECIFIC_DATE,
            contractEndDate = dayFromToday(daysUntilEnd),
            startDate = dayFromToday(-90),
            remindersEnabled = true,
            reminderDaysBefore = 14,
            reminderTimeHour = hour,
            dismissedUntil = dismissedUntil
        )

    /** Periodic INDEFINITE subscription anchored on [startDate]. */
    private fun periodic(startDate: Long, hour: Int, dismissedUntil: Long? = null): Subscription =
        Subscription(
            id = 2L,
            name = "time-of-day-test-periodic",
            status = SubscriptionStatus.ACTIVE,
            contractDurationType = ContractDurationType.INDEFINITE,
            startDate = startDate,
            remindersEnabled = true,
            reminderDaysBefore = 14,
            reminderTimeHour = hour,
            reminderIntervalValue = 3,
            dismissedUntil = dismissedUntil
        )

    // ==================== 1. finite contract at 12:00 (noon) ====================

    @Test
    fun `finite contract with reminder hour 12 triggers at NOON on the trigger day`() {
        // endDate = today + 60, 14-day lead ⇒ trigger day = today + 46:
        // strictly in the future at ANY wall clock, so the result is the noon
        // timestamp on that day — never midnight.
        val triggerDay = dayFromToday(46)
        val trigger = ReminderScheduler.getReminderTriggerMillis(finite(daysUntilEnd = 60, hour = 12))
        assertTrue("trigger must be computed", trigger != null)
        assertAtHour(trigger!!, triggerDay, 12)
        assertTrue("trigger must be strictly in the future", trigger > System.currentTimeMillis())
    }

    // ==================== 2. contrast: hour 0 stays midnight ====================

    @Test
    fun `finite contract with reminder hour 0 triggers at midnight (distinct from noon)`() {
        val triggerDay = dayFromToday(46)
        val trigger = ReminderScheduler.getReminderTriggerMillis(finite(daysUntilEnd = 60, hour = 0))
        assertTrue("trigger must be computed", trigger != null)
        assertAtHour(trigger!!, triggerDay, 0)
        // 12:00 and 0:00 are genuinely different moments:
        val noonTrigger = ReminderScheduler.getReminderTriggerMillis(finite(daysUntilEnd = 60, hour = 12))
        assertTrue("noon and midnight triggers must differ", trigger != noonTrigger)
    }

    // ==================== 3. periodic (INDEFINITE) contract at 12:00 ====================

    @Test
    fun `periodic contract with reminder hour 12 triggers at NOON on the trigger day`() {
        // startDate = today + 40, 3-month interval, 14-day lead ⇒ trigger day
        // is the anniversary − 14 days ≈ today + 26: strictly in the future.
        val startDate = dayFromToday(40)
        val triggerDay = DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14)
        val trigger = ReminderScheduler.getReminderTriggerMillis(periodic(startDate, hour = 12))
        assertTrue("trigger must be computed", trigger != null)
        assertAtHour(trigger!!, triggerDay, 12)
        assertTrue("trigger must be strictly in the future", trigger > System.currentTimeMillis())
    }

    // ==================== 4. boundary hours 0 / 12 / 23 round-trip ====================

    @Test
    fun `boundary hours 0 12 and 23 round-trip on the finite path`() {
        val triggerDay = dayFromToday(46)
        for (hour in listOf(0, 12, 23)) {
            val trigger = ReminderScheduler.getReminderTriggerMillis(finite(daysUntilEnd = 60, hour = hour))
            assertTrue("trigger must exist for hour=$hour", trigger != null)
            assertAtHour(trigger!!, triggerDay, hour) // hour=hour
        }
    }

    @Test
    fun `boundary hours 0 12 and 23 round-trip on the periodic path`() {
        val startDate = dayFromToday(40)
        val triggerDay = DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14)
        for (hour in listOf(0, 12, 23)) {
            val trigger = ReminderScheduler.getReminderTriggerMillis(periodic(startDate, hour = hour))
            assertTrue("trigger must exist for hour=$hour", trigger != null)
            assertAtHour(trigger!!, triggerDay, hour)
        }
    }

    // ==================== 5. UI preview consistency ====================

    @Test
    fun `reminder form preview at 12 shows NOON on the trigger day (finite)`() {
        val endDate = dayFromToday(60)
        val state = ReminderFormState(daysBefore = 14, timeHour = 12)
        val preview = computeReminderPreviewMillis(dayFromToday(-90), endDate, isIndefinite = false, state = state)
        assertTrue("preview must be computed", preview != null)
        assertAtHour(preview!!, DateUtils.shiftDays(DateUtils.startOfDay(endDate), -14), 12)
    }

    @Test
    fun `reminder form preview at 12 shows NOON on the trigger day (periodic)`() {
        val startDate = dayFromToday(40)
        val state = ReminderFormState(daysBefore = 14, intervalValue = 3, intervalUnit = ReminderIntervalUnit.MONTHS, timeHour = 12)
        val preview = computeReminderPreviewMillis(startDate, null, isIndefinite = true, state = state)
        assertTrue("preview must be computed", preview != null)
        assertAtHour(preview!!, DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14), 12)
    }

    // ==================== 6. dismissal semantics vs. the 12:00 reminder moment ====================

    @Test
    fun `dismissal exactly at today 12-00 is the snooze-day case and does NOT suppress`() {
        // Snooze re-arms the alarm at exactly today 12:00 (tomorrow's 12:00 via
        // tomorrowAtReminderHour); a dismissal equal to the reminder moment must
        // let the alarm fire.
        val triggerDay = dayFromToday(46)
        val todayNoon = atHour(todayStart(), 12)
        val trigger = ReminderScheduler.getReminderTriggerMillis(
            finite(daysUntilEnd = 60, hour = 12, dismissedUntil = todayNoon)
        )
        assertTrue("dismissal at today 12:00 must not suppress the reminder", trigger != null)
        assertAtHour(trigger!!, triggerDay, 12)
    }

    @Test
    fun `dismissal at today 23-59 extends past the 12-00 reminder moment and DOES suppress`() {
        val triggerDay = dayFromToday(46)
        val tonight = atHour(todayStart(), 23).plus(59 * 60_000L) // 23:59 local
        val trigger = ReminderScheduler.getReminderTriggerMillis(
            finite(daysUntilEnd = 60, hour = 12, dismissedUntil = tonight)
        )
        assertNull(
            "dismissal at 23:59 extends strictly past today 12:00 — must suppress. " +
                "triggerDay would be $triggerDay",
            trigger
        )
    }
}