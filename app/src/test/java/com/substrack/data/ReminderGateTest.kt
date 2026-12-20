package com.substrack.data

import com.substrack.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * Focused tests for [ReminderGate] — the pure, Android-free primitives shared
 * by the scheduler (arming), the notification receiver (fire) and the
 * prolongation worker (fallback).
 *
 * Determinism rule (same convention as ReminderTimeOfDayTest /
 * ReminderActiveGateTest): all `now` values and fixtures are built from a
 * FIXED calendar date (15 June 2024) via Calendar — System.currentTimeMillis()
 * is never used for assertions, and every asserted moment is checked both as
 * an exact timestamp and as Calendar component fields.
 *
 * The critical boundary is [ReminderGate.isDismissedPastTodayReminder]: a
 * dismissal exactly AT the reminder moment is the snooze-day case and must
 * NOT suppress (strict `>`, never `>=`).
 */
class ReminderGateTest {

    /** Local [hour]:[minute]:00.000 on a FIXED calendar day (2024-06-15) + [dayOffset] days. */
    private fun at(hour: Int, minute: Int, dayOffset: Int = 0): Long {
        val cal = Calendar.getInstance().apply {
            set(2024, Calendar.JUNE, 15, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        cal.add(Calendar.DAY_OF_MONTH, dayOffset)
        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, minute)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    /** Subscription carrying only the fields the gate reads. */
    private fun sub(
        reminderTimeHour: Int,
        dismissedUntil: Long? = null,
        lastNotifiedDate: Long? = null
    ): Subscription = Subscription(
        id = 1L,
        name = "gate-test",
        reminderTimeHour = reminderTimeHour,
        dismissedUntil = dismissedUntil,
        lastNotifiedDate = lastNotifiedDate
    )

    /** Assert [millis] is exactly local [hour]:[minute]:00.000. */
    private fun assertAt(millis: Long, hour: Int, minute: Int) {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        assertEquals("hour", hour, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals("minute", minute, cal.get(Calendar.MINUTE))
        assertEquals("second", 0, cal.get(Calendar.SECOND))
        assertEquals("millisecond", 0, cal.get(Calendar.MILLISECOND))
    }

    // ==================== 1. reminderMomentToday ====================

    @Test
    fun `reminderMomentToday sets the configured hour`() {
        val now = at(9, 30) // 09:30 — the reminder hour is unrelated to the wall clock
        val moment = ReminderGate.reminderMomentToday(sub(reminderTimeHour = 12), now)
        assertEquals("moment must equal start-of-day", DateUtils.startOfDay(now), DateUtils.startOfDay(moment))
        assertAt(moment, 12, 0)
    }

    @Test
    fun `reminderMomentToday is stable regardless of wall-clock minute of now`() {
        val momentEarly = ReminderGate.reminderMomentToday(sub(reminderTimeHour = 12), at(0, 1))
        val momentLate = ReminderGate.reminderMomentToday(sub(reminderTimeHour = 12), at(23, 59))
        assertEquals("the reminder moment must be identical for any 'now' on the same day", momentEarly, momentLate)
        assertAt(momentEarly, 12, 0)
    }

    @Test
    fun `reminderMomentToday clamps hour above 23 to 23`() {
        assertAt(ReminderGate.reminderMomentToday(sub(reminderTimeHour = 24), at(8, 0)), 23, 0)
        assertAt(ReminderGate.reminderMomentToday(sub(reminderTimeHour = 99), at(8, 0)), 23, 0)
    }

    @Test
    fun `reminderMomentToday clamps negative hour to 0`() {
        assertAt(ReminderGate.reminderMomentToday(sub(reminderTimeHour = -5), at(8, 0)), 0, 0)
    }

    @Test
    fun `reminderMomentToday keeps DST-safe component arithmetic`() {
        // The moment is produced via startOfDay + Calendar component setting, so
        // the result lands exactly on :00:00.000 of the hour on the SAME calendar
        // day as now — including near day boundaries where DST shifts could occur.
        for (hour in listOf(0, 7, 12, 23)) {
            for (nowHour in listOf(0, 12, 23)) {
                val now = at(nowHour, 0)
                val moment = ReminderGate.reminderMomentToday(sub(reminderTimeHour = hour), now)
                assertEquals(
                    "reminder hour $hour, now at $nowHour:00",
                    DateUtils.startOfDay(now),
                    DateUtils.startOfDay(moment)
                )
                assertAt(moment, hour, 0)
            }
        }
    }

    // ==================== 2. isDismissedPastTodayReminder — STRICT boundary ====================

    @Test
    fun `dismissal exactly AT the reminder moment does NOT suppress (snooze-day case)`() {
        // Snooze re-arms the alarm at exactly this timestamp, so dismissal
        // == reminderMomentToday must let the reminder fire: strict `>`.
        val moment = ReminderGate.reminderMomentToday(sub(reminderTimeHour = 12), at(9, 30))
        val subSnoozedAtMoment = sub(reminderTimeHour = 12, dismissedUntil = moment)
        assertFalse(
            "dismissal exactly at the reminder moment must NOT suppress",
            ReminderGate.isDismissedPastTodayReminder(subSnoozedAtMoment, at(9, 30))
        )
    }

    @Test
    fun `dismissal one millisecond past the reminder moment DOES suppress`() {
        val now = at(9, 30)
        val moment = ReminderGate.reminderMomentToday(sub(reminderTimeHour = 12), now)
        val subSnoozedPast = sub(reminderTimeHour = 12, dismissedUntil = moment + 1)
        assertTrue(ReminderGate.isDismissedPastTodayReminder(subSnoozedPast, now))
    }

    @Test
    fun `dismissal one millisecond before the reminder moment does NOT suppress`() {
        val now = at(9, 30)
        val moment = ReminderGate.reminderMomentToday(sub(reminderTimeHour = 12), now)
        val subSnoozedJustBefore = sub(reminderTimeHour = 12, dismissedUntil = moment - 1)
        assertFalse(ReminderGate.isDismissedPastTodayReminder(subSnoozedJustBefore, now))
    }

    @Test
    fun `no dismissal is never suppressed`() {
        val now = at(9, 30)
        assertFalse(ReminderGate.isDismissedPastTodayReminder(sub(reminderTimeHour = 12), now))
    }

    @Test
    fun `dismissal far in the past does NOT suppress`() {
        val now = at(9, 30)
        val stale = sub(reminderTimeHour = 12, dismissedUntil = at(0, 0, dayOffset = -30))
        assertFalse(ReminderGate.isDismissedPastTodayReminder(stale, now))
    }

    @Test
    fun `dismissal far in the future DOES suppress`() {
        val now = at(9, 30)
        val future = sub(reminderTimeHour = 12, dismissedUntil = at(0, 0, dayOffset = 30))
        assertTrue(ReminderGate.isDismissedPastTodayReminder(future, now))
    }

    @Test
    fun `boundary is evaluated against the clamped reminder moment`() {
        // hour 25 clamps to 23: a dismissal at 23:00:00.000 equals the moment.
        val now = at(9, 30)
        val clamped = ReminderGate.reminderMomentToday(sub(reminderTimeHour = 25), now)
        assertEquals(at(23, 0), clamped)
        assertFalse(
            ReminderGate.isDismissedPastTodayReminder(sub(reminderTimeHour = 25, dismissedUntil = at(23, 0)), now)
        )
    }

    // ==================== 3. isNotifiedToday ====================

    @Test
    fun `notified earlier the same calendar day is true`() {
        val now = at(23, 59) // late evening
        val notifiedEarly = at(0, 1)
        assertTrue(
            ReminderGate.isNotifiedToday(sub(reminderTimeHour = 12, lastNotifiedDate = notifiedEarly), now)
        )
    }

    @Test
    fun `notified previous day is false`() {
        val now = at(9, 30)
        val yesterday = at(12, 0, dayOffset = -1)
        assertFalse(ReminderGate.isNotifiedToday(sub(reminderTimeHour = 12, lastNotifiedDate = yesterday), now))
    }

    @Test
    fun `notified next day is false`() {
        val now = at(9, 30)
        val tomorrow = at(12, 0, dayOffset = 1)
        assertFalse(ReminderGate.isNotifiedToday(sub(reminderTimeHour = 12, lastNotifiedDate = tomorrow), now))
    }

    @Test
    fun `never notified is false`() {
        assertFalse(ReminderGate.isNotifiedToday(sub(reminderTimeHour = 12), at(9, 30)))
    }

    @Test
    fun `calendar-day granularity crosses day boundaries correctly`() {
        // 23:59 same day -> already notified; 00:01 next day -> new day.
        assertTrue(ReminderGate.isNotifiedToday(sub(reminderTimeHour = 12, lastNotifiedDate = at(23, 59)), at(23, 59)))
        assertFalse(ReminderGate.isNotifiedToday(sub(reminderTimeHour = 12, lastNotifiedDate = at(23, 59)), at(0, 1, dayOffset = 1)))
    }
}