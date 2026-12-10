package com.substrack.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Semantics of the lifecycle state model (Task 1a):
 *  - [SubscriptionStatus] has exactly ACTIVE / SUSPENDED / TERMINATED.
 *  - [Subscription.isActive] is the computed legacy flag: true ONLY for ACTIVE.
 *    SUSPENDED and TERMINATED are excluded everywhere `isActive` is read
 *    (worker gate, scheduler, dashboard totals).
 */
class SubscriptionStatusTest {

    @Test
    fun `SubscriptionStatus enum contains exactly ACTIVE SUSPENDED TERMINATED`() {
        assertEquals(
            listOf("ACTIVE", "SUSPENDED", "TERMINATED"),
            SubscriptionStatus.entries.map { it.name }
        )
    }

    @Test
    fun `isActive is true only for ACTIVE`() {
        assertTrue(subscription(SubscriptionStatus.ACTIVE).isActive)
        assertFalse("SUSPENDED must not be active", subscription(SubscriptionStatus.SUSPENDED).isActive)
        assertFalse("TERMINATED must not be active", subscription(SubscriptionStatus.TERMINATED).isActive)
    }

    @Test
    fun `isActive is a computed property derived from status`() {
        // copy() with a new status must flip the flag without any other field change.
        val base = subscription(SubscriptionStatus.ACTIVE)
        assertFalse(base.copy(status = SubscriptionStatus.SUSPENDED).isActive)
        assertFalse(base.copy(status = SubscriptionStatus.TERMINATED).isActive)
        assertTrue(base.copy(status = SubscriptionStatus.ACTIVE).isActive)
    }

    @Test
    fun `default status of a new Subscription is ACTIVE`() {
        assertEquals(SubscriptionStatus.ACTIVE, Subscription().status)
        assertTrue(Subscription().isActive)
    }

    private fun subscription(status: SubscriptionStatus) = Subscription(
        id = 1,
        name = "Netflix",
        status = status
    )
}