package com.substrack.data

import com.substrack.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the shared "reminder active" gate and the snoozed check
 * used by notification actions:
 *
 *  - [Subscription.isReminderActive] — reminders enabled (INDEFINITE excluded),
 *    contract not expired (daysLeft >= 0), and inside the reminder window
 *    (daysLeft <= reminderDaysBefore — the single source of truth for the
 *    reminder lead time; the legacy reminderType/customReminderDays columns no
 *    longer drive reminder behavior).
 *  - [Subscription.isSnoozed] — dismissedUntil set and strictly in the future.
 *
 * The receiver (NotificationActionReceiver) itself is a BroadcastReceiver and
 * cannot be exercised in a plain JVM unit test (it needs Android framework
 * Context, goAsync, NotificationHelper, the app graph). Its stale-action
 * decision is therefore tested here as the predicate composition it applies:
 *
 *     subscription != null && subscription.isActive
 *         && subscription.isReminderActive() && !subscription.isSnoozed()
 *
 * i.e. a gated action (SNOOZE / DISMISS_7D / DISMISS_30D / PROLONGATE) executes
 * only when all four hold; otherwise it is stale and ignored.
 */
class ReminderActiveGateTest {

    private val DAY_MS = 86_400_000L

    /** Today at local midnight. */
    private fun todayStart(): Long = DateUtils.startOfDay(System.currentTimeMillis())

    /**
     * DAYS-type contract expiring exactly [daysLeft] whole days from today
     * (start-of-day aligned, so daysUntilContractExpiry() == daysLeft).
     */
    private fun subExpiringIn(daysLeft: Int, reminderDaysBefore: Int = 14): Subscription {
        val today = todayStart()
        return Subscription(
            id = 1L,
            name = "gate-test",
            contractDurationType = ContractDurationType.DAYS,
            contractDurationValue = daysLeft.coerceAtLeast(0),
            startDate = today,
            reminderDaysBefore = reminderDaysBefore,
            remindersEnabled = true
        )
    }

    // ==================== isReminderActive ====================

    @Test
    fun `isReminderActive is true when reminders enabled and daysLeft within window`() {
        // TWO_WEEKS => reminderDays = 14; daysLeft = 5 is inside [0..14]
        val sub = subExpiringIn(daysLeft = 5)
        assertEquals(5, sub.daysUntilContractExpiry())
        assertTrue(sub.isReminderActive())
    }

    @Test
    fun `isReminderActive is false when reminders disabled`() {
        val sub = subExpiringIn(daysLeft = 5).copy(remindersEnabled = false)
        assertFalse(sub.isReminderActive())
    }

    @Test
    fun `isReminderActive is false for INDEFINITE contract even with reminders enabled`() {
        val sub = Subscription(
            id = 2L,
            name = "indefinite",
            contractDurationType = ContractDurationType.INDEFINITE,
            remindersEnabled = true
        )
        assertFalse("INDEFINITE contracts never have an active reminder", sub.isReminderActive())
    }

    @Test
    fun `isReminderActive is false when contract expired (daysLeft negative)`() {
        // Expired 3 days ago: startDate 5 days back, 2-day duration => end 3 days ago
        val today = todayStart()
        val sub = Subscription(
            id = 3L,
            contractDurationType = ContractDurationType.DAYS,
            contractDurationValue = 2,
            startDate = today - 5 * DAY_MS,
            reminderType = ReminderType.TWO_WEEKS,
            remindersEnabled = true
        )
        assertEquals(-3, sub.daysUntilContractExpiry())
        assertFalse(sub.isReminderActive())
    }

    @Test
    fun `isReminderActive is false when daysLeft exceeds reminderDays`() {
        // TWO_WEEKS => 14; daysLeft = 20 is outside the window
        val sub = subExpiringIn(daysLeft = 20)
        assertEquals(20, sub.daysUntilContractExpiry())
        assertFalse(sub.isReminderActive())
    }

    @Test
    fun `isReminderActive boundary daysLeft equals zero is true`() {
        val sub = subExpiringIn(daysLeft = 0)
        assertEquals(0, sub.daysUntilContractExpiry())
        assertTrue("expiry day itself is still active (FINAL phase)", sub.isReminderActive())
    }

    @Test
    fun `isReminderActive boundary daysLeft equals reminderDays is true`() {
        val sub = subExpiringIn(daysLeft = 14, reminderDaysBefore = 14)
        assertEquals(14, sub.daysUntilContractExpiry())
        assertTrue("daysLeft == reminderDays is inside the window", sub.isReminderActive())
    }

    @Test
    fun `isReminderActive boundary daysLeft equals reminderDays plus one is false`() {
        val sub = subExpiringIn(daysLeft = 15, reminderDaysBefore = 14)
        assertEquals(15, sub.daysUntilContractExpiry())
        assertFalse("daysLeft == reminderDays + 1 is outside the window", sub.isReminderActive())
    }

