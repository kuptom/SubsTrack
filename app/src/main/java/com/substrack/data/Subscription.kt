package com.substrack.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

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
    @ColumnInfo(name = "is_active")
    val isActive: Boolean = true,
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
)

// ==================== Enums ====================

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

    companion object {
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
    REACTIVATE, // Reactivated (undo of a termination)
    DISMISS     // Temporarily dismissed
}

// ==================== Date Calculations ====================

/**
 * Calculate annual cost for this subscription, accounting for contract duration.
 * Annual cost = real monthly cost over the contract period scaled to a full year (12 months).
 */
fun Subscription.getAnnualCost(): Double {
    val months = getContractDurationMonths()
    if (months == Int.MAX_VALUE) return getRealMonthlyCost() // indefinite: just one month's cost per year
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
            val start = java.util.Calendar.getInstance().apply { timeInMillis = startDate }
            val end = java.util.Calendar.getInstance().apply { timeInMillis = contractEndDate ?: startDate }
            // Use milliseconds difference for accuracy (avoids Calendar month boundary issues)
            val diffMs = end.timeInMillis - start.timeInMillis
            if (diffMs <= 0) return 1
            val diffDays = diffMs / 86_400_000L
            (diffDays / 30.0).toInt().coerceAtLeast(1)
        }
        ContractDurationType.INDEFINITE -> Int.MAX_VALUE
    }
}

/**
 * Calculate the real monthly cost during the contract period, accounting for payment frequency.
 */
fun Subscription.getRealMonthlyCost(): Double {
    val months = getContractDurationMonths()
    if (months == Int.MAX_VALUE) return paymentAmount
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
 * For indefinite contracts, returns the legacy annual cost.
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
    return when (contractDurationType) {
        ContractDurationType.DAYS -> startDate + (contractDurationValue.toLong() * 86_400_000L)
        ContractDurationType.MONTHS -> {
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = startDate }
            cal.add(java.util.Calendar.MONTH, contractDurationValue)
            cal.timeInMillis
        }
        ContractDurationType.YEARS -> {
            val cal = java.util.Calendar.getInstance().apply { timeInMillis = startDate }
            cal.add(java.util.Calendar.YEAR, contractDurationValue)
            cal.timeInMillis
        }
        ContractDurationType.SPECIFIC_DATE -> contractEndDate ?: startDate
        ContractDurationType.INDEFINITE -> Long.MAX_VALUE
    }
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
    val now = System.currentTimeMillis()
    val expiry = getContractExpirationDate()
    val diffMs = expiry - now
    return (diffMs / 86_400_000).toInt()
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
            val now = System.currentTimeMillis()
            val currentEnd = contractEndDate ?: getContractExpirationDate()
            val base = if (currentEnd > now) currentEnd else now
            copy(contractEndDate = shiftMonths(base, extraMonths))
        }
        ContractDurationType.INDEFINITE -> this
    }
    return updated.copy(lastNotifiedDate = null, dismissedUntil = null)
}

/**
 * Mark the subscription as notified — set lastNotifiedDate and clear dismissal.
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
 * Dismiss notifications until tomorrow noon (12:00).
 */
fun Subscription.dismissUntilTomorrowNoon(): Subscription {
    val calendar = java.util.Calendar.getInstance().apply {
        add(java.util.Calendar.DAY_OF_MONTH, 1)
        set(java.util.Calendar.HOUR_OF_DAY, 12)
        set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0)
        set(java.util.Calendar.MILLISECOND, 0)
    }
    return copy(dismissedUntil = calendar.timeInMillis)
}

/**
 * Dismiss notifications for a specified number of days.
 */
fun Subscription.dismissForDays(days: Int): Subscription {
    val until = System.currentTimeMillis() + (days * 86_400_000L)
    return copy(dismissedUntil = until)
}

/**
 * Dismiss notifications until a specific date.
 */
fun Subscription.dismissUntil(dateMillis: Long): Subscription {
    return copy(dismissedUntil = if (dateMillis > System.currentTimeMillis()) dateMillis else null)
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
 * Check if this subscription should trigger a reminder based on its config.
 */
fun Subscription.needsReminderCheck(): Boolean {
    if (!isRemindersEnabled()) return false
    if (daysUntilContractExpiry() < 0) return false
    val dismissedUntil = dismissedUntil
    if (dismissedUntil != null && System.currentTimeMillis() < dismissedUntil) return false
    return true
}
