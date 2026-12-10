package com.substrack.viewmodel

import com.substrack.data.ContractDurationType
import com.substrack.data.NotificationAction
import com.substrack.data.ReminderPhase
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
 * Unit tests for the notification re-send fix:
 *
 *  1) Subscription.markAsNotified() now stamps lastNotifiedDate AND clears a stale
 *     dismissedUntil (previously dismissedUntil was left in place, which could suppress
 *     legitimate follow-up reminders).
 *  2) SubscriptionViewModel.getSubscriptionsNeedingNotification() filtering:
 *       (a) a future dismissedUntil suppresses the subscription even if lastNotifiedDate
 *           is old (>24h) — so snoozed subs are not re-notified;
 *       (b) an expired dismissedUntil + old lastNotifiedDate (>24h) → the subscription
 *           IS eligible again.
 *  3) SubscriptionViewModel.markNotificationSent() persists markAsNotified():
 *     dismissedUntil == null and lastNotifiedDate ≈ now, plus a NONE-action history entry.
 *
 * Plain JVM tests (no Robolectric) following the SnoozeProlongateTest pattern:
 * hand-written in-memory DAOs ([StubSubscriptionDao], [StubNotificationHistoryDao])
 * and a minimal [FakeContext] (ContextWrapper(null) — recordNotificationHistory with a
 * NONE action does not read string resources).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationResendFixTest {

    private val DAY_MS = 86_400_000L

    /**
     * Minimal Context fake. markNotificationSent → recordNotificationHistory(action = NONE)
     * never reads resources, so a null-backed ContextWrapper is sufficient here.
     */
    class FakeContext : android.content.ContextWrapper(null)

    private fun viewModelFor(
        dao: StubSubscriptionDao,
        historyDao: StubNotificationHistoryDao
    ): SubscriptionViewModel = SubscriptionViewModel(dao, historyDao, FakeContext())

    /**
     * Eligible fixture: active, reminders enabled (default), contract ending 100 days
     * from now → daysLeft ≥ 0 and ReminderPhase.fromDaysLeft != null (WARN_30),
     * far from any phase boundary.
     */
    private fun eligibleSub(
        id: Long = 1L,
        dismissedUntil: Long? = null,
        lastNotifiedDate: Long? = null
    ): Subscription = Subscription(
        id = id,
        name = "resend-fix-test-$id",
        contractDurationType = ContractDurationType.SPECIFIC_DATE,
        contractEndDate = System.currentTimeMillis() + 100L * DAY_MS,
        startDate = System.currentTimeMillis(),
        status = SubscriptionStatus.ACTIVE,
        remindersEnabled = true,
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
    // getSubscriptionsNeedingNotification — filter predicate
    // ────────────────────────────────────────────────────────────

    @Test
    fun `(a) future dismissedUntil suppresses notification even with old lastNotifiedDate`() {
        val now = System.currentTimeMillis()
        val suppressed = eligibleSub(
            id = 1L,
            dismissedUntil = now + DAY_MS, // snoozed until tomorrow → suppressed
            lastNotifiedDate = now - 3L * DAY_MS // stale last notification (> 24h ago)
        )
        val eligible = eligibleSub(id = 2L) // control: no dismissal, no prior notification
        val dao = StubSubscriptionDao(listOf(suppressed, eligible))
        val viewModel = viewModelFor(dao, StubNotificationHistoryDao())

        val result = runBlocking { viewModel.getSubscriptionsNeedingNotification() }

        val ids = result.map { it.first.id }
        assertEquals(
            "only the non-dismissed subscription should need a notification",
            listOf(2L),
            ids
        )
        assertEquals(ReminderPhase.WARN_30, result.single().second)
    }

    @Test
    fun `(a2) future dismissedUntil suppresses even with a recent lastNotifiedDate`() {
        val now = System.currentTimeMillis()
        val suppressed = eligibleSub(
            id = 1L,
            dismissedUntil = now + 2L * DAY_MS,
            lastNotifiedDate = now - 1L * DAY_MS // both guards would suppress; single sub only
        )
        val dao = StubSubscriptionDao(listOf(suppressed))
        val viewModel = viewModelFor(dao, StubNotificationHistoryDao())

        val result = runBlocking { viewModel.getSubscriptionsNeedingNotification() }

        assertTrue("a snoozed subscription must never be re-notified", result.isEmpty())
    }

    @Test
    fun `(b) expired dismissedUntil plus old lastNotifiedDate makes subscription eligible`() {
        val now = System.currentTimeMillis()
        val eligible = eligibleSub(
            id = 1L,
            dismissedUntil = now - DAY_MS, // dismissal expired yesterday
            lastNotifiedDate = now - 3L * DAY_MS // last notified > 24h ago
        )
        val dao = StubSubscriptionDao(listOf(eligible))
        val viewModel = viewModelFor(dao, StubNotificationHistoryDao())

        val result = runBlocking { viewModel.getSubscriptionsNeedingNotification() }

        assertEquals(1, result.size)
        assertEquals(1L, result.single().first.id)
        assertEquals(ReminderPhase.WARN_30, result.single().second)
    }

    @Test
    fun `recent lastNotifiedDate within 24h suppresses re-notification`() {
        val now = System.currentTimeMillis()
        val recentlyNotified = eligibleSub(
            id = 1L,
            dismissedUntil = null,
            lastNotifiedDate = now - 2L * 60L * 60L * 1000L // 2 hours ago (< 24h)
        )
        val dao = StubSubscriptionDao(listOf(recentlyNotified))
        val viewModel = viewModelFor(dao, StubNotificationHistoryDao())

        val result = runBlocking { viewModel.getSubscriptionsNeedingNotification() }

        assertTrue("a sub notified < 24h ago must not be re-notified", result.isEmpty())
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
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        val before = System.currentTimeMillis()
        runBlocking { viewModel.markNotificationSent(42L, ReminderPhase.WARN_30) }
        val after = System.currentTimeMillis()

        val stored = runBlocking { dao.getSubscriptionById(42L) }
        assertTrue("subscription should still exist", stored != null)
        assertNull("markNotificationSent must clear dismissedUntil", stored!!.dismissedUntil)
        assertTrue(
            "lastNotifiedDate should be ~now after send",
            stored.lastNotifiedDate != null && stored.lastNotifiedDate in before..after
        )

        // History recorded with the given phase and NONE action.
        assertEquals("exactly one history entry expected", 1, historyDao.inserted.size)
        val entry = historyDao.inserted.single()
        assertEquals(42L, entry.subscriptionId)
        assertEquals(ReminderPhase.WARN_30, entry.phase)
        assertEquals(NotificationAction.NONE, entry.userAction)
    }

    @Test
    fun `after markNotificationSent the sub is not re-notified within 24h`() {
        val sub = eligibleSub(id = 7L, lastNotifiedDate = null)
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao, StubNotificationHistoryDao())

        runBlocking { viewModel.markNotificationSent(7L, ReminderPhase.WARN_30) }

        val result = runBlocking { viewModel.getSubscriptionsNeedingNotification() }
        assertTrue(
            "just-notified subscription must be filtered out by the 24h guard",
            result.none { it.first.id == 7L }
        )
    }

    @Test
    fun `markNotificationSent with non-existent id does nothing`() {
        val sub = eligibleSub(id = 1L)
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        runBlocking { viewModel.markNotificationSent(999L, ReminderPhase.WARN_30) } // must not crash

        assertTrue("no subscription update expected", dao.updated.isEmpty())
        assertTrue("no history entry expected", historyDao.inserted.isEmpty())
    }
}