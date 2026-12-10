package com.substrack.viewmodel

import com.substrack.data.ContractDurationType
import com.substrack.data.ReminderType
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for the subscription lifecycle state model:
 *  1) [SubscriptionViewModel.suspendSubscription] / [SubscriptionViewModel.resumeSubscription]
 *     / [SubscriptionViewModel.terminateSubscription] / [SubscriptionViewModel.restoreSubscription]
 *     transition rules (including no-ops from invalid source states).
 *  2) Worker gate: [SubscriptionViewModel.getSubscriptionsNeedingNotification] excludes
 *     SUSPENDED (and TERMINATED) subscriptions via the `isActive` filter.
 *
 * Plain JVM tests: hand-written in-memory DAO ([StubSubscriptionDao]) and a no-op [StubContext].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SubscriptionLifecycleTest {

    private val dayMs = 86_400_000L

    /** A subscription whose contract expires ~60 days from now (inside no reminder window yet). */
    private fun sub(
        id: Long,
        status: SubscriptionStatus,
        name: String = "Netflix"
    ) = Subscription(
        id = id,
        name = name,
        status = status,
        startDate = System.currentTimeMillis() - 30 * dayMs,
        contractDurationType = ContractDurationType.MONTHS,
        contractDurationValue = 2,
        reminderType = ReminderType.TWO_WEEKS
    )

    private fun viewModelFor(dao: StubSubscriptionDao): SubscriptionViewModel =
        SubscriptionViewModel(dao, StubContext())

    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    // ────────────────────────────────────────────────────────────
    // suspend
    // ────────────────────────────────────────────────────────────

    @Test
    fun `suspendSubscription transitions ACTIVE to SUSPENDED`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.ACTIVE)))
        val viewModel = viewModelFor(dao)

        viewModel.suspendSubscription(1L)

        assertEquals(SubscriptionStatus.SUSPENDED, dao.getSubscriptionById(1L)?.status)
        assertEquals("suspend must issue exactly one update", 1, dao.updated.size)
    }

    @Test
    fun `suspendSubscription is a no-op when already SUSPENDED`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.SUSPENDED)))
        val viewModel = viewModelFor(dao)

        viewModel.suspendSubscription(1L)

        assertEquals(SubscriptionStatus.SUSPENDED, dao.getSubscriptionById(1L)?.status)
        assertTrue("no-op suspend must not call update", dao.updated.isEmpty())
    }

    @Test
    fun `suspendSubscription is a no-op when TERMINATED`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.TERMINATED)))
        val viewModel = viewModelFor(dao)

        viewModel.suspendSubscription(1L)

        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(1L)?.status)
        assertTrue("no-op suspend must not call update", dao.updated.isEmpty())
    }

    // ────────────────────────────────────────────────────────────
    // resume
    // ────────────────────────────────────────────────────────────

    @Test
    fun `resumeSubscription transitions SUSPENDED to ACTIVE`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.SUSPENDED)))
        val viewModel = viewModelFor(dao)

        viewModel.resumeSubscription(1L)

        assertEquals(SubscriptionStatus.ACTIVE, dao.getSubscriptionById(1L)?.status)
        assertEquals(1, dao.updated.size)
    }

    @Test
    fun `resumeSubscription is a no-op when already ACTIVE`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.ACTIVE)))
        val viewModel = viewModelFor(dao)

        viewModel.resumeSubscription(1L)

        assertEquals(SubscriptionStatus.ACTIVE, dao.getSubscriptionById(1L)?.status)
        assertTrue("no-op resume must not call update", dao.updated.isEmpty())
    }

    @Test
    fun `resumeSubscription is a no-op when TERMINATED`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.TERMINATED)))
        val viewModel = viewModelFor(dao)

        viewModel.resumeSubscription(1L)

        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(1L)?.status)
        assertTrue("no-op resume must not call update", dao.updated.isEmpty())
    }

    // ────────────────────────────────────────────────────────────
    // terminate
    // ────────────────────────────────────────────────────────────

    @Test
    fun `terminateSubscription transitions ACTIVE to TERMINATED`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.ACTIVE)))
        val viewModel = viewModelFor(dao)

        viewModel.terminateSubscription(1L)

        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(1L)?.status)
        assertEquals(1, dao.updated.size)
    }

    @Test
    fun `terminateSubscription transitions SUSPENDED to TERMINATED`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.SUSPENDED)))
        val viewModel = viewModelFor(dao)

        viewModel.terminateSubscription(1L)

        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(1L)?.status)
        assertEquals(1, dao.updated.size)
    }

    @Test
    fun `terminateSubscription is a no-op when already TERMINATED`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.TERMINATED)))
        val viewModel = viewModelFor(dao)

        viewModel.terminateSubscription(1L)

        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(1L)?.status)
        assertTrue("no-op terminate must not call update", dao.updated.isEmpty())
    }

    // ────────────────────────────────────────────────────────────
    // restore
    // ────────────────────────────────────────────────────────────

    @Test
    fun `restoreSubscription transitions TERMINATED to ACTIVE`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.TERMINATED)))
        val viewModel = viewModelFor(dao)

        viewModel.restoreSubscription(1L)

        assertEquals(SubscriptionStatus.ACTIVE, dao.getSubscriptionById(1L)?.status)
        assertEquals(1, dao.updated.size)
    }

    @Test
    fun `restoreSubscription is a no-op when already ACTIVE`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.ACTIVE)))
        val viewModel = viewModelFor(dao)

        viewModel.restoreSubscription(1L)

        assertEquals(SubscriptionStatus.ACTIVE, dao.getSubscriptionById(1L)?.status)
        assertTrue("no-op restore must not call update", dao.updated.isEmpty())
    }

    @Test
    fun `restoreSubscription is a no-op when SUSPENDED`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.SUSPENDED)))
        val viewModel = viewModelFor(dao)

        viewModel.restoreSubscription(1L)

        assertEquals(SubscriptionStatus.SUSPENDED, dao.getSubscriptionById(1L)?.status)
        assertTrue("no-op restore must not call update", dao.updated.isEmpty())
    }

    // ────────────────────────────────────────────────────────────
    // Full lifecycle round-trip
    // ────────────────────────────────────────────────────────────

    @Test
    fun `full lifecycle ACTIVE to SUSPENDED to TERMINATED to ACTIVE round-trips cleanly`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.ACTIVE)))
        val viewModel = viewModelFor(dao)

        viewModel.suspendSubscription(1L)   // ACTIVE -> SUSPENDED
        viewModel.terminateSubscription(1L) // SUSPENDED -> TERMINATED
        viewModel.restoreSubscription(1L)   // TERMINATED -> ACTIVE

        assertEquals(SubscriptionStatus.ACTIVE, dao.getSubscriptionById(1L)?.status)
        assertEquals("one update per transition", 3, dao.updated.size)
    }

    // ────────────────────────────────────────────────────────────
    // Worker gate (getSubscriptionsNeedingNotification)
    // ────────────────────────────────────────────────────────────

    @Test
    fun `worker gate excludes SUSPENDED and TERMINATED subscriptions and includes ACTIVE`() = runBlocking {
        val active = sub(1L, SubscriptionStatus.ACTIVE, name = "Active")
        val suspended = sub(2L, SubscriptionStatus.SUSPENDED, name = "Suspended")
        val terminated = sub(3L, SubscriptionStatus.TERMINATED, name = "Terminated")
        val dao = StubSubscriptionDao(listOf(active, suspended, terminated))
        val viewModel = viewModelFor(dao)

        val needing = viewModel.getSubscriptionsNeedingNotification()

        assertEquals(
            "only the ACTIVE subscription may be notified",
            listOf(1L),
            needing.map { it.first.id }
        )
    }

    @Test
    fun `worker gate yields nothing when every subscription is non-ACTIVE`() = runBlocking {
        val suspended = sub(1L, SubscriptionStatus.SUSPENDED)
        val terminated = sub(2L, SubscriptionStatus.TERMINATED)
        val dao = StubSubscriptionDao(listOf(suspended, terminated))
        val viewModel = viewModelFor(dao)

        val needing = viewModel.getSubscriptionsNeedingNotification()

        assertTrue("SUSPENDED/TERMINATED subscriptions must never reach the worker", needing.isEmpty())
    }
}