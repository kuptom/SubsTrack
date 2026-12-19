package com.substrack.debug

import android.content.Context
import android.util.Log
import com.substrack.data.ContractDurationType
import com.substrack.data.PaymentFrequency
import com.substrack.data.ReminderIntervalUnit
import com.substrack.data.ReminderType
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionDatabase
import com.substrack.data.SubscriptionEvent
import com.substrack.data.SubscriptionEventType
import com.substrack.data.SubscriptionStatus
import com.substrack.util.DateUtils
import java.util.Calendar
import kotlinx.coroutines.runBlocking

/**
 * DEBUG-VARIANT-ONLY demo data seeder — generates a realistic personal
 * subscription portfolio for presentation screenshots on first launch after
 * install (tracked via a "demo_seeded" SharedPreferences flag).
 *
 * Lives in the debug source set (app/src/debug), so it is compiled into debug
 * builds only; release builds contain none of this code. Insertion goes through
 * the exact same Room DAO paths the app itself uses ([SubscriptionDao.insert],
 * [com.substrack.data.SubscriptionEventDao.insert]), so derived fields, the
 * event history and the dashboard aggregates all stay consistent.
 */
object DemoDataSeeder {

    private const val TAG = "DemoDataSeeder"
    private const val PREFS_NAME = "demo_data_prefs"
    private const val KEY_SEEDED = "demo_seeded"

