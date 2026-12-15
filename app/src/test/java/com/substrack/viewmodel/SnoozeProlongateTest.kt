package com.substrack.viewmodel

import android.content.ContextWrapper
import android.content.res.Resources
import com.substrack.data.ContractDurationType
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionDao
import com.substrack.data.getContractExpirationDate
import com.substrack.util.DateUtils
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
 * Unit tests for the notification-action ViewModel functions of the new
 * single-trigger reminder model:
 *  1) SubscriptionViewModel.snoozeUntilTomorrow — dismissedUntil set to TOMORROW
 *     at the subscription's configured reminderTimeHour (replaces the old
 *     hardcoded-noon snooze); clamped to the contract expiry like any snooze.
 *  2) SubscriptionViewModel.prolongateSubscription — contract extended by one
 *     period (MONTHS type), dismissal cleared; INDEFINITE is a no-op; the Boolean
 *     return value distinguishes success from no-op.
 *  3) Generic snoozeUntil / cancelSnooze — the ViewModel operations behind the
 *     Subscription actions sheet and the notification action buttons:
 *     dismissedUntil handling, no-op guards, and the undo-restore round-trip.
 *
 * No Robolectric — plain JVM tests: hand-written in-memory DAO
 * ([StubSubscriptionDao]) and a fake [FakeContext] supplying the string/plural
 * resources the ViewModel reads when recording history.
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

        // The ViewModel constructor eagerly reads SharedPreferences via
        // FilterPreference.getFilterFlow(context) — provide an in-memory store
        // instead of delegating to the (null) base context.
        override fun getSharedPreferences(name: String, mode: Int): android.content.SharedPreferences =
            InMemorySharedPreferences()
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

    private fun viewModelFor(dao: SubscriptionDao): SubscriptionViewModel =
        SubscriptionViewModel(dao, FakeContext())

    /** Local [hour]:00 on the calendar day [daysFromToday] days after today. */
    private fun dayAtHour(daysFromToday: Int, hour: Int): Long {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = DateUtils.shiftDays(System.currentTimeMillis(), daysFromToday)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return calendar.timeInMillis
    }

    /** Contract ending 100 days from now — far outside any reminder window. */
    private fun subEndingIn100Days(
        id: Long = 1L,
        dismissedUntil: Long? = null,
        lastNotifiedDate: Long? = null,
        reminderTimeHour: Int = 12
    ): Subscription = Subscription(
        id = id,
        name = "snooze-test",
        contractDurationType = ContractDurationType.SPECIFIC_DATE,
        contractEndDate = System.currentTimeMillis() + 100L * DAY_MS,
        startDate = System.currentTimeMillis(),
        reminderTimeHour = reminderTimeHour,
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
    // snoozeUntilTomorrow — tomorrow at reminderTimeHour
    // ────────────────────────────────────────────────────────────

    @Test
    fun `snoozeUntilTomorrow sets dismissedUntil to tomorrow at reminderTimeHour`() {
        for (hour in listOf(12, 9, 0, 23)) {
            val sub = subEndingIn100Days(id = 42L, reminderTimeHour = hour)
            val dao = StubSubscriptionDao(listOf(sub))
            val viewModel = viewModelFor(dao)

            val returned = runBlocking { viewModel.snoozeUntilTomorrow(42L) }

            val expected = dayAtHour(1, hour)
            assertEquals("hour=$hour: returned value must be tomorrow at reminderTimeHour", expected, returned)
            val stored = runBlocking { dao.getSubscriptionById(42L) }
            assertTrue("subscription should still exist after snooze", stored != null)
            assertEquals("hour=$hour: dismissedUntil must be tomorrow at reminderTimeHour", expected, stored!!.dismissedUntil)
            assertTrue("dismissedUntil must be in the future", stored.dismissedUntil!! > System.currentTimeMillis())
        }
    }

    @Test
    fun `snoozeUntilTomorrow replaces an existing dismissal`() {
        val pastDismissal = System.currentTimeMillis() - 10L * DAY_MS
        val sub = subEndingIn100Days(id = 8L, dismissedUntil = pastDismissal)
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

        runBlocking { viewModel.snoozeUntilTomorrow(8L) }

        val stored = runBlocking { dao.getSubscriptionById(8L) }
        assertEquals(dayAtHour(1, 12), stored!!.dismissedUntil)
    }

    @Test
    fun `snoozeUntilTomorrow is clamped to the contract expiry`() {
        // Contract expiring in 2 days: tomorrow's reminder time is still within
        // the contract, so the snooze is kept as-is.
        val twoDays = Subscription(
            id = 9L,
            name = "clamp-snooze",
            contractDurationType = ContractDurationType.DAYS,
            contractDurationValue = 2,
            startDate = System.currentTimeMillis(),
            reminderTimeHour = 12
        )
        val dao = StubSubscriptionDao(listOf(twoDays))
        val viewModel = viewModelFor(dao)

        val returned = runBlocking { viewModel.snoozeUntilTomorrow(9L) }

        assertEquals(dayAtHour(1, 12), returned)
        assertEquals(dayAtHour(1, 12), runBlocking { dao.getSubscriptionById(9L) }!!.dismissedUntil)
    }

    @Test
    fun `snoozeUntilTomorrow on the expiry day clears the dismissal and returns null`() {
        // Contract expiring today: tomorrow's reminder time clamps to the start
        // of today, which has already elapsed — the dismissal must be cleared and
        // null returned so no stale alarm is armed.
        val today = DateUtils.startOfDay(System.currentTimeMillis())
        val sub = Subscription(
            id = 10L,
            name = "expiry-day-snooze",
            contractDurationType = ContractDurationType.SPECIFIC_DATE,
            startDate = today - 10L * DAY_MS,
            contractEndDate = today,
            reminderTimeHour = 12
        )
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

        val returned = runBlocking { viewModel.snoozeUntilTomorrow(10L) }

        assertNull("snooze on the expiry day must be a no-op returning null", returned)
        val stored = runBlocking { dao.getSubscriptionById(10L) }!!
        assertNull("dismissal must be cleared, not stored in the past", stored.dismissedUntil)
    }

    @Test
    fun `snoozeUntilTomorrow with non-existent id does nothing and returns null`() {
        val sub = subEndingIn100Days(id = 1L)
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

        val returned = runBlocking { viewModel.snoozeUntilTomorrow(999L) } // must not crash

        assertNull("missing id must return null", returned)
        assertTrue("no subscription update expected", dao.updated.isEmpty())
        assertEquals(1, dao.current.size)
    }

    @Test
    fun `snoozeUntilTomorrow clears lastNotifiedDate so the reminder can re-fire promptly`() {
        val sub = subEndingIn100Days(id = 60L).copy(lastNotifiedDate = System.currentTimeMillis())
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

        runBlocking { viewModel.snoozeUntilTomorrow(60L) }

        val updated = runBlocking { dao.getSubscriptionById(60L) }!!
        assertNull("snooze must clear lastNotifiedDate", updated.lastNotifiedDate)
        assertNotNull("snooze must set dismissedUntil", updated.dismissedUntil)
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
        val viewModel = viewModelFor(dao)

        runBlocking { viewModel.prolongateSubscription(11L) }

        val stored = runBlocking { dao.getSubscriptionById(11L) }
        assertTrue("subscription should still exist", stored != null)
        assertEquals("contract duration should be extended by one month", 13, stored!!.contractDurationValue)
        assertNull("prolongation should clear the dismissal", stored.dismissedUntil)
        assertNull("prolongation should clear the last-notified marker", stored.lastNotifiedDate)
        assertEquals("name/price must be untouched", sub.name, stored.name)
        assertEquals(sub.paymentAmount, stored.paymentAmount, 0.0)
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
        val viewModel = viewModelFor(dao)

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
        val viewModel = viewModelFor(dao)

        runBlocking { viewModel.prolongateSubscription(13L) }

        assertTrue("INDEFINITE contracts must not be updated", dao.updated.isEmpty())
        val stored = runBlocking { dao.getSubscriptionById(13L) }
        assertEquals(sub, stored) // entity completely unchanged
    }

    @Test
    fun `prolongate with non-existent id does nothing`() {
        val sub = subEndingIn100Days(id = 1L)
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

        runBlocking { viewModel.prolongateSubscription(999L) } // must not crash

        assertTrue("no subscription update expected", dao.updated.isEmpty())
    }

    @Test
    fun `prolongate returns true on success and false for indefinite or missing id`() {
        val sub = subEndingIn100Days(id = 56L)
        val indefinite = subEndingIn100Days(id = 57L).copy(contractDurationType = ContractDurationType.INDEFINITE)
        val dao = StubSubscriptionDao(listOf(sub, indefinite))
        val viewModel = viewModelFor(dao)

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
    }

    // ────────────────────────────────────────────────────────────
    // Generic snoozeUntil / cancelSnooze
    // (backs the Subscription actions sheet and the notification actions)
    // ────────────────────────────────────────────────────────────

    @Test
    fun `snoozeUntil sets dismissedUntil and returns the persisted timestamp`() {
        val sub = subEndingIn100Days(id = 51L)
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

        val until = System.currentTimeMillis() + 3L * DAY_MS
        val returned = runBlocking { viewModel.snoozeUntil(51L, until) }

        assertEquals("snoozeUntil must return the persisted dismissal timestamp", until, returned)
        val stored = runBlocking { dao.getSubscriptionById(51L) }
        assertEquals(until, stored!!.dismissedUntil)
        assertEquals("exactly one update expected", 1, dao.updated.size)
    }

    @Test
    fun `snoozeUntil with non-existent id does nothing and returns null`() {
        val sub = subEndingIn100Days(id = 1L)
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

        val returned = runBlocking { viewModel.snoozeUntil(999L, System.currentTimeMillis() + DAY_MS) }

        assertNull("missing id must return null", returned)
        assertTrue("no subscription update expected", dao.updated.isEmpty())
    }

    @Test
    fun `cancelSnooze clears dismissedUntil`() {
        val sub = subEndingIn100Days(id = 54L, dismissedUntil = System.currentTimeMillis() + 5L * DAY_MS)
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

        runBlocking { viewModel.cancelSnooze(54L) }

        val stored = runBlocking { dao.getSubscriptionById(54L) }
        assertNull("dismissedUntil must be cleared", stored!!.dismissedUntil)
    }

    @Test
    fun `cancelSnooze is a no-op when nothing is snoozed`() {
        val sub = subEndingIn100Days(id = 55L) // dismissedUntil == null
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

        runBlocking { viewModel.cancelSnooze(55L) }

        assertTrue("no subscription update expected", dao.updated.isEmpty())
    }

    @Test
    fun `undo restore returns the entity to its pre-snooze state`() {
        // The actions sheet snapshots the entity before snoozing and restores it
        // via viewModel.update(snapshot) on Undo — verify the round-trip is clean.
        val sub = subEndingIn100Days(id = 58L)
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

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
}