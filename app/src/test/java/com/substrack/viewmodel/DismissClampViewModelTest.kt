package com.substrack.viewmodel

import com.substrack.data.ContractDurationType
import com.substrack.data.Subscription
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for the contract-expiry clamp in the ViewModel snooze path.
 *
 * The ViewModel is the single choke point behind the notification actions and the
 * actions sheet: its snoozeUntil return value feeds the reminder alarm re-arm
 * (ReminderScheduler.scheduleReminderAfterSnooze), so the clamped timestamp must
 * be both persisted and returned. Tests cover:
 *  - snooze shorter than the expiry → unchanged timestamp;
 *  - snooze longer than the expiry → clamped to the expiry day, and the
 *    clamped value is returned + persisted;
 *  - INDEFINITE contracts → unclamped (no expiry, no reminders);
 *  - a snooze tapped on the expiry day itself → dismissal cleared, null
 *    returned (no stale alarm armed for an expired contract);
 *  - missing subscription → null, no writes.
 *
 * Plain JVM tests using the same fakes as SnoozeProlongateTest.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DismissClampViewModelTest {

    private val DAY_MS = 86_400_000L

    private fun viewModelFor(dao: StubSubscriptionDao): SubscriptionViewModel =
        SubscriptionViewModel(dao, SnoozeProlongateTest.FakeContext())

    private fun subEndingInDays(days: Int, id: Long = 1L): Subscription = Subscription(
        id = id,
        name = "clamp-test",
        contractDurationType = ContractDurationType.DAYS,
        contractDurationValue = days,
        startDate = System.currentTimeMillis()
    )

    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    @Test
    fun `snoozeUntil shorter than expiry keeps the requested timestamp`() {
        val sub = subEndingInDays(days = 30)
        val expiry = DateUtils.startOfDay(sub.getContractExpirationDate())
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

        val until = System.currentTimeMillis() + 3L * DAY_MS
        val returned = runBlocking { viewModel.snoozeUntil(1L, until) }

        assertEquals("snooze within the contract must be unchanged", until, returned)
        assertEquals(until, runBlocking { dao.getSubscriptionById(1L) }!!.dismissedUntil)
        assertTrue(returned!! < expiry)
    }

    @Test
    fun `snoozeUntil longer than expiry is clamped, returned, persisted`() {
        val sub = subEndingInDays(days = 7)
        val expiry = DateUtils.startOfDay(sub.getContractExpirationDate())
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

        // A 30-day snooze on a 7-day contract — the original bug scenario.
        val returned = runBlocking { viewModel.snoozeUntil(1L, System.currentTimeMillis() + 30L * DAY_MS) }

        assertEquals("snoozeUntil must return the clamped timestamp", expiry, returned)
        val stored = runBlocking { dao.getSubscriptionById(1L) }!!
        assertEquals("persisted dismissedUntil must be clamped", expiry, stored.dismissedUntil)
        assertTrue("dismissal must not outlive the contract", stored.dismissedUntil!! <= expiry)
    }

    @Test
    fun `INDEFINITE contracts are not clamped by the ViewModel path`() {
        val sub = Subscription(
            id = 2L,
            name = "indefinite-test",
            contractDurationType = ContractDurationType.INDEFINITE,
            startDate = System.currentTimeMillis()
        )
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

        val before = System.currentTimeMillis()
        val snoozed = runBlocking { viewModel.snoozeUntil(2L, before + 365L * DAY_MS) }
        assertTrue(
            "INDEFINITE snooze must not be clamped",
            snoozed != null && snoozed - before in (365L * DAY_MS - 60_000L)..(365L * DAY_MS + 60_000L)
        )
    }

    @Test
    fun `snooze on the expiry day clears the dismissal and returns null`() {
        // A snooze tapped on the expiry day itself clamps to the start of the
        // expiry day, which has already elapsed. The ViewModel must clear the
        // dismissal instead (no stale alarm) and return null so callers skip
        // the re-arm.
        val today = DateUtils.startOfDay(System.currentTimeMillis())
        val sub = Subscription(
            id = 3L,
            contractDurationType = ContractDurationType.SPECIFIC_DATE,
            startDate = today - 10L * DAY_MS,
            contractEndDate = today,
            lastNotifiedDate = null
        )
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

        val returned = runBlocking { viewModel.snoozeUntil(3L, today + 30L * DAY_MS) }
        assertNull("snooze on the expiry day must be a no-op returning null", returned)
        val stored = runBlocking { dao.getSubscriptionById(3L) }!!
        assertNull("dismissal must be cleared, not stored in the past", stored.dismissedUntil)
        assertNull("lastNotifiedDate must be cleared so the reminder can re-fire", stored.lastNotifiedDate)
    }

    @Test
    fun `snoozeUntil with a non-existent id returns null and writes nothing`() {
        val sub = subEndingInDays(days = 30)
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

        val returned = runBlocking { viewModel.snoozeUntil(999L, System.currentTimeMillis() + DAY_MS) }

        assertNull("missing id must return null", returned)
        assertTrue("no subscription update expected", dao.updated.isEmpty())
    }

    @Test
    fun `snooze clears lastNotifiedDate so the reminder can re-fire promptly`() {
        val sub = subEndingInDays(days = 100).copy(lastNotifiedDate = System.currentTimeMillis())
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao)

        runBlocking { viewModel.snoozeUntil(1L, System.currentTimeMillis() + 3L * DAY_MS) }

        val updated = runBlocking { dao.getSubscriptionById(1L) }!!
        assertNull("snooze must clear lastNotifiedDate", updated.lastNotifiedDate)
        assertNotNull("snooze must set dismissedUntil", updated.dismissedUntil)
    }
}