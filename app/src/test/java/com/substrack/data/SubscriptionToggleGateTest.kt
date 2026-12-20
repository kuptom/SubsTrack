package com.substrack.data

import com.substrack.scheduler.ReminderScheduler
import com.substrack.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * Unit tests for the remindersEnabled toggle semantics introduced with the
 * ReminderSettingsCard / ReminderSettingsDialog enable switch and persisted by
 * the Add/Edit wizard (MainActivity insert/edit paths):
 *
 *  - [Subscription.isRemindersEnabled]: legacy single-trigger gate — false for
 *    INDEFINITE contracts regardless of the interval, false when the toggle is
 *    off, for BOTH contract shapes;
 *  - [Subscription.hasPeriodicReminders]: periodic gate — INDEFINITE +
 *    positive reminderIntervalValue + toggle on;
 *  - the scheduleAllReminders eligibility predicate verbatim:
 *        sub.isActive && (sub.isRemindersEnabled() || sub.hasPeriodicReminders())
 *    i.e. a disabled subscription of EITHER shape is skipped, while an enabled
 *    INDEFINITE contract with a positive interval still gets armed through the
 *    periodic path.
 *
 * Determinism note: periodic fixtures anchor on startDate = today + 40 days
 * with a 14-day lead, so the computed trigger day is >= 26 days out at any
 * wall-clock run time (same convention as ScheduleAllRemindersContractTest).
 * Plain JVM — no Robolectric/Android framework; ReminderScheduler is only
 * touched through its pure getReminderTriggerMillis helper.
 */
class SubscriptionToggleGateTest {

    private fun todayStart(): Long = DateUtils.startOfDay(System.currentTimeMillis())

    private fun dayFromToday(days: Int): Long = DateUtils.shiftDays(todayStart(), days)

