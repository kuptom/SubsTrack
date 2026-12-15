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
 * the reminder (the worker filters daysLeft < 0) and left the snooze alarm
 * armed past expiry, waking the app for an expired subscription.
 * dismissUntil/clampDismissalUntil must now clamp dismissedUntil to the expiry
 * day (start of the last contract day). INDEFINITE contracts have no expiry and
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
    fun `dismissUntil shorter than expiry is unchanged`() {
        val sub = subEndingIn(days = 30)
        val expiry = DateUtils.startOfDay(sub.getContractExpirationDate())
        val target = System.currentTimeMillis() + 3L * DAY_MS

        val dismissedUntil = sub.dismissUntil(target).dismissedUntil

        assertNotNull("dismissUntil must set a dismissal", dismissedUntil)
        assertEquals("dismissal within the contract must be stored verbatim", target, dismissedUntil)
        assertTrue("dismissal must stay below the expiry clamp", dismissedUntil!! < expiry)
    }

    @Test
    fun `dismissUntil longer than expiry is clamped to the expiry day`() {
        val sub = subEndingIn(days = 7)
        val expiry = DateUtils.startOfDay(sub.getContractExpirationDate())

        val dismissedUntil = sub.dismissUntil(System.currentTimeMillis() + 30L * DAY_MS).dismissedUntil

        assertNotNull("dismissUntil must set a dismissal", dismissedUntil)
        assertEquals("dismissal must be clamped to the start of the expiry day", expiry, dismissedUntil)
        assertTrue("dismissal must not outlive the contract", dismissedUntil!! <= expiry)
    }

    @Test
    fun `dismissUntil in the past clears the dismissal`() {
        val sub = subEndingIn(days = 30)

        val dismissedUntil = sub.dismissUntil(System.currentTimeMillis() - DAY_MS).dismissedUntil

        assertNull("a past dismissal must clear dismissedUntil", dismissedUntil)
    }

    @Test
    fun `dismissUntil on the expiry day clamps to today`() {
        // A dismissal tapped on the expiry day itself clamps to the start of
        // today. dismissUntil only clears when the REQUESTED timestamp is in the
        // past; a future request clamped onto an elapsed expiry day is stored as
        // the clamped (stale) value — the ViewModel's snoozeUntil path is what
        // turns that into a cleared dismissal + null return (see
        // DismissClampViewModelTest).
        val today = DateUtils.startOfDay(System.currentTimeMillis())
        val sub = Subscription(
            id = 3L,
            name = "expiry-day",
            contractDurationType = ContractDurationType.SPECIFIC_DATE,
            startDate = today - 10L * DAY_MS,
            contractEndDate = today
        )

        // clampDismissalUntil alone: clamps to the (elapsed) start of today.
        val clamped = sub.clampDismissalUntil(today + 30L * DAY_MS)
        assertEquals("clamp must land on the start of the expiry day", today, clamped)

        // dismissUntil: future request → clamped to the expiry day start.
        assertEquals(
            "future request must be clamped to the start of the expiry day",
            today,
            sub.dismissUntil(today + 30L * DAY_MS).dismissedUntil
        )
    }

    @Test
    fun `dismissUntil with a past timestamp clears the dismissal`() {
        val sub = subEndingIn(days = 30)
        assertNull(
            "a past request must clear dismissedUntil",
            sub.dismissUntil(System.currentTimeMillis() - DAY_MS).dismissedUntil
        )
    }

    @Test
    fun `INDEFINITE contracts are not clamped`() {
        val sub = indefiniteSub()
        val target = System.currentTimeMillis() + 365L * DAY_MS

        assertEquals("INDEFINITE dismissals must pass through unchanged", target, sub.clampDismissalUntil(target))
        assertEquals("INDEFINITE dismissUntil must not be clamped", target, sub.dismissUntil(target).dismissedUntil)
    }

    @Test
    fun `clampDismissalUntil is idempotent at the expiry boundary`() {
        val sub = subEndingIn(days = 7)
        val expiry = DateUtils.startOfDay(sub.getContractExpirationDate())

        assertEquals("clamping the expiry start-of-day must be a no-op", expiry, sub.clampDismissalUntil(expiry))
        assertEquals(
            "clamping an already-clamped value must be a no-op",
            expiry,
            sub.clampDismissalUntil(sub.clampDismissalUntil(expiry + 10L * DAY_MS))
        )
    }
}