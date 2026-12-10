package com.substrack.viewmodel

import com.substrack.data.ContractDurationType
import com.substrack.data.ReminderPhase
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
 * Unit tests for [SubscriptionViewModel.getSubscriptionsNeedingNotification] with the
 * reminderType-aware phase mapping ([ReminderPhase.phaseForLeadTime]).
 *
 * Follows the patterns of NotificationResendFixTest / ReminderActiveGateTest:
 * hand-written StubSubscriptionDao + StubContext, plain JUnit + coroutines-test.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ReminderLeadTimeGateTest {

    private val DAY_MS = 86_400_000L
    private val HOUR_MS = 3_600_000L

    private fun activeSub(
        id: Long,
        daysFromNow: Int,
        reminderType: ReminderType = ReminderType.CUSTOM,
        customReminderDays: Int? = null,
        dismissedUntil: Long? = null,
        lastNotifiedDate: Long? = null,
        remindersEnabled: Boolean = true,
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
        contractDurationType: ContractDurationType = ContractDurationType.SPECIFIC_DATE
    ): Subscription {
        val endDate = System.currentTimeMillis() + daysFromNow * DAY_MS
        return Subscription(
            id = id,
            name = "sub-$id",
            status = status,
            remindersEnabled = remindersEnabled,
            reminderType = reminderType,
            customReminderDays = customReminderDays,
            contractDurationType = contractDurationType,
            contractEndDate = if (contractDurationType == ContractDurationType.SPECIFIC_DATE) endDate else null,
            startDate = System.currentTimeMillis(),
            dismissedUntil = dismissedUntil,
            lastNotifiedDate = lastNotifiedDate
        )
    }

    private fun needsNotification(vararg subs: Subscription): List<Pair<Subscription, ReminderPhase>> {
        val dao = StubSubscriptionDao(subs.toList())
        val historyDao = StubNotificationHistoryDao()
        val viewModel = SubscriptionViewModel(dao, historyDao, StubContext())
        return runBlocking { viewModel.getSubscriptionsNeedingNotification() }
    }

    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    // ── lead-time-aware inclusion ───────────────────────────────────

    @Test
    fun `SIXTY_DAYS subscription 45 days out is included with WARN_14 phase`() {
        // 45/60 = 0.75 → WARN_14. The legacy 30-day window would have classified
        // this as WARN_30; the lead-time mapping escalates by fraction instead.
        val sub = activeSub(id = 1L, daysFromNow = 45, reminderType = ReminderType.SIXTY_DAYS)
        val result = needsNotification(sub)
        assertEquals(1, result.size)
        assertEquals(1L, result.first().first.id)
        assertEquals(ReminderPhase.WARN_14, result.first().second)
    }

    @Test
    fun `SIXTY_DAYS subscription beyond the lead time is WARN_30`() {
        val sub = activeSub(id = 2L, daysFromNow = 65, reminderType = ReminderType.SIXTY_DAYS)
        val result = needsNotification(sub)
        assertEquals(1, result.size)
        assertEquals(ReminderPhase.WARN_30, result.first().second)
    }

    @Test
    fun `SIXTY_DAYS subscription inside the legacy window still escalates by fraction`() {
        // 20/60 ≈ 0.333 → URGENT (legacy would say WARN_14 at 20 days).
        val sub = activeSub(id = 3L, daysFromNow = 20, reminderType = ReminderType.SIXTY_DAYS)
        val result = needsNotification(sub)
        assertEquals(1, result.size)
        assertEquals(ReminderPhase.URGENT, result.first().second)
    }

    @Test
    fun `CUSTOM with customReminderDays set uses the custom lead time`() {
        // daysLeft == leadDays → WARN_30
        val sub = activeSub(id = 4L, daysFromNow = 45, reminderType = ReminderType.CUSTOM, customReminderDays = 45)
        val result = needsNotification(sub)
        assertEquals(1, result.size)
        assertEquals(ReminderPhase.WARN_30, result.first().second)
    }

    @Test
    fun `CUSTOM without customReminderDays falls back to legacy thresholds`() {
        // 10 days left, leadDays = 0 → legacy fromDaysLeft → URGENT
        val sub = activeSub(id = 5L, daysFromNow = 10, reminderType = ReminderType.CUSTOM, customReminderDays = null)
        val result = needsNotification(sub)
        assertEquals(1, result.size)
        assertEquals(ReminderPhase.URGENT, result.first().second)
    }

    // ── exclusion gates still apply ─────────────────────────────────

    @Test
    fun `INDEFINITE contract is excluded`() {
        val sub = activeSub(
            id = 6L, daysFromNow = 45, reminderType = ReminderType.SIXTY_DAYS,
            contractDurationType = ContractDurationType.INDEFINITE
        )
        val result = needsNotification(sub)
        assertTrue("expected empty result, got $result", result.isEmpty())
    }

    @Test
    fun `expired subscription is excluded`() {
        val sub = activeSub(id = 7L, daysFromNow = -1, reminderType = ReminderType.SIXTY_DAYS)
        val result = needsNotification(sub)
        assertTrue("expected empty result, got $result", result.isEmpty())
    }

    @Test
    fun `disabled reminders subscription is excluded`() {
        val sub = activeSub(id = 8L, daysFromNow = 45, reminderType = ReminderType.SIXTY_DAYS, remindersEnabled = false)
        val result = needsNotification(sub)
        assertTrue("expected empty result, got $result", result.isEmpty())
    }

    @Test
    fun `terminated subscription is excluded`() {
        val sub = activeSub(id = 9L, daysFromNow = 45, reminderType = ReminderType.SIXTY_DAYS, status = SubscriptionStatus.TERMINATED)
        val result = needsNotification(sub)
        assertTrue("expected empty result, got $result", result.isEmpty())
    }

    @Test
    fun `dismissedUntil in the future is excluded even inside the lead time`() {
        val sub = activeSub(
            id = 10L, daysFromNow = 45, reminderType = ReminderType.SIXTY_DAYS,
            dismissedUntil = System.currentTimeMillis() + 24L * HOUR_MS
        )
        val result = needsNotification(sub)
        assertTrue("expected empty result, got $result", result.isEmpty())
    }

    @Test
    fun `dismissedUntil in the past is included`() {
        val sub = activeSub(
            id = 11L, daysFromNow = 45, reminderType = ReminderType.SIXTY_DAYS,
            dismissedUntil = System.currentTimeMillis() - 24L * HOUR_MS
        )
        val result = needsNotification(sub)
        assertEquals(1, result.size)
        assertEquals(ReminderPhase.WARN_14, result.first().second)
    }

    @Test
    fun `lastNotifiedDate within 24 hours is excluded`() {
        val sub = activeSub(
            id = 12L, daysFromNow = 45, reminderType = ReminderType.SIXTY_DAYS,
            lastNotifiedDate = System.currentTimeMillis() - 1L * HOUR_MS
        )
        val result = needsNotification(sub)
        assertTrue("expected empty result, got $result", result.isEmpty())
    }

    @Test
    fun `lastNotifiedDate older than 24 hours is included`() {
        val sub = activeSub(
            id = 13L, daysFromNow = 45, reminderType = ReminderType.SIXTY_DAYS,
            lastNotifiedDate = System.currentTimeMillis() - 25L * HOUR_MS
        )
        val result = needsNotification(sub)
        assertEquals(1, result.size)
        assertEquals(13L, result.first().first.id)
        assertEquals(ReminderPhase.WARN_14, result.first().second)
    }
}