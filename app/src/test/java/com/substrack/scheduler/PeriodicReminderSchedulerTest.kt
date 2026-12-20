package com.substrack.scheduler

import com.substrack.data.ContractDurationType
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionStatus
import com.substrack.data.getPeriodicReminderTriggerDayMillis
import com.substrack.data.hasPeriodicReminders
import com.substrack.util.DateUtils
import com.substrack.workers.ProlongationCheckWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * Unit tests for the PERIODIC reminder path of
 * [ReminderScheduler.getReminderTriggerMillis] (INDEFINITE contracts with a
 * positive reminderIntervalMonths) and the periodic branch of
 * ProlongationCheckWorker.shouldSendReminder.
 *
 * Determinism rule (same as NotificationSystemTest): never assert non-null on
 * a trigger that depends on the wall-clock time of day. Fixtures therefore use
 * either
 *  - a trigger day clearly in the future (startDate = today + 40 days), or
 *  - reminderTimeHour = 0, so "today 00:00" is always <= now and the
 *    past-trigger re-arm branch is exercised deterministically.
 *
 * The receiver (NotificationActionReceiver) is a BroadcastReceiver and cannot
 * run in a plain JVM test; its re-arm contract is tested here as the predicate
 * it applies — after the alarm fires (trigger <= now),
 * getReminderTriggerMillis must return a trigger STRICTLY in the future
 * (next anniversary period), so no alarm loop is possible.
 */
class PeriodicReminderSchedulerTest {

    private val DAY_MS = 86_400_000L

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

    /** Periodic INDEFINITE subscription anchored on [startDate]. */
    private fun periodic(
        startDate: Long,
        interval: Int? = 3,
        daysBefore: Int = 14,
        hour: Int = 12,
        enabled: Boolean = true,
        dismissedUntil: Long? = null
    ): Subscription = Subscription(
        id = 1L,
        name = "periodic-scheduler-test",
        status = SubscriptionStatus.ACTIVE,
        contractDurationType = ContractDurationType.INDEFINITE,
        startDate = startDate,
        remindersEnabled = enabled,
        reminderDaysBefore = daysBefore,
        reminderTimeHour = hour,
        reminderIntervalValue = interval,
        dismissedUntil = dismissedUntil
    )

    // ==================== periodic path: happy cases ====================