    /** Local [hour]:00 on the calendar day [daysFromToday] days from today. */
    private fun atHour(daysFromToday: Int, hour: Int): Long =
        Calendar.getInstance().apply {
            timeInMillis = dayFromToday(daysFromToday)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun finite(
        daysOut: Int,
        enabled: Boolean,
        interval: Int? = null,
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE
    ): Subscription = Subscription(
        id = 1L,
        name = "toggle-finite",
        status = status,
        contractDurationType = ContractDurationType.SPECIFIC_DATE,
        contractEndDate = dayFromToday(daysOut),
        startDate = dayFromToday(-90),
        remindersEnabled = enabled,
        reminderDaysBefore = 14,
        reminderTimeHour = 12,
        reminderIntervalValue = interval
    )

    private fun indefinite(
        enabled: Boolean,
        interval: Int? = 3,
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE
    ): Subscription = Subscription(
        id = 2L,
        name = "toggle-indefinite",
        status = status,
        contractDurationType = ContractDurationType.INDEFINITE,
        contractEndDate = null,
        // 40 days out with a 14-day lead => trigger day >= 26 days out.
        startDate = dayFromToday(40),
        remindersEnabled = enabled,
        reminderDaysBefore = 14,
        reminderTimeHour = 9,
        reminderIntervalValue = interval
    )

    /**
     * Verbatim mirror of the scheduleAllReminders eligibility gate:
     *     if (!sub.isActive || (!sub.isRemindersEnabled() && !sub.hasPeriodicReminders())) continue
     * Returns the trigger millis that WOULD be armed, or null when skipped.
     */
    private fun wouldArmAlarm(sub: Subscription): Long? {
        if (!sub.isActive || (!sub.isRemindersEnabled() && !sub.hasPeriodicReminders())) return null
        return ReminderScheduler.getReminderTriggerMillis(sub)
    }

    // ==================== isRemindersEnabled / hasPeriodicReminders ====================

    @Test
    fun `finite enabled is legacy-enabled and never periodic`() {
        val sub = finite(daysOut = 40, enabled = true, interval = 3)
        assertTrue(sub.isRemindersEnabled())
        assertFalse(
            "the interval column must not route a finite contract onto the periodic path",
            sub.hasPeriodicReminders()
        )
    }

    @Test
    fun `finite disabled is gated out of BOTH reminder models`() {
        val sub = finite(daysOut = 40, enabled = false, interval = 3)
        assertFalse(sub.isRemindersEnabled())
        assertFalse("toggle off must disable the periodic model too", sub.hasPeriodicReminders())
        assertFalse(sub.isReminderActive())
    }

    @Test
    fun `indefinite enabled with positive interval is periodic-only`() {
        val sub = indefinite(enabled = true, interval = 3)
        assertFalse(
            "isRemindersEnabled excludes INDEFINITE contracts even on the periodic path",
            sub.isRemindersEnabled()
        )
        assertTrue(sub.hasPeriodicReminders())
        assertTrue(sub.isReminderActive())
    }

    @Test
    fun `indefinite disabled is gated out of BOTH reminder models`() {
        val sub = indefinite(enabled = false, interval = 3)
        assertFalse(sub.isRemindersEnabled())
        assertFalse(sub.hasPeriodicReminders())
        assertFalse(sub.isReminderActive())
        assertNull("a disabled periodic contract must not compute a trigger", ReminderScheduler.getReminderTriggerMillis(sub))
    }

    @Test
    fun `indefinite with null or non-positive interval stays legacy-off regardless of the toggle`() {
        for (interval in listOf(null, 0, -5)) {
            val sub = indefinite(enabled = true, interval = interval)
            assertFalse("interval=$interval must not enable the periodic model", sub.hasPeriodicReminders())
            assertFalse(sub.isRemindersEnabled())
            assertFalse(sub.isReminderActive())
        }
    }

    // ==================== scheduleAllReminders eligibility predicate ====================

    @Test
    fun `scheduler arms an enabled finite contract at expiry minus lead`() {
        val sub = finite(daysOut = 40, enabled = true)
        val trigger = wouldArmAlarm(sub)
        assertNotNull("enabled finite contract inside the window must arm", trigger)
        assertEquals("trigger = end - 14 days at 12:00", atHour(40 - 14, 12), trigger)
    }

    @Test
    fun `scheduler skips a disabled finite contract`() {
        assertNull(wouldArmAlarm(finite(daysOut = 40, enabled = false)))
    }

    @Test
    fun `scheduler skips a disabled INDEFINITE contract even with a positive interval`() {
        assertNull(wouldArmAlarm(indefinite(enabled = false, interval = 3)))
    }

    @Test
    fun `scheduler arms an enabled INDEFINITE contract through the periodic path`() {
        // INDEFINITE is excluded by isRemindersEnabled alone — the gate must
        // additionally consult hasPeriodicReminders, otherwise wizard-saved
        // periodic reminders would never be armed.
        val sub = indefinite(enabled = true, interval = 3)
        val trigger = wouldArmAlarm(sub)
        assertNotNull("periodic reminders must be armed", trigger)
        assertEquals(
            "periodic trigger = anniversary(start) - 14 days at 09:00",
            atHour(40 - 14, 9),
            trigger
        )
        assertTrue(trigger!! > System.currentTimeMillis())
    }

    @Test
    fun `scheduler skips INDEFINITE without a valid interval`() {
        assertNull(wouldArmAlarm(indefinite(enabled = true, interval = null)))
        assertNull(wouldArmAlarm(indefinite(enabled = true, interval = 0)))
    }

    @Test
    fun `scheduler skips inactive subscriptions of either shape`() {
        assertNull(wouldArmAlarm(finite(daysOut = 40, enabled = true, status = SubscriptionStatus.SUSPENDED)))
        assertNull(wouldArmAlarm(finite(daysOut = 40, enabled = true, status = SubscriptionStatus.TERMINATED)))
        assertNull(wouldArmAlarm(indefinite(enabled = true, interval = 3, status = SubscriptionStatus.TERMINATED)))
    }
}