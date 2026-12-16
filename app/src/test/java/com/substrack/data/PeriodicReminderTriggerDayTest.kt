package com.substrack.data

import com.substrack.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * Unit tests for [Subscription.getPeriodicReminderTriggerDayMillis] — the
 * periodic-reminder trigger DAY for INDEFINITE contracts with a positive
 * reminderIntervalMonths: the next anniversary of [Subscription.startDate]
 * (advanced by whole calendar months via Calendar.add until the trigger day
 * falls on today or later) minus reminderDaysBefore days.
 *
 * DST-safety contract asserted here (wall-clock independent):
 *  - the result is always a local start-of-day (DateUtils.startOfDay fixed
 *    point), so no raw-millisecond arithmetic can leak into the result;
 *  - the result is always >= today's start-of-day;
 *  - month-length/DST differences are handled by Calendar arithmetic — the
 *    sweep test below runs hundreds of (startDate, interval, daysBefore)
 *    combinations across year boundaries and DST transitions and asserts the
 *    invariants plus an independently computed expected anniversary.
 *
 * Plain JVM tests, no Robolectric.
 */
class PeriodicReminderTriggerDayTest {

    private val DAY_MS = 86_400_000L

    private fun todayStart(): Long = DateUtils.startOfDay(System.currentTimeMillis())

    /** Local start-of-day [days] from today (negative = past). */
    private fun dayFromToday(days: Int): Long = DateUtils.shiftDays(todayStart(), days)

    /** Periodic INDEFINITE subscription anchored on [startDate]. */
    private fun sub(
        startDate: Long,
        interval: Int?,
        daysBefore: Int = 14,
        enabled: Boolean = true
    ): Subscription = Subscription(
        id = 1L,
        name = "periodic-day-test",
        contractDurationType = ContractDurationType.INDEFINITE,
        startDate = startDate,
        remindersEnabled = enabled,
        reminderDaysBefore = daysBefore,
        reminderIntervalMonths = interval
    )

