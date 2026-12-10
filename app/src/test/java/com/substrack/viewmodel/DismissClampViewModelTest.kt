package com.substrack.viewmodel

import com.substrack.data.ContractDurationType
import com.substrack.data.NotificationAction
import com.substrack.data.ReminderPhase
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
 * Unit tests for the contract-expiry clamp in the ViewModel snooze/dismiss paths.
 *
 * The ViewModel is the single choke point behind the notification actions and the
 * actions sheet: its snoozeUntil/dismissForDays return values feed the reminder
 * alarm re-arm (ReminderScheduler.scheduleReminderAfterSnooze), so the clamped
 * timestamp must be both persisted and returned. Tests cover:
 *  - snooze/dismiss shorter than the expiry → unchanged timestamp;
 *  - snooze/dismiss longer than the expiry → clamped to the expiry day, and the
 *    clamped value is returned + persisted + recorded in history;
 *  - INDEFINITE contracts → unclamped (no expiry, no reminders);
 *  - a snooze/dismiss tapped on the expiry day itself → dismissal cleared, null
 *    returned (no stale alarm), and the FINAL reminder still picked up by the
 *    worker filter (not swallowed).
 *
 * Plain JVM tests using the same fakes as SnoozeProlongateTest.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DismissClampViewModelTest {

    private val DAY_MS = 86_400_000L

    private fun viewModelFor(dao: StubSubscriptionDao, historyDao: StubNotificationHistoryDao): SubscriptionViewModel =
        SubscriptionViewModel(dao, historyDao, SnoozeProlongateTest.FakeContext())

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
    fun `dismissForDays shorter than expiry keeps the requested duration`() {
        val sub = subEndingInDays(days = 30)
        val expiry = DateUtils.startOfDay(sub.getContractExpirationDate())
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        val before = System.currentTimeMillis()
        val returned = runBlocking { viewModel.dismissForDays(1L, 7) }
        val after = System.currentTimeMillis()

        assertNotNull("dismissForDays must return the persisted dismissal timestamp", returned)
        assertTrue("dismissal must stay below the expiry clamp", returned!! < expiry)
        assertTrue(
            "dismissal must be ~7 days out (got $returned)",
            returned - before in (7L * DAY_MS - 60_000L)..(7L * DAY_MS + 60_000L)
        )
        assertEquals(returned, runBlocking { dao.getSubscriptionById(1L) }!!.dismissedUntil)
    }

    @Test
    fun `dismissForDays longer than expiry is clamped to the contract expiry`() {
        val sub = subEndingInDays(days = 7)
        val expiry = DateUtils.startOfDay(sub.getContractExpirationDate())
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        // A 30-day dismiss on a 7-day contract — the original bug scenario.
        val returned = runBlocking { viewModel.dismissForDays(1L, 30) }

        assertEquals("dismissForDays must return the clamped (expiry) timestamp", expiry, returned)
        val stored = runBlocking { dao.getSubscriptionById(1L) }!!
        assertEquals("persisted dismissedUntil must be clamped", expiry, stored.dismissedUntil)
        assertTrue("dismissal must not outlive the contract", stored.dismissedUntil!! <= expiry)
        val entry = historyDao.inserted.single()
        assertEquals(NotificationAction.DISMISS, entry.userAction)
        assertEquals("history must record the clamped timestamp", expiry, entry.snoozeUntil)
    }

    @Test
    fun `snoozeUntil shorter than expiry keeps the requested timestamp`() {
        val sub = subEndingInDays(days = 30)
        val expiry = DateUtils.startOfDay(sub.getContractExpirationDate())
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao, StubNotificationHistoryDao())

        val until = System.currentTimeMillis() + 3L * DAY_MS
        val returned = runBlocking { viewModel.snoozeUntil(1L, until) }

        assertEquals("snooze within the contract must be unchanged", until, returned)
        assertEquals(until, runBlocking { dao.getSubscriptionById(1L) }!!.dismissedUntil)
        assertTrue(returned!! < expiry)
    }

    @Test
    fun `snoozeUntil longer than expiry is clamped, returned, persisted and recorded`() {
        val sub = subEndingInDays(days = 7)
        val expiry = DateUtils.startOfDay(sub.getContractExpirationDate())
        val dao = StubSubscriptionDao(listOf(sub))
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)

        val returned = runBlocking { viewModel.snoozeUntil(1L, System.currentTimeMillis() + 30L * DAY_MS) }

        assertEquals("snoozeUntil must return the clamped timestamp", expiry, returned)
        assertEquals("persisted dismissedUntil must be clamped", expiry, runBlocking { dao.getSubscriptionById(1L) }!!.dismissedUntil)
        val entry = historyDao.inserted.single()
        assertEquals(NotificationAction.SNOOZE, entry.userAction)
        assertEquals("history must record the clamped timestamp", expiry, entry.snoozeUntil)
    }

    @Test
    fun `INDEFINITE contracts are not clamped by the ViewModel paths`() {
        val sub = Subscription(
            id = 2L,
            name = "indefinite-test",
            contractDurationType = ContractDurationType.INDEFINITE,
            startDate = System.currentTimeMillis()
        )
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao, StubNotificationHistoryDao())

        val before = System.currentTimeMillis()
        val snoozed = runBlocking { viewModel.snoozeUntil(2L, before + 365L * DAY_MS) }
        assertTrue(
            "INDEFINITE snooze must not be clamped",
            snoozed != null && snoozed - before in (365L * DAY_MS - 60_000L)..(365L * DAY_MS + 60_000L)
        )

        val dismissed = runBlocking { viewModel.dismissForDays(2L, 30) }
        val after = System.currentTimeMillis()
        assertTrue(
            "INDEFINITE dismiss must not be clamped",
            dismissed != null && dismissed - after in (30L * DAY_MS - 120_000L)..(30L * DAY_MS + 120_000L)
        )
    }

    @Test
    fun `dismiss on the expiry day clears the dismissal and returns null`() {
        // Subscription expiring today with a 30-day dismiss attempt: the clamp would
        // land on the start of the expiry day, which has already elapsed. The
        // ViewModel must clear the dismissal instead (no stale alarm at
        // dismissedUntil + buffer) and return null so callers skip the re-arm.
        val today = DateUtils.startOfDay(System.currentTimeMillis())
        val sub = Subscription(
            id = 3L,
            contractDurationType = ContractDurationType.SPECIFIC_DATE,
            startDate = today - 10L * DAY_MS,
            contractEndDate = today,
            lastNotifiedDate = null
        )
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao, StubNotificationHistoryDao())

        val returned = runBlocking { viewModel.dismissForDays(3L, 30) }
        assertNull("dismiss on the expiry day must be a no-op returning null", returned)
        val stored = runBlocking { dao.getSubscriptionById(3L) }!!
        assertNull("dismissal must be cleared, not stored in the past", stored.dismissedUntil)

        // The FINAL reminder must still be visible to the worker filter.
        val needing = runBlocking { viewModel.getSubscriptionsNeedingNotification() }
        assertEquals("the FINAL reminder must not be swallowed", 1, needing.size)
        assertEquals(ReminderPhase.FINAL, needing.single().second)
    }

    @Test
    fun `snooze on the expiry day clears the dismissal and returns null`() {
        // Same guard on the snooze path: a snooze tapped on the expiry day itself
        // clamps to an elapsed timestamp — it must not persist a past dismissal.
        val today = DateUtils.startOfDay(System.currentTimeMillis())
        val sub = Subscription(
            id = 4L,
            contractDurationType = ContractDurationType.SPECIFIC_DATE,
            startDate = today - 10L * DAY_MS,
            contractEndDate = today
        )
        val dao = StubSubscriptionDao(listOf(sub))
        val viewModel = viewModelFor(dao, StubNotificationHistoryDao())

        val returned = runBlocking { viewModel.snoozeUntil(4L, today + 30L * DAY_MS) }
        assertNull("snooze on the expiry day must be a no-op returning null", returned)
        assertNull(
            "dismissal must be cleared, not stored in the past",
            runBlocking { dao.getSubscriptionById(4L) }!!.dismissedUntil
        )
    }
}