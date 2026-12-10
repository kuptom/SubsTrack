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
    val customReminderDays: Int? = null
) {
    /**
     * Convenience flag for legacy read sites (worker gate, scheduler, receiver,
     * dashboard, totals): true only for [SubscriptionStatus.ACTIVE].
     * SUSPENDED and TERMINATED subscriptions are excluded everywhere this is read.
     */
    @get:Ignore
    val isActive: Boolean get() = status == SubscriptionStatus.ACTIVE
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
 * Notification phases for multi-stage reminders (used for history tracking).
 */
enum class ReminderPhase {
    WARN_30,    // First warning (30+ days)
    WARN_14,    // Second warning (14-29 days)
    URGENT,     // Urgent (7-13 days)
    CRITICAL,   // Critical (3-6 days)
    FINAL;      // Final (0-2 days)

    fun daysThreshold(): Int = when(this) {
        WARN_30 -> 30
        WARN_14 -> 14
        URGENT -> 7
        CRITICAL -> 3
        FINAL -> 0
    }

    /**
     * Days before expiry at which this phase's reminder trigger should fire,
     * derived from the SAME boundaries as [phaseForLeadTime] (requires leadDays > 0).
     *
     * Derivation — the trigger fires on the FIRST day (smallest daysLeft) on which
     * [phaseForLeadTime] maps to this phase:
     *  - WARN_30:  daysLeft >= leadDays   -> offset = leadDays
     *  - WARN_14:  fraction >= 0.5        -> offset = ceil(leadDays * 1/2)
     *  - URGENT:   fraction >= 0.25       -> offset = ceil(leadDays * 1/4)
     *  - CRITICAL: fraction >= 1/6        -> offset = ceil(leadDays / 6)
     *  - FINAL:    fraction < 1/6         -> offset = 0 (start-of-day of expiry day)
     *
     * Ceilings use exact integer arithmetic: ceil(n/d) = (n + d - 1) / d.
     * If the boundaries in [phaseForLeadTime] change, this function MUST be updated
     * in lockstep — ReminderPhaseLeadTimeTest asserts the invariant
     * phaseForLeadTime(leadDays, leadTimeOffsetDays(leadDays)) == this phase.
     *
     * Note: for very short lead times (e.g. leadDays = 7) the CRITICAL window
     * [leadDays/6, leadDays/4) may contain no integer day, making CRITICAL
     * unreachable from [phaseForLeadTime]; the offset then coincides with the
     * first reachable phase (URGENT).
     */
    fun leadTimeOffsetDays(leadDays: Int): Int {
        if (leadDays <= 0) return 0
        return when (this) {
            WARN_30 -> leadDays
            WARN_14 -> (leadDays + 1) / 2    // ceil(leadDays * 1/2)
            URGENT -> (leadDays + 3) / 4     // ceil(leadDays * 1/4)
            CRITICAL -> (leadDays + 5) / 6   // ceil(leadDays / 6)
            FINAL -> 0
        }
    }

    companion object {
        /**
         * reminderType-aware phase mapping.
         *
         * Maps [daysLeft] to a reminder phase relative to the subscription's
         * configured lead time ([leadDays], i.e. reminderType.getReminderDays):
         * - leadDays <= 0 (e.g. CUSTOM without customReminderDays set): falls back
         *   to the legacy fixed thresholds via [fromDaysLeft].
         * - daysLeft >= leadDays: [WARN_30] — the single "first reminder at lead time" phase.
         * - Otherwise the phase is chosen by the fraction of lead time elapsed:
         *   fraction = daysLeft / leadDays
         *   fraction >= 0.5  -> [WARN_14]
         *   fraction >= 0.25 -> [URGENT]
         *   fraction >= 1/6  -> [CRITICAL]
         *   else             -> [FINAL]
         *
         * Returns null when [daysLeft] is negative (subscription already expired).
         */
        fun phaseForLeadTime(leadDays: Int, daysLeft: Int): ReminderPhase? {
            if (daysLeft < 0) return null
            if (leadDays <= 0) return fromDaysLeft(daysLeft)
            if (daysLeft >= leadDays) return WARN_30
            val fraction = daysLeft.toDouble() / leadDays
            return when {
                fraction >= 0.5 -> WARN_14
                fraction >= 0.25 -> URGENT
                fraction >= 1.0 / 6.0 -> CRITICAL
                else -> FINAL
            }
        }

        fun fromDaysLeft(daysLeft: Int): ReminderPhase? {
            return when {
                daysLeft >= 30 -> WARN_30
                daysLeft >= 14 -> WARN_14
                daysLeft >= 7  -> URGENT
                daysLeft >= 3  -> CRITICAL
                daysLeft >= 0  -> FINAL
                else -> null
            }
        }

        fun getNextPhase(current: ReminderPhase?): ReminderPhase? {
            return when(current) {
                null, WARN_30 -> WARN_14
                WARN_14 -> URGENT
                URGENT -> CRITICAL
                CRITICAL -> FINAL
                FINAL -> null
            }
        }

        fun getLabel(context: android.content.Context, phase: ReminderPhase): String = when(phase) {
            WARN_30 -> context.getString(com.substrack.R.string.phase_warn_30)
            WARN_14 -> context.getString(com.substrack.R.string.phase_warn_14)
            URGENT -> context.getString(com.substrack.R.string.phase_urgent)
            CRITICAL -> context.getString(com.substrack.R.string.phase_critical)
            FINAL -> context.getString(com.substrack.R.string.phase_final)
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
    val dateFormat = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault())
    return dateFormat.format(java.util.Date(nextPayment))
}

/**
 * Get human-readable contract expiration date.
 */
fun Subscription.formatContractExpiryDate(): String {
    val expiry = getContractExpirationDate()
    val dateFormat = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault())
    return dateFormat.format(java.util.Date(expiry))
}

// ==================== Notification Tracking ====================

/** Shift a contract end date by the given number of months. */
private fun shiftMonths(millis: Long, months: Int): Long {
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = millis }
    cal.add(java.util.Calendar.MONTH, months)
    return cal.timeInMillis
}