    @Test
    fun `isReminderActive respects reminderDaysBefore regardless of legacy reminderType`() {
        // reminderDaysBefore is the single source of truth: daysLeft 10 with a
        // 7-day lead time is outside the window, even though legacy columns exist.
        val sub = subExpiringIn(daysLeft = 10, reminderDaysBefore = 7)
        assertFalse("daysLeft 10 > reminderDaysBefore 7 must be inactive", sub.isReminderActive())

        val inside = subExpiringIn(daysLeft = 10, reminderDaysBefore = 10)
        assertTrue("daysLeft 10 == reminderDaysBefore 10 must be active", inside.isReminderActive())

        // A stale legacy reminderType must NOT resurrect an expired window.
        val stale = subExpiringIn(daysLeft = 20, reminderDaysBefore = 14)
            .copy(reminderType = ReminderType.SIXTY_DAYS)
        assertFalse("legacy reminderType must not drive the window", stale.isReminderActive())
    }

    // ==================== isSnoozed ====================

    @Test
    fun `isSnoozed is false when dismissedUntil is null`() {
        val sub = Subscription(id = 4L, dismissedUntil = null)
        assertFalse(sub.isSnoozed(nowMillis = System.currentTimeMillis()))
    }

    @Test
    fun `isSnoozed is false when dismissedUntil is in the past`() {
        val now = System.currentTimeMillis()
        val sub = Subscription(id = 5L, dismissedUntil = now - DAY_MS)
        assertFalse(sub.isSnoozed(nowMillis = now))
    }

    @Test
    fun `isSnoozed is false when dismissedUntil equals now (strict greater required)`() {
        val now = 1_700_000_000_000L
        val sub = Subscription(id = 6L, dismissedUntil = now)
        assertFalse("dismissedUntil == now must NOT count as snoozed", sub.isSnoozed(nowMillis = now))
    }

    @Test
    fun `isSnoozed is true when dismissedUntil is in the future`() {
        val now = 1_700_000_000_000L
        val sub = Subscription(id = 7L, dismissedUntil = now + DAY_MS)
        assertTrue(sub.isSnoozed(nowMillis = now))
    }

    // ==================== Receiver stale-action predicate composition ====================
    //
    // Mirrors NotificationActionReceiver's re-validation of gated actions
    // (SNOOZE / DISMISS_7D / DISMISS_30D / PROLONGATE):
    //     subscription != null && isActive && isReminderActive() && !isSnoozed()

    private fun receiverWouldExecute(sub: Subscription?, nowMillis: Long = System.currentTimeMillis()): Boolean {
        return sub != null &&
            sub.isActive &&
            sub.isReminderActive() &&
            !sub.isSnoozed(nowMillis)
    }

    @Test
    fun `receiver executes gated action for fresh active in-window subscription`() {
        val sub = subExpiringIn(daysLeft = 5)
        assertTrue(receiverWouldExecute(sub))
    }

    @Test
    fun `receiver ignores gated action when subscription missing`() {
        assertFalse(receiverWouldExecute(null))
    }

    @Test
    fun `receiver ignores gated action when subscription inactive`() {
        val sub = subExpiringIn(daysLeft = 5).copy(status = SubscriptionStatus.TERMINATED)
        assertFalse(receiverWouldExecute(sub))
    }

    @Test
    fun `receiver ignores gated action when reminders turned off after notification posted`() {
        val sub = subExpiringIn(daysLeft = 5).copy(remindersEnabled = false)
        assertFalse(receiverWouldExecute(sub))
    }

    @Test
    fun `receiver ignores gated action when contract expired after notification posted`() {
        val today = todayStart()
        val sub = Subscription(
            id = 8L,
            contractDurationType = ContractDurationType.DAYS,
            contractDurationValue = 1,
            startDate = today - 3 * DAY_MS, // expired 2 days ago
            reminderType = ReminderType.TWO_WEEKS
        )
        assertFalse(receiverWouldExecute(sub))
    }

    @Test
    fun `receiver ignores gated action when already snoozed`() {
        val now = System.currentTimeMillis()
        val sub = subExpiringIn(daysLeft = 5).copy(dismissedUntil = now + DAY_MS)
        assertFalse("stale action on an already-snoozed subscription must be ignored", receiverWouldExecute(sub, now))
    }

    @Test
    fun `receiver executes gated action when previous snooze already elapsed`() {
        val now = System.currentTimeMillis()
        val sub = subExpiringIn(daysLeft = 5).copy(dismissedUntil = now - DAY_MS)
        assertTrue("elapsed snooze is not stale — action must execute", receiverWouldExecute(sub, now))
    }
}