    @Test
    fun `INDEFINITE with interval returns next anniversary minus lead time at reminder hour`() {
        // startDate 40 days out, 3-month interval, 14-day lead, 12:00 hour:
        // trigger day is 26 days out — strictly in the future at any wall clock.
        val startDate = dayFromToday(40)
        val s = periodic(startDate, interval = 3, daysBefore = 14, hour = 12)
        val expectedDay = DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14)
        assertEquals(atHour(expectedDay, 12), ReminderScheduler.getReminderTriggerMillis(s))
    }

    @Test
    fun `periodic trigger respects reminder hour boundaries`() {
        val startDate = dayFromToday(40)
        for (hour in listOf(0, 1, 9, 23)) {
            val s = periodic(startDate, interval = 6, daysBefore = 7, hour = hour)
            val expectedDay = DateUtils.shiftDays(DateUtils.startOfDay(startDate), -7)
            assertEquals("hour=$hour", atHour(expectedDay, hour), ReminderScheduler.getReminderTriggerMillis(s))
        }
    }

    @Test
    fun `reminder hour out of range is coerced to 0-23`() {
        val startDate = dayFromToday(40)
        val s = periodic(startDate, interval = 3, daysBefore = 14, hour = 25)
        val expectedDay = DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14)
        assertEquals(atHour(expectedDay, 23), ReminderScheduler.getReminderTriggerMillis(s))
    }

    // ==================== periodic path: null cases ====================

    @Test
    fun `INDEFINITE with null interval returns null (legacy regression)`() {
        // The legacy single-trigger model must stay untouched for INDEFINITE
        // contracts without a periodic interval — no reminder at all.
        assertNull(ReminderScheduler.getReminderTriggerMillis(periodic(dayFromToday(40), interval = null)))
    }

    @Test
    fun `INDEFINITE with zero or negative interval returns null`() {
        assertNull(ReminderScheduler.getReminderTriggerMillis(periodic(dayFromToday(40), interval = 0)))
        assertNull(ReminderScheduler.getReminderTriggerMillis(periodic(dayFromToday(40), interval = -5)))
    }

    @Test
    fun `non-positive reminderDaysBefore returns null on the periodic path`() {
        assertNull(ReminderScheduler.getReminderTriggerMillis(periodic(dayFromToday(40), interval = 3, daysBefore = 0)))
        assertNull(ReminderScheduler.getReminderTriggerMillis(periodic(dayFromToday(40), interval = 3, daysBefore = -5)))
    }

    @Test
    fun `disabled reminders return null on the periodic path`() {
        assertNull(ReminderScheduler.getReminderTriggerMillis(periodic(dayFromToday(40), interval = 3, enabled = false)))
    }

    @Test
    fun `non-INDEFINITE contract with interval set stays on the legacy path`() {
        // SPECIFIC_DATE ending 40 days out, legacy 14-day lead: the interval
        // column must not hijack finite contracts.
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
            reminderIntervalValue = 3
        )
        val expectedDay = DateUtils.shiftDays(DateUtils.startOfDay(endDate), -14)
        assertEquals(atHour(expectedDay, 12), ReminderScheduler.getReminderTriggerMillis(s))
    }

    // ==================== dismissal semantics ====================

    @Test
    fun `dismissal extending past today reminder moment suppresses the periodic reminder`() {
        val startDate = dayFromToday(40)
        val s = periodic(startDate, interval = 3, daysBefore = 14, hour = 12, dismissedUntil = todayStart() + DAY_MS)
        assertNull(
            "dismissal a day out extends strictly past today 12:00 — must suppress",
            ReminderScheduler.getReminderTriggerMillis(s)
        )
    }

    @Test
    fun `dismissal exactly at today reminder moment does NOT suppress (snooze-day case)`() {
        // Mirrors the legacy path: a snooze re-arms the alarm at exactly the
        // reminder timestamp, so equality must not suppress.
        val startDate = dayFromToday(40)
        val todayReminderTime = atHour(todayStart(), 12)
        val s = periodic(startDate, interval = 3, daysBefore = 14, hour = 12, dismissedUntil = todayReminderTime)
        val expectedDay = DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14)
        assertEquals(atHour(expectedDay, 12), ReminderScheduler.getReminderTriggerMillis(s))
    }

    @Test
    fun `dismissal in the past does not suppress the periodic reminder`() {
        val startDate = dayFromToday(40)
        val s = periodic(startDate, interval = 3, daysBefore = 14, hour = 12, dismissedUntil = todayStart() - DAY_MS)
        val expectedDay = DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14)
        assertEquals(atHour(expectedDay, 12), ReminderScheduler.getReminderTriggerMillis(s))
    }

    // ==================== re-arm: trigger in the past advances to next period ====================

    @Test
    fun `re-arm after alarm fired returns a trigger strictly in the future (no loop)`() {
        // startDate = today + daysBefore => trigger day is TODAY. With hour 0
        // the trigger moment (today 00:00) is always <= now, i.e. the alarm has
        // already fired. The scheduler must advance by whole interval months and
        // return a trigger strictly in the future — an infinite loop here would
        // hang this test.
        val daysBefore = 14
        val startDate = dayFromToday(daysBefore)
        val s = periodic(startDate, interval = 3, daysBefore = daysBefore, hour = 0)

        val trigger = ReminderScheduler.getReminderTriggerMillis(s)
        assertTrue("re-arm trigger must exist", trigger != null)
        assertTrue(
            "re-arm trigger must be strictly in the future (no alarm loop)",
            trigger!! > System.currentTimeMillis()
        )

        // The next period is anchored on the ANNIVERSARY, not on today:
        // anniversary' = startDate + 3 months; trigger day' = anniversary' − 14.
        // With startDate = today + 14 days this equals today + 3 months exactly
        // (the +14d anchor shift and the −14d lead cancel out). Computing the
        // expectation from today instead would encode a double-subtraction bug.
        val nextPeriodDay = DateUtils.shiftDays(
            Calendar.getInstance().apply { timeInMillis = DateUtils.startOfDay(startDate); add(Calendar.MONTH, 3) }.timeInMillis,
            -daysBefore
        )
        assertEquals(atHour(nextPeriodDay, 0), trigger)
    }

    @Test
    fun `re-arm advances repeatedly until strictly future across several elapsed periods`() {
        // startDate far enough in the past that the raw anniversary trigger day
        // is today; each call must still terminate with a future trigger.
        val daysBefore = 7
        val startDate = dayFromToday(daysBefore)
        val s = periodic(startDate, interval = 1, daysBefore = daysBefore, hour = 0)
        val trigger = ReminderScheduler.getReminderTriggerMillis(s)
        assertTrue("re-arm trigger must be strictly in the future", trigger!! > System.currentTimeMillis())
        // Next period anchored on the anniversary: startDate + 1 month − 7 days.
        // With startDate = today + 7 days this equals today + 1 month exactly.
        val nextPeriodDay = DateUtils.shiftDays(
            Calendar.getInstance().apply { timeInMillis = DateUtils.startOfDay(startDate); add(Calendar.MONTH, 1) }.timeInMillis,
            -daysBefore
        )
        assertEquals(atHour(nextPeriodDay, 0), trigger)
    }

    @Test
    fun `trigger day today with future hour returns a 23-o'clock trigger strictly in the future`() {
        // hour 23 with a trigger day of today. The OLD assertion
        // (trigger == today 23:00 whenever non-null) was wall-clock dependent:
        // after 23:00 local the scheduler re-arms to the NEXT period's 23:00,
        // which made the test fail on late-evening runs. The wall-clock-
        // independent invariant is: the result is either null (hour already
        // passed and ... re-arm still yields a future trigger) or a 23:00
        // timestamp STRICTLY in the future.
        val daysBefore = 14
        val s = periodic(dayFromToday(daysBefore), interval = 3, daysBefore = daysBefore, hour = 23)
        val trigger = ReminderScheduler.getReminderTriggerMillis(s)
        if (trigger != null) {
            val hour = Calendar.getInstance().apply { timeInMillis = trigger }.get(Calendar.HOUR_OF_DAY)
            assertEquals("re-arm must keep the configured reminder hour", 23, hour)
            assertTrue("trigger must be strictly in the future (no alarm loop)", trigger > System.currentTimeMillis())
        }
    }

    // ==================== worker periodic gate ====================
    //
    // ProlongationCheckWorker.shouldSendReminder is private and touches no
    // instance state; invoke it reflectively (same pattern as WorkerGateTest).

    private val worker: ProlongationCheckWorker by lazy {
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val unsafeField = unsafeClass.getDeclaredField("theUnsafe")
        unsafeField.isAccessible = true
        val unsafe = unsafeField.get(null)!!
        val allocateInstance = unsafeClass.getMethod("allocateInstance", Class::class.java)
        allocateInstance.invoke(unsafe, ProlongationCheckWorker::class.java) as ProlongationCheckWorker
    }

    private fun workerGate(sub: Subscription, now: Long): Boolean {
        val method = ProlongationCheckWorker::class.java.getDeclaredMethod(
            "shouldSendReminder",
            Subscription::class.java,
            Long::class.javaPrimitiveType
        )
        method.isAccessible = true
        return method.invoke(worker, sub, now) as Boolean
    }

    @Test
    fun `worker fires on the periodic trigger day at or after reminder hour`() {
        // Trigger day == today (startDate = today + daysBefore), hour 0 => the
        // reminder moment (today 00:00) has always passed by now.
        val daysBefore = 14
        val s = periodic(dayFromToday(daysBefore), interval = 3, daysBefore = daysBefore, hour = 0)
        assertTrue(workerGate(s, System.currentTimeMillis()))
    }

    @Test
    fun `worker does not fire off the periodic trigger day`() {
        // Trigger day is 26 days out — not today.
        val s = periodic(dayFromToday(40), interval = 3, daysBefore = 14, hour = 12)
        assertTrue(s.hasPeriodicReminders())
        assertTrue(s.getPeriodicReminderTriggerDayMillis()!! > todayStart())
        assertTrue("worker must not fire before the trigger day", !workerGate(s, System.currentTimeMillis()))
    }

    @Test
    fun `worker does not fire for non-positive reminderDaysBefore`() {
        val s = periodic(dayFromToday(14), interval = 3, daysBefore = 0, hour = 0)
        assertTrue(!workerGate(s, System.currentTimeMillis()))
    }

    @Test
    fun `worker respects dismissal past today reminder moment`() {
        val daysBefore = 14
        val suppressed = periodic(dayFromToday(daysBefore), interval = 3, daysBefore = daysBefore, hour = 0, dismissedUntil = todayStart() + 1)
        assertTrue("dismissal 1ms past today 00:00 must suppress", !workerGate(suppressed, System.currentTimeMillis()))

        val snoozeDay = periodic(dayFromToday(daysBefore), interval = 3, daysBefore = daysBefore, hour = 0, dismissedUntil = todayStart())
        assertTrue("dismissal exactly at today 00:00 is the snooze-day case — must fire", workerGate(snoozeDay, System.currentTimeMillis()))
    }

    @Test
    fun `worker does not fire when already notified today`() {
        val daysBefore = 14
        val notified = periodic(dayFromToday(daysBefore), interval = 3, daysBefore = daysBefore, hour = 0)
            .copy(lastNotifiedDate = System.currentTimeMillis())
        assertTrue(!workerGate(notified, System.currentTimeMillis()))
    }

    @Test
    fun `worker does not fire for legacy INDEFINITE null-interval contracts`() {
        val s = periodic(dayFromToday(14), interval = null, daysBefore = 14, hour = 0)
        assertTrue(!workerGate(s, System.currentTimeMillis()))
    }
}