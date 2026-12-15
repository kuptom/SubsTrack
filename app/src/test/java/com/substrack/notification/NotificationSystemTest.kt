package com.substrack.notification

import com.substrack.data.ContractDurationType
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionStatus
import com.substrack.scheduler.ReminderScheduler
import com.substrack.util.DateUtils
import com.substrack.util.NotificationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * Unit tests for the notification system:
 *  1) ReminderScheduler.getReminderTriggerMillis — the single-trigger model:
 *     start-of-day(expiry) − reminderDaysBefore days + reminderTimeHour, with
 *     null for INDEFINITE / disabled / non-positive lead time / past trigger /
 *     dismissal covering today's reminder moment.
 *  2) NotificationHelper.undoNotificationId — undo id is stable, >= 200_000_000, no collisions.
 *
 * No Robolectric — plain JVM tests (android.jar stubs).
 */
class NotificationSystemTest {

    private val DAY_MS = 86_400_000L
    private val HOUR_MS = 3_600_000L

    // ────────────────────────────────────────────────────────────
    //  Test 1: getReminderTriggerMillis
    // ────────────────────────────────────────────────────────────

    /** SPECIFIC_DATE subscription ending [endDate]; contract started 90 days earlier. */
    private fun sub(
        endDate: Long,
        reminderDaysBefore: Int = 14,
        reminderTimeHour: Int = 12,
        remindersEnabled: Boolean = true,
        dismissedUntil: Long? = null,
        indefinite: Boolean = false
    ): Subscription {
        return Subscription(
            name = "Notification System Test",
            status = SubscriptionStatus.ACTIVE,
            remindersEnabled = remindersEnabled,
            dismissedUntil = dismissedUntil,
            contractDurationType = if (indefinite) ContractDurationType.INDEFINITE else ContractDurationType.SPECIFIC_DATE,
            contractEndDate = if (indefinite) null else endDate,
            reminderDaysBefore = reminderDaysBefore,
            reminderTimeHour = reminderTimeHour,
            startDate = endDate - 90L * DAY_MS
        )
    }

