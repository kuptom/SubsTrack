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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
 *     (MONTHS type), dismissal cleared, PROLONGATE history recorded; INDEFINITE is a no-op;
 *     the Boolean return value distinguishes success from no-op (INDEFINITE / missing id).
 *  3) Generic snoozeUntil / dismissForDays / cancelSnooze — the ViewModel operations behind
 *     the Subscription actions sheet and the notification action buttons: dismissedUntil
 *     handling, SNOOZE/DISMISS history entries, no-op guards, and the undo-restore round-trip.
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

        // Context.getString(int) resolves through Resources.getText(id).toString(); with a null
        // base Resources the stub returns null and .toString() throws NPE. Return a non-null
        // placeholder so single-arg getString (used by dismiss history details) works in JVM tests.
        override fun getText(id: Int): CharSequence = "str-$id"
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

    @Test
    fun `prolongate returns true on success and false for indefinite or missing id`() {
        val sub = subEndingIn100Days(id = 56L)
        val indefinite = subEndingIn100Days(id = 57L).copy(contractDurationType = ContractDurationType.INDEFINITE)
        val dao = StubSubscriptionDao(listOf(sub, indefinite))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        assertTrue(
            "finite contract prolongation must report success",
            runBlocking { viewModel.prolongateSubscription(56L, 1) }
        )
        assertFalse(
            "INDEFINITE contracts must not be prolongable",
            runBlocking { viewModel.prolongateSubscription(57L, 1) }
        )
        assertFalse(
            "missing id must report failure",
            runBlocking { viewModel.prolongateSubscription(999L, 1) }
        )

        val entry = historyDao.inserted.single()
        assertEquals(NotificationAction.PROLONGATE, entry.userAction)
        assertEquals(56L, entry.subscriptionId)
    }

    // ────────────────────────────────────────────────────────────
    // Generic snoozeUntil / dismissForDays / cancelSnooze
    // (backs the Subscription actions sheet and the notification actions)
    // ────────────────────────────────────────────────────────────

    @Test
    fun `snoozeUntil sets dismissedUntil and records SNOOZE history`() {
        val sub = subEndingIn100Days(id = 51L)
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        val until = System.currentTimeMillis() + 3L * DAY_MS
        val returned = runBlocking { viewModel.snoozeUntil(51L, until) }

        assertEquals("snoozeUntil must return the persisted dismissal timestamp", until, returned)
        val stored = runBlocking { dao.getSubscriptionById(51L) }
        assertEquals(until, stored!!.dismissedUntil)
        assertEquals("exactly one update expected", 1, dao.updated.size)
        assertEquals("exactly one history entry expected", 1, historyDao.inserted.size)
        val entry = historyDao.inserted.single()
        assertEquals(NotificationAction.SNOOZE, entry.userAction)
        assertEquals(until, entry.snoozeUntil)
        val expectedPhase = ReminderPhase.fromDaysLeft(sub.daysUntilContractExpiry()) ?: ReminderPhase.WARN_14
        assertEquals(expectedPhase, entry.phase)
    }

    @Test
    fun `snoozeUntil with non-existent id does nothing and returns null`() {
        val sub = subEndingIn100Days(id = 1L)
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        val returned = runBlocking { viewModel.snoozeUntil(999L, System.currentTimeMillis() + DAY_MS) }

        assertNull("missing id must return null", returned)
        assertTrue("no subscription update expected", dao.updated.isEmpty())
        assertTrue("no history entry expected", historyDao.inserted.isEmpty())
    }

    @Test
    fun `snoozeUntilTomorrowNoon returns the persisted dismissal timestamp`() {
        val sub = subEndingIn100Days(id = 52L)
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        val returned = runBlocking { viewModel.snoozeUntilTomorrowNoon(52L) }

        assertEquals(tomorrowNoonMillis(), returned)
        val stored = runBlocking { dao.getSubscriptionById(52L) }
        assertEquals("persisted dismissal must match the returned timestamp", returned, stored!!.dismissedUntil)
    }

    @Test
    fun `dismissForDays sets dismissedUntil and records DISMISS history with duration`() {
        val sub = subEndingIn100Days(id = 53L)
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        val before = System.currentTimeMillis()
        val returned = runBlocking { viewModel.dismissForDays(53L, 7) }
        val after = System.currentTimeMillis()

        assertNotNull("dismissForDays must return the persisted dismissal timestamp", returned)
        assertTrue(
            "dismissedUntil should be ~7 days out (got $returned)",
            returned!! in (before + 7L * DAY_MS)..(after + 7L * DAY_MS)
        )
        val stored = runBlocking { dao.getSubscriptionById(53L) }
        assertEquals(returned, stored!!.dismissedUntil)
        assertEquals("exactly one history entry expected", 1, historyDao.inserted.size)
        val entry = historyDao.inserted.single()
        assertEquals(NotificationAction.DISMISS, entry.userAction)
        assertEquals(7, entry.dismissDuration)
        assertEquals(returned, entry.snoozeUntil)
        val expectedPhase = ReminderPhase.fromDaysLeft(sub.daysUntilContractExpiry()) ?: ReminderPhase.WARN_30
        assertEquals(expectedPhase, entry.phase)
    }

    @Test
    fun `dismissForDays with non-existent id does nothing and returns null`() {
        val sub = subEndingIn100Days(id = 1L)
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        val returned = runBlocking { viewModel.dismissForDays(999L, 30) }

        assertNull("missing id must return null", returned)
        assertTrue("no subscription update expected", dao.updated.isEmpty())
        assertTrue("no history entry expected", historyDao.inserted.isEmpty())
    }

    @Test
    fun `cancelSnooze clears dismissedUntil and records a SNOOZE history entry`() {
        val sub = subEndingIn100Days(id = 54L, dismissedUntil = System.currentTimeMillis() + 5L * DAY_MS)
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        runBlocking { viewModel.cancelSnooze(54L) }

        val stored = runBlocking { dao.getSubscriptionById(54L) }
        assertNull("dismissedUntil must be cleared", stored!!.dismissedUntil)
        assertEquals("exactly one history entry expected", 1, historyDao.inserted.size)
        val entry = historyDao.inserted.single()
        assertEquals(NotificationAction.SNOOZE, entry.userAction)
        assertNull("a cancelled snooze must not carry a snoozeUntil", entry.snoozeUntil)
    }

    @Test
    fun `cancelSnooze is a no-op when nothing is snoozed`() {
        val sub = subEndingIn100Days(id = 55L) // dismissedUntil == null
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        runBlocking { viewModel.cancelSnooze(55L) }

        assertTrue("no subscription update expected", dao.updated.isEmpty())
        assertTrue("no history entry expected", historyDao.inserted.isEmpty())
    }

    @Test
    fun `undo restore returns the entity to its pre-snooze state`() {
        // The actions sheet snapshots the entity before snoozing and restores it
        // via viewModel.update(snapshot) on Undo — verify the round-trip is clean.
        val sub = subEndingIn100Days(id = 58L)
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        val snapshot = runBlocking { dao.getSubscriptionById(58L) }!!
        runBlocking { viewModel.snoozeUntil(58L, System.currentTimeMillis() + 3L * DAY_MS) }
        assertNotNull(
            "snooze must have set dismissedUntil",
            runBlocking { dao.getSubscriptionById(58L) }!!.dismissedUntil
        )

        // Undo path: restore the captured snapshot.
        runBlocking { viewModel.update(snapshot) }

        val restored = runBlocking { dao.getSubscriptionById(58L) }
        assertEquals(snapshot, restored)
        assertNull("undo must clear dismissedUntil", restored!!.dismissedUntil)
    }

    @Test
    fun `dismissForDays with a non-standard duration records the duration and dismissedUntil`() {
        // Guards the generic dismiss path against the %1$d placeholder bug: the
        // dismissDuration and dismissedUntil must reflect the arbitrary day count.
        val sub = subEndingIn100Days(id = 59L)
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)
        val before = System.currentTimeMillis()

        runBlocking { viewModel.dismissForDays(59L, 3) }

        val updated = runBlocking { dao.getSubscriptionById(59L) }!!
        val expected = before + 3L * DAY_MS
        assertTrue(
            "dismissedUntil should be ~3 days out",
            updated.dismissedUntil!! - expected in -60_000L..60_000L
        )
        assertEquals(3, historyDao.inserted.single().dismissDuration)
        assertEquals(NotificationAction.DISMISS, historyDao.inserted.single().userAction)
    }

    @Test
    fun `snooze clears lastNotifiedDate so the reminder can re-fire promptly`() {
        val sub = subEndingIn100Days(id = 60L).copy(lastNotifiedDate = System.currentTimeMillis())
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        runBlocking { viewModel.snoozeUntilTomorrowNoon(60L) }

        val updated = runBlocking { dao.getSubscriptionById(60L) }!!
        assertNull("snooze must clear lastNotifiedDate", updated.lastNotifiedDate)
        assertNotNull("snooze must set dismissedUntil", updated.dismissedUntil)
    }

    @Test
    fun `dismissForDays clears lastNotifiedDate so the reminder can re-fire promptly`() {
        val sub = subEndingIn100Days(id = 61L).copy(lastNotifiedDate = System.currentTimeMillis())
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        runBlocking { viewModel.dismissForDays(61L, 7) }

        val updated = runBlocking { dao.getSubscriptionById(61L) }!!
        assertNull("dismiss must clear lastNotifiedDate", updated.lastNotifiedDate)
        assertNotNull("dismiss must set dismissedUntil", updated.dismissedUntil)
    }
}