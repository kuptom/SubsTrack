package com.substrack.scheduler

import com.substrack.data.ContractDurationType
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionStatus
import com.substrack.data.daysUntilContractExpiry
import com.substrack.util.DateUtils
import com.substrack.workers.ProlongationCheckWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * Unit tests for the ProlongationCheckWorker reminder gate — the fallback
 * safety net behind the per-subscription alarm. The gate mirrors
 * NotificationActionReceiver's ACTION_SEND_NOTIFICATION handling exactly:
 *
 *  - INDEFINITE contracts and negative reminderDaysBefore never fire (0 is a
 *    valid lead time — the reminder fires ON the expiry day itself);
 *  - a dismissal suppresses today's reminder only when it extends past TODAY's
 *    reminder moment (startOfDay(now) + reminderTimeHour), not raw `now`;
 *  - already-notified-today suppression is calendar-day based (daysBetween == 0);
 *  - the reminder window boundary is inclusive: daysLeft == reminderDaysBefore
 *    fires, daysLeft == reminderDaysBefore + 1 does not;
 *  - the worker never fires before today's reminderTimeHour.
 *
 * shouldSendReminder is private and touches no instance state, so the worker is
 * instantiated without its Android constructor (sun.misc.Unsafe.allocateInstance)
 * and the method is invoked reflectively — the gate logic itself is exercised
 * verbatim, with no reimplementation.
 */
class WorkerGateTest {

    private val DAY_MS = 86_400_000L

    // ────────────────────────────────────────────────────────────
    // Reflection plumbing
    // ────────────────────────────────────────────────────────────

    private val worker: ProlongationCheckWorker by lazy {
        // sun.misc.Unsafe is referenced purely reflectively so the test compiles
        // against the Android unit-test classpath (no compile-time JDK-internal dep).
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val unsafeField = unsafeClass.getDeclaredField("theUnsafe")
        unsafeField.isAccessible = true
        val unsafe = unsafeField.get(null)!!
        val allocateInstance = unsafeClass.getMethod("allocateInstance", Class::class.java)
        allocateInstance.invoke(unsafe, ProlongationCheckWorker::class.java) as ProlongationCheckWorker
    }

    private fun gate(sub: Subscription, now: Long): Boolean {
        val method = ProlongationCheckWorker::class.java.getDeclaredMethod(
            "shouldSendReminder",
            Subscription::class.java,
            Long::class.javaPrimitiveType
        )
        method.isAccessible = true
        return method.invoke(worker, sub, now) as Boolean
    }

    // ────────────────────────────────────────────────────────────
    // Fixtures
    // ────────────────────────────────────────────────────────────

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
     * DAYS-type contract expiring exactly [daysLeft] whole days from today,
     * start-of-day aligned so daysUntilContractExpiry() == daysLeft regardless
     * of the wall-clock time the test runs at.
     */
    private fun subExpiringIn(
        daysLeft: Int,
        reminderDaysBefore: Int = 14,
        reminderTimeHour: Int = 12,
        remindersEnabled: Boolean = true,
        dismissedUntil: Long? = null,
        lastNotifiedDate: Long? = null,
        indefinite: Boolean = false
    ): Subscription {
        val today = DateUtils.startOfDay(System.currentTimeMillis())
        return Subscription(
            id = 1L,
            name = "worker-gate-test",
            status = SubscriptionStatus.ACTIVE,
            remindersEnabled = remindersEnabled,
            dismissedUntil = dismissedUntil,
            lastNotifiedDate = lastNotifiedDate,
            contractDurationType = if (indefinite) ContractDurationType.INDEFINITE else ContractDurationType.DAYS,
            // DAYS-type expiry is derived from startDate + contractDurationValue
            // days, so a negative value models an already-expired contract.
            contractDurationValue = daysLeft,
            contractEndDate = if (indefinite) null else DateUtils.shiftDays(today, daysLeft),
            reminderDaysBefore = reminderDaysBefore,
            reminderTimeHour = reminderTimeHour,
            startDate = today
        )
    }

    // ────────────────────────────────────────────────────────────
    // Reminder window boundary
    // ────────────────────────────────────────────────────────────

    @Test
    fun `fires exactly on the window boundary daysLeft equals reminderDaysBefore`() {
        val now = dayAtHour(0, 13) // after today's 12:00 reminder moment
        assertTrue(
            "daysLeft == reminderDaysBefore must fire",
            gate(subExpiringIn(daysLeft = 14, reminderDaysBefore = 14), now)
        )
        assertFalse(
            "daysLeft == reminderDaysBefore + 1 must not fire",
            gate(subExpiringIn(daysLeft = 15, reminderDaysBefore = 14), now)
        )
        assertTrue(
            "daysLeft == 0 (expiry day) must fire",
            gate(subExpiringIn(daysLeft = 0, reminderDaysBefore = 14), now)
        )
        assertFalse(
            "expired contracts must not fire",
            gate(subExpiringIn(daysLeft = -1, reminderDaysBefore = 14), now)
        )
    }

