package com.substrack.data

import com.substrack.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the contract-expiry clamp on dismissal timestamps.
 *
 * Bug being fixed: a long dismissal (e.g. 30 days) on a subscription expiring
 * sooner used to push dismissedUntil past the contract expiry, which swallowed
 * the FINAL reminder (the worker filters daysLeft < 0) and left the snooze alarm
 * armed at dismissedUntil + buffer, waking the app for an expired subscription.
 * dismissForDays/dismissUntil must now clamp dismissedUntil to the expiry day
 * (start of the last contract day). INDEFINITE contracts have no expiry and
 * never raise reminders, so their dismissals stay unclamped.
 */
class DismissExpiryClampTest {

    private val DAY_MS = 86_400_000L

    /** DAYS-type contract ending [days] whole days from today (start-of-day aligned). */
    private fun subEndingIn(days: Int): Subscription = Subscription(
        id = 1L,
        name = "clamp-test",
        contractDurationType = ContractDurationType.DAYS,
        contractDurationValue = days,
        startDate = System.currentTimeMillis()
    )

    private fun indefiniteSub(): Subscription = Subscription(
        id = 2L,
        name = "indefinite-test",
        contractDurationType = ContractDurationType.INDEFINITE,
        startDate = System.currentTimeMillis()
    )

    @Test
    fun `dismissForDays shorter than expiry is unchanged`() {
        val sub = subEndingIn(days = 30)
        val expiry = DateUtils.startOfDay(sub.getContractExpirationDate())
        val before = System.currentTimeMillis()

        val dismissedUntil = sub.dismissForDays(7).dismissedUntil

        assertNotNull("dismissForDays must set a dismissal", dismissedUntil)
        assertTrue("dismissal must stay below the expiry clamp", dismissedUntil!! < expiry)
        assertTrue(
            "dismissal must be ~7 days out",
            dismissedUntil - before in (7L * DAY_MS - 60_000L)..(7L * DAY_MS + 60_000L)
        )
    }

    @Test
    fun `dismissForDays longer than expiry is clamped to expiry start of day`() {
        val sub = subEndingIn(days = 7)
        val expiry = DateUtils.startOfDay(sub.getContractExpirationDate())

        val dismissedUntil = sub.dismissForDays(30).dismissedUntil

        assertEquals("dismissal must be clamped to the contract expiry", expiry, dismissedUntil)
    }

    @Test
    fun `dismissUntil beyond expiry is clamped and in-time target is kept`() {
        val sub = subEndingIn(days = 7)
        val expiry = DateUtils.startOfDay(sub.getContractExpirationDate())
        val soon = DateUtils.startOfDay(System.currentTimeMillis()) + DAY_MS

        assertEquals(
            "dismissal past expiry must be clamped to the expiry day",
            expiry,
            sub.dismissUntil(System.currentTimeMillis() + 30L * DAY_MS).dismissedUntil
        )
        assertEquals("dismissal within the contract must be kept as-is", soon, sub.dismissUntil(soon).dismissedUntil)
    }

    @Test
    fun `dismissUntil in the past clears the dismissal`() {
        val sub = subEndingIn(days = 30)
        assertNull(sub.dismissUntil(System.currentTimeMillis() - DAY_MS).dismissedUntil)
    }

    @Test
    fun `INDEFINITE contracts are not clamped`() {
        val sub = indefiniteSub()
        val before = System.currentTimeMillis()

        val dismissedUntil = sub.dismissForDays(30).dismissedUntil
        assertNotNull(dismissedUntil)
        assertTrue(
            "INDEFINITE dismissal must not be clamped (no expiry, no reminders)",
            dismissedUntil!! - before in (30L * DAY_MS - 60_000L)..(30L * DAY_MS + 60_000L)
        )

        val farFuture = before + 365L * DAY_MS
        assertEquals(farFuture, sub.dismissUntil(farFuture).dismissedUntil)
    }

    @Test
    fun `clamped dismissal ends on the expiry day so the FINAL reminder can still fire`() {
        // Subscription expiring today: on the expiry day daysLeft == 0 (FINAL phase),
        // and the clamped dismissedUntil (start of today) has already elapsed, so the
        // worker's dismissedUntil filter no longer suppresses the FINAL reminder.
        val today = DateUtils.startOfDay(System.currentTimeMillis())
        val sub = Subscription(
            id = 3L,
            contractDurationType = ContractDurationType.SPECIFIC_DATE,
            startDate = today - 10L * DAY_MS,
            contractEndDate = today
        )

        val dismissedUntil = sub.dismissForDays(30).dismissedUntil

        assertEquals("clamp ceiling is the start of the expiry day", today, dismissedUntil)
        assertEquals(0, sub.daysUntilContractExpiry())
        assertEquals(ReminderPhase.FINAL, ReminderPhase.fromDaysLeft(sub.daysUntilContractExpiry()))
        assertTrue(
            "the FINAL reminder must not be suppressed by the clamped dismissal",
            dismissedUntil!! <= System.currentTimeMillis()
        )
    }
}