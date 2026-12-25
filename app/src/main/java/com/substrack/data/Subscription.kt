package com.substrack.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Ignore
import androidx.room.PrimaryKey
import com.substrack.util.DateUtils

/**
 * Subscription entity for Room database.
 * Represents a single subscription entry.
 */
@Entity(tableName = "subscriptions")
data class Subscription(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "name")
    val name: String = "",
    @ColumnInfo(name = "payment_amount")
    val paymentAmount: Double = 0.0,
    // Lifecycle state (ACTIVE / SUSPENDED / TERMINATED), stored as the enum name
    @ColumnInfo(name = "status")
    val status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
    @ColumnInfo(name = "start_date")
    val startDate: Long = System.currentTimeMillis(),
    // Payment frequency (how often the user pays)
    @ColumnInfo(name = "payment_frequency")
    val paymentFrequency: PaymentFrequency = PaymentFrequency.MONTHLY,
    // Contract duration type (how long the contract lasts)
    @ColumnInfo(name = "contract_duration_type")
    val contractDurationType: ContractDurationType = ContractDurationType.MONTHS,
    // Contract duration value (number of days/months/years)
    @ColumnInfo(name = "contract_duration_value")
    val contractDurationValue: Int = 1,
    // Specific end date for SPECIFIC_DATE type
    @ColumnInfo(name = "contract_end_date")
    val contractEndDate: Long? = null,
    // Icon/emoji representing the service (from predefined list or custom)
    @ColumnInfo(name = "icon")
    val icon: String = "",
    // Currency for this subscription (CZK, EUR, USD, GBP, PLN, CHF)
    @ColumnInfo(name = "currency")
    val currency: String = "CZK",
    // Timestamp when the user last dismissed/snoozed the notification for this subscription
    @ColumnInfo(name = "dismissed_until")
    val dismissedUntil: Long? = null,
    // Timestamp of the last notification sent for this subscription
    @ColumnInfo(name = "last_notified_date")
    val lastNotifiedDate: Long? = null,
    // Whether reminders are enabled for this subscription
    @ColumnInfo(name = "reminders_enabled")
    val remindersEnabled: Boolean = true,
    // Reminder type preset (ONE_WEEK, TWO_WEEKS, etc.)
    @ColumnInfo(name = "reminder_type")
    val reminderType: ReminderType = ReminderType.TWO_WEEKS,
    // Custom reminder days (used when reminderType == CUSTOM)
    @ColumnInfo(name = "custom_reminder_days")
    val customReminderDays: Int? = null,
    /**
     * How many days before contract expiry the reminder fires — a single trigger
     * day. One reminder per subscription, on the trigger day at [reminderTimeHour].
     */
    @ColumnInfo(name = "reminder_days_before")
    val reminderDaysBefore: Int = 14,
    /**
     * Hour of day (0–23) at which the reminder notification is sent.
     * Default 12:00.
     */
    @ColumnInfo(name = "reminder_time_hour")
    val reminderTimeHour: Int = 12,
    /**
     * Minute component of the reminder time. Valid values are 0 or 30 (the
     * analog dial snaps to 30-minute steps); combined with [reminderTimeHour]
     * this forms the exact reminder moment. Default 0 keeps every pre-existing
     * row on whole hours.
     */
    @ColumnInfo(name = "reminder_time_minutes")
    val reminderTimeMinutes: Int = 0,
    /**
     * Periodic reminder interval magnitude for INDEFINITE contracts, expressed
     * in [reminderIntervalUnit] units (e.g. 3 MONTHS, 2 WEEKS, 1 YEARS).
     *
     * - null — no periodic reminder; legacy behavior unchanged.
     * - positive integer — the reminder fires every N [reminderIntervalUnit]
     *   periods, anchored on the next anniversary of [startDate], minus
     *   [reminderDaysBefore] days, at [reminderTimeHour].
     *
     * This column supersedes the deprecated [reminderIntervalMonths] alias;
     * all main logic (gate helpers, scheduler) reads it. The alias column is
     * kept persisted for UI/backward compatibility during the transition.
     */
    @ColumnInfo(name = "reminder_interval_value")
    val reminderIntervalValue: Int? = null,
    /**
     * Unit of [reminderIntervalValue]. Stored as the enum name (TEXT), same
     * mechanism as [status]/[paymentFrequency]/[reminderType]. Defaults to
     * MONTHS so pre-existing rows and backups behave like the old
     * months-based interval.
     */
    @ColumnInfo(name = "reminder_interval_unit")
    val reminderIntervalUnit: ReminderIntervalUnit = ReminderIntervalUnit.MONTHS,
    /**
     * DEPRECATED — superseded by [reminderIntervalValue] + [reminderIntervalUnit].
     *
     * Kept ONLY as a backward-compatibility alias (UI forms and the v20
     * migration still write/read it); main logic must not depend on it.
     * New code should use [reminderIntervalValue]/[reminderIntervalUnit].
     */
    @Deprecated(
        "Use reminderIntervalValue + reminderIntervalUnit instead.",
        ReplaceWith("reminderIntervalValue")
    )
    @ColumnInfo(name = "reminder_interval_months")
    val reminderIntervalMonths: Int? = null
) {
    /**
     * Convenience flag for legacy read sites (worker gate, scheduler, receiver,
     * dashboard, totals): true only for [SubscriptionStatus.ACTIVE].
     * SUSPENDED and TERMINATED subscriptions are excluded everywhere this is read.
     */
    @get:Ignore
    val isActive: Boolean get() = status == SubscriptionStatus.ACTIVE

    /**
     * Total minutes-of-day of the reminder time:
     * [reminderTimeHour] × 60 + [reminderTimeMinutes], each component clamped
     * safely (hour 0..23, minutes 0..59). Single source of truth for every
     * "that day at the reminder time" Calendar computation (scheduler, worker
     * gate, receiver snooze, UI preview) — callers split it back into
     * HOUR_OF_DAY = total / 60 and MINUTE = total % 60.
     */
    @get:Ignore
    val reminderTimeOfDayMinutes: Int
        get() = reminderTimeHour.coerceIn(0, 23) * 60 + reminderTimeMinutes.coerceIn(0, 59)
}

