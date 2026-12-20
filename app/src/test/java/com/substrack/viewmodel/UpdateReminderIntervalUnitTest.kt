package com.substrack.viewmodel

import com.substrack.data.ReminderIntervalUnit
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for the generalized [SubscriptionViewModel.updateReminderInterval]
 * overload (value + unit):
 *  1) persists reminderIntervalValue + reminderIntervalUnit (the new source of
 *     truth) and keeps the deprecated reminderIntervalMonths alias in sync
 *     (value when unit == MONTHS, null otherwise);
 *  2) non-positive/null values clear the periodic setting (legacy INDEFINITE
 *     behavior — no reminder);
 *  3) the legacy months-only overload delegates with unit MONTHS;
 *  4) unknown subscription id is a safe no-op;
 *  5) all other subscription fields stay untouched.
 *
 * Plain JVM tests: hand-written in-memory DAO ([StubSubscriptionDao]) and a
 * no-op [StubContext] — same style as UpdateReminderTypeTest.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UpdateReminderIntervalUnitTest {

    private val baseSub = Subscription(
        id = 1L,
        name = "Netflix",
        paymentAmount = 299.0,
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

    @Suppress("DEPRECATION")
    @Test
    fun `MONTHS unit persists value and keeps the months alias in sync`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(baseSub))
        val vm = viewModelFor(dao)

        vm.updateReminderInterval(subscriptionId = 1L, value = 6, unit = ReminderIntervalUnit.MONTHS)

        assertEquals(1, dao.updated.size)
        val written = dao.getSubscriptionById(1L)!!
        assertEquals(6, written.reminderIntervalValue)
        assertEquals(ReminderIntervalUnit.MONTHS, written.reminderIntervalUnit)
        // Alias kept in sync for UI/backward compatibility.
        assertEquals(6, written.reminderIntervalMonths)
        // Other fields untouched.
        assertEquals(baseSub.name, written.name)
        assertEquals(baseSub.paymentAmount, written.paymentAmount, 0.0)
        assertEquals(baseSub.startDate, written.startDate)
        assertEquals(baseSub.contractDurationType, written.contractDurationType)
        assertEquals(baseSub.remindersEnabled, written.remindersEnabled)
    }

    @Suppress("DEPRECATION")
    @Test
    fun `non-MONTHS units persist value and clear the months alias`() = runBlocking {
        for (unit in listOf(ReminderIntervalUnit.DAYS, ReminderIntervalUnit.WEEKS, ReminderIntervalUnit.YEARS)) {
            val dao = StubSubscriptionDao(listOf(baseSub))
            val vm = viewModelFor(dao)

            vm.updateReminderInterval(subscriptionId = 1L, value = 2, unit = unit)

            val written = dao.getSubscriptionById(1L)!!
            assertEquals("unit=$unit", 2, written.reminderIntervalValue)
            assertEquals("unit=$unit", unit, written.reminderIntervalUnit)
            assertNull("unit=$unit: months alias must be cleared", written.reminderIntervalMonths)
        }
    }

    @Suppress("DEPRECATION")
    @Test
    fun `null and non-positive values clear the periodic setting`() = runBlocking {
        val seeded = baseSub.copy(reminderIntervalValue = 3, reminderIntervalUnit = ReminderIntervalUnit.MONTHS, reminderIntervalMonths = 3)
        for (value in listOf(null, 0, -5)) {
            val dao = StubSubscriptionDao(listOf(seeded))
            val vm = viewModelFor(dao)

            vm.updateReminderInterval(subscriptionId = 1L, value = value, unit = ReminderIntervalUnit.WEEKS)

            val written = dao.getSubscriptionById(1L)!!
            assertNull("value=$value must clear reminderIntervalValue", written.reminderIntervalValue)
            assertNull("value=$value must clear the months alias", written.reminderIntervalMonths)
            assertEquals(ReminderIntervalUnit.WEEKS, written.reminderIntervalUnit)
        }
    }

    @Suppress("DEPRECATION")
    @Test
    fun `legacy months-only overload delegates with MONTHS unit`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(baseSub))
        val vm = viewModelFor(dao)

        vm.updateReminderInterval(subscriptionId = 1L, months = 12)

        val written = dao.getSubscriptionById(1L)!!
        assertEquals(12, written.reminderIntervalValue)
        assertEquals(ReminderIntervalUnit.MONTHS, written.reminderIntervalUnit)
        assertEquals(12, written.reminderIntervalMonths)
    }

    @Suppress("DEPRECATION")
    @Test
    fun `legacy months-only overload clears setting on null or non-positive value`() = runBlocking {
        val seeded = baseSub.copy(reminderIntervalValue = 3, reminderIntervalMonths = 3)
        val dao = StubSubscriptionDao(listOf(seeded))
        val vm = viewModelFor(dao)

        vm.updateReminderInterval(subscriptionId = 1L, months = null)

        val written = dao.getSubscriptionById(1L)!!
        assertNull(written.reminderIntervalValue)
        assertNull(written.reminderIntervalMonths)
    }

    @Test
    fun `updateReminderInterval is a no-op for unknown subscription id`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(baseSub))
        val vm = viewModelFor(dao)

        vm.updateReminderInterval(subscriptionId = 99L, value = 6, unit = ReminderIntervalUnit.MONTHS)

        assertTrue("no write must happen for an unknown id", dao.updated.isEmpty())
        assertEquals(baseSub, dao.getSubscriptionById(1L))
    }
}