    @Test
    fun `INDEFINITE and negative reminderDaysBefore never fire and zero fires on the expiry day`() {
        val now = dayAtHour(0, 13)
        assertFalse(
            "INDEFINITE contracts never raise reminders",
            gate(subExpiringIn(daysLeft = 5, indefinite = true), now)
        )
        // 0-day semantics (finite-contract slider right edge): the reminder
        // fires ON the expiry day (daysLeft == 0), at/after reminderTimeHour —
        // the time-of-day gate above still applies. (Previously 0 never fired;
        // assertion inverted by the 0-day change.)
        assertTrue(
            "reminderDaysBefore == 0 must fire on the expiry day itself",
            gate(subExpiringIn(daysLeft = 0, reminderDaysBefore = 0), now)
        )
        assertFalse(
            "daysLeft 1 with reminderDaysBefore 0 is outside the window",
            gate(subExpiringIn(daysLeft = 1, reminderDaysBefore = 0), now)
        )
        assertFalse(
            "negative reminderDaysBefore must not fire",
            gate(subExpiringIn(daysLeft = 0, reminderDaysBefore = -3), now)
        )
    }

    // ────────────────────────────────────────────────────────────
    // Reminder time-of-day gate
    // ────────────────────────────────────────────────────────────

    @Test
    fun `does not fire before today's reminderTimeHour and fires at it exactly`() {
        val beforeMoment = dayAtHour(0, 11)
        assertFalse(
            "worker must not fire before today's reminderTimeHour",
            gate(subExpiringIn(daysLeft = 5, reminderTimeHour = 12), beforeMoment)
        )
        val atMoment = dayAtHour(0, 12)
        assertTrue(
            "worker must fire exactly at today's reminderTimeHour",
            gate(subExpiringIn(daysLeft = 5, reminderTimeHour = 12), atMoment)
        )
    }

    @Test
    fun `reminderTimeHour outside 0 to 23 is coerced`() {
        val now = dayAtHour(0, 23) + 30L * 60L * 1000L // 23:30
        assertTrue(
            "hour 25 coerced to 23 must fire at 23:30",
            gate(subExpiringIn(daysLeft = 5, reminderTimeHour = 25), now)
        )
        val beforeCoerced = dayAtHour(0, 22)
        assertFalse(
            "hour 25 coerced to 23 must not fire at 22:00",
            gate(subExpiringIn(daysLeft = 5, reminderTimeHour = 25), beforeCoerced)
        )
    }

    // ────────────────────────────────────────────────────────────
    // Dismissal semantics
    // ────────────────────────────────────────────────────────────

    @Test
    fun `dismissal suppresses only when it extends past today's reminder moment`() {
        val hour = 12
        val now = dayAtHour(0, 13) // after the 12:00 reminder moment

        // Dismissal set at 12:30 today — past today's reminder moment → suppressed.
        assertFalse(
            "dismissal past today's reminder moment must suppress",
            gate(subExpiringIn(daysLeft = 5, reminderTimeHour = hour, dismissedUntil = dayAtHour(0, 12) + 30L * 60L * 1000L), now)
        )
        // Dismissal set at 11:00 today — before the reminder moment → today's
        // reminder still fires (the snooze applies to tomorrow onwards).
        assertTrue(
            "dismissal before today's reminder moment must not suppress",
            gate(subExpiringIn(daysLeft = 5, reminderTimeHour = hour, dismissedUntil = dayAtHour(0, 11)), now)
        )
        // Dismissal exactly AT the reminder moment is the snooze-day case (snooze
        // re-arms the alarm at exactly dismissedUntil == reminderMoment) — the
        // reminder MUST fire (strict > comparison).
        assertTrue(
            "dismissal exactly at the reminder moment must NOT suppress (snooze day)",
            gate(subExpiringIn(daysLeft = 5, reminderTimeHour = hour, dismissedUntil = dayAtHour(0, hour)), now)
        )
        // Snoozed until tomorrow — suppresses today.
        assertFalse(
            "snooze until tomorrow must suppress today's reminder",
            gate(subExpiringIn(daysLeft = 5, reminderTimeHour = hour, dismissedUntil = dayAtHour(1, hour)), now)
        )
    }

    // ────────────────────────────────────────────────────────────
    // Notified-today suppression
    // ────────────────────────────────────────────────────────────

    @Test
    fun `already notified today suppresses, yesterday does not`() {
        val now = dayAtHour(0, 13)

        assertFalse(
            "notified earlier today must suppress a second reminder",
            gate(subExpiringIn(daysLeft = 5, lastNotifiedDate = dayAtHour(0, 9)), now)
        )
        assertTrue(
            "notified yesterday must not suppress today's reminder",
            gate(subExpiringIn(daysLeft = 5, lastNotifiedDate = dayAtHour(-1, 9)), now)
        )
    }

    // NOTE: remindersEnabled is NOT part of shouldSendReminder — it is filtered
    // upstream by SubscriptionViewModel.getActiveSubscriptionsForReminders()
    // (covered in NotificationResendFixTest), which feeds this gate.

    @Test
    fun `gate agrees with daysUntilContractExpiry on the boundary fixture`() {
        // Sanity: the fixture really produces daysLeft == contractDurationValue.
        val sub = subExpiringIn(daysLeft = 14, reminderDaysBefore = 14)
        assertEquals(14, sub.daysUntilContractExpiry())
    }
}