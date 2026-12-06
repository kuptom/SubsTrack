package com.substrack.viewmodel

import com.substrack.data.ContractDurationType
import com.substrack.data.NotificationAction
import com.substrack.data.NotificationHistoryDao
import com.substrack.data.ReminderPhase
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionDao
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.dismissUntilTomorrowNoon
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
import java.util.Calendar

/**
 * Unit tests for the notification-action ViewModel functions:
 *  1) SubscriptionViewModel.snoozeUntilTomorrowNoon — dismissedUntil set to tomorrow 12:00
 *     local time + SNOOZE history entry with the real reminder phase; no crash / no writes
 *     for a non-existent id.
 *  2) SubscriptionViewModel.prolongateSubscription — contract extended by one period
 *     (MONTHS type), dismissal cleared, PROLONGATE history recorded; INDEFINITE is a no-op.
 *
 * No Robolectric — plain JVM tests following the pattern in NotificationSystemTest:
 * hand-written in-memory DAOs ([StubSubscriptionDao], [StubNotificationHistoryDao]) and
 * a fake [FakeContext] that supplies the string/plural resources the ViewModel reads
 * when recording history (android.jar stub methods are not mocked, so every Context/
 * Resources method invoked by production code is overridden here).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SnoozeProlongateTest {

    private val DAY_MS = 86_400_000L

    // ────────────────────────────────────────────────────────────
    // Fakes
    // ────────────────────────────────────────────────────────────

    /**
     * Context fake for JVM tests of code paths that read string resources.
     * Extends the non-abstract ContextWrapper (null base) and overrides getResources()
     * (needed by prolongateSubscription's getQuantityString call). Context.getString is
     * FINAL in android.jar and cannot be overridden; with
     * `testOptions.unitTests.isReturnDefaultValues = true` the unmocked getString simply
     * returns null on the JVM, so history entries carry null actionDetails in tests.
     */
    class FakeContext : android.content.ContextWrapper(null) {
        override fun getResources(): android.content.res.Resources = FakeResources()
    }

    /** Resources fake supplying the plural string used in prolongation history details. */
    class FakeResources : android.content.res.Resources(null, null, null) {
        override fun getQuantityString(id: Int, quantity: Int, vararg formatArgs: Any?): String =
            "qty-$id/$quantity" + formatArgs.joinToString(prefix = " ", separator = " ")
    }

    private fun viewModelFor(dao: SubscriptionDao, historyDao: NotificationHistoryDao): SubscriptionViewModel =
        SubscriptionViewModel(dao, historyDao, FakeContext())

    /** Expected "tomorrow 12:00 local" — same Calendar computation as the production extension. */
    private fun tomorrowNoonMillis(): Long {
        val calendar = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return calendar.timeInMillis
    }

    /** Contract ending 100 days from now — safely inside WARN_30, far from phase boundaries. */
    private fun subEndingIn100Days(
        id: Long = 1L,
        dismissedUntil: Long? = null,
        lastNotifiedDate: Long? = null
    ): Subscription = Subscription(
        id = id,
        name = "snooze-test",
        contractDurationType = ContractDurationType.SPECIFIC_DATE,
        contractEndDate = System.currentTimeMillis() + 100L * DAY_MS,
        startDate = System.currentTimeMillis(),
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
    // snoozeUntilTomorrowNoon
    // ────────────────────────────────────────────────────────────

    @Test
    fun `snooze sets dismissedUntil to tomorrow 12 local time`() {
        val sub = subEndingIn100Days(id = 42L)
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        // Expected value computed from the pre-update entity via the same extension,
        // plus an independent Calendar-based expectation (guards against both agreeing
        // on a wrong formula).
        val expectedViaExtension = sub.dismissUntilTomorrowNoon().dismissedUntil
        val expectedViaCalendar = tomorrowNoonMillis()

        runBlocking { viewModel.snoozeUntilTomorrowNoon(42L) }

        val stored = runBlocking { dao.getSubscriptionById(42L) }
        assertTrue("subscription should still exist after snooze", stored != null)
        assertEquals("dismissedUntil should be tomorrow 12:00 (extension formula)", expectedViaExtension, stored!!.dismissedUntil)
        assertEquals("dismissedUntil should be tomorrow 12:00 (independent Calendar)", expectedViaCalendar, stored.dismissedUntil)
        assertTrue("dismissedUntil must be in the future", stored.dismissedUntil!! > System.currentTimeMillis())
        // Only the target subscription was updated, exactly once.
        assertEquals(1, dao.updated.size)
        assertEquals(42L, dao.updated.single().id)
    }

    @Test
    fun `snooze records SNOOZE history with the real reminder phase`() {
        val sub = subEndingIn100Days(id = 7L, dismissedUntil = null)
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        // 100 days left → WARN_30; computed the same way the ViewModel computes it.
        val expectedPhase = ReminderPhase.fromDaysLeft(sub.daysUntilContractExpiry()) ?: ReminderPhase.WARN_14
        assertEquals(ReminderPhase.WARN_30, expectedPhase) // sanity: fixture lands in WARN_30

        runBlocking { viewModel.snoozeUntilTomorrowNoon(7L) }

        assertEquals("exactly one history entry expected", 1, historyDao.inserted.size)
        val entry = historyDao.inserted.single()
        assertEquals(7L, entry.subscriptionId)
        assertEquals(NotificationAction.SNOOZE, entry.userAction)
        assertEquals(expectedPhase, entry.phase)
        assertTrue("history entry should be recent", entry.sentAt > System.currentTimeMillis() - 60_000L)
    }

    @Test
    fun `snooze replaces an existing dismissal`() {
        val pastDismissal = System.currentTimeMillis() - 10L * DAY_MS
        val sub = subEndingIn100Days(id = 8L, dismissedUntil = pastDismissal)
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        runBlocking { viewModel.snoozeUntilTomorrowNoon(8L) }

        val stored = runBlocking { dao.getSubscriptionById(8L) }
        assertEquals(tomorrowNoonMillis(), stored!!.dismissedUntil)
    }

    @Test
    fun `snooze with non-existent id does nothing and writes no history`() {
        val sub = subEndingIn100Days(id = 1L)
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        runBlocking { viewModel.snoozeUntilTomorrowNoon(999L) } // must not crash

        assertTrue("no subscription update expected", dao.updated.isEmpty())
        assertTrue("no history entry expected", historyDao.inserted.isEmpty())
        assertEquals(1, dao.current.size)
    }

    // ────────────────────────────────────────────────────────────
    // prolongateSubscription
    // ────────────────────────────────────────────────────────────

    @Test
    fun `prolongate extends a MONTHS contract by one period and clears dismissal`() {
        val sub = Subscription(
            id = 11L,
            name = "prolong-test",
            paymentAmount = 200.0,
            contractDurationType = ContractDurationType.MONTHS,
            contractDurationValue = 12,
            startDate = System.currentTimeMillis(),
            dismissedUntil = System.currentTimeMillis() - DAY_MS,
            lastNotifiedDate = System.currentTimeMillis() - DAY_MS
        )
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        runBlocking { viewModel.prolongateSubscription(11L) }

        val stored = runBlocking { dao.getSubscriptionById(11L) }
        assertTrue("subscription should still exist", stored != null)
        assertEquals("contract duration should be extended by one month", 13, stored!!.contractDurationValue)
        assertNull("prolongation should clear the dismissal", stored.dismissedUntil)
        assertNull("prolongation should clear the last-notified marker", stored.lastNotifiedDate)
        assertEquals("name/price must be untouched", sub.name, stored.name)
        assertEquals(sub.paymentAmount, stored.paymentAmount, 0.0)

        assertEquals("exactly one history entry expected", 1, historyDao.inserted.size)
        val entry = historyDao.inserted.single()
        assertEquals(11L, entry.subscriptionId)
        assertEquals(NotificationAction.PROLONGATE, entry.userAction)
        assertTrue("history entry should be recent", entry.sentAt > System.currentTimeMillis() - 60_000L)
    }

    @Test
    fun `prolongate with explicit extra months adds that many months`() {
        val sub = Subscription(
            id = 12L,
            contractDurationType = ContractDurationType.MONTHS,
            contractDurationValue = 6,
            startDate = System.currentTimeMillis()
        )
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        runBlocking { viewModel.prolongateSubscription(12L, extraMonths = 6) }

        assertEquals(12, runBlocking { dao.getSubscriptionById(12L) }!!.contractDurationValue)
    }

    @Test
    fun `prolongate is a no-op for INDEFINITE contracts`() {
        val dismissed = System.currentTimeMillis() + DAY_MS
        val notified = System.currentTimeMillis() - DAY_MS
        val sub = Subscription(
            id = 13L,
            name = "indefinite-test",
            contractDurationType = ContractDurationType.INDEFINITE,
            contractDurationValue = 1,
            startDate = System.currentTimeMillis(),
            dismissedUntil = dismissed,
            lastNotifiedDate = notified
        )
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        runBlocking { viewModel.prolongateSubscription(13L) }

        assertTrue("INDEFINITE contracts must not be updated", dao.updated.isEmpty())
        assertTrue("INDEFINITE contracts must not record history", historyDao.inserted.isEmpty())
        val stored = runBlocking { dao.getSubscriptionById(13L) }
        assertEquals(sub, stored) // entity completely unchanged
    }

    @Test
    fun `prolongate with non-existent id does nothing and writes no history`() {
        val sub = subEndingIn100Days(id = 1L)
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        runBlocking { viewModel.prolongateSubscription(999L) } // must not crash

        assertTrue("no subscription update expected", dao.updated.isEmpty())
        assertTrue("no history entry expected", historyDao.inserted.isEmpty())
    }
}