// ==================== Enums ====================

/**
 * Lifecycle state of a subscription.
 *
 * - [ACTIVE] — running, reminders and totals apply.
 * - [SUSPENDED] — time-interrupted ("pozastavený"), resumable; excluded from
 *   reminders and active totals.
 * - [TERMINATED] — permanently ended ("zrušený"), restorable; excluded from
 *   reminders and active totals.
 *
 * Hard delete ("smazaný") remains a row DELETE — it is not a state.
 */
enum class SubscriptionStatus {
    ACTIVE,
    SUSPENDED,
    TERMINATED
}

/**
 * How often the user makes a payment.
 */
enum class PaymentFrequency {
    DAILY,
    WEEKLY,
    MONTHLY,
    YEARLY
}

/**
 * Type of contract duration (how long the contract is valid).
 */
enum class ContractDurationType {
    DAYS,        // number of days from start
    MONTHS,      // number of months from start
    YEARS,       // number of years from start
    SPECIFIC_DATE, // ends at a specific date
    INDEFINITE   // no fixed end date, no prolongation reminder
}

/**
 * Time unit of a periodic reminder interval ([Subscription.reminderIntervalValue]).
 *
 * Calendar mapping (chosen for DST-safe, whole-period Calendar arithmetic):
 *  - DAYS   → [java.util.Calendar.DAY_OF_MONTH] += value
 *  - WEEKS  → [java.util.Calendar.DAY_OF_MONTH] += value × 7 (day-based, avoids
 *             the WEEK_OF_MONTH field quirks)
 *  - MONTHS → [java.util.Calendar.MONTH] += value
 *  - YEARS  → [java.util.Calendar.YEAR] += value
 *
 * Persisted as the enum name (TEXT), same as the other subscription enums.
 */
enum class ReminderIntervalUnit {
    DAYS,
    WEEKS,
    MONTHS,
    YEARS;

    /**
     * Advance [calendar] by [value] periods of this unit. WEEKS is expressed
     * as value × 7 days so all units go through plain Calendar.add — no
     * WEEK_OF_MONTH handling, DST-safe on the day-based units.
     */
    fun addTo(calendar: java.util.Calendar, value: Int) {
        when (this) {
            DAYS -> calendar.add(java.util.Calendar.DAY_OF_MONTH, value)
            WEEKS -> calendar.add(java.util.Calendar.DAY_OF_MONTH, value * 7)
            MONTHS -> calendar.add(java.util.Calendar.MONTH, value)
            YEARS -> calendar.add(java.util.Calendar.YEAR, value)
        }
    }
}

/**
 * Actions user can take from a notification.
 */
