package com.substrack.viewmodel

import com.substrack.data.ContractDurationType
import com.substrack.data.NotificationAction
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
 * Unit tests for the subscription lifecycle state model (Task 1):
 *  1) [SubscriptionViewModel.suspendSubscription] / [SubscriptionViewModel.resumeSubscription]
 *     / [SubscriptionViewModel.terminateSubscription] / [SubscriptionViewModel.restoreSubscription]
 *     transition rules (including no-ops from invalid source states).
 *  2) Notification-history recording: terminate records a TERMINATE row, restore records
 *     a RESTORE row, suspend/resume record NOTHING.
 *  3) Worker gate: [SubscriptionViewModel.getSubscriptionsNeedingNotification] excludes
 *     SUSPENDED (and TERMINATED) subscriptions via the `isActive` filter.
 *
 * Plain JVM tests in the same style as [ReminderHistoryFlowTest]: hand-written in-memory
 * DAOs ([StubSubscriptionDao], [StubNotificationHistoryDao]) and a no-op [StubContext].
 * NOTE: actionDetails (context.getString(R.string.action_details_*)) is deliberately not
 * asserted — Context.getString is FINAL in android.jar and returns null on the JVM.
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

    private fun viewModelFor(
        dao: StubSubscriptionDao,
        historyDao: StubNotificationHistoryDao
    ): SubscriptionViewModel = SubscriptionViewModel(dao, historyDao, StubContext())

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
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        viewModel.suspendSubscription(1L)

        assertEquals(SubscriptionStatus.SUSPENDED, dao.getSubscriptionById(1L)?.status)
        assertEquals("suspend must not record any history row", 0, historyDao.inserted.size)
        assertEquals("suspend must issue exactly one update", 1, dao.updated.size)
    }

    @Test
    fun `suspendSubscription is a no-op when already SUSPENDED`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.SUSPENDED)))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        viewModel.suspendSubscription(1L)

        assertEquals(SubscriptionStatus.SUSPENDED, dao.getSubscriptionById(1L)?.status)
        assertTrue("no-op suspend must not call update", dao.updated.isEmpty())
        assertEquals(0, historyDao.inserted.size)
    }

    @Test
    fun `suspendSubscription is a no-op when TERMINATED`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.TERMINATED)))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        viewModel.suspendSubscription(1L)

        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(1L)?.status)
        assertTrue("no-op suspend must not call update", dao.updated.isEmpty())
        assertEquals(0, historyDao.inserted.size)
    }

    // ────────────────────────────────────────────────────────────
    // resume
    // ────────────────────────────────────────────────────────────

    @Test
    fun `resumeSubscription transitions SUSPENDED to ACTIVE`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.SUSPENDED)))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        viewModel.resumeSubscription(1L)

        assertEquals(SubscriptionStatus.ACTIVE, dao.getSubscriptionById(1L)?.status)
        assertEquals("resume must not record any history row", 0, historyDao.inserted.size)
        assertEquals(1, dao.updated.size)
    }

    @Test
    fun `resumeSubscription is a no-op when already ACTIVE`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.ACTIVE)))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        viewModel.resumeSubscription(1L)

        assertEquals(SubscriptionStatus.ACTIVE, dao.getSubscriptionById(1L)?.status)
        assertTrue("no-op resume must not call update", dao.updated.isEmpty())
        assertEquals(0, historyDao.inserted.size)
    }

    @Test
    fun `resumeSubscription is a no-op when TERMINATED`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.TERMINATED)))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        viewModel.resumeSubscription(1L)

        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(1L)?.status)
        assertTrue("no-op resume must not call update", dao.updated.isEmpty())
        assertEquals(0, historyDao.inserted.size)
    }

    // ────────────────────────────────────────────────────────────
    // terminate
    // ────────────────────────────────────────────────────────────

    @Test
    fun `terminateSubscription transitions ACTIVE to TERMINATED and records a TERMINATE row`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.ACTIVE)))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        viewModel.terminateSubscription(1L)

        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(1L)?.status)
        assertEquals("exactly one history row expected", 1, historyDao.inserted.size)
        val entry = historyDao.inserted.single()
        assertEquals(1L, entry.subscriptionId)
        assertEquals(NotificationAction.TERMINATE, entry.userAction)
    }

    @Test
    fun `terminateSubscription transitions SUSPENDED to TERMINATED and records a TERMINATE row`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.SUSPENDED)))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        viewModel.terminateSubscription(1L)

        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(1L)?.status)
        assertEquals("exactly one history row expected", 1, historyDao.inserted.size)
        assertEquals(NotificationAction.TERMINATE, historyDao.inserted.single().userAction)
    }

    @Test
    fun `terminateSubscription is a no-op when already TERMINATED`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.TERMINATED)))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        viewModel.terminateSubscription(1L)

        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(1L)?.status)
        assertTrue("no-op terminate must not call update", dao.updated.isEmpty())
        assertEquals("no-op terminate must not record history", 0, historyDao.inserted.size)
    }

    // ────────────────────────────────────────────────────────────
    // restore
    // ────────────────────────────────────────────────────────────

    @Test
    fun `restoreSubscription transitions TERMINATED to ACTIVE and records a RESTORE row`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.TERMINATED)))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        viewModel.restoreSubscription(1L)

        assertEquals(SubscriptionStatus.ACTIVE, dao.getSubscriptionById(1L)?.status)
        assertEquals("exactly one history row expected", 1, historyDao.inserted.size)
        val entry = historyDao.inserted.single()
        assertEquals(1L, entry.subscriptionId)
        assertEquals("restore must record RESTORE (not the legacy REACTIVATE)", NotificationAction.RESTORE, entry.userAction)
    }

    @Test
    fun `restoreSubscription is a no-op when already ACTIVE`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.ACTIVE)))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        viewModel.restoreSubscription(1L)

        assertEquals(SubscriptionStatus.ACTIVE, dao.getSubscriptionById(1L)?.status)
        assertTrue("no-op restore must not call update", dao.updated.isEmpty())
        assertEquals("no-op restore must not record history", 0, historyDao.inserted.size)
    }

    @Test
    fun `restoreSubscription is a no-op when SUSPENDED`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.SUSPENDED)))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        viewModel.restoreSubscription(1L)

        assertEquals(SubscriptionStatus.SUSPENDED, dao.getSubscriptionById(1L)?.status)
        assertTrue("no-op restore must not call update", dao.updated.isEmpty())
        assertEquals("no-op restore must not record history", 0, historyDao.inserted.size)
    }

    // ────────────────────────────────────────────────────────────
    // Full lifecycle round-trip
    // ────────────────────────────────────────────────────────────

    @Test
    fun `full lifecycle ACTIVE to SUSPENDED to TERMINATED to ACTIVE records exactly TERMINATE and RESTORE rows`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(1L, SubscriptionStatus.ACTIVE)))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        viewModel.suspendSubscription(1L)   // ACTIVE -> SUSPENDED, no history
        viewModel.terminateSubscription(1L) // SUSPENDED -> TERMINATED, TERMINATE row
        viewModel.restoreSubscription(1L)   // TERMINATED -> ACTIVE, RESTORE row

        assertEquals(SubscriptionStatus.ACTIVE, dao.getSubscriptionById(1L)?.status)
        assertEquals(
            "only terminate and restore record history, in that order",
            listOf(NotificationAction.TERMINATE, NotificationAction.RESTORE),
            historyDao.inserted.map { it.userAction }
        )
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
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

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
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        val needing = viewModel.getSubscriptionsNeedingNotification()

        assertTrue("SUSPENDED/TERMINATED subscriptions must never reach the worker", needing.isEmpty())
    }
}