package com.substrack.data

import com.substrack.util.DateUtils
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the periodic-reminder gate [Subscription.hasPeriodicReminders]
 * and the gate compositions used by the scheduler/workers/receivers:
 *
 *  - hasPeriodicReminders(): remindersEnabled && INDEFINITE && interval > 0.
 *    It deliberately does NOT reuse isRemindersEnabled() (which excludes
 *    INDEFINITE contracts) — a periodic reminder has no expiry to count down to.
 *  - The "reminder path" composition used by BootCompletedReceiver,
 *    ProlongationCheckWorker.doWork and ReminderScheduler.scheduleAllReminders:
 *        sub.isActive && (sub.isRemindersEnabled() || sub.hasPeriodicReminders())
 *  - Legacy regression: INDEFINITE contracts with a null/non-positive interval
 *    keep the legacy behavior — no reminders at all.
 *
 * Plain JVM tests, no Robolectric (android.jar stubs are never touched).
 */
class PeriodicReminderGateTest {

    private val DAY_MS = 86_400_000L

    private fun todayStart(): Long = DateUtils.startOfDay(System.currentTimeMillis())

    private fun indefinite(interval: Int?, enabled: Boolean = true): Subscription = Subscription(
        id = 1L,
        name = "periodic-gate",
        contractDurationType = ContractDurationType.INDEFINITE,
        startDate = todayStart(),
        remindersEnabled = enabled,
        reminderIntervalMonths = interval
    )

    // ==================== hasPeriodicReminders ====================

    @Test
    fun `hasPeriodicReminders is true for INDEFINITE with positive interval`() {
        for (interval in listOf(3, 6, 12, 1)) {
            assertTrue("interval=$interval", indefinite(interval).hasPeriodicReminders())
        }
    }

    @Test
    fun `hasPeriodicReminders is false for INDEFINITE with null interval (legacy)`() {
        assertFalse("null interval must keep legacy no-reminder behavior", indefinite(null).hasPeriodicReminders())
    }

    @Test
    fun `hasPeriodicReminders is false for INDEFINITE with zero or negative interval`() {
        assertFalse(indefinite(0).hasPeriodicReminders())
        assertFalse(indefinite(-1).hasPeriodicReminders())
        assertFalse(indefinite(-12).hasPeriodicReminders())
    }

    @Test
    fun `hasPeriodicReminders is false when reminders disabled`() {
        assertFalse(indefinite(3, enabled = false).hasPeriodicReminders())
    }

    @Test
    fun `hasPeriodicReminders is false for non-INDEFINITE contracts even with interval set`() {
        // The interval column is meaningless outside INDEFINITE — the periodic
        // path must never hijack DAYS/MONTHS/YEARS/SPECIFIC_DATE contracts.
        val today = todayStart()
        val days = Subscription(
            contractDurationType = ContractDurationType.DAYS,
            contractDurationValue = 30,
            startDate = today,
            reminderIntervalMonths = 3
        )
        assertFalse(days.hasPeriodicReminders())

        val months = Subscription(
            contractDurationType = ContractDurationType.MONTHS,
            contractDurationValue = 12,
            startDate = today,
            reminderIntervalMonths = 6
        )
        assertFalse(months.hasPeriodicReminders())

        val specific = Subscription(
            contractDurationType = ContractDurationType.SPECIFIC_DATE,
            contractEndDate = today + 30 * DAY_MS,
            startDate = today,
            reminderIntervalMonths = 12
        )
        assertFalse(specific.hasPeriodicReminders())
    }

    @Test
    fun `hasPeriodicReminders does not depend on contract expiry state`() {
        // INDEFINITE contracts have no expiry; the gate is purely
        // (remindersEnabled, INDEFINITE, interval > 0).
        assertTrue(indefinite(3).hasPeriodicReminders())
        assertTrue(indefinite(3).copy(status = SubscriptionStatus.ACTIVE).hasPeriodicReminders())
    }

    // ==================== reminder-path gate composition ====================
    //
    // Mirrors BootCompletedReceiver / ProlongationCheckWorker / scheduleAllReminders:
    //     sub.isActive && (sub.isRemindersEnabled() || sub.hasPeriodicReminders())

    private fun onReminderPath(sub: Subscription): Boolean =
        sub.isActive && (sub.isRemindersEnabled() || sub.hasPeriodicReminders())

    @Test
    fun `reminder path includes INDEFINITE periodic subscription`() {
        assertTrue("periodic INDEFINITE must be on the reminder path", onReminderPath(indefinite(3)))
    }

    @Test
    fun `reminder path excludes INDEFINITE null-interval subscription (legacy regression)`() {
        assertFalse(
            "INDEFINITE without interval must stay off the reminder path",
            onReminderPath(indefinite(null))
        )
    }

    @Test
    fun `reminder path excludes inactive periodic subscription`() {
        val suspended = indefinite(3).copy(status = SubscriptionStatus.SUSPENDED)
        assertFalse(onReminderPath(suspended))
        val terminated = indefinite(6).copy(status = SubscriptionStatus.TERMINATED)
        assertFalse(onReminderPath(terminated))
    }

    @Test
    fun `reminder path excludes periodic subscription with reminders disabled`() {
        assertFalse(onReminderPath(indefinite(3, enabled = false)))
    }

    @Test
    fun `reminder path still includes legacy finite subscriptions`() {
        val legacy = Subscription(
            contractDurationType = ContractDurationType.DAYS,
            contractDurationValue = 30,
            startDate = todayStart(),
            remindersEnabled = true,
            reminderDaysBefore = 14
        )
        assertTrue("finite contracts keep working through isRemindersEnabled", onReminderPath(legacy))
    }

    @Test
    fun `isRemindersEnabled stays false for INDEFINITE even with periodic interval`() {
        // The periodic gate must NOT leak into isRemindersEnabled — prolongation
        // and the legacy window checks rely on that exclusion.
        assertFalse(indefinite(3).isRemindersEnabled())
        // isReminderActive() now routes periodic INDEFINITE contracts through the
        // PERIODIC branch (trigger day >= today, re-armed by
        // getPeriodicReminderTriggerDayMillis), so they ARE reminder-active even
        // though isRemindersEnabled() stays false. See PeriodicReminderActiveGateTest.
        assertTrue(
            "periodic INDEFINITE is reminder-active via the periodic branch",
            indefinite(3).isReminderActive()
        )
    }
}