enum class NotificationAction {
    NONE,       // Just viewed
    SNOOZE,     // Snoozed
    PROLONGATE, // Prolongated the service
    TERMINATE,  // Terminated the service
    REACTIVATE, // Legacy — old rows may contain REACTIVATE; new restore path records RESTORE
    RESTORE,    // Restored from the terminate-confirmation undo notification
    DISMISS     // Temporarily dismissed
}

// ==================== Date Calculations ====================

/**
 * Calculate annual cost for this subscription, accounting for contract duration.
 * Annual cost = real monthly cost over the contract period scaled to a full year (12 months).
 */
fun Subscription.getAnnualCost(): Double {
    val months = getContractDurationMonths()
    if (months == Int.MAX_VALUE) return getRealMonthlyCost() * 12.0 // indefinite: 12 months of cost per year
    return getRealMonthlyCost() * (12.0 / months.coerceAtLeast(1))
}

/**
 * Calculate the contract duration in months based on contract duration type.
 */
fun Subscription.getContractDurationMonths(): Int {
    return when (contractDurationType) {
        ContractDurationType.DAYS -> (contractDurationValue / 30).coerceAtLeast(1)
        ContractDurationType.MONTHS -> contractDurationValue.coerceAtLeast(1)
        ContractDurationType.YEARS -> (contractDurationValue * 12).coerceAtLeast(1)
        ContractDurationType.SPECIFIC_DATE -> {
            // Calendar-day diff (normalized to start-of-day, DST-safe) instead of raw
            // millisecond arithmetic against a possibly non-normalized startDate.
            val diffDays = DateUtils.daysBetween(startDate, contractEndDate ?: startDate)
            if (diffDays <= 0) return 1
            (diffDays / 30.0).toInt().coerceAtLeast(1)
        }
        ContractDurationType.INDEFINITE -> Int.MAX_VALUE
    }
}

/**
 * Calculate the real monthly cost, accounting for payment frequency.
 */
fun Subscription.getRealMonthlyCost(): Double {
    return when (paymentFrequency) {
        PaymentFrequency.DAILY -> paymentAmount * 30.0
        PaymentFrequency.WEEKLY -> paymentAmount * 4.33
        PaymentFrequency.MONTHLY -> paymentAmount
        PaymentFrequency.YEARLY -> paymentAmount / 12.0
    }
}

/**
 * Calculate the total cost for the entire contract period.
 */
fun Subscription.getContractTotalCost(): Double {
    val months = getContractDurationMonths()
    // Sanity check: cap at reasonable value to prevent overflow
    if (months > 1000) return paymentAmount * 12.0 // fallback to 1 year cost
    return getRealMonthlyCost() * months
}

/**
 * Calculate the annualized cost (cost converted to 12 months).
 * For indefinite contracts, returns the real monthly cost scaled to 12 months.
 */
fun Subscription.getAnnualizedCost(): Double {
    val months = getContractDurationMonths()
    if (months == Int.MAX_VALUE) return getAnnualCost()
    return getContractTotalCost() * (12.0 / months)
}

/**
 * The single reminder trigger day for the new single-trigger reminder system:
 * start-of-day of the contract expiry minus [reminderDaysBefore] days.
 * Returns null for INDEFINITE contracts (no expiry, no reminder).
 *
 * DST-safe: uses [DateUtils.shiftDays] (Calendar arithmetic on the normalized
 * start-of-day), never raw millisecond math.
 */
fun Subscription.getReminderTriggerDayMillis(): Long? {
    if (contractDurationType == ContractDurationType.INDEFINITE) return null
    val expiryDay = DateUtils.startOfDay(getContractExpirationDate())
    return DateUtils.shiftDays(expiryDay, -reminderDaysBefore)
}

/**
 * Calculate when the contract expires based on contract duration type.
 */
fun Subscription.getContractExpirationDate(): Long {
    return DateUtils.contractParamsToEndDate(
        startDate,
        contractDurationType,
        contractDurationValue,
        contractEndDate
    )
}

/**
 * Calculate how many payments occur within one contract period.
 */
fun Subscription.calculatePaymentsInContract(): Int {
    val contractMonths = getContractDurationMonths()
    if (contractMonths == Int.MAX_VALUE) return Int.MAX_VALUE
    return when (paymentFrequency) {
        PaymentFrequency.DAILY -> (contractMonths * 30).coerceAtLeast(1)
        PaymentFrequency.WEEKLY -> (contractMonths * 4.33).toInt().coerceAtLeast(1)
        PaymentFrequency.MONTHLY -> contractMonths
        PaymentFrequency.YEARLY -> (contractMonths / 12).coerceAtLeast(1)
    }
}

