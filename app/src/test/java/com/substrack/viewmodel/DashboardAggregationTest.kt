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
}