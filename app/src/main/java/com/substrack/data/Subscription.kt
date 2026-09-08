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
    // Reminder type for contract expiry notifications
    @ColumnInfo(name = "reminder_type")
    val reminderType: ReminderType = ReminderType.TWO_WEEKS,
    // Custom reminder days (only used when reminderType == CUSTOM)
    @ColumnInfo(name = "custom_reminder_days")
    val customReminderDays: Int? = null,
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
    val lastNotifiedDate: Long? = null
)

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
 * Type of contract expiry reminder.
 * Determines how many days before the contract ends the user is notified.
 */
enum class ReminderType {
    ONE_WEEK,     // 7 days
    TWO_WEEKS,    // 14 days (default)
    THIRTY_DAYS,  // 30 days
    SIXTY_DAYS,   // 60 days
    CUSTOM;       // use customReminderDays value

    fun getReminderDays(customDays: Int?): Int = when (this) {
        ONE_WEEK -> 7
        TWO_WEEKS -> 14
        THIRTY_DAYS -> 30
        SIXTY_DAYS -> 60
        CUSTOM -> customDays ?: 14
    }

    companion object {
        fun fromDays(days: Int): ReminderType = when {
            days <= 7 -> ONE_WEEK
            days <= 14 -> TWO_WEEKS
            days <= 30 -> THIRTY_DAYS
            days <= 60 -> SIXTY_DAYS
            else -> CUSTOM
        }
    }
}

/**
 * Calculate annual cost for this subscription.
 * Based on paymentAmount × number of payments per year.
 */
fun Subscription.getAnnualCost(): Double {
    return when (paymentFrequency) {
        PaymentFrequency.DAILY -> paymentAmount * 365
        PaymentFrequency.WEEKLY -> paymentAmount * 52
        PaymentFrequency.MONTHLY -> paymentAmount * 12
        PaymentFrequency.YEARLY -> paymentAmount
    }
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
    val expiration = getContractExpirationDate()
    val contractDays = (expiration - startDate) / 86_400_000L
    return when (paymentFrequency) {
        PaymentFrequency.DAILY -> contractDays.toInt().coerceAtLeast(1)
        PaymentFrequency.WEEKLY -> (contractDays / 7).toInt().coerceAtLeast(1)
        PaymentFrequency.MONTHLY -> (contractDays / 30).toInt().coerceAtLeast(1)
        PaymentFrequency.YEARLY -> (contractDays / 365).toInt().coerceAtLeast(1)
    }
}

/**
 * Calculate the next payment date.
 * First payment is at startDate, subsequent payments follow the payment frequency.
 */
fun Subscription.getNextPaymentDate(): Long {
    val expiration = getContractExpirationDate()
    val paymentsInContract = calculatePaymentsInContract()

    // If only 1 payment in contract, next payment is at expiration
    if (paymentsInContract <= 1) return expiration

    // Calculate next payment based on frequency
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
 * Based on contract expiration (not payment date).
 */
fun Subscription.isWithinCancellationWindow(): Boolean {
    if (contractDurationType == ContractDurationType.INDEFINITE) return false
    val daysLeft = daysUntilContractExpiry()
    return daysLeft >= 0 && daysLeft <= reminderType.getReminderDays(customReminderDays)
}

/**
 * Get human-readable next payment date.
 */
fun Subscription.formatNextPaymentDate(): String {
    val nextPayment = getNextPaymentDate()
    val dateFormat = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale("cs", "CZ"))
    return dateFormat.format(java.util.Date(nextPayment))
}

/**
 * Get human-readable contract expiration date.
 */
fun Subscription.formatContractExpiryDate(): String {
    val expiry = getContractExpirationDate()
    val dateFormat = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale("cs", "CZ"))
    return dateFormat.format(java.util.Date(expiry))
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
