package com.substrack.notification

import com.substrack.data.ContractDurationType
import com.substrack.data.NotificationHistoryDao
import com.substrack.data.ReminderPhase
import com.substrack.data.ReminderType
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionDao
import com.substrack.data.SubscriptionStatus
import com.substrack.scheduler.ReminderScheduler
import com.substrack.util.DateUtils
import com.substrack.util.NotificationHelper
import com.substrack.viewmodel.StubNotificationHistoryDao
import com.substrack.viewmodel.StubSubscriptionDao
import com.substrack.viewmodel.StubContext
import com.substrack.viewmodel.SubscriptionViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for the notification-system changes:
 *  1) ReminderScheduler.getPhaseTriggerMillis — per-phase trigger thresholds + past-trigger null
 *  2) NotificationHelper.undoNotificationId — undo id is stable, >= 200_000_000, no collisions
 *  3) SubscriptionViewModel.getSubscriptionsNeedingNotification — phase/dismissal/terminated filter
 *
 * No Robolectric — plain JVM tests (android.jar stubs). The ViewModel is exercised through
 * its public API (with a hand-written in-memory DAO) so the tests run on the JVM.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationSystemTest {

    private val DAY_MS = 86_400_000L
    private val HOUR_MS = 3_600_000L

    // ────────────────────────────────────────────────────────────
    //  Test 1: getPhaseTriggerMillis
    // ────────────────────────────────────────────────────────────

    /** Subscription with a contract end date 40 days in the future (SPECIFIC_DATE). */
    private fun futureSpecSub(
        endDate: Long = System.currentTimeMillis() + 40L * DAY_MS,
        remindersEnabled: Boolean = true,
        reminderType: ReminderType = ReminderType.CUSTOM,
        customReminderDays: Int? = null
    ): Subscription {
        return Subscription(
            name = "Notification System Test",
            status = SubscriptionStatus.ACTIVE,
            remindersEnabled = remindersEnabled,
            reminderType = reminderType,
            customReminderDays = customReminderDays,
            contractDurationType = ContractDurationType.SPECIFIC_DATE,
            contractEndDate = endDate,
            startDate = endDate - 40L * DAY_MS
        )
    }

    // Expiry is normalized to local start-of-day (inclusive day convention),
    // so phase triggers are computed from the normalized expiry via DST-safe
    // calendar-day arithmetic (DateUtils.shiftDays), not raw millisecond math.
    private fun normalizedExpiry(endDate: Long): Long = DateUtils.startOfDay(endDate)

    @Test
    fun `WARN_30 trigger is contract end date minus 30 days`() {
        val endDate = System.currentTimeMillis() + 40L * DAY_MS
        val sub = futureSpecSub(endDate)
        assertEquals(DateUtils.shiftDays(normalizedExpiry(endDate), -30), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.WARN_30))
    }

    @Test
    fun `WARN_14 trigger is contract end date minus 14 days`() {
        val endDate = System.currentTimeMillis() + 40L * DAY_MS
        val sub = futureSpecSub(endDate)
        assertEquals(DateUtils.shiftDays(normalizedExpiry(endDate), -14), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.WARN_14))
    }

    @Test
    fun `URGENT trigger is contract end date minus 7 days`() {
        val endDate = System.currentTimeMillis() + 40L * DAY_MS
        val sub = futureSpecSub(endDate)
        assertEquals(DateUtils.shiftDays(normalizedExpiry(endDate), -7), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.URGENT))
    }

    @Test
    fun `CRITICAL trigger is contract end date minus 3 days`() {
        val endDate = System.currentTimeMillis() + 40L * DAY_MS
        val sub = futureSpecSub(endDate)
        assertEquals(DateUtils.shiftDays(normalizedExpiry(endDate), -3), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.CRITICAL))
    }

    @Test
    fun `FINAL trigger is start-of-day of the expiry day (last active day)`() {
        val endDate = System.currentTimeMillis() + 40L * DAY_MS
        val sub = futureSpecSub(endDate)
        assertEquals(normalizedExpiry(endDate), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.FINAL))
    }

    @Test
    fun `returns null when the computed trigger is in the past`() {
        // Contract ended an hour ago — every phase's trigger is in the past.
        val sub = futureSpecSub(endDate = System.currentTimeMillis() - HOUR_MS)
        for (phase in ReminderPhase.values()) {
            assertNull("phase $phase should return null for past trigger", ReminderScheduler.getPhaseTriggerMillis(sub, phase))
        }
    }

    @Test
    fun `returns null when reminders are disabled`() {
        val sub = futureSpecSub(remindersEnabled = false)
        for (phase in ReminderPhase.values()) {
            assertNull("disabled reminders should return null for $phase", ReminderScheduler.getPhaseTriggerMillis(sub, phase))
        }
    }

    // ────────────────────────────────────────────────────────────
    //  Test 2: undoNotificationId
    // ────────────────────────────────────────────────────────────

    private val SUMMARY_NOTIFICATION_ID = 100_000_000

    @Test
    fun `undo ids differing by subscription ids differ the same amount`() {
        val undo1 = NotificationHelper.undoNotificationId(1L)
        val undo1001 = NotificationHelper.undoNotificationId(1001L)
        assertEquals(1000, undo1001 - undo1)
        assertNotEquals(undo1, undo1001)
    }

    @Test
    fun `undo ids are always at least 200_000_000`() {
        assertTrue(NotificationHelper.undoNotificationId(1L) >= 200_000_000)
        assertTrue(NotificationHelper.undoNotificationId(1001L) >= 200_000_000)
        assertTrue(NotificationHelper.undoNotificationId(0L) >= 200_000_000)
    }

    @Test
    fun `undo id never collides with reminder id or summary id for realistic subscription ids`() {
        for (id in listOf(1L, 2L, 3L, 7L, 42L, 100L, 1001L, 9_999L, 999_999L)) {
            val undo = NotificationHelper.undoNotificationId(id)
            // Reminder notification id == subscription.id.toInt() (sendReminder)
            assertNotEquals("undo id collides with reminder id for subscription $id", id.toInt(), undo)
            // Group summary notification id == 100_000_000
            assertNotEquals("undo id collides with summary id for subscription $id", SUMMARY_NOTIFICATION_ID, undo)
        }
    }

    @Test
    fun `test notification id never collides with reminder summary undo or confirm ids`() {
        // Read the actual (private) TEST_NOTIFICATION_ID from NotificationHelper via reflection
        // so the guard tracks the production value instead of a duplicated literal.
        val field = NotificationHelper::class.java.getDeclaredField("TEST_NOTIFICATION_ID")
        field.isAccessible = true
        val testId = field.getInt(NotificationHelper)

        // Distinct from the fixed ids in the other ranges.
        assertNotEquals("test id collides with summary id", SUMMARY_NOTIFICATION_ID, testId)
        assertNotEquals("test id collides with undo id base", 200_000_000, testId)
        assertNotEquals("test id collides with confirm id base", 300_000_000, testId)

        // For realistic subscription ids, undo/confirm ids never reach the test id.
        for (id in listOf(1L, 2L, 42L, 1001L, 9_999L, 999_999L)) {
            assertNotEquals(
                "test id collides with undo id for subscription $id",
                testId,
                NotificationHelper.undoNotificationId(id)
            )
            assertNotEquals(
                "test id collides with confirm id for subscription $id",
                testId,
                NotificationHelper.terminateConfirmationNotificationId(id)
            )
            // Reminder notification id == subscription.id.toInt().
            assertNotEquals("test id collides with reminder id for subscription $id", id.toInt(), testId)
        }
    }

    // ────────────────────────────────────────────────────────────
    //  Test 3: getSubscriptionsNeedingNotification (via the ViewModel)
    // ────────────────────────────────────────────────────────────

    /**
     * Build the ViewModel via its public constructor with a no-op [StubContext].
     * getSubscriptionsNeedingNotification only reads the DAO and clock, never the context.
     */
    private fun viewModelFor(dao: SubscriptionDao, historyDao: NotificationHistoryDao): SubscriptionViewModel =
        SubscriptionViewModel(dao, historyDao, StubContext())

    private fun activeSub(
        id: Long,
        endDate: Long = System.currentTimeMillis() + 10L * DAY_MS,
        dismissedUntil: Long? = null,
        lastNotifiedDate: Long? = null,
        remindersEnabled: Boolean = true,
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
        reminderType: ReminderType = ReminderType.CUSTOM,
        customReminderDays: Int? = null
    ): Subscription {
        return Subscription(
            id = id,
            name = "sub-$id",
            status = status,
            remindersEnabled = remindersEnabled,
            reminderType = reminderType,
            customReminderDays = customReminderDays,
            contractDurationType = ContractDurationType.SPECIFIC_DATE,
            contractEndDate = endDate,
            startDate = System.currentTimeMillis(),
            dismissedUntil = dismissedUntil,
            lastNotifiedDate = lastNotifiedDate
        )
    }

    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    private fun needsNotification(vararg subs: Subscription): List<Pair<Subscription, ReminderPhase>> {
        val dao = StubSubscriptionDao(subs.toList())
        val historyDao = StubNotificationHistoryDao()
        val viewModel = viewModelFor(dao, historyDao)
        return runBlocking { viewModel.getSubscriptionsNeedingNotification() }
    }

    @Test
    fun `subscription with dismissedUntil in the future is excluded`() {
        val sub = activeSub(id = 1L, dismissedUntil = System.currentTimeMillis() + 24L * HOUR_MS)
        val result = needsNotification(sub)
        assertTrue("expected empty result, got $result", result.isEmpty())
    }

    @Test
    fun `subscription with dismissedUntil in the past is included`() {
        val sub = activeSub(id = 2L, dismissedUntil = System.currentTimeMillis() - 24L * HOUR_MS)
        val result = needsNotification(sub)
        assertEquals(1, result.size)
        assertEquals(2L, result.first().first.id)
        // 10 days left with legacy fixed thresholds (leadDays <= 0) → URGENT
        assertEquals(ReminderPhase.URGENT, result.first().second)
    }

    @Test
    fun `terminated subscription is excluded`() {
        val sub = activeSub(id = 3L, status = SubscriptionStatus.TERMINATED)
        val result = needsNotification(sub)
        assertTrue("expected empty result, got $result", result.isEmpty())
    }

    @Test
    fun `disabled reminders subscription is excluded`() {
        val sub = activeSub(id = 4L, remindersEnabled = false)
        val result = needsNotification(sub)
        assertTrue("expected empty result, got $result", result.isEmpty())
    }

    @Test
    fun `recently notified subscription is excluded`() {
        val sub = activeSub(id = 5L, lastNotifiedDate = System.currentTimeMillis() - 1L * HOUR_MS)
        val result = needsNotification(sub)
        assertTrue("expected empty result, got $result", result.isEmpty())
    }

    @Test
    fun `eligible subscription is included with correct phase`() {
        val sub = activeSub(id = 6L)
        val result = needsNotification(sub)
        assertEquals(1, result.size)
        assertEquals(6L, result.first().first.id)
        // 10 days left with legacy fixed thresholds (leadDays <= 0) → URGENT
        assertEquals(ReminderPhase.URGENT, result.first().second)
    }
}
