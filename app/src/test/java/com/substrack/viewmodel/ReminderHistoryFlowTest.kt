package com.substrack.viewmodel

import com.substrack.data.NotificationAction
import com.substrack.data.NotificationHistory
import com.substrack.data.ReminderPhase
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionDao
import com.substrack.data.SubscriptionStatus
import com.substrack.data.NotificationHistoryDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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
 * Unit tests for the "Reminder History" feature surface on [SubscriptionViewModel]:
 *  1) [SubscriptionViewModel.allHistory] surfaces the rows exposed by
 *     [NotificationHistoryDao.getAllHistoryFlow] (newest-first order is guaranteed by
 *     the DAO query / the stub's data order — we assert contents and order propagation).
 *  2) [SubscriptionViewModel.recordNotificationHistory] with
 *     [NotificationAction.RESTORE] inserts a history row carrying userAction == RESTORE.
 *     (The RESTORE row is written by [SubscriptionViewModel.restoreSubscription],
 *     invoked from NotificationActionReceiver's ACTION_RESTORE branch — the receiver
 *     itself records nothing.)
 *  3) [SubscriptionViewModel.restoreSubscription] records exactly one RESTORE row for
 *     an inactive subscription and is idempotent once the subscription is active again.
 *
 * Plain JVM tests in the same style as [SnoozeProlongateTest]: hand-written in-memory
 * DAOs ([StubSubscriptionDao], [StubNotificationHistoryDao]) and a no-op [StubContext].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReminderHistoryFlowTest {

    private fun historyEntry(
        id: Long,
        subscriptionId: Long = 1L,
        phase: ReminderPhase = ReminderPhase.WARN_30,
        sentAt: Long,
        action: NotificationAction? = NotificationAction.RESTORE
    ) = NotificationHistory(
        id = id,
        subscriptionId = subscriptionId,
        phase = phase,
        sentAt = sentAt,
        userAction = action
    )

    private fun viewModelFor(dao: SubscriptionDao, historyDao: NotificationHistoryDao): SubscriptionViewModel =
        SubscriptionViewModel(dao, historyDao, StubContext())

    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    // ────────────────────────────────────────────────────────────
    // allHistory flow
    // ────────────────────────────────────────────────────────────

    @Test
    fun `allHistory surfaces DAO history rows newest-first`() {
        // Newest first, as the DAO's ORDER BY sent_at DESC guarantees — the stub
        // simply exposes the stored list in order.
        val newest = historyEntry(id = 3L, sentAt = 3_000L, action = NotificationAction.SNOOZE)
        val middle = historyEntry(id = 2L, sentAt = 2_000L, action = NotificationAction.TERMINATE)
        val oldest = historyEntry(id = 1L, sentAt = 1_000L, action = null)

        val dao = StubSubscriptionDao()
        val historyDao = StubNotificationHistoryDao()
        historyDao.history = listOf(newest, middle, oldest)

        val viewModel = viewModelFor(dao, historyDao)

        val emitted = runBlocking { viewModel.allHistory.first() }
        assertEquals("allHistory must propagate the DAO rows verbatim", listOf(newest, middle, oldest), emitted)
    }

    @Test
    fun `allHistory is empty when there is no history`() {
        val dao = StubSubscriptionDao()
        val historyDao = StubNotificationHistoryDao()

        val viewModel = viewModelFor(dao, historyDao)

        val emitted = runBlocking { viewModel.allHistory.first() }
        assertTrue("empty DAO must yield an empty history flow", emitted.isEmpty())
    }

    // ────────────────────────────────────────────────────────────
    // recordNotificationHistory(..., RESTORE)
    // ────────────────────────────────────────────────────────────

    @Test
    fun `recordNotificationHistory with RESTORE inserts a row with userAction RESTORE`() {
        val dao = StubSubscriptionDao()
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        val sentAt = System.currentTimeMillis()
        runBlocking {
            viewModel.recordNotificationHistory(
                subscriptionId = 55L,
                phase = ReminderPhase.URGENT,
                action = NotificationAction.RESTORE
            )
        }

        assertEquals("exactly one history entry expected", 1, historyDao.inserted.size)
        val entry = historyDao.inserted.single()
        assertEquals(55L, entry.subscriptionId)
        assertEquals(NotificationAction.RESTORE, entry.userAction)
        assertEquals(ReminderPhase.URGENT, entry.phase)
        assertTrue("history entry should be recent", entry.sentAt >= sentAt)

        // The row is also stored in the DAO and re-exposed via the history flow.
        val stored = runBlocking { historyDao.getAllHistoryFlow().first() }
        assertEquals(listOf(entry), stored)
    }

    @Test
    fun `RESTORE history rows coexist with existing rows in the DAO store`() {
        val existing = historyEntry(id = 10L, sentAt = 1_000L, action = NotificationAction.TERMINATE)
        val dao = StubSubscriptionDao()
        val historyDao = StubNotificationHistoryDao()
        historyDao.history = listOf(existing)

        val viewModel = viewModelFor(dao, historyDao)

        runBlocking {
            viewModel.recordNotificationHistory(
                subscriptionId = 66L,
                phase = ReminderPhase.FINAL,
                action = NotificationAction.RESTORE
            )
        }

        assertEquals("existing rows must be preserved", 2, historyDao.history.size)
        assertEquals(NotificationAction.RESTORE, historyDao.history.last().userAction)
        assertEquals(66L, historyDao.history.last().subscriptionId)
    }

    // ────────────────────────────────────────────────────────────
    // restoreSubscription → single RESTORE history row
    // ────────────────────────────────────────────────────────────

    @Test
    fun `restoreSubscription records exactly one RESTORE row and does not duplicate on repeat calls`() {
        val inactive = Subscription(id = 7L, name = "Netflix", status = SubscriptionStatus.TERMINATED)
        val dao = StubSubscriptionDao(listOf(inactive))
        val historyDao = StubNotificationHistoryDao()
        // NOTE: actionDetails (context.getString(R.string.action_details_restored)) is
        // deliberately not asserted — Context.getString is FINAL in android.jar and, with
        // isReturnDefaultValues = true, returns null on the JVM (same trade-off as
        // SnoozeProlongateTest's FakeContext), so we assert on userAction only.
        val viewModel = viewModelFor(dao, historyDao)

        runBlocking {
            viewModel.restoreSubscription(7L)

            assertEquals("exactly one history row expected after restore", 1, historyDao.inserted.size)
            val entry = historyDao.inserted.single()
            assertEquals(7L, entry.subscriptionId)
            assertEquals("restore must record RESTORE (not the legacy REACTIVATE)", NotificationAction.RESTORE, entry.userAction)

            // The subscription was flipped back to active…
            assertEquals(true, dao.current.single().isActive)

            // …so a second restore call is a no-op and must not add another row.
            viewModel.restoreSubscription(7L)
            assertEquals("repeat restore must not duplicate the history row", 1, historyDao.inserted.size)
        }
    }
}