/**
 * Calculate the next payment date.
 */
fun Subscription.getNextPaymentDate(): Long {
    val expiration = getContractExpirationDate()
    val paymentsInContract = calculatePaymentsInContract()
    if (paymentsInContract <= 1) return expiration

    val cal = java.util.Calendar.getInstance().apply { timeInMillis = startDate }
    when (paymentFrequency) {
        PaymentFrequency.DAILY -> cal.add(java.util.Calendar.DAY_OF_MONTH, 1)
        PaymentFrequency.WEEKLY -> cal.add(java.util.Calendar.DAY_OF_MONTH, 7)
        PaymentFrequency.MONTHLY -> cal.add(java.util.Calendar.MONTH, 1)
        PaymentFrequency.YEARLY -> cal.add(java.util.Calendar.YEAR, 1)
    }
    return cal.timeInMillis
}

/**
 * Calculate days until next payment.
 */
fun Subscription.daysUntilNextPayment(): Int {
    val now = System.currentTimeMillis()
    val nextPayment = getNextPaymentDate()
    val diffMs = nextPayment - now
    return (diffMs / 86_400_000).toInt()
}

/**
 * Calculate days until contract expires.
 */
fun Subscription.daysUntilContractExpiry(): Int {
    if (contractDurationType == ContractDurationType.INDEFINITE) return -1
    return DateUtils.daysUntil(getContractExpirationDate())
}

/**
 * Check if the subscription is within the cancellation window.
 */
fun Subscription.isWithinCancellationWindow(): Boolean {
    if (contractDurationType == ContractDurationType.INDEFINITE) return false
    if (!isRemindersEnabled()) return false
    val daysLeft = daysUntilContractExpiry()
    return daysLeft >= 0 && daysLeft <= 30
}

/**
 * Get human-readable next payment date.
 */
fun Subscription.formatNextPaymentDate(): String {
    val nextPayment = getNextPaymentDate()
    // Locale-aware short date (e.g. "12/31/27" en-US, "31. 12. 2027" cs) —
    // never a hardcoded dd.MM.yyyy pattern.
    val dateFormat = java.text.DateFormat.getDateInstance(
        java.text.DateFormat.SHORT, java.util.Locale.getDefault()
    )
    return dateFormat.format(java.util.Date(nextPayment))
}

/**
 * Get human-readable contract expiration date.
 */
fun Subscription.formatContractExpiryDate(): String {
    val expiry = getContractExpirationDate()
    // Locale-aware short date — consistent with formatNextPaymentDate.
    val dateFormat = java.text.DateFormat.getDateInstance(
        java.text.DateFormat.SHORT, java.util.Locale.getDefault()
    )
    return dateFormat.format(java.util.Date(expiry))
}

// ==================== Notification Tracking ====================

/**
 * Prolong (extend) the contract by exactly ONE FULL CONTRACT PERIOD.
 * Adds the contract's own duration regardless of its unit:
 *  - DAYS(n)        -> +n days (contractDurationValue doubles)
 *  - MONTHS(n)      -> +n months (contractDurationValue doubles)
 *  - YEARS(n)       -> +n years (contractDurationValue doubles)
 *  - SPECIFIC_DATE  -> end date shifted by the contract's length in days
 *                      (periodDays = daysBetween(startDate, expiry)). The
 *                      shift is a no-op only when periodDays <= 0, i.e. the
 *                      contract end is not after its start. Note: an
 *                      already-expired contract (end in the past but after
 *                      start) still has periodDays > 0 and IS shifted.
 *  - INDEFINITE     -> no change (no end date)
 * Also clears dismissal and the last-notified marker so a fresh reminder cycle
 * starts.
 *
 * DST-safe: all date math goes through [DateUtils] (startOfDay/shiftDays/
 * daysBetween) — never raw millisecond arithmetic. The resulting end date is
 * start-of-day normalized and round-trips through
 * [DateUtils.contractParamsToEndDate].
 */
