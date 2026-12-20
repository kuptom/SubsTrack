package com.substrack.viewmodel

import com.substrack.data.ContractDurationType
import com.substrack.data.Subscription
import com.substrack.data.hasPeriodicReminders
import com.substrack.data.isRemindersEnabled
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * ViewModel-level coverage for the edit path of the reminder-enable toggle:
 * MainActivity's edit dialog now persists [Subscription.remindersEnabled]
 * (the wizard's startRemindersEnabled / ReminderSettingsCard switch) while
 * still preserving dismissedUntil/lastNotifiedDate.
 *
 * Seam: [SubscriptionViewModel.editSubscription] is exactly what the edit
 * path calls — it must hand the FULL edited row (including remindersEnabled)
 * to the DAO. The established StubSubscriptionDao / StubContext pattern keeps
 * this a plain JVM test; the scheduler half of the contract is covered by
 * SubscriptionToggleGateTest, which reads the very same persisted fields.
 *
 * Determinism: all fixtures are relative to System.currentTimeMillis()
 * (start-of-day aligned), per the project convention for wall-clock tests.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditRemindersEnabledPersistenceTest {

    private fun todayStart(): Long = DateUtils.startOfDay(System.currentTimeMillis())

    private fun dayFromToday(days: Int): Long = DateUtils.shiftDays(todayStart(), days)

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
    fun `editSubscription persists remindersEnabled false for a finite contract`() = runBlocking {
        val original = Subscription(
            id = 11L,
            name = "toggle-edit",
            contractDurationType = ContractDurationType.SPECIFIC_DATE,
            contractEndDate = dayFromToday(40),
            startDate = dayFromToday(-90),
            remindersEnabled = true,
            reminderDaysBefore = 14,
            reminderTimeHour = 12
        )
        val dao = StubSubscriptionDao(listOf(original))
        val vm = viewModelFor(dao)

        // Wizard/dialog: user turns the reminders switch OFF.
        vm.editSubscription(original.copy(remindersEnabled = false))

        val stored = dao.getSubscriptionById(11L)!!
        assertFalse("remindersEnabled=false must reach the DAO", stored.remindersEnabled)
        assertFalse("disabled finite contract is legacy-gated out", stored.isRemindersEnabled())
        assertEquals("only the persisted row may change", 1, dao.updated.size)
    }

    @Test
    fun `editSubscription persists remindersEnabled true (re-arm path)`() = runBlocking {
        val original = Subscription(
            id = 12L,
            name = "toggle-edit",
            contractDurationType = ContractDurationType.SPECIFIC_DATE,
            contractEndDate = dayFromToday(40),
            startDate = dayFromToday(-90),
            remindersEnabled = false,
            reminderDaysBefore = 14,
            reminderTimeHour = 12
        )
        val dao = StubSubscriptionDao(listOf(original))
        val vm = viewModelFor(dao)

        // User turns the switch back ON.
        vm.editSubscription(original.copy(remindersEnabled = true))

        val stored = dao.getSubscriptionById(12L)!!
        assertTrue(stored.remindersEnabled)
        assertTrue(stored.isRemindersEnabled())
    }

    @Test
    fun `editSubscription preserves dismissal fields while toggling reminders`() = runBlocking {
        // The edit path must keep dismissedUntil/lastNotifiedDate untouched —
        // only remindersEnabled changes here.
        val snoozedUntil = dayFromToday(3)
        val notifiedAt = dayFromToday(-2)
        val original = Subscription(
            id = 13L,
            name = "toggle-edit",
            contractDurationType = ContractDurationType.SPECIFIC_DATE,
            contractEndDate = dayFromToday(40),
            startDate = dayFromToday(-90),
            remindersEnabled = true,
            dismissedUntil = snoozedUntil,
            lastNotifiedDate = notifiedAt,
            reminderDaysBefore = 14,
            reminderTimeHour = 12
        )
        val dao = StubSubscriptionDao(listOf(original))
        val vm = viewModelFor(dao)

        vm.editSubscription(original.copy(remindersEnabled = false))

        val stored = dao.getSubscriptionById(13L)!!
        assertEquals("snooze deadline must survive the toggle", snoozedUntil, stored.dismissedUntil)
        assertEquals("last-notified marker must survive the toggle", notifiedAt, stored.lastNotifiedDate)
        assertFalse(stored.remindersEnabled)
    }

    @Test
    fun `editSubscription of a periodic INDEFINITE contract persists the toggle and interval`() = runBlocking {
        val original = Subscription(
            id = 14L,
            name = "toggle-indefinite",
            contractDurationType = ContractDurationType.INDEFINITE,
            contractEndDate = null,
            startDate = dayFromToday(40),
            remindersEnabled = true,
            reminderDaysBefore = 14,
            reminderTimeHour = 9,
            reminderIntervalValue = 3
        )
        val dao = StubSubscriptionDao(listOf(original))
        val vm = viewModelFor(dao)

        vm.editSubscription(original.copy(remindersEnabled = false))

        val stored = dao.getSubscriptionById(14L)!!
        assertFalse(stored.remindersEnabled)
        assertFalse("disabled periodic contract must not arm", stored.hasPeriodicReminders())

        // Re-enable with a changed interval — both must persist together.
        vm.editSubscription(stored.copy(remindersEnabled = true, reminderIntervalValue = 6))
        val rearmed = dao.getSubscriptionById(14L)!!
        assertTrue(rearmed.remindersEnabled)
        assertTrue(rearmed.hasPeriodicReminders())
        assertEquals(6, rearmed.reminderIntervalValue)
    }

    @Test
    fun `editSubscription mirrors the deprecated interval alias into the new column`() = runBlocking {
        // withPeriodicIntervalNormalized: legacy forms still write
        // reminderIntervalMonths; persistence must normalize it so the
        // scheduler/worker (which read reminderIntervalValue) see it.
        @Suppress("DEPRECATION")
        val legacy = Subscription(
            id = 15L,
            name = "toggle-alias",
            contractDurationType = ContractDurationType.INDEFINITE,
            contractEndDate = null,
            startDate = dayFromToday(40),
            remindersEnabled = true,
            reminderDaysBefore = 14,
            reminderIntervalMonths = 6 // alias only; new fields absent
        )
        val dao = StubSubscriptionDao(listOf(legacy))
        val vm = viewModelFor(dao)

        vm.editSubscription(legacy)

        val stored = dao.getSubscriptionById(15L)!!
        assertEquals("alias must be mirrored into reminderIntervalValue", 6, stored.reminderIntervalValue)
        assertTrue(stored.hasPeriodicReminders())
    }
}