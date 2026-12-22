package com.substrack.viewmodel

import com.substrack.data.ContractDurationType
import com.substrack.data.PaymentFrequency
import com.substrack.data.Subscription
import com.substrack.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * DST and timezone tests for [DashboardAggregation].
 *
 * Determinism strategy (same as DateUtilsDstTimezoneTest):
 * - [DashboardAggregation.compute] takes an explicit `now: Calendar`, so the
 *   wall clock never leaks into the result as long as the test passes a fixed
 *   Calendar built in the pinned default timezone.
 * - DST transition days are found by scanning real day lengths (23 h = spring
 *   forward, 25 h = fall back), never hardcoded — a tzdata change can only
 *   shift which dates are used, it cannot turn an assertion into a no-op.
 * - The 23 h day is the discriminating case: raw-millisecond day arithmetic
 *   (23 h / 24 h) floors to 0 days, while the calendar-day contract of
 *   [DateUtils.daysBetween] yields exactly 1. Several tests below are built so
 *   that a millisecond-based implementation would produce a DIFFERENT number.
 *
 * All subscriptions are INDEFINITE so that `daysUntilContractExpiry()`
 * (wall-clock dependent) never influences the asserted fields.
 */
class DashboardAggregationDstTest {

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private fun withTz(tzId: String, block: () -> Unit) {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(tzId))
            block()
        } finally {
            TimeZone.setDefault(original)
        }
    }

    private fun cal(y: Int, month: Int, d: Int, hour: Int = 0, minute: Int = 0): Calendar =
        Calendar.getInstance().apply {
            clear()
            set(y, month, d, hour, minute, 0)
        }

    private fun dayLengthMillis(dayMillis: Long): Long {
        val start = DateUtils.startOfDay(dayMillis)
        return DateUtils.startOfDay(DateUtils.shiftDays(start, 1)) - start
    }

    private val H23 = 23L * 60 * 60 * 1000
    private val H25 = 25L * 60 * 60 * 1000

    /** First 23h (spring-forward) and 25h (fall-back) day within [days] days from today. */
    private fun transitionsNearToday(days: Int = 400): Pair<Long, Long> {
        var spring = 0L
        var fall = 0L
        var day = DateUtils.startOfDay(System.currentTimeMillis())
        repeat(days) {
            when (dayLengthMillis(day)) {
                H23 -> if (spring == 0L) spring = day
                H25 -> if (fall == 0L) fall = day
                24L * 60 * 60 * 1000 -> { /* normal day */ }
                else -> throw AssertionError("unexpected day length for $day")
            }
            day = DateUtils.startOfDay(DateUtils.shiftDays(day, 1))
        }
        assertTrue("no 23h day found", spring != 0L)
        assertTrue("no 25h day found", fall != 0L)
        return spring to fall
    }

    /** Calendar at local [hour]:[minute] on the day containing [dayMillis]. */
    private fun atHour(dayMillis: Long, hour: Int, minute: Int = 0): Calendar =
        Calendar.getInstance().apply {
            timeInMillis = DateUtils.startOfDay(dayMillis)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

    private fun dailySub(startMillis: Long, amount: Double = 100.0) = Subscription(
        name = "dst-test",
        paymentAmount = amount,
        paymentFrequency = PaymentFrequency.DAILY,
        contractDurationType = ContractDurationType.INDEFINITE,
        startDate = startMillis,
        currency = "CZK"
    )

    // ------------------------------------------------------------------
    // 1. Period windows containing a 23 h (spring-forward) day
    // ------------------------------------------------------------------

    @Test
    fun `compute counts calendar days exactly when the window contains a 23h day`() {
        withTz("Europe/Prague") {
            val (spring, _) = transitionsNearToday()
            // EU spring-forward day is always the last Sunday of March, so the
            // Monday-start week containing it runs Mon..Sun with weekEnd = spring 00:00.
            // Sub starts 2 days earlier; window [spring-2 .. spring 00:00] spans a
            // 23 h day. Millisecond arithmetic (47 h / 24 h) would floor to 1 day;
            // the calendar contract requires exactly 2 days -> 200.0.
            val start = DateUtils.shiftDays(spring, -2)
            val sub = dailySub(start)
            val now = atHour(spring, 23)
            val result = DashboardAggregation.compute(listOf(sub), now)
            assertEquals(200.0, result.weekAccruedInBaseCurrency, 0.001)
            assertEquals(200.0, result.monthAccruedInBaseCurrency, 0.001)
            assertEquals(200.0, result.yearAccruedInBaseCurrency, 0.001)
        }
    }

    @Test
    fun `compute counts calendar days exactly when the window contains a 25h day`() {
        withTz("Europe/Prague") {
            val (_, fall) = transitionsNearToday()
            // Fall-back day (last Sunday of October): window spans 24 h + 25 h = 49 h.
            // Calendar days = 2 -> 200.0 regardless of the extra hour.
            val start = DateUtils.shiftDays(fall, -2)
            val sub = dailySub(start)
            val now = atHour(fall, 23)
            val result = DashboardAggregation.compute(listOf(sub), now)
            assertEquals(200.0, result.weekAccruedInBaseCurrency, 0.001)
            assertEquals(200.0, result.monthAccruedInBaseCurrency, 0.001)
            assertEquals(200.0, result.yearAccruedInBaseCurrency, 0.001)
        }
    }

    @Test
    fun `southern hemisphere 23h day is counted as a full day`() {
        withTz("Australia/Sydney") {
            val (spring, _) = transitionsNearToday()
            // Sydney DST starts the first Sunday of October — opposite calendar
            // dates to Europe, same calendar-day contract.
            val start = DateUtils.shiftDays(spring, -2)
            val sub = dailySub(start)
            val now = atHour(spring, 23)
            val result = DashboardAggregation.compute(listOf(sub), now)
            assertEquals(200.0, result.weekAccruedInBaseCurrency, 0.001)
        }
    }

    // ------------------------------------------------------------------
    // 2. accruedUntil / lifetimeSpent across transitions
    // ------------------------------------------------------------------

    @Test
    fun `accruedUntil over a window that is entirely the 23h day counts 1 day`() {
        withTz("Europe/Prague") {
            val (spring, _) = transitionsNearToday()
            val sub = dailySub(spring)
            val periodStart = atHour(spring, 0)
            val periodEnd = atHour(DateUtils.shiftDays(spring, 1), 0)
            val now = atHour(DateUtils.shiftDays(spring, 1), 0)
            // Window [spring 00:00 .. spring+1 00:00] is exactly the 23 h day:
            // millisecond math would yield 0 days; calendar math yields 1.
            assertEquals(100.0, DashboardAggregation.accruedUntil(sub, now, periodStart, periodEnd), 0.001)
        }
    }

    @Test
    fun `lifetimeSpent spanning a spring-forward day counts calendar days`() {
        withTz("Europe/Prague") {
            // Fixed window: 1 Jan .. 30 Mar 2026 contains the EU spring-forward
            // day (29 Mar 2026, last Sunday of March). Elapsed real time is
            // 88*24 h - 1 h; calendar days = 88 -> 8800.0. A millisecond-based
            // count would floor to 87 days (8700.0).
            val start = cal(2026, Calendar.JANUARY, 1).timeInMillis
            val sub = dailySub(start)
            val now = cal(2026, Calendar.MARCH, 30, 12)
            assertEquals(8800.0, DashboardAggregation.lifetimeSpent(sub, now), 0.001)
        }
    }

    @Test
    fun `lifetimeSpent spanning a fall-back day counts calendar days`() {
        withTz("Europe/Prague") {
            // 1 Oct .. 2 Nov 2026 contains the EU fall-back day (25 Oct 2026).
            // Elapsed real time is 32*24 h + 1 h; calendar days = 32 -> 3200.0.
            val start = cal(2026, Calendar.OCTOBER, 1).timeInMillis
            val sub = dailySub(start)
            val now = cal(2026, Calendar.NOVEMBER, 2, 12)
            assertEquals(3200.0, DashboardAggregation.lifetimeSpent(sub, now), 0.001)
        }
    }

    // ------------------------------------------------------------------
    // 3. dailyRate is day-of-month/year based, not DST based
    // ------------------------------------------------------------------

    @Test
    fun `dailyRate uses the calendar month length regardless of DST transitions inside it`() {
        withTz("Europe/Prague") {
            val (spring, fall) = transitionsNearToday()
            val monthly = Subscription(
                name = "m",
                paymentAmount = 310.0,
                paymentFrequency = PaymentFrequency.MONTHLY,
                contractDurationType = ContractDurationType.INDEFINITE,
                startDate = spring,
                currency = "CZK"
            )
            // Whatever day of a 31-day month the transition falls on, the rate
            // is amount / days-in-month.
            val springMax = atHour(spring, 12).getActualMaximum(Calendar.DAY_OF_MONTH)
            val fallMax = atHour(fall, 12).getActualMaximum(Calendar.DAY_OF_MONTH)
            assertTrue("test fixture expects 31-day months", springMax == 31 && fallMax == 31)
            assertEquals(10.0, DashboardAggregation.dailyRate(monthly, atHour(spring, 12)), 0.001)
            assertEquals(10.0, DashboardAggregation.dailyRate(monthly, atHour(fall, 12)), 0.001)

            val weekly = monthly.copy(paymentFrequency = PaymentFrequency.WEEKLY, paymentAmount = 700.0)
            assertEquals(100.0, DashboardAggregation.dailyRate(weekly, atHour(spring, 12)), 0.001)
        }
    }

    // ------------------------------------------------------------------
    // 4. Device timezone changes between computations (travel scenario)
    // ------------------------------------------------------------------

    @Test
    fun `period windows follow the current device timezone for the same instant`() {
        // One absolute instant, two device timezones: the calendar day (and
        // therefore the Monday-start week / month window) differs.
        // 2026-06-15T21:00Z == 2026-06-15 23:00 CEST == 2026-06-16 11:00 +14.
        val instant = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.JUNE, 15, 21, 0, 0)
        }.timeInMillis

        withTz("Europe/Prague") {
            // Local: Mon 15 Jun 2026 23:00. Sub starts Mon 8 Jun -> month
            // window [1 Jun .. 30 Jun], effectiveEnd = now -> 7 days -> 700.
            val sub = dailySub(cal(2026, Calendar.JUNE, 8).timeInMillis)
            val result = DashboardAggregation.compute(listOf(sub), Calendar.getInstance().apply { timeInMillis = instant })
            assertEquals(700.0, result.monthAccruedInBaseCurrency, 0.001)
        }
        withTz("Pacific/Kiritimati") {
            // Local: Tue 16 Jun 2026 11:00 (+14, no DST). Same instant, but the
            // local day is one later -> 8 days -> 800.
            val sub = dailySub(cal(2026, Calendar.JUNE, 8).timeInMillis)
            val result = DashboardAggregation.compute(listOf(sub), Calendar.getInstance().apply { timeInMillis = instant })
            assertEquals(800.0, result.monthAccruedInBaseCurrency, 0.001)
        }
    }

    @Test
    fun `half-hour-offset timezone computes exact calendar-day accrual`() {
        withTz("Asia/Kolkata") {
            // IST = UTC+5:30, no DST. 10 Jun .. 20 Jun window = 10 days.
            val sub = dailySub(cal(2026, Calendar.JUNE, 10).timeInMillis)
            val now = cal(2026, Calendar.JUNE, 20, 23, 30)
            assertEquals(1000.0, DashboardAggregation.lifetimeSpent(sub, now), 0.001)
        }
    }
}