/**
 * Prolong (extend) the contract by the given number of months.
 * Handles every contract duration type:
 *  - DAYS  -> +30 days per month
 *  - MONTHS -> +1 month per month
 *  - YEARS -> +1 year per 12 months (granularity of a year)
 *  - SPECIFIC_DATE -> contract end date shifted by months
 *  - INDEFINITE -> no change (no end date)
 * Also clears dismissal and the last-notified marker so a fresh reminder cycle starts.
 */
fun Subscription.prolongedContract(extraMonths: Int): Subscription {
    if (extraMonths <= 0 || contractDurationType == ContractDurationType.INDEFINITE) return this
    val updated = when (contractDurationType) {
        ContractDurationType.DAYS -> copy(contractDurationValue = contractDurationValue + extraMonths * 30)
        ContractDurationType.MONTHS -> copy(contractDurationValue = contractDurationValue + extraMonths)
        ContractDurationType.YEARS -> copy(contractDurationValue = contractDurationValue + (extraMonths / 12).coerceAtLeast(1))
        ContractDurationType.SPECIFIC_DATE -> {
            // Inclusive-day convention: on the expiry day itself the contract is still
            // active, so prolong from the (normalized) contract end date unless the
            // expiry day has fully passed — then shift from today's start-of-day.
            val today = DateUtils.startOfDay(System.currentTimeMillis())
            val currentEnd = DateUtils.startOfDay(contractEndDate ?: getContractExpirationDate())
            val base = if (currentEnd >= today) currentEnd else today
            // base is start-of-day and Calendar.add preserves the time-of-day, so the
            // result stays normalized start-of-day and round-trips through
            // DateUtils.contractParamsToEndDate.
            copy(contractEndDate = DateUtils.startOfDay(shiftMonths(base, extraMonths)))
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
 * Timestamp of tomorrow at 12:00 local time — the target of the "snooze until
 * tomorrow noon" action. DST-safe (uses Calendar arithmetic, not raw milliseconds).
 *
 * Extracted from [dismissUntilTomorrowNoon] so the ViewModel can snooze a
 * subscription by explicit timestamp without holding an entity instance.
 */
fun tomorrowNoonMillis(fromMillis: Long = System.currentTimeMillis()): Long {
    val calendar = java.util.Calendar.getInstance().apply {
        timeInMillis = fromMillis
        add(java.util.Calendar.DAY_OF_MONTH, 1)
        set(java.util.Calendar.HOUR_OF_DAY, 12)
        set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0)
        set(java.util.Calendar.MILLISECOND, 0)
    }
    return calendar.timeInMillis
}

/**
 * Dismiss notifications until tomorrow noon (12:00).
 */
fun Subscription.dismissUntilTomorrowNoon(): Subscription {
    return copy(dismissedUntil = tomorrowNoonMillis())
}

/**
 * Clamp a dismissal/snooze timestamp so it never extends past the contract expiry
 * (start of the contract's last day — [DateUtils.startOfDay] of the expiry date).
 *
 * Without this clamp, a long dismissal (e.g. 30 days) on a subscription expiring
 * sooner would keep the FINAL reminder suppressed past expiry (the worker filters
 * daysLeft < 0) and leave the snooze alarm armed at dismissedUntil + buffer,
 * waking the app for an already-expired subscription.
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
 * Dismiss notifications for a specified number of days, clamped to the contract
 * expiry (see [clampDismissalUntil]) so the FINAL reminder is never swallowed
 * and the re-armed alarm never fires after the contract has ended.
 */
fun Subscription.dismissForDays(days: Int): Subscription {
    val until = System.currentTimeMillis() + (days * 86_400_000L)
    return copy(dismissedUntil = clampDismissalUntil(until))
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
 * Single shared "reminder active" gate — the one place that decides whether
 * snooze/prolong/dismiss actions are meaningful for this subscription.
 *
 * The reminder is active when:
 *  - reminders are enabled ([isRemindersEnabled], which also excludes INDEFINITE
 *    contracts, for which prolongation is a no-op),
 *  - the contract has not expired (daysLeft >= 0), and
 *  - the contract is inside its reminder window (daysLeft <= reminderDays).
 *
 * Used by the actions sheet (SubscriptionActionsSheet) and by the notification
 * code (NotificationHelper button set, NotificationActionReceiver re-validation)
 * so the semantics cannot drift between UI and notifications.
 */
fun Subscription.isReminderActive(): Boolean {
    if (!isRemindersEnabled()) return false
    val daysLeft = daysUntilContractExpiry()
    if (daysLeft < 0) return false
    return daysLeft <= reminderType.getReminderDays(customReminderDays)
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

/**
 * Check if this subscription should trigger a reminder based on its config.
 */
fun Subscription.needsReminderCheck(): Boolean {
    if (!isRemindersEnabled()) return false
    if (daysUntilContractExpiry() < 0) return false
    val dismissedUntil = dismissedUntil
    if (dismissedUntil != null && System.currentTimeMillis() < dismissedUntil) return false
    return true
}
