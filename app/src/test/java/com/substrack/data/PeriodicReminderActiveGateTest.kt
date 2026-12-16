package com.substrack.data

import com.substrack.util.DateUtils
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the PERIODIC branch of [Subscription.isReminderActive]:
 *
 *  - PERIODIC model ([hasPeriodicReminders]: INDEFINITE + remindersEnabled +
 *    positive reminderIntervalMonths): active while today has not passed the
 *    trigger day ([getPeriodicReminderTriggerDayMillis] — the next anniversary
 *    of startDate minus reminderDaysBefore).
 *  - LEGACY model: unchanged single-trigger window (covered exhaustively in
 *    ReminderActiveGateTest); here we only verify the periodic branch does not
 *    hijack finite contracts and that legacy INDEFINITE (null/non-positive
 *    interval) stays reminder-inactive.
 *
 * NOTE on the "trigger day in the past" scenario:
 * [getPeriodicReminderTriggerDayMillis] re-arms — it advances the anniversary
 * by whole interval months until the trigger day is TODAY OR LATER. A past
 * trigger day is therefore unreachable through the public API, and the periodic
 * branch of isReminderActive() can never return false. The test
 * `periodic trigger day re-arms ...` below pins that behaviour explicitly.
 *
 * Plain JVM tests, no Robolectric. All fixtures are relative to
 * System.currentTimeMillis() (start-of-day aligned) so they never go stale.
 */
class PeriodicReminderActiveGateTest {

    private val DAY_MS = 86_400_000L

    private fun todayStart(): Long = DateUtils.startOfDay(System.currentTimeMillis())

    private fun dayFromToday(days: Int): Long = DateUtils.shiftDays(todayStart(), days)

    /** Periodic INDEFINITE subscription anchored on [startDate]. */
    private fun periodic(
        startDate: Long,
        interval: Int? = 3,
        daysBefore: Int = 14,
        enabled: Boolean = true
    ): Subscription = Subscription(
        id = 1L,
        name = "periodic-active-gate",
        status = SubscriptionStatus.ACTIVE,
        contractDurationType = ContractDurationType.INDEFINITE,
        startDate = startDate,
        remindersEnabled = enabled,
        reminderDaysBefore = daysBefore,
        reminderIntervalMonths = interval
    )

    // ==================== periodic path: active ====================

    @Test
    fun `isReminderActive is true when periodic trigger day is in the future`() {
        // startDate 40 days out, 3-month interval, 14-day lead =>
        // trigger day is 26 days out — strictly ahead of today at any wall clock.
        val sub = periodic(dayFromToday(40), interval = 3, daysBefore = 14)
        assertTrue(sub.hasPeriodicReminders())
        assertTrue(sub.getPeriodicReminderTriggerDayMillis()!! > todayStart())
        assertTrue(sub.isReminderActive())
    }

    @Test
    fun `isReminderActive is true when periodic trigger day is today`() {
        // startDate = today + daysBefore => the raw trigger day is exactly TODAY.
        // The re-arm loop does not advance (trigger >= today), gate is true.
        val daysBefore = 14
        val sub = periodic(dayFromToday(daysBefore), interval = 3, daysBefore = daysBefore)
        assertTrue(sub.getPeriodicReminderTriggerDayMillis()!! == todayStart())
        assertTrue("trigger day == today is still inside the reminder window", sub.isReminderActive())
    }

    // ==================== periodic path: re-arm (past trigger unreachable) ====================

    @Test
    fun `periodic trigger day re-arms into the future so the gate never sees a past trigger`() {
        // Fixture whose RAW anniversary trigger day would be YESTERDAY:
        // startDate = today + daysBefore - 1 => raw trigger = today - 1.
        // getPeriodicReminderTriggerDayMillis must advance by whole interval
        // months until the trigger day is today or later — a past trigger day
        // can never escape through the public API, so the periodic branch of
        // isReminderActive() cannot return false.
        val daysBefore = 14
        val rawTriggerDay = dayFromToday(-1) // yesterday
        val sub = periodic(dayFromToday(daysBefore - 1), interval = 3, daysBefore = daysBefore)

        val trigger = sub.getPeriodicReminderTriggerDayMillis()!!
        assertTrue(
            "re-armed trigger day (expected >= today, got $trigger) must never be in the past",
            trigger >= todayStart()
        )
        assertTrue("re-armed periodic subscription stays reminder-active", sub.isReminderActive())
        // Sanity: the raw (non-re-armed) trigger day would indeed have been past.
        assertTrue(DateUtils.shiftDays(DateUtils.startOfDay(dayFromToday(daysBefore - 1)), -daysBefore) == rawTriggerDay)
    }

    // ==================== periodic path: negative cases ====================

    @Test
    fun `isReminderActive is false when periodic reminders are disabled`() {
        // remindersEnabled=false => hasPeriodicReminders() false => legacy path;
        // INDEFINITE => isRemindersEnabled() false => inactive.
        val sub = periodic(dayFromToday(40), interval = 3, enabled = false)
        assertFalse(sub.hasPeriodicReminders())
        assertFalse(sub.isReminderActive())
    }

    @Test
    fun `isReminderActive is false for INDEFINITE with null interval (legacy regression)`() {
        val sub = periodic(dayFromToday(40), interval = null)
        assertFalse(sub.hasPeriodicReminders())
        assertFalse("legacy INDEFINITE contracts keep the no-reminder behavior", sub.isReminderActive())
    }

    @Test
    fun `isReminderActive is false for INDEFINITE with zero or negative interval`() {
        assertFalse(periodic(dayFromToday(40), interval = 0).isReminderActive())
        assertFalse(periodic(dayFromToday(40), interval = -5).isReminderActive())
    }

    @Test
    fun `isReminderActive legacy window still drives finite contracts with interval set`() {
        // The interval column must not hijack finite contracts: a DAYS contract
        // expiring inside the legacy window stays active, outside stays inactive.
        val inside = Subscription(
            id = 2L,
            contractDurationType = ContractDurationType.DAYS,
            contractDurationValue = 5,
            startDate = todayStart(),
            reminderDaysBefore = 14,
            remindersEnabled = true,
            reminderIntervalMonths = 3
        )
        assertTrue(inside.isReminderActive())

        val outside = Subscription(
            id = 3L,
            contractDurationType = ContractDurationType.DAYS,
            contractDurationValue = 20,
            startDate = todayStart(),
            reminderDaysBefore = 14,
            remindersEnabled = true,
            reminderIntervalMonths = 3
        )
        assertFalse(outside.isReminderActive())
    }
}