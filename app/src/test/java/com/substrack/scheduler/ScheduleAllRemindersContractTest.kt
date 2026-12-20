package com.substrack.scheduler

import com.substrack.data.ContractDurationType
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionStatus
import com.substrack.data.isRemindersEnabled
import com.substrack.util.DateUtils
import com.substrack.viewmodel.StubContext
import com.substrack.viewmodel.StubSubscriptionDao
import com.substrack.viewmodel.SubscriptionViewModel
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
import java.util.Calendar

/**
 * Unit tests for the reminder-arming contract that the Add/Edit dialog fix in
 * MainActivity relies on: after a DB write, [ReminderScheduler.scheduleAllReminders]
 * must re-arm exactly one alarm per eligible subscription, at
 *
 *     start-of-day(contract end) − reminderDaysBefore days, at reminderTimeHour.
 *
 * Seam note: [ReminderScheduler.scheduleAllReminders] itself reads the Room
 * singleton (SubscriptionDatabase.getDatabase(context)) and drives a real
 * AlarmManager, so it cannot run in a plain JVM unit test. Its decision logic is
 * however fully decomposed into pure predicates that ARE testable:
 *
 *   gate:   sub.isActive && sub.isRemindersEnabled()
 *   trigger: ReminderScheduler.getReminderTriggerMillis(sub) != null
 *
 * [wouldArmAlarm] below mirrors that composition verbatim (same order, same
 * predicates — no reimplementation of the arithmetic). The ViewModel half uses
 * the established StubSubscriptionDao / StubContext pattern: editSubscription
 * persists the edited row, and the trigger recomputed from the persisted row is
 * exactly what a subsequent scheduleAllReminders pass would arm.
 *
 * Determinism: all fixtures sit far from wall-clock boundaries (future triggers
 * are >= 20 days out; "past trigger" cases use yesterday's expiry, so the
 * trigger day is >= 14 days in the past regardless of when the test runs).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ScheduleAllRemindersContractTest {

    private val DAY_MS = 86_400_000L

    // ────────────────────────────────────────────────────────────
    // Fixtures
    // ────────────────────────────────────────────────────────────

    /**
     * SPECIFIC_DATE subscription ending [daysOut] days from today (start-of-day
     * aligned), started 90 days earlier. reminderDaysBefore / reminderTimeHour
     * default to the single-trigger preset (14 days, 12:00).
     */
    private fun sub(
        id: Long = 1L,
        daysOut: Int,
        reminderDaysBefore: Int = 14,
        reminderTimeHour: Int = 12,
        remindersEnabled: Boolean = true,
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
        dismissedUntil: Long? = null,
        indefinite: Boolean = false
    ): Subscription {
        val endDate = DateUtils.shiftDays(DateUtils.startOfDay(System.currentTimeMillis()), daysOut)
        return Subscription(
            id = id,
            name = "arm-contract-$id",
            status = status,
            remindersEnabled = remindersEnabled,
            dismissedUntil = dismissedUntil,
            contractDurationType = if (indefinite) ContractDurationType.INDEFINITE else ContractDurationType.SPECIFIC_DATE,
            contractEndDate = if (indefinite) null else endDate,
            reminderDaysBefore = reminderDaysBefore,
            reminderTimeHour = reminderTimeHour,
            startDate = DateUtils.shiftDays(DateUtils.startOfDay(System.currentTimeMillis()), -90)
        )
    }

    /** Local [hour]:00 on the calendar day [daysFromToday] days after today. */
    private fun dayAtHour(daysFromToday: Int, hour: Int): Long {
        return Calendar.getInstance().apply {
            timeInMillis = DateUtils.shiftDays(System.currentTimeMillis(), daysFromToday)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    /**
     * Mirror of scheduleAllReminders' per-subscription decision, verbatim:
     *     if (!sub.isActive || !sub.isRemindersEnabled()) continue
     *     getReminderTriggerMillis(sub)?.let { scheduleReminder(...) }
     *
     * Returns the trigger millis that WOULD be armed, or null when no alarm is
     * armed for this subscription.
     */
    private fun wouldArmAlarm(sub: Subscription): Long? {
        if (!sub.isActive || !sub.isRemindersEnabled()) return null
        return ReminderScheduler.getReminderTriggerMillis(sub)
    }

    // ────────────────────────────────────────────────────────────
    // Arming: active subscription inside the reminder window
    // ────────────────────────────────────────────────────────────

    @Test
    fun `arms exact alarm at end minus reminderDaysBefore days at reminderTimeHour`() {
        val s = sub(daysOut = 40, reminderDaysBefore = 14, reminderTimeHour = 9)
        val trigger = wouldArmAlarm(s)
        assertNotNull("active sub inside the window must arm an alarm", trigger)
        val expected = dayAtHour(40 - 14, 9)
        assertEquals("trigger must be expiry − daysBefore at reminderTimeHour", expected, trigger)
        assertTrue("armed trigger must be in the future", trigger!! > System.currentTimeMillis())
    }

    @Test
    fun `arms alarm one day past the window boundary with a future trigger`() {
        // daysOut = reminderDaysBefore + 1: trigger day is TOMORROW at 12:00 —
        // strictly future for any wall-clock run time, so the assertion is
        // deterministic. (The daysLeft == reminderDaysBefore window boundary
        // itself is covered by ReminderActiveGateTest / WorkerGateTest.)
        val s = sub(daysOut = 8, reminderDaysBefore = 7, reminderTimeHour = 12)
        val trigger = wouldArmAlarm(s)
        assertNotNull("future trigger must arm an alarm", trigger)
        assertEquals(dayAtHour(1, 12), trigger)
    }

    @Test
    fun `arms alarm whenever the trigger is future, even outside the reminder window`() {
        // daysOut 30 > reminderDaysBefore 14: the trigger day is 16 days out —
        // outside the window, but the trigger itself is still future. The alarm
        // IS armed (scheduleAllReminders arms one alarm per eligible sub; the
        // window gate lives downstream in the receiver/worker). What matters for
        // this contract is that the armed trigger equals end − daysBefore.
        val s = sub(daysOut = 30, reminderDaysBefore = 14)
        val trigger = wouldArmAlarm(s)
        assertNotNull(trigger)
        assertEquals(dayAtHour(30 - 14, 12), trigger)
    }

    // ────────────────────────────────────────────────────────────
    // No-arm: past trigger / expired contract
    // ────────────────────────────────────────────────────────────

    @Test
    fun `does not arm when the computed trigger is in the past (expired contract)`() {
        // Expiry yesterday, 14-day lead: trigger day is 15 days ago — always past.
        val s = sub(daysOut = -1, reminderDaysBefore = 14)
        assertNull("expired contract must not arm an alarm", wouldArmAlarm(s))
    }

    @Test
    fun `does not arm when expiry is today at hour 0 (trigger already elapsed)`() {
        // Trigger day = today − 1 day... use daysOut=1, daysBefore=1, hour=0:
        // trigger day is today at 00:00 — elapsed for any run time.
        val s = sub(daysOut = 1, reminderDaysBefore = 1, reminderTimeHour = 0)
        assertNull("trigger at today 00:00 is always in the past", wouldArmAlarm(s))
    }

    // ────────────────────────────────────────────────────────────
    // No-arm: gating predicates (inactive / disabled / INDEFINITE)
    // ────────────────────────────────────────────────────────────

    @Test
    fun `does not arm for SUSPENDED or TERMINATED subscriptions`() {
        assertNull(wouldArmAlarm(sub(daysOut = 40, status = SubscriptionStatus.SUSPENDED)))
        assertNull(wouldArmAlarm(sub(daysOut = 40, status = SubscriptionStatus.TERMINATED)))
    }

    @Test
    fun `does not arm when reminders are disabled`() {
        assertNull(wouldArmAlarm(sub(daysOut = 40, remindersEnabled = false)))
    }

    @Test
    fun `does not arm for INDEFINITE contracts`() {
        assertNull(wouldArmAlarm(sub(daysOut = 40, indefinite = true)))
        // Sanity: INDEFINITE is excluded by isRemindersEnabled itself.
        assertTrue(!sub(daysOut = 40, indefinite = true).isRemindersEnabled())
    }

    @Test
    fun `arms on the expiry day for zero lead and not for negative lead`() {
        // 0-day semantics (finite-contract slider right edge): the alarm fires
        // ON the expiry day itself. (Previously 0 did not arm — assertion
        // inverted by the 0-day change; only negatives are rejected now.)
        val s = sub(daysOut = 40, reminderDaysBefore = 0)
        val trigger = wouldArmAlarm(s)
        assertNotNull("zero lead must arm on the expiry day itself", trigger)
        assertEquals(dayAtHour(40, 12), trigger)
        assertTrue("armed trigger must be in the future", trigger!! > System.currentTimeMillis())
        assertNull(wouldArmAlarm(sub(daysOut = 40, reminderDaysBefore = -5)))
    }

    // ────────────────────────────────────────────────────────────
    // Dismissal semantics at arm time
    // ────────────────────────────────────────────────────────────

    @Test
    fun `does not arm when dismissal extends past today's reminder moment`() {
        // Snoozed until tomorrow at 12:00 — suppresses today's reminder moment.
        val s = sub(daysOut = 40, reminderTimeHour = 12, dismissedUntil = dayAtHour(1, 12))
        assertNull("snooze until tomorrow must not arm today's alarm", wouldArmAlarm(s))
    }

    @Test
    fun `arms when dismissal is exactly at today's reminder moment (snooze day)`() {
        // Dismissal AT today's 12:00 is the snooze-day case: the snooze re-arms
        // the alarm at exactly dismissedUntil == reminderMoment, so it must fire.
        // daysOut=40 → trigger day is 26 days out, strictly future.
        val s = sub(daysOut = 40, reminderTimeHour = 12, dismissedUntil = dayAtHour(0, 12))
        assertEquals(dayAtHour(40 - 14, 12), wouldArmAlarm(s))
    }

    // ────────────────────────────────────────────────────────────
    // ViewModel edit → re-arm (the EditSubscriptionDialog.onConfirm contract)
    // ────────────────────────────────────────────────────────────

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
    fun `editing the contract end date re-arms the alarm at the new trigger`() = runBlocking {
        val original = sub(id = 7L, daysOut = 40) // trigger: 26 days out at 12:00
        val dao = StubSubscriptionDao(listOf(original))
        val vm = viewModelFor(dao)

        // User edits the contract end date from +40 to +20 days out.
        val edited = original.copy(
            contractEndDate = DateUtils.shiftDays(
                DateUtils.startOfDay(System.currentTimeMillis()), 20
            )
        )
        vm.editSubscription(edited)

        // scheduleAllReminders reads fresh DB state — simulate that read:
        val stored = dao.getSubscriptionById(7L)!!
        val trigger = wouldArmAlarm(stored)
        assertNotNull("edited sub must arm an alarm", trigger)
        assertEquals("new trigger must be newEnd − 14 days at 12:00", dayAtHour(20 - 14, 12), trigger)
        assertEquals(1, dao.updated.size)
    }

    @Test
    fun `editing reminderDaysBefore re-arms the alarm at the new lead time`() = runBlocking {
        val original = sub(id = 8L, daysOut = 40, reminderDaysBefore = 14)
        val dao = StubSubscriptionDao(listOf(original))
        val vm = viewModelFor(dao)

        vm.editSubscription(original.copy(reminderDaysBefore = 30))

        val stored = dao.getSubscriptionById(8L)!!
        assertEquals("trigger must move to end − 30 days", dayAtHour(40 - 30, 12), wouldArmAlarm(stored))
    }

    @Test
    fun `editing the end date into the past disarms the alarm`() = runBlocking {
        val original = sub(id = 9L, daysOut = 40)
        val dao = StubSubscriptionDao(listOf(original))
        val vm = viewModelFor(dao)

        // Edit moves expiry to yesterday — the trigger is now in the past.
        vm.editSubscription(
            original.copy(
                contractEndDate = DateUtils.shiftDays(
                    DateUtils.startOfDay(System.currentTimeMillis()), -1
                )
            )
        )

        val stored = dao.getSubscriptionById(9L)!!
        assertNull("expired-after-edit sub must not arm an alarm", wouldArmAlarm(stored))
    }

    @Test
    fun `suspending a subscription after edit prevents re-arming`() = runBlocking {
        val original = sub(id = 10L, daysOut = 40)
        val dao = StubSubscriptionDao(listOf(original))
        val vm = viewModelFor(dao)

        vm.editSubscription(original.copy(status = SubscriptionStatus.SUSPENDED))

        val stored = dao.getSubscriptionById(10L)!!
        assertNull("SUSPENDED subs must never arm an alarm", wouldArmAlarm(stored))
    }
}