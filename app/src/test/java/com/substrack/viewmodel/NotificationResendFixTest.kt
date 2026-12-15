package com.substrack.viewmodel

import com.substrack.data.ContractDurationType
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionStatus
import com.substrack.data.markAsNotified
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for the notification re-send semantics of the new single-trigger
 * reminder model:
 *
 *  1) Subscription.markAsNotified() stamps lastNotifiedDate AND clears a stale
 *     dismissedUntil (previously dismissedUntil was left in place, which could
 *     suppress legitimate follow-up reminders).
 *  2) SubscriptionViewModel.getActiveSubscriptionsForReminders() — the input of
 *     ProlongationCheckWorker — returns only ACTIVE subscriptions with reminders
 *     enabled (INDEFINITE contracts are excluded via isRemindersEnabled).
 *  3) SubscriptionViewModel.markNotificationSent() persists markAsNotified():
 *     dismissedUntil == null and lastNotifiedDate ≈ now.
 *
 * Plain JVM tests (no Robolectric) following the SnoozeProlongateTest pattern:
 * hand-written in-memory DAO ([StubSubscriptionDao]) and a minimal [StubContext].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationResendFixTest {

    private val DAY_MS = 86_400_000L

    private fun viewModelFor(dao: StubSubscriptionDao): SubscriptionViewModel =
        SubscriptionViewModel(dao, StubContext())

    /**
     * Fixture: active, reminders enabled (default), contract ending 100 days
     * from now — far outside any reminder window, so the worker's window gate
     * never interferes with the assertions below.
     */
    private fun eligibleSub(
        id: Long = 1L,
        dismissedUntil: Long? = null,
        lastNotifiedDate: Long? = null,
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
        remindersEnabled: Boolean = true,
        contractDurationType: ContractDurationType = ContractDurationType.SPECIFIC_DATE
    ): Subscription = Subscription(
        id = id,
        name = "resend-fix-test-$id",
        contractDurationType = contractDurationType,
        contractEndDate = if (contractDurationType == ContractDurationType.INDEFINITE) null
        else System.currentTimeMillis() + 100L * DAY_MS,
        startDate = System.currentTimeMillis(),
        status = status,
        remindersEnabled = remindersEnabled,
        dismissedUntil = dismissedUntil,
        lastNotifiedDate = lastNotifiedDate
    )

    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    // ────────────────────────────────────────────────────────────
    // markAsNotified() extension semantics
    // ────────────────────────────────────────────────────────────

    @Test
    fun `markAsNotified stamps lastNotifiedDate and clears dismissedUntil`() {
        val before = System.currentTimeMillis()
        val sub = eligibleSub(
            dismissedUntil = System.currentTimeMillis() - DAY_MS, // stale dismissal in the past
            lastNotifiedDate = System.currentTimeMillis() - 3L * DAY_MS
        )

        val marked = sub.markAsNotified()
        val after = System.currentTimeMillis()

        assertNull("markAsNotified must clear dismissedUntil", marked.dismissedUntil)
        assertTrue(
            "lastNotifiedDate must be stamped with ~now",
            marked.lastNotifiedDate != null &&
                marked.lastNotifiedDate in before..after
        )
        // Everything else must be preserved.
        assertEquals(sub.id, marked.id)
        assertEquals(sub.name, marked.name)
        assertEquals(sub.contractEndDate, marked.contractEndDate)
        assertEquals(sub.isActive, marked.isActive)
        assertEquals(sub.remindersEnabled, marked.remindersEnabled)
    }

    // ────────────────────────────────────────────────────────────
    // getActiveSubscriptionsForReminders — worker input filter
    // ────────────────────────────────────────────────────────────

    @Test
    fun `worker input includes only ACTIVE subscriptions with reminders enabled`() {
        val active = eligibleSub(id = 1L)
        val suspended = eligibleSub(id = 2L, status = SubscriptionStatus.SUSPENDED)
        val terminated = eligibleSub(id = 3L, status = SubscriptionStatus.TERMINATED)
        val disabled = eligibleSub(id = 4L, remindersEnabled = false)
        val dao = StubSubscriptionDao(listOf(active, suspended, terminated, disabled))
        val viewModel = viewModelFor(dao)

        val result = runBlocking { viewModel.getActiveSubscriptionsForReminders() }

        assertEquals(
            "only the ACTIVE, reminders-enabled subscription may reach the worker",
            listOf(1L),
            result.map { it.id }
        )
    }

    @Test
    fun `worker input excludes INDEFINITE contracts`() {
        val indefinite = eligibleSub(id = 5L, contractDurationType = ContractDurationType.INDEFINITE)
        val dao = StubSubscriptionDao(listOf(indefinite))
        val viewModel = viewModelFor(dao)

        val result = runBlocking { viewModel.getActiveSubscriptionsForReminders() }

        assertTrue("INDEFINITE contracts never raise reminders", result.isEmpty())
    }

    @Test
    fun `worker input yields nothing when every subscription is ineligible`() {
        val suspended = eligibleSub(id = 1L, status = SubscriptionStatus.SUSPENDED)
        val terminated = eligibleSub(id = 2L, status = SubscriptionStatus.TERMINATED)
        val dao = StubSubscriptionDao(listOf(suspended, terminated))
        val viewModel = viewModelFor(dao)

        val result = runBlocking { viewModel.getActiveSubscriptionsForReminders() }

        assertTrue("SUSPENDED/TERMINATED subscriptions must never reach the worker", result.isEmpty())
    }

    // ────────────────────────────────────────────────────────────
    // markNotificationSent — persisted state after send
    // ────────────────────────────────────────────────────────────

    @Test
    fun `markNotificationSent clears dismissedUntil and stamps lastNotifiedDate`() {
        val now = System.currentTimeMillis()
        val sub = eligibleSub(
            id = 42L,
            dismissedUntil = now - DAY_MS, // stale dismissal must be cleared on send
            lastNotifiedDate = now - 3L * DAY_MS
        )
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

        val before = System.currentTimeMillis()
        runBlocking { viewModel.markNotificationSent(42L) }
        val after = System.currentTimeMillis()

        val stored = runBlocking { dao.getSubscriptionById(42L) }
        assertTrue("subscription should still exist", stored != null)
        assertNull("markNotificationSent must clear dismissedUntil", stored!!.dismissedUntil)
        assertTrue(
            "lastNotifiedDate should be ~now after send",
            stored.lastNotifiedDate != null && stored.lastNotifiedDate in before..after
        )
    }

    @Test
    fun `markNotificationSent with non-existent id does nothing`() {
        val sub = eligibleSub(id = 1L)
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

        runBlocking { viewModel.markNotificationSent(999L) } // must not crash

        assertTrue("no subscription update expected", dao.updated.isEmpty())
    }
}