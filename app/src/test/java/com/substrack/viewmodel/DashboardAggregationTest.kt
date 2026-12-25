package com.substrack.viewmodel

import com.substrack.data.ContractDurationType
import com.substrack.data.Currency
import com.substrack.data.ExchangeRateCalculator
import com.substrack.data.PaymentFrequency
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionStatus
import com.substrack.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class DashboardAggregationTest {

    private fun sub(
        name: String,
        amount: Double,
        currency: String = "CZK",
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
        contractType: ContractDurationType = ContractDurationType.INDEFINITE
    ) = Subscription(
        name = name,
        paymentAmount = amount,
        paymentFrequency = PaymentFrequency.MONTHLY,
        contractDurationType = contractType,
        contractDurationValue = 1,
        startDate = System.currentTimeMillis(),
        status = status,
        currency = currency
    )

    @Test
    fun `monthTotalsInBaseCurrency converts mixed currencies with default rates`() {
        val subs = listOf(
            sub("czk-sub", 100.0, "CZK"),
            sub("eur-sub", 10.0, "EUR"),  // 10 EUR -> 250 CZK
            sub("usd-sub", 10.0, "USD")   // 10 USD -> 230 CZK
        )
        val result = DashboardAggregation.compute(subs, baseCurrency = Currency.CZK)
        assertEquals(580.0, result.monthTotalsInBaseCurrency, 0.001)
        assertEquals(Currency.CZK, result.baseCurrency)
    }

    @Test
    fun `monthTotalsInBaseCurrency with custom base currency and custom rates`() {
        val subs = listOf(
            sub("czk-sub", 100.0, "CZK"),
            sub("eur-sub", 10.0, "EUR")
        )
        val customRates = mapOf(
            Currency.CZK.code to 1.0,
            Currency.EUR.code to 30.0,
            Currency.USD.code to 20.0,
            Currency.GBP.code to 30.0,
            Currency.PLN.code to 5.0,
            Currency.CHF.code to 25.0
        )
        // Target USD: 100 CZK = 100/20 = 5, 10 EUR = 300/20 = 15 -> 20
        val result = DashboardAggregation.compute(subs, baseCurrency = Currency.USD, ratesToCzk = customRates)
        assertEquals(20.0, result.monthTotalsInBaseCurrency, 0.001)
        assertEquals(Currency.USD, result.baseCurrency)
    }

    @Test
    fun `default parameters use CZK and default rates`() {
        val subs = listOf(sub("eur-sub", 10.0, "EUR"))
        val result = DashboardAggregation.compute(subs)
        assertEquals(Currency.CZK, result.baseCurrency)
        assertEquals(250.0, result.monthTotalsInBaseCurrency, 0.001)
    }

    @Test
    fun `existing behavior unchanged - per-currency totals are raw and never mixed`() {
        val subs = listOf(
            sub("czk-1", 100.0, "CZK"),
            sub("czk-2", 50.0, "CZK"),
            sub("eur-1", 10.0, "EUR")
        )
        val result = DashboardAggregation.compute(subs, baseCurrency = Currency.EUR)
        // monthTotalsByCurrency stays in original currencies, unconverted
        assertEquals(150.0, result.monthTotalsByCurrency["CZK"]!!, 0.001)
        assertEquals(10.0, result.monthTotalsByCurrency["EUR"]!!, 0.001)
        // Converted total: 150 CZK = 6 EUR, + 10 EUR = 16 EUR
        assertEquals(16.0, result.monthTotalsInBaseCurrency, 0.001)
    }

    @Test
    fun `suspended subscriptions are excluded from totals`() {
        val subs = listOf(
            sub("active", 100.0, "CZK"),
            sub("suspended", 999.0, "CZK", status = SubscriptionStatus.SUSPENDED)
        )
        val result = DashboardAggregation.compute(subs)
        assertEquals(100.0, result.monthTotalsByCurrency["CZK"]!!, 0.001)
        assertEquals(100.0, result.monthTotalsInBaseCurrency, 0.001)
        assertEquals(1, result.activeSubs.size)
    }

    @Test
    fun `empty subscription list yields zero totals`() {
        val result = DashboardAggregation.compute(emptyList(), baseCurrency = Currency.EUR)
        assertEquals(0.0, result.monthTotalsInBaseCurrency, 0.0)
        assertTrue(result.monthTotalsByCurrency.isEmpty())
        assertTrue(result.activeSubs.isEmpty())
    }

    @Test
    fun `topAnnual picks three highest annualized costs`() {
        val subs = listOf(
            sub("small", 10.0),
            sub("big", 500.0),
            sub("medium", 100.0),
            sub("huge", 1000.0)
        )
        val result = DashboardAggregation.compute(subs)
        assertEquals(listOf("huge", "big", "medium"), result.topAnnual.map { it.first.name })
        assertEquals(12000.0, result.topAnnual[0].second, 0.001)
    }

    // ==================== Helpers for the new tests ====================

    /** Local midnight Calendar for the given (0-based month) date — deterministic `now`. */
    private fun cal(y: Int, m: Int, d: Int): Calendar = Calendar.getInstance().apply {
        clear()
        set(y, m, d, 0, 0, 0)
    }

    private fun dateAt(y: Int, m: Int, d: Int): Long = cal(y, m, d).timeInMillis

    /** DAYS-contract subscription whose expiry lands exactly on [expiryMillis]. */
    private fun subExpiringAt(
        name: String,
        expiryMillis: Long,
        durationDays: Int = 10,
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE
    ) = Subscription(
        name = name,
        paymentAmount = 100.0,
        paymentFrequency = PaymentFrequency.MONTHLY,
        contractDurationType = ContractDurationType.DAYS,
        contractDurationValue = durationDays,
        startDate = DateUtils.shiftDays(expiryMillis, -durationDays),
        status = status,
        currency = "CZK"
    )

    /** Subscription with fully explicit fields for lifetimeSpent tests (fixed dates). */
    private fun fixedSub(
        name: String,
        amount: Double,
        currency: String = "CZK",
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
        frequency: PaymentFrequency = PaymentFrequency.MONTHLY,
        contractType: ContractDurationType = ContractDurationType.INDEFINITE,
        contractValue: Int = 1,
        startDate: Long
    ) = Subscription(
        name = name,
        paymentAmount = amount,
        paymentFrequency = frequency,
        contractDurationType = contractType,
        contractDurationValue = contractValue,
        startDate = startDate,
        status = status,
        currency = currency
    )

    // ==================== 1. expiringThisMonth ====================

    @Test
    fun `expiringThisMonth includes only current month future expiries sorted ascending`() {
        val now = Calendar.getInstance()
        val today = now.get(Calendar.DAY_OF_MONTH)
        val maxDay = now.getActualMaximum(Calendar.DAY_OF_MONTH)

        // Expiries are start-of-day offsets from `now` rather than "start of
        // today", so a run across midnight cannot turn a future expiry into a
        // past one (daysUntilContractExpiry() reads the system clock, while the
        // month check uses the passed-in `now`).
        val expA = DateUtils.shiftDays(now.timeInMillis, 1)   // tomorrow
        val expB = DateUtils.shiftDays(now.timeInMillis, 2)   // day after tomorrow
        // Month boundaries computed via Calendar arithmetic relative to `now`:
        // they always belong to a DIFFERENT month, so they are excluded by the
        // month check no matter what the system clock does.
        val nextMonthLast = Calendar.getInstance().apply {
            timeInMillis = now.timeInMillis
            add(Calendar.MONTH, 1)
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
        }.timeInMillis
        val lastMonthLast = Calendar.getInstance().apply {
            timeInMillis = now.timeInMillis
            add(Calendar.MONTH, -1)
            set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
        }.timeInMillis

        val subs = listOf(
            subExpiringAt("expA", expA),
            subExpiringAt("expB", expB),
            subExpiringAt("expNextMonth", nextMonthLast),
            subExpiringAt("expLastMonth", lastMonthLast),
            Subscription(                                           // INDEFINITE -> excluded
                name = "indef",
                paymentAmount = 100.0,
                paymentFrequency = PaymentFrequency.MONTHLY,
                contractDurationType = ContractDurationType.INDEFINITE,
                startDate = System.currentTimeMillis()
            )
        )
        val result = DashboardAggregation.compute(subs, now = now)
        val list = result.expiringThisMonth
        val names = list.map { it.subscription.name }

        // expA/expB stay inside the current month only while `now` is not at (or
        // near) its last day; on those days they fall into the next month and are
        // excluded exactly like expNextMonth. This keeps the expectation stable
        // for every calendar day and every midnight crossing.
        val expectedIncluded = when {
            today <= maxDay - 2 -> listOf("expA", "expB")
            today == maxDay - 1 -> listOf("expA")
            else -> emptyList()
        }
        assertEquals("included set, ascending by days", expectedIncluded, names)
        assertEquals(expectedIncluded.size, result.expiringThisMonthCount)
        assertFalse("next-month expiry must be excluded", names.contains("expNextMonth"))
        assertFalse("previous-month expiry must be excluded", names.contains("expLastMonth"))
        assertFalse("indefinite must be excluded", names.contains("indef"))
        assertTrue("daysUntilExpiry must never be negative", list.all { it.daysUntilExpiry >= 0 })
        val days = list.map { it.daysUntilExpiry }
        assertEquals("must be sorted ascending by days", days.sorted(), days)
    }

    @Test
    fun `expiringThisMonth excludes suspended and terminated dated contracts`() {
        val now = Calendar.getInstance()
        val today = now.get(Calendar.DAY_OF_MONTH)
        val maxDay = now.getActualMaximum(Calendar.DAY_OF_MONTH)
        // Start-of-day offset from `now` so the fixture is midnight-stable.
        val expIn2Days = DateUtils.shiftDays(now.timeInMillis, 2)

        val subs = listOf(
            subExpiringAt("active", expIn2Days),
            subExpiringAt("suspended", expIn2Days, status = SubscriptionStatus.SUSPENDED),
            subExpiringAt("terminated", expIn2Days, status = SubscriptionStatus.TERMINATED)
        )
        val result = DashboardAggregation.compute(subs, now = now)
        val names = result.expiringThisMonth.map { it.subscription.name }

        if (today <= maxDay - 2) {
            // expIn2Days is within the current month: only ACTIVE passes the
            // active-only gate; SUSPENDED/TERMINATED are excluded by status.
            assertEquals(listOf("active"), names)
            assertEquals(1, result.expiringThisMonthCount)
        } else {
            // expIn2Days falls into the next month -> all excluded by the month check.
            assertTrue(names.isEmpty())
            assertEquals(0, result.expiringThisMonthCount)
        }
    }

    // ==================== 2. lifetimeSpent MONTHLY (fixed dates) ====================

    @Test
    fun `lifetimeSpent MONTHLY counts whole day-of-month aware calendar months`() {
        // Jan 15 -> Mar 20: two whole months elapsed (20 >= 15)
        val a = fixedSub("a", 100.0, startDate = dateAt(2026, Calendar.JANUARY, 15))
        assertEquals(200.0, DashboardAggregation.lifetimeSpent(a, cal(2026, Calendar.MARCH, 20)), 0.001)
        // Jan 31 -> Feb 28: second month NOT complete (28 < 31) -> 0
        val b = fixedSub("b", 100.0, startDate = dateAt(2026, Calendar.JANUARY, 31))
        assertEquals(0.0, DashboardAggregation.lifetimeSpent(b, cal(2026, Calendar.FEBRUARY, 28)), 0.001)
        // Jan 10 -> Feb 5: not even one whole month (5 < 10) -> 0
        val c = fixedSub("c", 100.0, startDate = dateAt(2026, Calendar.JANUARY, 10))
        assertEquals(0.0, DashboardAggregation.lifetimeSpent(c, cal(2026, Calendar.FEBRUARY, 5)), 0.001)
    }

    @Test
    fun `lifetimeSpent MONTHLY stops at contract end when it precedes now`() {
        val now = cal(2026, Calendar.JUNE, 20)
        // 2-month contract started Jan 15 -> expires Mar 15, well before now
        val s = fixedSub(
            "s", 100.0,
            contractType = ContractDurationType.MONTHS,
            contractValue = 2,
            startDate = dateAt(2026, Calendar.JANUARY, 15)
        )
        // Exactly 2 whole months until expiry (Mar 15), not the 5+ months up to now
        assertEquals(200.0, DashboardAggregation.lifetimeSpent(s, now), 0.001)
    }

    @Test
    fun `lifetimeSpent INDEFINITE counts up to now and future start yields zero`() {
        val now = cal(2026, Calendar.MARCH, 20)
        // INDEFINITE: Jan 15 -> Mar 20 = 2 whole months
        val indefinite = fixedSub("inf", 100.0, startDate = dateAt(2026, Calendar.JANUARY, 15))
        assertEquals(200.0, DashboardAggregation.lifetimeSpent(indefinite, now), 0.001)

        // Future start date (INDEFINITE): days <= 0 -> 0.0
        val future = fixedSub("future", 100.0, startDate = dateAt(2026, Calendar.JUNE, 1))
        assertEquals(0.0, DashboardAggregation.lifetimeSpent(future, now), 0.001)

        // Future start date with a bounded contract: effectiveEnd = min(now, expiry) = now -> 0.0
        val futureContract = fixedSub(
            "futureContract", 100.0,
            contractType = ContractDurationType.MONTHS,
            contractValue = 1,
            startDate = dateAt(2026, Calendar.JUNE, 1)
        )
        assertEquals(0.0, DashboardAggregation.lifetimeSpent(futureContract, now), 0.001)
    }

    // ==================== 3. lifetimeSpent YEARLY / WEEKLY / DAILY ====================

    @Test
    fun `lifetimeSpent YEARLY WEEKLY DAILY count completed periods`() {
        // YEARLY: 2024-03-01 -> 2026-02-01 spans 2 calendar years but the Mar 1
        // anniversary has not been reached in 2026 -> only 1 whole year
        val yearly = fixedSub(
            "y", 1200.0,
            frequency = PaymentFrequency.YEARLY,
            startDate = dateAt(2024, Calendar.MARCH, 1)
        )
        assertEquals(1200.0, DashboardAggregation.lifetimeSpent(yearly, cal(2026, Calendar.FEBRUARY, 1)), 0.001)

        // WEEKLY: 20 days -> 2 whole 7-day weeks
        val weekly = fixedSub(
            "w", 10.0,
            frequency = PaymentFrequency.WEEKLY,
            startDate = dateAt(2026, Calendar.JANUARY, 1)
        )
        assertEquals(20.0, DashboardAggregation.lifetimeSpent(weekly, cal(2026, Calendar.JANUARY, 21)), 0.001)

        // DAILY: 10 days -> 10 payments
        val daily = fixedSub(
            "d", 5.0,
            frequency = PaymentFrequency.DAILY,
            startDate = dateAt(2026, Calendar.JANUARY, 1)
        )
        assertEquals(50.0, DashboardAggregation.lifetimeSpent(daily, cal(2026, Calendar.JANUARY, 11)), 0.001)
    }

    @Test
    fun `lifetimeSpent YEARLY does not count a year before its anniversary`() {
        // Start 2024-03-01, now 2025-01-10: one calendar year has elapsed, but
        // the March 1 anniversary has not been reached in 2025 -> 0 whole years.
        val yearly = fixedSub(
            "y", 1200.0,
            frequency = PaymentFrequency.YEARLY,
            startDate = dateAt(2024, Calendar.MARCH, 1)
        )
        assertEquals(0.0, DashboardAggregation.lifetimeSpent(yearly, cal(2025, Calendar.JANUARY, 10)), 0.001)

        // Same month, day not yet reached (endM == startM && endDay < startDay):
        // start 2024-03-15, now 2025-03-10 -> 0 whole years.
        val yearly2 = fixedSub(
            "y2", 1200.0,
            frequency = PaymentFrequency.YEARLY,
            startDate = dateAt(2024, Calendar.MARCH, 15)
        )
        assertEquals(0.0, DashboardAggregation.lifetimeSpent(yearly2, cal(2025, Calendar.MARCH, 10)), 0.001)
    }

    // ==================== 4. lifetimeSpent boundaries ====================

    @Test
    fun `lifetimeSpent returns zero when start equals now`() {
        val now = cal(2026, Calendar.JANUARY, 10)
        // daysBetween(start, now) == 0 -> 0.0 regardless of payment frequency.
        val indefinite = fixedSub("inf", 100.0, startDate = dateAt(2026, Calendar.JANUARY, 10))
        assertEquals(0.0, DashboardAggregation.lifetimeSpent(indefinite, now), 0.001)

        val monthly = fixedSub(
            "mon", 100.0,
            frequency = PaymentFrequency.MONTHLY,
            contractType = ContractDurationType.MONTHS,
            contractValue = 1,
            startDate = dateAt(2026, Calendar.JANUARY, 10)
        )
        assertEquals(0.0, DashboardAggregation.lifetimeSpent(monthly, now), 0.001)
    }

    // ==================== 5. lifetimeSpentInBaseCurrency ====================

    @Test
    fun `lifetimeSpentInBaseCurrency converts per-currency lifetime sums with custom rates`() {
        val now = cal(2026, Calendar.JANUARY, 11)
        val start = dateAt(2026, Calendar.JANUARY, 1) // 10 days of billing
        val subs = listOf(
            fixedSub("czk-sub", 100.0, "CZK", frequency = PaymentFrequency.DAILY, startDate = start), // 1000 CZK
            fixedSub("eur-sub", 10.0, "EUR", frequency = PaymentFrequency.DAILY, startDate = start)   // 100 EUR
        )
        val rates = mapOf(
            Currency.CZK.code to 1.0,
            Currency.EUR.code to 30.0,
            Currency.USD.code to 20.0
        )
        val result = DashboardAggregation.compute(subs, now = now, baseCurrency = Currency.USD, ratesToCzk = rates)
        assertEquals(1000.0, result.lifetimeSpentByCurrency["CZK"]!!, 0.001)
        assertEquals(100.0, result.lifetimeSpentByCurrency["EUR"]!!, 0.001)
        // 1000 CZK / 20 = 50 USD; 100 EUR * 30 / 20 = 150 USD -> 200 USD
        assertEquals(200.0, result.lifetimeSpentInBaseCurrency, 0.001)
    }

    @Test
    fun `empty list yields zero lifetime totals and empty maps`() {
        val result = DashboardAggregation.compute(
            emptyList(),
            now = cal(2026, Calendar.JANUARY, 11),
            baseCurrency = Currency.USD,
            ratesToCzk = mapOf(Currency.USD.code to 20.0)
        )
        assertEquals(0.0, result.lifetimeSpentInBaseCurrency, 0.0)
        assertTrue(result.lifetimeSpentByCurrency.isEmpty())
        assertTrue(result.topLifetime.isEmpty())
        assertEquals(0, result.totalTrackedCount)
    }

    // ==================== 6. topLifetime ====================

    @Test
    fun `topLifetime ranks all statuses by converted lifetime spend descending and caps at three`() {
        val now = cal(2026, Calendar.JANUARY, 11)
        val start = dateAt(2026, Calendar.JANUARY, 1) // 10 days of billing
        val subs = listOf(
            // 10000 CZK
            fixedSub("term-big", 1000.0, "CZK", status = SubscriptionStatus.TERMINATED, frequency = PaymentFrequency.DAILY, startDate = start),
            // 1000 CZK
            fixedSub("susp-mid", 100.0, "CZK", status = SubscriptionStatus.SUSPENDED, frequency = PaymentFrequency.DAILY, startDate = start),
            // 100 CZK
            fixedSub("active-small", 10.0, "CZK", frequency = PaymentFrequency.DAILY, startDate = start),
            // 2000 CZK
            fixedSub("active-mid", 200.0, "CZK", frequency = PaymentFrequency.DAILY, startDate = start),
            // 1000 EUR -> 25000 CZK at rate 25
            fixedSub("eur-big", 100.0, "EUR", status = SubscriptionStatus.TERMINATED, frequency = PaymentFrequency.DAILY, startDate = start)
        )
        val rates = mapOf(
            Currency.CZK.code to 1.0,
            Currency.EUR.code to 25.0
        )
        val result = DashboardAggregation.compute(subs, now = now, baseCurrency = Currency.CZK, ratesToCzk = rates)
        val top = result.topLifetime
        assertEquals(3, top.size)
        // DESC by converted lifetime spend; terminated/suspended outrank small active subs
        assertEquals(listOf("eur-big", "term-big", "active-mid"), top.map { it.first.name })
        assertEquals(25000.0, top[0].second, 0.001)
        assertTrue(top.any { it.first.status == SubscriptionStatus.TERMINATED })
        // 4th place (susp-mid, 1000 CZK) is cut off
        assertTrue(top.none { it.first.name == "susp-mid" })
    }

    // ==================== 7. totalTrackedCount ====================

    @Test
    fun `totalTrackedCount counts every status`() {
        val now = cal(2026, Calendar.JANUARY, 11)
        val subs = listOf(
            fixedSub("a", 10.0, status = SubscriptionStatus.ACTIVE, startDate = dateAt(2026, Calendar.JANUARY, 1)),
            fixedSub("b", 10.0, status = SubscriptionStatus.SUSPENDED, startDate = dateAt(2026, Calendar.JANUARY, 1)),
            fixedSub("c", 10.0, status = SubscriptionStatus.TERMINATED, startDate = dateAt(2026, Calendar.JANUARY, 1))
        )
        val result = DashboardAggregation.compute(subs, now = now)
        assertEquals(3, result.totalTrackedCount)
    }

    // ==================== 8. Accrual cost model ====================

    @Test
    fun `dailyRate uses actual days in the reference month and year`() {
        // MONTHLY: February 2026 has 28 days -> 100 / 28
        val monthly = fixedSub("m", 100.0, startDate = dateAt(2026, Calendar.JANUARY, 1))
        assertEquals(100.0 / 28, DashboardAggregation.dailyRate(monthly, cal(2026, Calendar.FEBRUARY, 10)), 0.001)
        // MONTHLY in a 31-day month -> 100 / 31
        assertEquals(100.0 / 31, DashboardAggregation.dailyRate(monthly, cal(2026, Calendar.JANUARY, 10)), 0.001)
        // YEARLY in a leap year (2024 = 366 days) -> 1200 / 366
        val yearly = fixedSub("y", 1200.0, frequency = PaymentFrequency.YEARLY, startDate = dateAt(2024, Calendar.JANUARY, 1))
        assertEquals(1200.0 / 366, DashboardAggregation.dailyRate(yearly, cal(2024, Calendar.MARCH, 1)), 0.001)
        // WEEKLY -> payment / 7; DAILY -> payment as-is
        val weekly = fixedSub("w", 70.0, frequency = PaymentFrequency.WEEKLY, startDate = dateAt(2026, Calendar.JANUARY, 1))
        assertEquals(10.0, DashboardAggregation.dailyRate(weekly, cal(2026, Calendar.JANUARY, 10)), 0.001)
        val daily = fixedSub("d", 5.0, frequency = PaymentFrequency.DAILY, startDate = dateAt(2026, Calendar.JANUARY, 1))
        assertEquals(5.0, DashboardAggregation.dailyRate(daily, cal(2026, Calendar.JANUARY, 10)), 0.001)
    }

    @Test
    fun `accruedUntil counts partial periods pro rata and clamps to period and expiry`() {
        val now = cal(2026, Calendar.JANUARY, 11)
        val periodStart = cal(2026, Calendar.JANUARY, 1)
        val periodEnd = cal(2026, Calendar.JANUARY, 31)

        // INDEFINITE DAILY 100 started Jan 1: Jan 1..Jan 11 = 10 days -> 1000
        val indefinite = fixedSub("inf", 100.0, frequency = PaymentFrequency.DAILY, startDate = dateAt(2026, Calendar.JANUARY, 1))
        assertEquals(1000.0, DashboardAggregation.accruedUntil(indefinite, now, periodStart, periodEnd), 0.001)

        // Future startDate -> effectiveStart > effectiveEnd -> 0.0
        val future = fixedSub("future", 100.0, frequency = PaymentFrequency.DAILY, startDate = dateAt(2026, Calendar.JUNE, 1))
        assertEquals(0.0, DashboardAggregation.accruedUntil(future, now, periodStart, periodEnd), 0.001)

        // Contract expiring Jan 5 (start + 4 days): Jan 1..Jan 5 = 4 days -> 400
        val ending = fixedSub(
            "end", 100.0,
            frequency = PaymentFrequency.DAILY,
            contractType = ContractDurationType.DAYS,
            contractValue = 4,
            startDate = dateAt(2026, Calendar.JANUARY, 1)
        )
        assertEquals(400.0, DashboardAggregation.accruedUntil(ending, now, periodStart, periodEnd), 0.001)

        // Period end clamps: with `now` past periodEnd, effectiveEnd =
        // min(now, expiry, periodEnd) = Jan 31 (Jan 1..Jan 31 = 30 days -> 3000).
        val laterNow = cal(2026, Calendar.FEBRUARY, 20)
        assertEquals(3000.0, DashboardAggregation.accruedUntil(indefinite, laterNow, periodStart, periodEnd), 0.001)
    }

    @Test
    fun `predictedRemaining only for active subscriptions and stops at expiry`() {
        val now = cal(2026, Calendar.JANUARY, 11)
        val periodEnd = cal(2026, Calendar.JANUARY, 31)

        // ACTIVE INDEFINITE DAILY 100: Jan 11..Jan 31 = 21 days INCLUSIVE -> 2100
        val active = fixedSub("a", 100.0, frequency = PaymentFrequency.DAILY, startDate = dateAt(2026, Calendar.JANUARY, 1))
        assertEquals(2100.0, DashboardAggregation.predictedRemaining(active, now, periodEnd), 0.001)

        // SUSPENDED / TERMINATED -> 0.0 regardless of the window
        val suspended = fixedSub("s", 100.0, frequency = PaymentFrequency.DAILY, status = SubscriptionStatus.SUSPENDED, startDate = dateAt(2026, Calendar.JANUARY, 1))
        val terminated = fixedSub("t", 100.0, frequency = PaymentFrequency.DAILY, status = SubscriptionStatus.TERMINATED, startDate = dateAt(2026, Calendar.JANUARY, 1))
        assertEquals(0.0, DashboardAggregation.predictedRemaining(suspended, now, periodEnd), 0.001)
        assertEquals(0.0, DashboardAggregation.predictedRemaining(terminated, now, periodEnd), 0.001)

        // Contract expiring Jan 20 (start + 19 days): Jan 11..Jan 20 = 10 days INCLUSIVE -> 1000
        val ending = fixedSub(
            "e", 100.0,
            frequency = PaymentFrequency.DAILY,
            contractType = ContractDurationType.DAYS,
            contractValue = 19,
            startDate = dateAt(2026, Calendar.JANUARY, 1)
        )
        assertEquals(1000.0, DashboardAggregation.predictedRemaining(ending, now, periodEnd), 0.001)

        // Future startDate -> window empty -> 0.0
        val future = fixedSub("f", 100.0, frequency = PaymentFrequency.DAILY, startDate = dateAt(2026, Calendar.JUNE, 1))
        assertEquals(0.0, DashboardAggregation.predictedRemaining(future, now, periodEnd), 0.001)
    }

    @Test
    fun `compute populates accrual period fields pro rata`() {
        // 2026-01-11 is a SUNDAY, so the Monday-start week is Jan 5..Jan 11.
        val now = cal(2026, Calendar.JANUARY, 11)
        val s = fixedSub("s", 100.0, frequency = PaymentFrequency.DAILY, startDate = dateAt(2026, Calendar.JANUARY, 1))
        val result = DashboardAggregation.compute(listOf(s), now = now)

        // Week (Jan 5..Jan 11): accrued = 6 days -> 600; the period ends at
        // `now`, so the inclusive window [Jan 11..Jan 11] projects 1 day -> 100;
        // total 700.
        assertEquals(600.0, result.weekAccruedInBaseCurrency, 0.001)
        assertEquals(100.0, result.weekPredictedRemainingInBaseCurrency, 0.001)
        assertEquals(700.0, result.weekPredictedTotalInBaseCurrency, 0.001)

        // Month (Jan 1..Jan 31): accrued = 10 days -> 1000; predicted Jan 11..Jan 31
        // = 21 days INCLUSIVE -> 2100; total 3100.
        assertEquals(1000.0, result.monthAccruedInBaseCurrency, 0.001)
        assertEquals(2100.0, result.monthPredictedRemainingInBaseCurrency, 0.001)
        assertEquals(3100.0, result.monthPredictedTotalInBaseCurrency, 0.001)

        // Year (Jan 1..Dec 31): accrued 1000; predicted Jan 11..Dec 31 = 355 days
        // INCLUSIVE -> 35500; total 36500.
        assertEquals(1000.0, result.yearAccruedInBaseCurrency, 0.001)
        assertEquals(35500.0, result.yearPredictedRemainingInBaseCurrency, 0.001)
        assertEquals(36500.0, result.yearPredictedTotalInBaseCurrency, 0.001)

        // Lifetime (ALL statuses, no prediction): Jan 1..Jan 11 = 10 days -> 1000.
        assertEquals(1000.0, result.lifetimeAccruedInBaseCurrency, 0.001)
    }

    @Test
    fun `accrual fields convert per currency and exclude suspended from prediction only`() {
        val now = cal(2026, Calendar.JANUARY, 11)
        val start = dateAt(2026, Calendar.JANUARY, 1)
        val subs = listOf(
            fixedSub("czk", 100.0, "CZK", frequency = PaymentFrequency.DAILY, startDate = start),
            fixedSub("eur", 10.0, "EUR", frequency = PaymentFrequency.DAILY, startDate = start),
            fixedSub("susp", 500.0, "CZK", status = SubscriptionStatus.SUSPENDED, frequency = PaymentFrequency.DAILY, startDate = start)
        )
        val rates = mapOf(Currency.CZK.code to 1.0, Currency.EUR.code to 30.0)
        val result = DashboardAggregation.compute(subs, now = now, baseCurrency = Currency.CZK, ratesToCzk = rates)

        // Month accrued: 100*10 + (10*10*30) + 500*10 = 1000 + 3000 + 5000 = 9000 CZK;
        // predicted excludes the suspended sub, 21 days INCLUSIVE:
        // 100*21 + 10*21*30 = 2100 + 6300 = 8400.
        assertEquals(9000.0, result.monthAccruedInBaseCurrency, 0.001)
        assertEquals(8400.0, result.monthPredictedRemainingInBaseCurrency, 0.001)
        assertEquals(17400.0, result.monthPredictedTotalInBaseCurrency, 0.001)
        // Lifetime includes ALL statuses: 9000.
        assertEquals(9000.0, result.lifetimeAccruedInBaseCurrency, 0.001)
    }

    // ==================== 9. Accrual edge cases ====================

    @Test
    fun `dailyRate handles 30-day months 29-day February and non-leap years`() {
        val monthly = fixedSub("m", 100.0, startDate = dateAt(2026, Calendar.JANUARY, 1))
        // April 2026 has 30 days -> 100 / 30 (complements the 28/31 cases above)
        assertEquals(100.0 / 30, DashboardAggregation.dailyRate(monthly, cal(2026, Calendar.APRIL, 10)), 0.001)
        // February 2024 (leap) has 29 days -> 100 / 29
        assertEquals(100.0 / 29, DashboardAggregation.dailyRate(monthly, cal(2024, Calendar.FEBRUARY, 10)), 0.001)
        // YEARLY in a NON-leap year (2025 = 365 days) -> 1200 / 365
        // (complements the 366-day leap-year case above)
        val yearly = fixedSub("y", 1200.0, frequency = PaymentFrequency.YEARLY, startDate = dateAt(2025, Calendar.JANUARY, 1))
        assertEquals(1200.0 / 365, DashboardAggregation.dailyRate(yearly, cal(2025, Calendar.MARCH, 1)), 0.001)
    }

    @Test
    fun `accruedUntil uses actual day counts in leap years and short months`() {
        // YEARLY 1200 across the leap year 2024 (366 days):
        // Jan 1 .. Dec 31 = 365 calendar days -> 365 * (1200 / 366)
        val yearly = fixedSub("y", 1200.0, frequency = PaymentFrequency.YEARLY, startDate = dateAt(2024, Calendar.JANUARY, 1))
        val dec31 = cal(2024, Calendar.DECEMBER, 31)
        assertEquals(
            365 * (1200.0 / 366),
            DashboardAggregation.accruedUntil(yearly, dec31, cal(2024, Calendar.JANUARY, 1), dec31),
            0.001
        )

        // MONTHLY 100 across February 2024 (29 days):
        // Feb 1 .. Feb 29 = 28 calendar days -> 28 * (100 / 29)
        val monthly = fixedSub("m", 100.0, startDate = dateAt(2024, Calendar.JANUARY, 1))
        val feb29 = cal(2024, Calendar.FEBRUARY, 29)
        assertEquals(
            28 * (100.0 / 29),
            DashboardAggregation.accruedUntil(monthly, feb29, cal(2024, Calendar.FEBRUARY, 1), feb29),
            0.001
        )
    }

    @Test
    fun `predictedRemaining and accruedUntil use the rate of the period end month`() {
        // MONTHLY 100, period ends Jan 31 (31-day month):
        // Jan 11 .. Jan 31 = 21 days INCLUSIVE -> 21 * (100 / 31)
        val monthly = fixedSub("m", 100.0, startDate = dateAt(2026, Calendar.JANUARY, 1))
        assertEquals(
            21 * (100.0 / 31),
            DashboardAggregation.predictedRemaining(monthly, cal(2026, Calendar.JANUARY, 11), cal(2026, Calendar.JANUARY, 31)),
            0.001
        )
        // Same sub, period ends Feb 28 (28-day month):
        // Jan 11 .. Feb 28 = 49 days INCLUSIVE -> 49 * (100 / 28)
        assertEquals(
            49 * (100.0 / 28),
            DashboardAggregation.predictedRemaining(monthly, cal(2026, Calendar.JANUARY, 11), cal(2026, Calendar.FEBRUARY, 28)),
            0.001
        )
        // accruedUntil uses the rate at the EFFECTIVE END:
        // Jan 1 .. Jan 11 = 10 days -> 10 * (100 / 31)
        assertEquals(
            10 * (100.0 / 31),
            DashboardAggregation.accruedUntil(monthly, cal(2026, Calendar.JANUARY, 11), cal(2026, Calendar.JANUARY, 1), cal(2026, Calendar.JANUARY, 31)),
            0.001
        )
    }

    @Test
    fun `contracts expired before the period and future periods yield zero`() {
        // DAYS contract Jan 1 + 4 days -> expires Jan 5. Period = February.
        val ending = fixedSub(
            "e", 100.0,
            frequency = PaymentFrequency.DAILY,
            contractType = ContractDurationType.DAYS,
            contractValue = 4,
            startDate = dateAt(2026, Calendar.JANUARY, 1)
        )
        val now = cal(2026, Calendar.JANUARY, 11)
        val febStart = cal(2026, Calendar.FEBRUARY, 1)
        val febEnd = cal(2026, Calendar.FEBRUARY, 28)
        // Expiry precedes the period -> effectiveEnd < effectiveStart -> 0.0
        assertEquals(0.0, DashboardAggregation.accruedUntil(ending, now, febStart, febEnd), 0.001)
        // Prediction window also collapses to zero after expiry.
        assertEquals(0.0, DashboardAggregation.predictedRemaining(ending, now, febEnd), 0.001)

        // Period entirely in the future for an INDEFINITE sub: effectiveEnd = now
        // < effectiveStart = periodStart -> 0.0
        val indefinite = fixedSub("inf", 100.0, frequency = PaymentFrequency.DAILY, startDate = dateAt(2026, Calendar.JANUARY, 1))
        assertEquals(0.0, DashboardAggregation.accruedUntil(indefinite, now, febStart, febEnd), 0.001)
    }

    @Test
    fun `accruedUntil and predictedRemaining handle exact period boundaries`() {
        val periodStart = cal(2026, Calendar.JANUARY, 1)
        val periodEnd = cal(2026, Calendar.JANUARY, 31)
        val now = cal(2026, Calendar.JANUARY, 11)

        // Contract ending EXACTLY on periodEnd (Jan 31): DAYS 30 from Jan 1.
        val endingOnBoundary = fixedSub(
            "b", 100.0,
            frequency = PaymentFrequency.DAILY,
            contractType = ContractDurationType.DAYS,
            contractValue = 30,
            startDate = dateAt(2026, Calendar.JANUARY, 1)
        )
        // now (Feb 20) past periodEnd: effectiveEnd = periodEnd -> Jan 1..Jan 31 = 30 days
        assertEquals(3000.0, DashboardAggregation.accruedUntil(endingOnBoundary, cal(2026, Calendar.FEBRUARY, 20), periodStart, periodEnd), 0.001)
        // Predicted: Jan 11 .. Jan 31 = 21 days INCLUSIVE -> 2100 (expiry == periodEnd, no extra clamp)
        assertEquals(2100.0, DashboardAggregation.predictedRemaining(endingOnBoundary, now, periodEnd), 0.001)

        // Subscription starting EXACTLY on periodEnd: nothing accrued yet, but the
        // inclusive prediction window [Jan 31..Jan 31] projects exactly 1 day.
        val startingOnBoundary = fixedSub("s", 100.0, frequency = PaymentFrequency.DAILY, startDate = dateAt(2026, Calendar.JANUARY, 31))
        assertEquals(0.0, DashboardAggregation.accruedUntil(startingOnBoundary, now, periodStart, periodEnd), 0.001)
        assertEquals(100.0, DashboardAggregation.predictedRemaining(startingOnBoundary, now, periodEnd), 0.001)
    }

    @Test
    fun `suspended and terminated subscriptions accrue but are never predicted`() {
        val now = cal(2026, Calendar.JANUARY, 11)
        val periodStart = cal(2026, Calendar.JANUARY, 1)
        val periodEnd = cal(2026, Calendar.JANUARY, 31)
        val start = dateAt(2026, Calendar.JANUARY, 1)

        val suspended = fixedSub("s", 100.0, status = SubscriptionStatus.SUSPENDED, frequency = PaymentFrequency.DAILY, startDate = start)
        val terminated = fixedSub("t", 100.0, status = SubscriptionStatus.TERMINATED, frequency = PaymentFrequency.DAILY, startDate = start)

        // accruedUntil is status-agnostic: Jan 1 .. Jan 11 = 10 days -> 1000
        assertEquals(1000.0, DashboardAggregation.accruedUntil(suspended, now, periodStart, periodEnd), 0.001)
        assertEquals(1000.0, DashboardAggregation.accruedUntil(terminated, now, periodStart, periodEnd), 0.001)
        // predictedRemaining is ACTIVE-only -> 0.0
        assertEquals(0.0, DashboardAggregation.predictedRemaining(suspended, now, periodEnd), 0.001)
        assertEquals(0.0, DashboardAggregation.predictedRemaining(terminated, now, periodEnd), 0.001)

        // compute(): accrued includes ALL statuses (1000 each -> 2000 total),
        // prediction excludes them.
        val result = DashboardAggregation.compute(listOf(suspended, terminated), now = now)
        assertEquals(2000.0, result.monthAccruedInBaseCurrency, 0.001)
        assertEquals(0.0, result.monthPredictedRemainingInBaseCurrency, 0.001)
        assertEquals(2000.0, result.monthPredictedTotalInBaseCurrency, 0.001)
        assertEquals(2000.0, result.lifetimeAccruedInBaseCurrency, 0.001)
    }

    @Test
    fun `indefinite contracts accrue up to now and predict up to period end`() {
        val now = cal(2026, Calendar.MARCH, 20)
        val yearEnd = cal(2026, Calendar.DECEMBER, 31)
        val s = fixedSub("inf", 100.0, frequency = PaymentFrequency.DAILY, startDate = dateAt(2026, Calendar.JANUARY, 1))
        // Accrued: Jan 1 .. Mar 20 = 78 days -> 7800 (INDEFINITE expiry = Long.MAX_VALUE)
        assertEquals(7800.0, DashboardAggregation.accruedUntil(s, now, cal(2026, Calendar.JANUARY, 1), yearEnd), 0.001)
        // Predicted: Mar 20 .. Dec 31 = 287 days INCLUSIVE -> 28700
        assertEquals(28700.0, DashboardAggregation.predictedRemaining(s, now, yearEnd), 0.001)
    }

    @Test
    fun `multi-currency accrual sums per currency then converts once into the base`() {
        val now = cal(2026, Calendar.JANUARY, 11)
        val start = dateAt(2026, Calendar.JANUARY, 1)
        val subs = listOf(
            fixedSub("czk", 100.0, "CZK", frequency = PaymentFrequency.DAILY, startDate = start),
            fixedSub("eur", 10.0, "EUR", frequency = PaymentFrequency.DAILY, startDate = start),
            fixedSub("usd", 5.0, "USD", frequency = PaymentFrequency.DAILY, startDate = start)
        )
        val rates = mapOf(Currency.CZK.code to 1.0, Currency.EUR.code to 30.0, Currency.USD.code to 20.0)
        // Base USD (neither subscription currency): conversion goes through CZK.
        // Month accrued (Jan 1..Jan 11 = 10 days): 1000 CZK + 100 EUR (=3000 CZK) + 50 USD (=1000 CZK)
        //   = 5000 CZK -> 250 USD. Currencies are summed per-currency first, never mixed.
        val result = DashboardAggregation.compute(subs, now = now, baseCurrency = Currency.USD, ratesToCzk = rates)
        assertEquals(250.0, result.monthAccruedInBaseCurrency, 0.001)
        // Predicted (Jan 11..Jan 31 = 21 days INCLUSIVE): 2100 + 6300 + 2100 = 10500 CZK -> 525 USD
        assertEquals(525.0, result.monthPredictedRemainingInBaseCurrency, 0.001)
        assertEquals(775.0, result.monthPredictedTotalInBaseCurrency, 0.001)
        // Week (Sun Jan 11 -> Monday-start week Jan 5..Jan 11): 6 days accrued
        //   -> 600 + 1800 + 600 = 3000 CZK -> 150 USD; the period ends at `now`, so the
        //   inclusive window [Jan 11..Jan 11] projects 1 day -> 100 + 300 + 100 = 500 CZK -> 25 USD.
        assertEquals(150.0, result.weekAccruedInBaseCurrency, 0.001)
        assertEquals(25.0, result.weekPredictedRemainingInBaseCurrency, 0.001)
        // Lifetime (all statuses, no prediction): same window as month -> 250 USD.
        assertEquals(250.0, result.lifetimeAccruedInBaseCurrency, 0.001)
    }

    @Test
    fun `lifetimeAccruedInBaseCurrency covers all statuses up to expiry with no prediction`() {
        val now = cal(2026, Calendar.JANUARY, 11)
        val start = dateAt(2026, Calendar.JANUARY, 1)
        // TERMINATED contract that expired Jan 5 (start + 4 days): lifetime = 4 days -> 400
        val terminated = fixedSub(
            "t", 100.0,
            status = SubscriptionStatus.TERMINATED,
            frequency = PaymentFrequency.DAILY,
            contractType = ContractDurationType.DAYS,
            contractValue = 4,
            startDate = start
        )
        // SUSPENDED INDEFINITE: Jan 1 .. Jan 11 = 10 days -> 100
        val suspended = fixedSub("s", 10.0, status = SubscriptionStatus.SUSPENDED, frequency = PaymentFrequency.DAILY, startDate = start)
        val result = DashboardAggregation.compute(listOf(terminated, suspended), now = now)
        // Lifetime is purely historical: 400 + 100 = 500 CZK, no prediction component.
        assertEquals(500.0, result.lifetimeAccruedInBaseCurrency, 0.001)
        // Period fields keep their semantics: accrued includes all statuses,
        // prediction is ACTIVE-only -> 0.
        assertEquals(500.0, result.monthAccruedInBaseCurrency, 0.001)
        assertEquals(0.0, result.monthPredictedRemainingInBaseCurrency, 0.001)
    }

    @Test
    fun `compute with system clock keeps period identities and window nesting`() {
        // Robustness test for the system-clock path: `now` defaults to
        // Calendar.getInstance() inside compute(), so every fixture date is
        // built as a start-of-day offset from a reference captured immediately
        // before the call (DateUtils.shiftDays — DST-safe, no raw ms math).
        // Assertions are relational (window nesting + total identity), so they
        // hold on every calendar day and across midnight/DST transitions.
        val nowRef = Calendar.getInstance()
        val start = DateUtils.shiftDays(nowRef.timeInMillis, -30) // started 30 days ago
        val subs = listOf(
            fixedSub("active", 100.0, frequency = PaymentFrequency.DAILY, startDate = start),
            fixedSub("susp", 500.0, status = SubscriptionStatus.SUSPENDED, frequency = PaymentFrequency.DAILY, startDate = start),
            fixedSub("term", 500.0, status = SubscriptionStatus.TERMINATED, frequency = PaymentFrequency.DAILY, startDate = start)
        )
        val result = DashboardAggregation.compute(subs)

        // Total identity for every period.
        assertEquals(
            result.weekAccruedInBaseCurrency + result.weekPredictedRemainingInBaseCurrency,
            result.weekPredictedTotalInBaseCurrency, 0.001
        )
        assertEquals(
            result.monthAccruedInBaseCurrency + result.monthPredictedRemainingInBaseCurrency,
            result.monthPredictedTotalInBaseCurrency, 0.001
        )
        assertEquals(
            result.yearAccruedInBaseCurrency + result.yearPredictedRemainingInBaseCurrency,
            result.yearPredictedTotalInBaseCurrency, 0.001
        )

        // DAILY rate is constant and the year window contains the month window,
        // which contains the lifetime window's tail — so accrued amounts nest:
        // month <= year <= lifetime, regardless of where `now` falls in the week.
        // (Week is deliberately NOT nested: a Monday-start week can span two
        // months, so week vs month ordering is clock-dependent.)
        assertTrue(result.weekAccruedInBaseCurrency >= 0.0)
        assertTrue(result.monthAccruedInBaseCurrency >= 0.0)
        assertTrue(result.monthAccruedInBaseCurrency <= result.yearAccruedInBaseCurrency + 0.001)
        assertTrue(result.yearAccruedInBaseCurrency <= result.lifetimeAccruedInBaseCurrency + 0.001)

        // Lifetime accrued (ALL statuses, DAILY): window is exactly
        // [start .. now] = 30 days -> 30 * (100 + 500 + 500) = 33000 CZK.
        // Exact because shiftDays/daysBetween normalize to start-of-day, so a
        // midnight crossing between nowRef and compute()'s clock cannot shift it.
        assertEquals(33000.0, result.lifetimeAccruedInBaseCurrency, 0.001)

        // Prediction is ACTIVE-only: suspended + terminated contribute nothing,
        // so the predicted total is driven solely by the active sub's window.
        assertTrue(result.monthPredictedRemainingInBaseCurrency >= 0.0)
        assertTrue(result.weekPredictedRemainingInBaseCurrency >= 0.0)
        assertTrue(result.yearPredictedRemainingInBaseCurrency >= 0.0)
    }

    // ==================== 10. Per-service accrual top lists ====================

    @Test
    fun `periodTopCosts ranks active subscriptions by converted period total`() {
        // Fixed date: Sunday Jan 11, 2026 -> week = Mon Jan 5..Sun Jan 11,
        // month = Jan 1..31, year = Jan 1..Dec 31 (365 days).
        val now = cal(2026, Calendar.JANUARY, 11)
        val start = dateAt(2026, Calendar.JANUARY, 1)
        val subs = listOf(
            fixedSub("a", 100.0, frequency = PaymentFrequency.DAILY, startDate = start),
            fixedSub("b", 50.0, frequency = PaymentFrequency.DAILY, startDate = start),
            fixedSub("c", 300.0, frequency = PaymentFrequency.DAILY, startDate = start),
            fixedSub("d", 200.0, frequency = PaymentFrequency.DAILY, startDate = start)
        )
        val result = DashboardAggregation.compute(subs, now = now)

        // Month totals: accrued Jan 1..11 = 10 days, predicted Jan 11..31 = 21 days
        // INCLUSIVE. c (300/day): 3000 + 6300 = 9300; d: 2000 + 4200 = 6200;
        // a: 1000 + 2100 = 3100. Top 3 by total: c, d, a (b excluded).
        assertEquals(listOf("c", "d", "a"), result.monthTopCosts.map { it.subscription.name })
        val c = result.monthTopCosts[0]
        assertEquals(3000.0, c.accruedInBaseCurrency, 0.001)
        assertEquals(6300.0, c.predictedRemainingInBaseCurrency, 0.001)
        assertEquals(9300.0, c.totalInBaseCurrency, 0.001)

        // Week window (Jan 5..11 = 6 days accrued; the period ends at `now`, so the
        // inclusive window [Jan 11..Jan 11] projects 1 day):
        // c: 1800 + 300, d: 1200 + 200, a: 600 + 100 -> top 3 c, d, a.
        assertEquals(listOf("c", "d", "a"), result.weekTopCosts.map { it.subscription.name })
        assertEquals(1800.0, result.weekTopCosts[0].accruedInBaseCurrency, 0.001)
        assertEquals(300.0, result.weekTopCosts[0].predictedRemainingInBaseCurrency, 0.001)

        // Year: accrued Jan 1..11 = 10 days, predicted Jan 11..Dec 31 = 355 days
        // INCLUSIVE. c (300/day): 3000 + 106500 = 109500; d: 2000 + 71000 = 73000;
        // a: 1000 + 35500 = 36500 -> top 3 c, d, a.
        assertEquals(listOf("c", "d", "a"), result.yearTopCosts.map { it.subscription.name })
        assertEquals(109500.0, result.yearTopCosts[0].totalInBaseCurrency, 0.001)
    }

    @Test
    fun `periodTopCosts breaks ties deterministically by name ascending`() {
        val now = cal(2026, Calendar.JANUARY, 11)
        val start = dateAt(2026, Calendar.JANUARY, 1)
        // Identical amounts -> identical totals; order must be stable by name.
        val subs = listOf(
            fixedSub("zeta", 100.0, frequency = PaymentFrequency.DAILY, startDate = start),
            fixedSub("alpha", 100.0, frequency = PaymentFrequency.DAILY, startDate = start),
            fixedSub("mid", 100.0, frequency = PaymentFrequency.DAILY, startDate = start)
        )
        val result = DashboardAggregation.compute(subs, now = now)
        assertEquals(listOf("alpha", "mid", "zeta"), result.monthTopCosts.map { it.subscription.name })
    }

    @Test
    fun `periodTopCosts are active-only while lifetimeTopCosts covers all statuses`() {
        val now = cal(2026, Calendar.JANUARY, 11)
        val start = dateAt(2026, Calendar.JANUARY, 1)
        val subs = listOf(
            fixedSub("active", 100.0, frequency = PaymentFrequency.DAILY, startDate = start),
            fixedSub(
                "susp", 500.0,
                status = SubscriptionStatus.SUSPENDED,
                frequency = PaymentFrequency.DAILY,
                startDate = start
            ),
            fixedSub(
                "term", 900.0,
                status = SubscriptionStatus.TERMINATED,
                frequency = PaymentFrequency.DAILY,
                startDate = start
            )
        )
        val result = DashboardAggregation.compute(subs, now = now)

        // Period lists rank ACTIVE subs only — the much larger suspended and
        // terminated amounts must not appear there.
        assertEquals(listOf("active"), result.monthTopCosts.map { it.subscription.name })
        assertEquals(listOf("active"), result.weekTopCosts.map { it.subscription.name })
        assertEquals(listOf("active"), result.yearTopCosts.map { it.subscription.name })

        // Lifetime list covers ALL statuses: term (900/day) > susp (500/day) >
        // active (100/day). 10 days accrued each -> 9000 / 5000 / 1000 CZK.
        assertEquals(listOf("term", "susp", "active"), result.lifetimeTopCosts.map { it.subscription.name })
        assertEquals(9000.0, result.lifetimeTopCosts[0].accruedInBaseCurrency, 0.001)
        // Lifetime has no prediction component.
        assertEquals(0.0, result.lifetimeTopCosts[0].predictedRemainingInBaseCurrency, 0.001)
        assertEquals(9000.0, result.lifetimeTopCosts[0].totalInBaseCurrency, 0.001)
    }

    @Test
    fun `periodTopCosts converts each subscription into the base currency`() {
        val now = cal(2026, Calendar.JANUARY, 11)
        val start = dateAt(2026, Calendar.JANUARY, 1)
        val subs = listOf(
            fixedSub("eur", 10.0, "EUR", frequency = PaymentFrequency.DAILY, startDate = start),
            fixedSub("czk", 100.0, "CZK", frequency = PaymentFrequency.DAILY, startDate = start)
        )
        val rates = mapOf(Currency.CZK.code to 1.0, Currency.EUR.code to 30.0)
        val result = DashboardAggregation.compute(subs, now = now, baseCurrency = Currency.CZK, ratesToCzk = rates)

        // EUR sub: month accrued 100 EUR -> 3000 CZK; predicted 21 days INCLUSIVE
        // = 210 EUR -> 6300 CZK.
        val eur = result.monthTopCosts.first { it.subscription.name == "eur" }
        assertEquals(3000.0, eur.accruedInBaseCurrency, 0.001)
        assertEquals(6300.0, eur.predictedRemainingInBaseCurrency, 0.001)
        assertEquals(9300.0, eur.totalInBaseCurrency, 0.001)
        // CZK sub: 1000 + 2100 = 3100 CZK. EUR (9300) outranks CZK (3100).
        assertEquals(listOf("eur", "czk"), result.monthTopCosts.map { it.subscription.name })
        assertEquals(3100.0, result.monthTopCosts[1].totalInBaseCurrency, 0.001)
    }

    @Test
    fun `periodTopCosts handle expired and future contracts gracefully`() {
        val now = cal(2026, Calendar.JANUARY, 11)
        val start = dateAt(2026, Calendar.JANUARY, 1)
        // Expired mid-period: DAYS 4 from Jan 1 -> expiry Jan 5.
        // Month accrued Jan 1..5 = 4 days -> 400; prediction window collapses -> 0.
        val expired = fixedSub(
            "exp", 100.0,
            frequency = PaymentFrequency.DAILY,
            contractType = ContractDurationType.DAYS,
            contractValue = 4,
            startDate = start
        )
        // Future start: nothing accrued, nothing predicted within January.
        val future = fixedSub("fut", 100.0, frequency = PaymentFrequency.DAILY, startDate = dateAt(2026, Calendar.FEBRUARY, 1))

        val result = DashboardAggregation.compute(listOf(expired, future), now = now)

        val exp = result.monthTopCosts.first { it.subscription.name == "exp" }
        assertEquals(400.0, exp.accruedInBaseCurrency, 0.001)
        assertEquals(0.0, exp.predictedRemainingInBaseCurrency, 0.001)
        assertEquals(400.0, exp.totalInBaseCurrency, 0.001)

        val fut = result.monthTopCosts.first { it.subscription.name == "fut" }
        assertEquals(0.0, fut.accruedInBaseCurrency, 0.001)
        assertEquals(0.0, fut.predictedRemainingInBaseCurrency, 0.001)
        assertEquals(0.0, fut.totalInBaseCurrency, 0.001)

        // Lifetime list: expired sub has 4 days of history (400), future sub has none.
        assertEquals(listOf("exp", "fut"), result.lifetimeTopCosts.map { it.subscription.name })
        assertEquals(400.0, result.lifetimeTopCosts[0].totalInBaseCurrency, 0.001)
        assertEquals(0.0, result.lifetimeTopCosts[1].totalInBaseCurrency, 0.001)
    }

    @Test
    fun `top cost lists are empty for an empty subscription list`() {
        val result = DashboardAggregation.compute(emptyList(), now = cal(2026, Calendar.JANUARY, 11))
        assertTrue(result.weekTopCosts.isEmpty())
        assertTrue(result.monthTopCosts.isEmpty())
        assertTrue(result.yearTopCosts.isEmpty())
        assertTrue(result.lifetimeTopCosts.isEmpty())
    }

    @Test
    fun `top cost lists keep invariants under the system clock`() {
        // Robustness test for the system-clock path: fixture dates are offsets
        // from a reference captured immediately before compute() (DST-safe via
        // DateUtils.shiftDays), assertions are relational so they hold on every
        // calendar day.
        val nowRef = Calendar.getInstance()
        val start = DateUtils.shiftDays(nowRef.timeInMillis, -30)
        val subs = listOf(
            fixedSub("active", 100.0, frequency = PaymentFrequency.DAILY, startDate = start),
            fixedSub(
                "susp", 500.0,
                status = SubscriptionStatus.SUSPENDED,
                frequency = PaymentFrequency.DAILY,
                startDate = start
            ),
            fixedSub(
                "term", 900.0,
                status = SubscriptionStatus.TERMINATED,
                frequency = PaymentFrequency.DAILY,
                startDate = start
            )
        )
        val result = DashboardAggregation.compute(subs)

        // Period lists: at most 3 entries, ACTIVE-only, non-negative amounts,
        // total identity accrued + predicted = total, sorted DESC by total.
        for (list in listOf(result.weekTopCosts, result.monthTopCosts, result.yearTopCosts)) {
            assertTrue(list.size <= 3)
            assertTrue(list.all { it.subscription.isActive })
            for (pc in list) {
                assertTrue(pc.accruedInBaseCurrency >= 0.0)
                assertTrue(pc.predictedRemainingInBaseCurrency >= 0.0)
                assertEquals(
                    pc.accruedInBaseCurrency + pc.predictedRemainingInBaseCurrency,
                    pc.totalInBaseCurrency,
                    0.001
                )
            }
            val totals = list.map { it.totalInBaseCurrency }
            assertEquals(totals.sortedDescending(), totals)
        }

        // Lifetime list: ALL statuses allowed, no prediction, sorted DESC.
        assertTrue(result.lifetimeTopCosts.size <= 3)
        for (pc in result.lifetimeTopCosts) {
            assertEquals(0.0, pc.predictedRemainingInBaseCurrency, 0.001)
            assertEquals(pc.accruedInBaseCurrency, pc.totalInBaseCurrency, 0.001)
            assertTrue(pc.accruedInBaseCurrency >= 0.0)
        }
        val lifetimeTotals = result.lifetimeTopCosts.map { it.totalInBaseCurrency }
        assertEquals(lifetimeTotals.sortedDescending(), lifetimeTotals)
        // The terminated sub has the largest daily rate, so it tops the
        // lifetime list regardless of where `now` falls in the calendar.
        assertEquals("term", result.lifetimeTopCosts.first().subscription.name)
    }

    // ==================== 11. Inclusive predictedRemaining regression tests ====================

    @Test
    fun `predictedRemaining counts the period end day inclusively - full month tiles exactly`() {
        // MONTHLY 1000 CZK across December 2026 (31 days), now = Dec 24,
        // startDate well before the period.
        val now = cal(2026, Calendar.DECEMBER, 24)
        val periodStart = cal(2026, Calendar.DECEMBER, 1)
        val periodEnd = cal(2026, Calendar.DECEMBER, 31)
        val s = fixedSub("m", 1000.0, startDate = dateAt(2026, Calendar.NOVEMBER, 1))

        // Accrued (EXCLUSIVE end, unchanged): Dec 1..Dec 24 = 23 days
        // -> 23 * (1000 / 31).
        val accrued = DashboardAggregation.accruedUntil(s, now, periodStart, periodEnd)
        assertEquals(23 * (1000.0 / 31), accrued, 0.001)
        // Predicted (INCLUSIVE end): Dec 24..Dec 31 = 8 days
        // -> 8 * (1000 / 31).
        val predicted = DashboardAggregation.predictedRemaining(s, now, periodEnd)
        assertEquals(8 * (1000.0 / 31), predicted, 0.001)
        // The two windows tile the full 31-day month exactly: 23 + 8 = 31 days.
        assertEquals(1000.0, accrued + predicted, 0.001)
    }

    @Test
    fun `predictedRemaining is zero when startDate falls after the period`() {
        val now = cal(2026, Calendar.JANUARY, 11)
        val periodEnd = cal(2026, Calendar.JANUARY, 31)
        // startDate Feb 1 is after periodEnd -> start > end -> empty window -> 0.0.
        val s = fixedSub("f", 100.0, frequency = PaymentFrequency.DAILY, startDate = dateAt(2026, Calendar.FEBRUARY, 1))
        assertEquals(0.0, DashboardAggregation.predictedRemaining(s, now, periodEnd), 0.001)
    }

    @Test
    fun `predictedRemaining is zero when the contract expired before now`() {
        val now = cal(2026, Calendar.JANUARY, 11)
        val periodEnd = cal(2026, Calendar.JANUARY, 31)
        // DAYS 4 from Jan 1 -> expiry Jan 5, before now -> start > end -> 0.0.
        val s = fixedSub(
            "e", 100.0,
            frequency = PaymentFrequency.DAILY,
            contractType = ContractDurationType.DAYS,
            contractValue = 4,
            startDate = dateAt(2026, Calendar.JANUARY, 1)
        )
        assertEquals(0.0, DashboardAggregation.predictedRemaining(s, now, periodEnd), 0.001)
    }

    @Test
    fun `predictedRemaining projects exactly one day when start equals end`() {
        val periodEnd = cal(2026, Calendar.JANUARY, 31)

        // (a) today == periodEnd: INDEFINITE sub, now = Jan 31 ->
        // window [Jan 31..Jan 31] = 1 day -> 100.
        val todayIsPeriodEnd = fixedSub("p", 100.0, frequency = PaymentFrequency.DAILY, startDate = dateAt(2026, Calendar.JANUARY, 1))
        assertEquals(100.0, DashboardAggregation.predictedRemaining(todayIsPeriodEnd, periodEnd, periodEnd), 0.001)

        // (b) today == expiry day, ACTIVE: DAYS 30 from Jan 1 -> expiry Jan 31 ->
        // window [Jan 31..Jan 31] = 1 day -> 100.
        val todayIsExpiry = fixedSub(
            "x", 100.0,
            frequency = PaymentFrequency.DAILY,
            contractType = ContractDurationType.DAYS,
            contractValue = 30,
            startDate = dateAt(2026, Calendar.JANUARY, 1)
        )
        assertEquals(100.0, DashboardAggregation.predictedRemaining(todayIsExpiry, periodEnd, periodEnd), 0.001)
    }

    @Test
    fun `predictedRemaining counts the last day inclusively even when now is mid-day`() {
        // Regression for the day-normalized guard: `now` at 15:00 on the last
        // day of the period must still project exactly that one day, even
        // though periodEnd is start-of-day (midnight) and now > periodEnd in
        // raw millis. daysBetween normalizes both to start-of-day, so
        // days == 0 -> 1 day, not 0.
        val periodEnd = cal(2026, Calendar.DECEMBER, 31) // midnight, last day of a 31-day month
        val now = Calendar.getInstance().apply {
            timeInMillis = periodEnd.timeInMillis
            set(Calendar.HOUR_OF_DAY, 15) // 15:00 on the last day
        }
        // MONTHLY 1000 CZK, started well before the period.
        val s = fixedSub("m", 1000.0, startDate = dateAt(2026, Calendar.NOVEMBER, 1))

        // Window [Dec 31 15:00 .. Dec 31 00:00] normalizes to [Dec 31..Dec 31]
        // -> exactly 1 day at the periodEnd rate.
        val expected = 1 * DashboardAggregation.dailyRate(s, periodEnd)
        assertEquals(expected, DashboardAggregation.predictedRemaining(s, now, periodEnd), 0.001)

        // The exclusive accrued window (Dec 1..Dec 31 = 30 days) plus the
        // inclusive 1-day prediction still tile the full 31-day month.
        val periodStart = cal(2026, Calendar.DECEMBER, 1)
        val accrued = DashboardAggregation.accruedUntil(s, now, periodStart, periodEnd)
        assertEquals(30 * (1000.0 / 31), accrued, 0.001)
        assertEquals(1000.0, accrued + DashboardAggregation.predictedRemaining(s, now, periodEnd), 0.001)

        // Same mid-day offset a few days earlier: now = Jan 29 15:00 ->
        // daysBetween(Jan 29, Jan 31) = 2 -> 3 days INCLUSIVE, time-of-day
        // never shifts the day count.
        val earlierNow = Calendar.getInstance().apply {
            timeInMillis = cal(2026, Calendar.JANUARY, 29).timeInMillis
            set(Calendar.HOUR_OF_DAY, 15)
        }
        val janEnd = cal(2026, Calendar.JANUARY, 31)
        val sJan = fixedSub("j", 1000.0, startDate = dateAt(2025, Calendar.NOVEMBER, 1))
        assertEquals(
            3 * DashboardAggregation.dailyRate(sJan, janEnd),
            DashboardAggregation.predictedRemaining(sJan, earlierNow, janEnd),
            0.001
        )
    }

    @Test
    fun `predictedRemaining is zero for suspended and terminated subscriptions`() {
        val now = cal(2026, Calendar.JANUARY, 11)
        val periodEnd = cal(2026, Calendar.JANUARY, 31)
        val start = dateAt(2026, Calendar.JANUARY, 1)
        val suspended = fixedSub("s", 100.0, status = SubscriptionStatus.SUSPENDED, frequency = PaymentFrequency.DAILY, startDate = start)
        val terminated = fixedSub("t", 100.0, status = SubscriptionStatus.TERMINATED, frequency = PaymentFrequency.DAILY, startDate = start)
        assertEquals(0.0, DashboardAggregation.predictedRemaining(suspended, now, periodEnd), 0.001)
        assertEquals(0.0, DashboardAggregation.predictedRemaining(terminated, now, periodEnd), 0.001)
    }
}