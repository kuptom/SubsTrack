package com.substrack.data

import com.substrack.util.DateUtils
import java.util.Calendar

/**
 * Pure, Android-free primitives shared by every reminder decision site:
 * [com.substrack.scheduler.ReminderScheduler] (arming), the
 * [com.substrack.receiver.NotificationActionReceiver] ACTION_SEND_NOTIFICATION
 * branch (fire), and [com.substrack.workers.ProlongationCheckWorker] (fallback).
 *
 * IMPORTANT — what is shared and what is NOT:
 *
 * The three sites deliberately apply DIFFERENT overall gates. The receiver is
 * robust to delayed alarms (Doze, reboot) and therefore does NOT enforce a
 * time-of-day gate, a reminderDaysBefore<=0 guard, or a periodic trigger-day
 * check; the worker DOES enforce those because it runs on its own 12h schedule;
 * the scheduler only computes the arming timestamp. Forcing one uniform
 * "shouldFire" predicate across all three would silently drop legitimate
 * delayed alarms, so the OVERALL gating stays per-site on purpose.
 *
 * What the three sites MUST agree on — and what lives here so it cannot drift —
 * is the subtle arithmetic:
 *  - [reminderMomentToday]: the DST-safe "today at reminderTimeHour" moment.
 *  - [isDismissedPastTodayReminder]: the STRICT `>` dismissal boundary (a
 *    snooze exactly at the reminder moment must NOT suppress).
 *  - [isNotifiedToday]: the calendar-day "already notified" check.
 *
 * Each site composes its own gate from these primitives; the primitives are the
 * single source of truth for the boundary conditions that are easy to get wrong.
 */
object ReminderGate {

    /**
     * The moment today's reminder should fire: local start-of-day of [now]
     * shifted to the subscription's reminder time
     * ([Subscription.reminderTimeOfDayMinutes] — hour + 30-minute-step
     * minutes, each component clamped safely). DST-safe via
     * [DateUtils.startOfDay] + Calendar component setting — never raw millis
     * arithmetic.
     *
     * Single definition shared by the scheduler's dismissal check, the
     * receiver's SEND gate, and the worker's time-of-day gate.
     */
    fun reminderMomentToday(subscription: Subscription, now: Long): Long {
        val totalMinutes = subscription.reminderTimeOfDayMinutes
        return Calendar.getInstance().apply {
            timeInMillis = DateUtils.startOfDay(now)
            set(Calendar.HOUR_OF_DAY, totalMinutes / 60)
            set(Calendar.MINUTE, totalMinutes % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    /**
     * True when a dismissal (snooze) suppresses TODAY's reminder: the dismissal
     * extends STRICTLY PAST today's reminder moment.
     *
     * A dismissal exactly AT the reminder moment is the snooze-day case — the
     * snooze re-arms the alarm at exactly that timestamp, so the reminder MUST
     * fire; only a dismissal extending past it suppresses. Hence strict `>`,
     * never `>=`. This single definition is what the three sites must agree on.
     */
    fun isDismissedPastTodayReminder(subscription: Subscription, now: Long): Boolean {
        val dismissedUntil = subscription.dismissedUntil ?: return false
        return dismissedUntil > reminderMomentToday(subscription, now)
    }

    /**
     * True when the subscription was already notified on the same calendar day
     * as [now]. Calendar-day granularity via [DateUtils.daysBetween] (DST-safe).
     *
     * Single definition shared by the receiver's SEND gate and the worker's
     * fallback gate.
     */
    fun isNotifiedToday(subscription: Subscription, now: Long): Boolean {
        val lastNotified = subscription.lastNotifiedDate ?: return false
        return DateUtils.daysBetween(lastNotified, now) == 0L
    }
}