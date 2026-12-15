package com.substrack.viewmodel

import com.substrack.data.ReminderType
import com.substrack.data.Subscription
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for [SubscriptionViewModel.updateReminderType] (the reminder-lead-time
 * preset chosen in ReminderSettingsDialog's Timing FilterChips):
 *  1) It persists the new reminderType and clears customReminderDays (presets carry no
 *     custom day count), AND writes the mapped reminderDaysBefore — the single source
 *     of truth for reminder lead time — leaving all other subscription fields untouched.
 *  2) It is a safe no-op for an unknown subscription id.
 *
 * Plain JVM tests: hand-written in-memory DAO ([StubSubscriptionDao]) and a no-op [StubContext].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UpdateReminderTypeTest {

    private val baseSub = Subscription(
        id = 1L,
        name = "Netflix",
        paymentAmount = 299.0,
        reminderType = ReminderType.CUSTOM,
        customReminderDays = 21,
        lastNotifiedDate = 1_234L,
        remindersEnabled = true
    )

    private fun viewModelFor(dao: StubSubscriptionDao): SubscriptionViewModel =
        SubscriptionViewModel(dao, StubContext())

    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    @Test
    fun `updateReminderType persists new type and clears customReminderDays, other fields untouched`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(baseSub))
        val vm = viewModelFor(dao)

        vm.updateReminderType(subscriptionId = 1L, reminderType = ReminderType.TWO_WEEKS)

        // Exactly one write, applied to the stored entity.
        assertEquals(1, dao.updated.size)
        val written = dao.getSubscriptionById(1L)!!
        assertEquals(ReminderType.TWO_WEEKS, written.reminderType)
        assertNull(written.customReminderDays)
        // reminderDaysBefore is the single source of truth and must be written
        // with the mapped preset value (TWO_WEEKS => 14).
        assertEquals(14, written.reminderDaysBefore)
        // Everything else unchanged.
        assertEquals(baseSub.name, written.name)
        assertEquals(baseSub.paymentAmount, written.paymentAmount, 0.0)
        assertEquals(baseSub.isActive, written.isActive)
        assertEquals(baseSub.startDate, written.startDate)
        assertEquals(baseSub.paymentFrequency, written.paymentFrequency)
        assertEquals(baseSub.contractDurationType, written.contractDurationType)
        assertEquals(baseSub.contractDurationValue, written.contractDurationValue)
        assertEquals(baseSub.contractEndDate, written.contractEndDate)
        assertEquals(baseSub.icon, written.icon)
        assertEquals(baseSub.currency, written.currency)
        assertEquals(baseSub.dismissedUntil, written.dismissedUntil)
        assertEquals(baseSub.lastNotifiedDate, written.lastNotifiedDate)
        assertEquals(baseSub.remindersEnabled, written.remindersEnabled)
    }

    @Test
    fun `updateReminderType is a no-op for unknown subscription id`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(baseSub))
        val vm = viewModelFor(dao)

        vm.updateReminderType(subscriptionId = 99L, reminderType = ReminderType.ONE_WEEK)

        assertEquals(0, dao.updated.size)
        assertEquals(baseSub, dao.getSubscriptionById(1L))
    }
}