fun Subscription.prolongedByContractPeriod(): Subscription {
    if (contractDurationType == ContractDurationType.INDEFINITE) return this
    val updated = when (contractDurationType) {
        // One full period = the contract's own length, so the value doubles.
        // The end date is derived from startDate by contractParamsToEndDate.
        ContractDurationType.DAYS ->
            copy(contractDurationValue = contractDurationValue + contractDurationValue)
        ContractDurationType.MONTHS ->
            copy(contractDurationValue = contractDurationValue + contractDurationValue)
        ContractDurationType.YEARS ->
            copy(contractDurationValue = contractDurationValue + contractDurationValue)
        ContractDurationType.SPECIFIC_DATE -> {
            // Shift from the normalized contract end date (falls back to
            // startDate when null).
            val currentEnd = DateUtils.startOfDay(contractEndDate ?: getContractExpirationDate())
            val periodDays = DateUtils.daysBetween(startDate, currentEnd).toInt()
            // No-op only when the end is not after the start (zero/negative span).
            if (periodDays <= 0) return this
            // shiftDays is Calendar arithmetic on a start-of-day base, so the
            // result stays normalized and round-trips through
            // DateUtils.contractParamsToEndDate.
            copy(contractEndDate = DateUtils.startOfDay(DateUtils.shiftDays(currentEnd, periodDays)))
        }
        ContractDurationType.INDEFINITE -> this
    }
    return updated.copy(lastNotifiedDate = null, dismissedUntil = null)
}

/**
 * Mark the subscription as notified — set lastNotifiedDate and clear
 * any stale dismissal (dismissedUntil) so it does not linger.
 */
fun Subscription.markAsNotified(): Subscription {
    val now = System.currentTimeMillis()
    return copy(
        lastNotifiedDate = now,
        dismissedUntil = null
    )
}

/**
 * Clear dismissal — re-enable notifications by removing the dismiss timestamp.
 */
fun Subscription.clearDismissal(): Subscription {
    return copy(dismissedUntil = null)
}

/**
 * Clamp a dismissal/snooze timestamp so it never extends past the contract expiry
 * (start of the contract's last day — [DateUtils.startOfDay] of the expiry date).
 *
 * Without this clamp, a long dismissal on a subscription expiring sooner would
 * keep the reminder suppressed past expiry (the worker filters daysLeft < 0) and
 * leave the snooze alarm armed at dismissedUntil + buffer, waking the app for an
 * already-expired subscription.
 *
 * INDEFINITE contracts have no expiry and never raise reminders
 * ([isRemindersEnabled] is false for them), so their dismissal timestamps are
 * returned unchanged — there is no expiry to clamp to and nothing to swallow.
 */
fun Subscription.clampDismissalUntil(untilMillis: Long): Long {
    if (contractDurationType == ContractDurationType.INDEFINITE) return untilMillis
    return untilMillis.coerceAtMost(DateUtils.startOfDay(getContractExpirationDate()))
}

/**
 * Dismiss notifications until a specific date, clamped to the contract expiry
 * (see [clampDismissalUntil]); a timestamp that is already in the past clears
 * the dismissal instead.
 */
fun Subscription.dismissUntil(dateMillis: Long): Subscription {
    if (dateMillis <= System.currentTimeMillis()) return copy(dismissedUntil = null)
    return copy(dismissedUntil = clampDismissalUntil(dateMillis))
}

// ==================== ReminderConfig Extensions ====================

/**
 * Get the reminder config for a subscription.
 */
fun Subscription.getReminderConfig(): ReminderConfig {
    return ReminderConfig(enabled = remindersEnabled)
}

/**
 * Check if reminders are enabled for this subscription.
 */
fun Subscription.isRemindersEnabled(): Boolean {
    return remindersEnabled && contractDurationType != ContractDurationType.INDEFINITE
}

/**
 * True when this subscription uses the PERIODIC reminder model: an INDEFINITE
 * contract with a positive [Subscription.reminderIntervalValue] and reminders
 * enabled. The interval unit is [Subscription.reminderIntervalUnit].
 *
 * This is the gate the scheduler/workers use to route a subscription onto the
 * periodic path instead of the legacy single-trigger path. It deliberately does
 * NOT reuse [isRemindersEnabled] (which excludes INDEFINITE contracts): a
 * periodic reminder has no contract expiry to count down to, it re-arms on the
 * next anniversary of [startDate].
 *
 * INDEFINITE contracts with a null/non-positive interval keep the legacy
 * behavior (no reminders at all) — [isRemindersEnabled] stays false for them.
 */
fun Subscription.hasPeriodicReminders(): Boolean {
    return remindersEnabled &&
        contractDurationType == ContractDurationType.INDEFINITE &&
        (reminderIntervalValue ?: 0) > 0
}