    /** Local [hour]:00 on the calendar day containing [dayMillis] (no coercion). */
    private fun atHour(dayMillis: Long, hour: Int): Long {
        return Calendar.getInstance().apply {
            timeInMillis = DateUtils.startOfDay(dayMillis)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private val farFutureEnd: Long
        get() = System.currentTimeMillis() + 40L * DAY_MS

    @Test
    fun `trigger is expiry minus reminderDaysBefore days at reminderTimeHour`() {
        val combos = listOf(
            Triple(14, 12, 40L), // default single-trigger preset
            Triple(7, 9, 40L),
            Triple(30, 0, 40L),
            Triple(1, 23, 40L),
            Triple(60, 8, 100L)
        )
        for ((daysBefore, hour, daysOut) in combos) {
            val endDate = System.currentTimeMillis() + daysOut * DAY_MS
            val s = sub(endDate, reminderDaysBefore = daysBefore, reminderTimeHour = hour)
            val expected = atHour(DateUtils.shiftDays(DateUtils.startOfDay(endDate), -daysBefore), hour)
            assertEquals(
                "daysBefore=$daysBefore hour=$hour",
                expected,
                ReminderScheduler.getReminderTriggerMillis(s)
            )
        }
    }

    @Test
    fun `trigger day is computed from the normalized start-of-day expiry`() {
        // endDate carries an arbitrary time-of-day; the trigger must be anchored to
        // start-of-day(expiry) shifted by whole calendar days, not raw millis math.
        val endDate = System.currentTimeMillis() + 40L * DAY_MS + 17L * HOUR_MS
        val s = sub(endDate, reminderDaysBefore = 14, reminderTimeHour = 12)
        val expected = atHour(DateUtils.shiftDays(DateUtils.startOfDay(endDate), -14), 12)
        assertEquals(expected, ReminderScheduler.getReminderTriggerMillis(s))
    }

    @Test
    fun `INDEFINITE contract returns null`() {
        val s = sub(farFutureEnd, indefinite = true)
        assertNull(ReminderScheduler.getReminderTriggerMillis(s))
    }

    @Test
    fun `disabled reminders return null`() {
        val s = sub(farFutureEnd, remindersEnabled = false)
        assertNull(ReminderScheduler.getReminderTriggerMillis(s))
    }

    @Test
    fun `non-positive reminderDaysBefore returns null`() {
        assertNull(ReminderScheduler.getReminderTriggerMillis(sub(farFutureEnd, reminderDaysBefore = 0)))
        assertNull(ReminderScheduler.getReminderTriggerMillis(sub(farFutureEnd, reminderDaysBefore = -5)))
    }

    @Test
    fun `trigger in the past returns null`() {
        // Expiry yesterday with a 14-day lead time: trigger day is 15 days ago.
        val yesterday = DateUtils.startOfDay(System.currentTimeMillis()) - DAY_MS
        assertNull(ReminderScheduler.getReminderTriggerMillis(sub(yesterday, reminderDaysBefore = 14)))
        // Expiry today at hour 0: trigger is today midnight — always elapsed.
        val today = DateUtils.startOfDay(System.currentTimeMillis())
        assertNull(ReminderScheduler.getReminderTriggerMillis(sub(today, reminderDaysBefore = 1, reminderTimeHour = 0)))
    }

    @Test
    fun `dismissal extending past today's reminder time returns null`() {
        val hour = 12
        // Snoozed until tomorrow — extends past today's 12:00 reminder moment.
        val snoozedTomorrow = atHour(DateUtils.shiftDays(System.currentTimeMillis(), 1), hour)
        assertNull(ReminderScheduler.getReminderTriggerMillis(sub(farFutureEnd, reminderTimeHour = hour, dismissedUntil = snoozedTomorrow)))
    }

    @Test
    fun `dismissal exactly at today's reminder time does not suppress (snooze day)`() {
        val hour = 12
        // Dismissal exactly AT today's reminder moment is the snooze-day case:
        // snooze re-arms the alarm at exactly dismissedUntil == reminderMoment,
        // so the reminder MUST fire (strict > comparison).
        val exactlyAtReminder = atHour(System.currentTimeMillis(), hour)
        val trigger = ReminderScheduler.getReminderTriggerMillis(
            sub(farFutureEnd, reminderTimeHour = hour, dismissedUntil = exactlyAtReminder)
        )
        assertEquals(atHour(DateUtils.shiftDays(farFutureEnd, -14), hour), trigger)
    }

    @Test
    fun `dismissal before today's reminder time does not suppress the trigger`() {
        val hour = 12
        // Dismissal set earlier today (before 12:00) must not swallow today's reminder.
        val beforeReminder = atHour(System.currentTimeMillis(), hour - 1) + 59L * 60L * 1000L
        val trigger = ReminderScheduler.getReminderTriggerMillis(
            sub(farFutureEnd, reminderTimeHour = hour, dismissedUntil = beforeReminder)
        )
        assertEquals(atHour(DateUtils.shiftDays(farFutureEnd, -14), hour), trigger)
    }

    @Test
    fun `reminderTimeHour outside 0 to 23 is coerced`() {
        val endDate = farFutureEnd
        val triggerDay = DateUtils.shiftDays(DateUtils.startOfDay(endDate), -14)
        assertEquals(
            "hour 25 must be coerced to 23",
            atHour(triggerDay, 23),
            ReminderScheduler.getReminderTriggerMillis(sub(endDate, reminderTimeHour = 25))
        )
        assertEquals(
            "hour -1 must be coerced to 0",
            atHour(triggerDay, 0),
            ReminderScheduler.getReminderTriggerMillis(sub(endDate, reminderTimeHour = -1))
        )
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
}