    /**
     * Seeds the demo portfolio once (first launch after install). Safe to call
     * repeatedly; subsequent calls are a no-op once the flag is set. All errors
     * are swallowed — demo data must never break app startup.
     */
    fun seedIfNotSeeded(context: Context) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_SEEDED, false)) {
            Log.d(TAG, "Demo data already seeded — skipping")
            return
        }
        try {
            val db = SubscriptionDatabase.getDatabase(appContext)
            runBlocking {
                val subDao = db.subscriptionDao()
                val eventDao = db.subscriptionEventDao()

                demoSubscriptions().forEach { sub ->
                    val id = subDao.insert(sub)
                    // Lifecycle history entry, consistent with SubscriptionViewModel.insert()
                    eventDao.insert(
                        SubscriptionEvent(
                            subscriptionId = id,
                            subscriptionName = sub.name,
                            eventType = SubscriptionEventType.CREATED,
                            timestamp = sub.startDate
                        )
                    )
                }

                // A few extra lifecycle events so the history screen looks alive.
                val now = System.currentTimeMillis()
                listOf(
                    // Hulu was terminated a few days ago.
                    SubscriptionEvent(
                        subscriptionName = "Hulu",
                        eventType = SubscriptionEventType.TERMINATED,
                        timestamp = DateUtils.shiftDays(now, -3)
                    ),
                    // Paramount+ was suspended while on pause.
                    SubscriptionEvent(
                        subscriptionName = "Paramount+",
                        eventType = SubscriptionEventType.SUSPENDED,
                        timestamp = DateUtils.shiftDays(now, -6)
                    ),
                    // Xbox Game Pass had a reminder notification sent.
                    SubscriptionEvent(
                        subscriptionName = "Xbox Game Pass",
                        eventType = SubscriptionEventType.REMINDER_SENT,
                        timestamp = DateUtils.shiftDays(now, -1)
                    )
                ).forEach { eventDao.insert(it) }
            }
            prefs.edit().putBoolean(KEY_SEEDED, true).apply()
            Log.i(TAG, "Demo data seeded")
        } catch (e: Exception) {
            Log.e(TAG, "Demo data seeding failed", e)
        }
    }

    // ==================== Demo dataset ====================

    /**
     * 13 subscriptions: mixed currencies (CZK/EUR/USD), payment frequencies
     * (MONTHLY/YEARLY/WEEKLY), contract durations (MONTHS/YEARS/SPECIFIC_DATE/
     * INDEFINITE), statuses (ACTIVE, one SUSPENDED, one TERMINATED) and renewal
     * dates spread from days to months out so every dashboard period view has
     * interesting data.
     */
    private fun demoSubscriptions(): List<Subscription> = listOf(
        // ── Expiring within the reminder window (3–30 days) ──
        sub(
            name = "Spotify", amount = 249.0, currency = "CZK",
            icon = "ic_service_spotify",
            frequency = PaymentFrequency.MONTHLY,
            durationType = ContractDurationType.MONTHS, durationValue = 12,
            expiresDaysFromNow = 5, reminderDaysBefore = 7
        ),
        sub(
            name = "Microsoft 365", amount = 1890.0, currency = "CZK",
            icon = "ic_service_microsoft365",
            frequency = PaymentFrequency.YEARLY,
            durationType = ContractDurationType.YEARS, durationValue = 1,
            expiresDaysFromNow = 7, reminderDaysBefore = 7
        ),
        sub(
            name = "Telegram Premium", amount = 49.0, currency = "CZK",
            icon = "ic_service_telegram",
            frequency = PaymentFrequency.WEEKLY,
            durationType = ContractDurationType.MONTHS, durationValue = 12,
            expiresDaysFromNow = 9, reminderDaysBefore = 7
        ),
        sub(
            name = "HBO Max", amount = 199.0, currency = "CZK",
            icon = "ic_service_hbo",
            frequency = PaymentFrequency.MONTHLY,
            durationType = ContractDurationType.MONTHS, durationValue = 12,
            expiresDaysFromNow = 12, reminderDaysBefore = 7
        ),
        sub(
            name = "Netflix", amount = 354.0, currency = "CZK",
            icon = "ic_service_netflix",
            frequency = PaymentFrequency.MONTHLY,
            durationType = ContractDurationType.MONTHS, durationValue = 12,
            expiresDaysFromNow = 18, reminderDaysBefore = 7
        ),
        sub(
            name = "YouTube Premium", amount = 229.0, currency = "CZK",
            icon = "ic_service_youtube",
            frequency = PaymentFrequency.MONTHLY,
            durationType = ContractDurationType.MONTHS, durationValue = 12,
            expiresDaysFromNow = 25, reminderDaysBefore = 14
        ),
        sub(
            name = "iCloud+", amount = 90.0, currency = "CZK",
            icon = "ic_service_apple",
            frequency = PaymentFrequency.MONTHLY,
            durationType = ContractDurationType.MONTHS, durationValue = 12,
            expiresDaysFromNow = 21, reminderDaysBefore = 14
        ),
        sub(
            name = "Google One", amount = 309.0, currency = "CZK",
            icon = "ic_service_googleone",
            frequency = PaymentFrequency.MONTHLY,
            durationType = ContractDurationType.MONTHS, durationValue = 12,
            expiresDaysFromNow = 33, reminderDaysBefore = 14
        ),

        // ── Longer horizon (dashboard "yearly" view) ──
        sub(
            name = "Disney+", amount = 12.99, currency = "EUR",
            icon = "ic_service_apple",
            frequency = PaymentFrequency.MONTHLY,
            durationType = ContractDurationType.SPECIFIC_DATE, durationValue = 1,
            expiresDaysFromNow = 120, specificEndDateDays = 120
        ),
        sub(
            name = "Xbox Game Pass", amount = 349.0, currency = "CZK",
            icon = "ic_service_xboxgamepass",
            frequency = PaymentFrequency.MONTHLY,
            durationType = ContractDurationType.MONTHS, durationValue = 12,
            expiresDaysFromNow = 55, reminderDaysBefore = 30
        ),
        sub(
            name = "PlayStation Plus", amount = 1349.0, currency = "CZK",
            icon = "ic_service_playstation",
            frequency = PaymentFrequency.YEARLY,
            durationType = ContractDurationType.YEARS, durationValue = 1,
            expiresDaysFromNow = 88, reminderDaysBefore = 30
        ),

        // ── Indefinite contract with a periodic reminder ──
        sub(
            name = "ChatGPT Plus", amount = 20.0, currency = "USD",
            icon = "🤖",
            frequency = PaymentFrequency.MONTHLY,
            durationType = ContractDurationType.INDEFINITE, durationValue = 1,
            expiresDaysFromNow = 0,
            reminderDaysBefore = 3,
            reminderIntervalValue = 1,
            reminderIntervalUnit = ReminderIntervalUnit.MONTHS
        ),

        // ── Non-active statuses ──
        sub(
            name = "Paramount+", amount = 149.0, currency = "CZK",
            icon = "ic_service_paramountplus",
            frequency = PaymentFrequency.MONTHLY,
            durationType = ContractDurationType.MONTHS, durationValue = 12,
            expiresDaysFromNow = 30,
            status = SubscriptionStatus.SUSPENDED
        ),
        sub(
            name = "Hulu", amount = 109.0, currency = "CZK",
            icon = "ic_service_hulu",
            frequency = PaymentFrequency.MONTHLY,
            durationType = ContractDurationType.MONTHS, durationValue = 12,
            expiresDaysFromNow = 40,
            status = SubscriptionStatus.TERMINATED
        )
    )

    // ==================== Helpers ====================

    /**
     * Builds one demo [Subscription]. For fixed-duration contracts the contract
     * end lands exactly [expiresDaysFromNow] days from today (Calendar whole-period
     * arithmetic — subtract the duration from the target end date, so the expiry
     * is DST-safe and exact). INDEFINITE contracts simply start in the past.
     */
    private fun sub(
        name: String,
        amount: Double,
        currency: String,
        icon: String,
        frequency: PaymentFrequency,
        durationType: ContractDurationType,
        durationValue: Int,
        expiresDaysFromNow: Int,
        specificEndDateDays: Int? = null,
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
        reminderDaysBefore: Int = 14,
        reminderIntervalValue: Int? = null,
        reminderIntervalUnit: ReminderIntervalUnit = ReminderIntervalUnit.MONTHS
    ): Subscription {
        val targetEnd = daysFromNow(expiresDaysFromNow)
        val startDate = when (durationType) {
            ContractDurationType.MONTHS -> shiftMonths(targetEnd, -durationValue)
            ContractDurationType.YEARS -> shiftMonths(targetEnd, -durationValue * 12)
            ContractDurationType.DAYS -> shiftDays(targetEnd, -durationValue)
            ContractDurationType.SPECIFIC_DATE -> shiftDays(targetEnd, -365)
            ContractDurationType.INDEFINITE -> shiftDays(targetEnd, -90)
        }
        return Subscription(
            name = name,
            paymentAmount = amount,
            status = status,
            startDate = startDate,
            paymentFrequency = frequency,
            contractDurationType = durationType,
            contractDurationValue = durationValue,
            contractEndDate = when (durationType) {
                ContractDurationType.SPECIFIC_DATE ->
                    daysFromNow(specificEndDateDays ?: expiresDaysFromNow)
                else -> null
            },
            icon = icon,
            currency = currency,
            remindersEnabled = true,
            reminderType = ReminderType.TWO_WEEKS,
            reminderDaysBefore = reminderDaysBefore,
            reminderTimeHour = 12,
            reminderIntervalValue = reminderIntervalValue,
            reminderIntervalUnit = reminderIntervalUnit
        )
    }

    /** Local start-of-day, [days] days from now (negative = past). */
    private fun daysFromNow(days: Int): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = DateUtils.startOfDay(System.currentTimeMillis())
        }
        cal.add(Calendar.DAY_OF_MONTH, days)
        return cal.timeInMillis
    }

    /** Shift a timestamp by whole calendar months (DST-safe Calendar arithmetic). */
    private fun shiftMonths(millis: Long, months: Int): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        cal.add(Calendar.MONTH, months)
        return cal.timeInMillis
    }

    /** Shift a timestamp by whole days. */
    private fun shiftDays(millis: Long, days: Int): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        cal.add(Calendar.DAY_OF_MONTH, days)
        return cal.timeInMillis
    }
}