/**
 * The trigger DAY for the periodic reminder model (INDEFINITE contracts with a
 * positive [Subscription.reminderIntervalValue] in [Subscription.reminderIntervalUnit]
 * units): the next anniversary of [startDate] (start-of-day, advanced by whole
 * calendar periods via Calendar.add until the trigger day falls on today or
 * later) minus [reminderDaysBefore] days.
 *
 * Returns null when the subscription is not on the periodic path (see
 * [hasPeriodicReminders]). The reminder TIME ([reminderTimeHour]) and the
 * past-trigger/dismissal checks are applied by the caller
 * (ReminderScheduler.getReminderTriggerMillis) — this function only resolves
 * the day.
 *
 * DST-safe: [DateUtils.startOfDay] normalizes both the anchor and the result,
 * and all shifts go through [ReminderIntervalUnit.addTo] (Calendar arithmetic)
 * — never raw millisecond math. Each loop iteration advances by at least one
 * day (the interval value is positive), so the loop always terminates.
 */
fun Subscription.getPeriodicReminderTriggerDayMillis(): Long? {
    if (!hasPeriodicReminders()) return null
    val value = reminderIntervalValue ?: return null
    val unit = reminderIntervalUnit
    val today = DateUtils.startOfDay(System.currentTimeMillis())
    val cal = java.util.Calendar.getInstance().apply {
        timeInMillis = DateUtils.startOfDay(startDate)
    }
    var anniversary = cal.timeInMillis
    // Advance whole calendar periods (day/week/month/year depending on the
    // unit) until the trigger day (anniversary minus reminderDaysBefore) is
    // today or later. Calendar.add handles month-length and DST differences
    // correctly.
    while (DateUtils.shiftDays(anniversary, -reminderDaysBefore) < today) {
        unit.addTo(cal, value)
        anniversary = cal.timeInMillis
    }
    return DateUtils.shiftDays(anniversary, -reminderDaysBefore)
}

/**
 * Single shared "reminder active" gate — the one place that decides whether
 * snooze/prolong/dismiss actions are meaningful for this subscription.
 *
 * Two branches, mirroring the two reminder models:
 *
 *  - PERIODIC model ([hasPeriodicReminders]: INDEFINITE contract with a positive
 *    [Subscription.reminderIntervalValue]): always active. The trigger day returned by
 *    [getPeriodicReminderTriggerDayMillis] is re-armed to today-or-later (the
 *    scheduler advances whole intervals until the trigger falls on today or
 *    later), so a periodic subscription is never "expired" and snooze/cancel
 *    actions are always meaningful. Time-of-day and dismissal checks are
 *    applied by the scheduler/worker at fire time.
 *
 *  - LEGACY single-trigger model: reminders enabled ([isRemindersEnabled],
 *    which excludes INDEFINITE contracts), the contract has not expired
 *    (daysLeft >= 0), and the contract is inside its reminder window
 *    (daysLeft <= reminderDaysBefore). [reminderDaysBefore] is the SINGLE
 *    source of truth for the reminder lead time. The legacy
 *    reminderType/customReminderDays columns are kept for backward
 *    compatibility/migration only and must not drive reminder behavior.
 *
 * Used by the actions sheet (SubscriptionActionsSheet) and by the notification
 * code (NotificationHelper button set, NotificationActionReceiver re-validation)
 * so the semantics cannot drift between UI and notifications.
 */
fun Subscription.isReminderActive(): Boolean {
    if (hasPeriodicReminders()) {
        // Periodic model: the trigger day is re-armed to today-or-later by
        // getPeriodicReminderTriggerDayMillis(), so this gate is always true —
        // a periodic subscription has no expiry and snooze/cancel are always
        // meaningful. The scheduler/worker apply the fire-time and dismissal
        // checks; the gate exists to keep the two reminder models symmetric.
        return true
    }
    if (!isRemindersEnabled()) return false
    val daysLeft = daysUntilContractExpiry()
    if (daysLeft < 0) return false
    return daysLeft <= reminderDaysBefore
}

/**
 * True when a snooze/dismissal is currently applied — i.e. [dismissedUntil] is
 * set and still in the future. Used to detect stale notification actions that
 * were posted before a snooze took effect.
 */
fun Subscription.isSnoozed(nowMillis: Long = System.currentTimeMillis()): Boolean {
    val dismissedUntil = dismissedUntil ?: return false
    return dismissedUntil > nowMillis
}