    /**
     * Reference implementation: the k-th anniversary of [anchor], advancing by
     * [interval] whole calendar months k times via Calendar.add (repeated
     * monthly steps — the documented Calendar month arithmetic, which can
     * differ from a single add(MONTH, k*interval) at month-end edges).
     */
    private fun anniversary(anchor: Long, k: Int, interval: Int): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = DateUtils.startOfDay(anchor) }
        repeat(k) { cal.add(Calendar.MONTH, interval) }
        return cal.timeInMillis
    }

    /** Smallest k >= 0 with shiftDays(anniversary(anchor, k, interval), -daysBefore) >= today. */
    private fun firstFutureAnniversary(anchor: Long, interval: Int, daysBefore: Int): Long {
        var k = 0
        while (DateUtils.shiftDays(anniversary(anchor, k, interval), -daysBefore) < todayStart()) k++
        return DateUtils.shiftDays(anniversary(anchor, k, interval), -daysBefore)
    }

    // ==================== anniversary calculation ====================

    @Test
    fun `future anniversary is used as-is minus reminderDaysBefore`() {
        // startDate 40 days out, 14-day lead => trigger day 26 days out; the
        // first anniversary is already >= today, so no advancing happens.
        val startDate = dayFromToday(40)
        val s = sub(startDate, interval = 3, daysBefore = 14)
        assertEquals(DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14), s.getPeriodicReminderTriggerDayMillis())
    }

    @Test
    fun `past anniversary advances by whole interval months until trigger day is today or later`() {
        // startDate 100 days ago, 3-month interval, 14-day lead: the raw
        // anniversary is long past, the trigger day must land on the first
        // anniversary-minus-lead that is >= today.
        val startDate = dayFromToday(-100)
        val s = sub(startDate, interval = 3, daysBefore = 14)
        val expected = firstFutureAnniversary(startDate, 3, 14)
        assertEquals(expected, s.getPeriodicReminderTriggerDayMillis())
        assertTrue("trigger day must be today or later", s.getPeriodicReminderTriggerDayMillis()!! >= todayStart())
    }

    @Test
    fun `anniversary exactly today with zero lead time yields today`() {
        // daysBefore = 0: trigger day == anniversary == today, no advancing.
        val today = todayStart()
        val s = sub(today, interval = 6, daysBefore = 0)
        assertEquals(today, s.getPeriodicReminderTriggerDayMillis())
    }

    @Test
    fun `trigger day landing exactly on today is not advanced further`() {
        // startDate = today + daysBefore => anniversary - lead == today exactly.
        val today = todayStart()
        val s = sub(dayFromToday(14), interval = 3, daysBefore = 14)
        assertEquals(today, s.getPeriodicReminderTriggerDayMillis())
    }

    @Test
    fun `result is always a local start-of-day and never before today`() {
        // Sweep across year boundaries, month-length edges (Jan 31 + 1 month),
        // and DST transitions in most timezones: the contract is that the
        // result is start-of-day normalized and >= today.
        for (startOffset in -400..400 step 7) {
            for (interval in listOf(3, 6, 12)) {
                for (daysBefore in listOf(0, 1, 7, 14, 30)) {
                    val s = sub(dayFromToday(startOffset), interval = interval, daysBefore = daysBefore)
                    val trigger = s.getPeriodicReminderTriggerDayMillis()!!
                    assertEquals(
                        "offset=$startOffset interval=$interval daysBefore=$daysBefore: result must be start-of-day",
                        DateUtils.startOfDay(trigger), trigger
                    )
                    assertTrue(
                        "offset=$startOffset interval=$interval daysBefore=$daysBefore: result must be >= today",
                        trigger >= todayStart()
                    )
                }
            }
        }
    }

    @Test
    fun `result matches independently computed anniversary arithmetic across sweep`() {
        for (startOffset in -400..400 step 11) {
            for (interval in listOf(3, 6, 12)) {
                for (daysBefore in listOf(0, 1, 7, 14, 30)) {
                    val startDate = dayFromToday(startOffset)
                    val s = sub(startDate, interval = interval, daysBefore = daysBefore)
                    assertEquals(
                        "offset=$startOffset interval=$interval daysBefore=$daysBefore",
                        firstFutureAnniversary(startDate, interval, daysBefore),
                        s.getPeriodicReminderTriggerDayMillis()
                    )
                }
            }
        }
    }

    // ==================== null cases (gate) ====================

    @Test
    fun `null interval returns null (legacy INDEFINITE behavior)`() {
        assertNull(sub(dayFromToday(40), interval = null).getPeriodicReminderTriggerDayMillis())
    }

    @Test
    fun `zero and negative interval return null`() {
        assertNull(sub(dayFromToday(40), interval = 0).getPeriodicReminderTriggerDayMillis())
        assertNull(sub(dayFromToday(40), interval = -3).getPeriodicReminderTriggerDayMillis())
    }

    @Test
    fun `disabled reminders return null`() {
        assertNull(sub(dayFromToday(40), interval = 3, enabled = false).getPeriodicReminderTriggerDayMillis())
    }

    @Test
    fun `non-INDEFINITE contracts return null even with interval set`() {
        val today = todayStart()
        val days = Subscription(
            contractDurationType = ContractDurationType.DAYS,
            contractDurationValue = 30,
            startDate = today,
            reminderIntervalMonths = 3
        )
        assertNull(days.getPeriodicReminderTriggerDayMillis())
    }

    @Test
    fun `startDate with arbitrary time-of-day is normalized to start-of-day`() {
        // startDate carries 17:43 local time; the anniversary math must anchor
        // on start-of-day(startDate), not raw millis.
        val startDate = dayFromToday(40) + 17L * 3_600_000L + 43L * 60_000L
        val s = sub(startDate, interval = 3, daysBefore = 14)
        assertEquals(DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14), s.getPeriodicReminderTriggerDayMillis())
    }
}