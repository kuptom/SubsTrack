package com.substrack.viewmodel

import com.substrack.data.ContractDurationType
import com.substrack.data.Currency
import com.substrack.data.ExchangeRateCalculator
import com.substrack.data.PaymentFrequency
import com.substrack.data.Subscription
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.getAnnualizedCost
import com.substrack.data.getContractExpirationDate
import com.substrack.data.getRealMonthlyCost
import com.substrack.util.DateUtils
import java.util.Calendar

/**
 * Pre-computed dashboard data for [com.substrack.DashboardSection].
 *
 * All filtering, sorting and summing lives here (computed in the ViewModel),
 * so composables only render. Currency totals are intentionally kept
 * per-currency and never mixed.
 */
data class DashboardAggregates(
    /** Active subscriptions. */
    val activeSubs: List<Subscription> = emptyList(),
    /** Real monthly cost grouped by currency code (active subscriptions only). */
    val monthTotalsByCurrency: Map<String, Double> = emptyMap(),
    /** Top 3 active subscriptions by annualized cost converted into [baseCurrency] (with the converted cost). */
    val topAnnual: List<Pair<Subscription, Double>> = emptyList(),
    /** Active, non-indefinite contracts expiring within this calendar month (days >= 0). */
    val expiringThisMonthCount: Int = 0,
    /** Active contracts expiring in 0..7 days, sorted ascending by days. */
    val expiringThisWeek: List<WeeklyExpiry> = emptyList(),
    /** User-selected base currency for the converted total below. */
    val baseCurrency: Currency = Currency.CZK,
    /** Real monthly cost of active subscriptions, converted into [baseCurrency]. */
    val monthTotalsInBaseCurrency: Double = 0.0,
    /**
     * Active, non-indefinite contracts expiring within this calendar month
     * (days >= 0), sorted ASCENDING by days until expiry. Indefinite contracts
     * (expiry = Long.MAX_VALUE) are naturally excluded by the month check, and
     * contracts that already expired earlier this month are excluded by the
     * days >= 0 filter, so [WeeklyExpiry.daysUntilExpiry] is never negative.
     */
    val expiringThisMonth: List<WeeklyExpiry> = emptyList(),
    /**
     * Lifetime spend grouped by currency code, summed over ALL subscriptions
     * regardless of status (ACTIVE / SUSPENDED / TERMINATED). Each value is the
     * sum of [DashboardAggregation.lifetimeSpent] for that currency. Currencies
     * are never mixed within a single entry.
     */
    val lifetimeSpentByCurrency: Map<String, Double> = emptyMap(),
    /**
     * [lifetimeSpentByCurrency] converted into [baseCurrency] via
     * [ExchangeRateCalculator.convertAll]. Unknown currency codes fall back to
     * CZK, so a partial rate map never crashes the conversion.
     */
    val lifetimeSpentInBaseCurrency: Double = 0.0,
    /**
     * Top 3 subscriptions — ALL statuses (ACTIVE / SUSPENDED / TERMINATED), the
     * same set as [lifetimeSpentByCurrency] — by lifetime spend CONVERTED into
     * [baseCurrency] (with the converted amount), sorted DESCENDING. Unlike
     * [topAnnual] this is not limited to active subscriptions: the "All time"
     * view covers the lifetime history of every tracked subscription.
     */
    val topLifetime: List<Pair<Subscription, Double>> = emptyList(),
    /** Total number of tracked subscriptions across ALL statuses (ACTIVE / SUSPENDED / TERMINATED). */
    val totalTrackedCount: Int = 0,

    // ==================== Accrual cost model ====================
    //
    // Per calendar period (week = Monday..Sunday, month, year) the dashboard
    // shows three numbers, converted into [baseCurrency]:
    //  - accrued: costs actually incurred so far in the period
    //  - predictedRemaining: projected costs from today (inclusive) until the period end
    //  - predictedTotal: accrued + predictedRemaining
    // "All time" uses lifetimeAccruedInBaseCurrency only (no prediction).

    /** Costs incurred so far this week (Monday..Sunday), in [baseCurrency]. */
    val weekAccruedInBaseCurrency: Double = 0.0,
    /** Projected costs from today (inclusive) until the end of this week, in [baseCurrency]. */
    val weekPredictedRemainingInBaseCurrency: Double = 0.0,
    /** [weekAccruedInBaseCurrency] + [weekPredictedRemainingInBaseCurrency]. */
    val weekPredictedTotalInBaseCurrency: Double = 0.0,
    /** Costs incurred so far this calendar month, in [baseCurrency]. */
    val monthAccruedInBaseCurrency: Double = 0.0,
    /** Projected costs from today (inclusive) until the end of this calendar month, in [baseCurrency]. */
    val monthPredictedRemainingInBaseCurrency: Double = 0.0,
    /** [monthAccruedInBaseCurrency] + [monthPredictedRemainingInBaseCurrency]. */
    val monthPredictedTotalInBaseCurrency: Double = 0.0,
    /** Costs incurred so far this calendar year, in [baseCurrency]. */
    val yearAccruedInBaseCurrency: Double = 0.0,
    /** Projected costs from today (inclusive) until the end of this calendar year, in [baseCurrency]. */
    val yearPredictedRemainingInBaseCurrency: Double = 0.0,
    /** [yearAccruedInBaseCurrency] + [yearPredictedRemainingInBaseCurrency]. */
    val yearPredictedTotalInBaseCurrency: Double = 0.0,
    /**
     * Lifetime costs incurred, in [baseCurrency] — ALL statuses (ACTIVE /
     * SUSPENDED / TERMINATED), from [Subscription.startDate] to
     * min(now, contract expiry), pro-rata (partial periods count). No
     * prediction component: "All time" is purely historical.
     */
    val lifetimeAccruedInBaseCurrency: Double = 0.0,

    // ==================== Per-service accrual top lists ====================
    //
    // Top 3 services per dashboard view, amounts CONVERTED into
    // [baseCurrency] (same per-subscription conversion pattern as
    // [topAnnual] / [topLifetime]). Ranking is by [PeriodCost.totalInBaseCurrency]
    // DESCENDING, ties broken by subscription name ASCENDING for a stable,
    // deterministic order.

    /** Top 3 ACTIVE subscriptions by current-week (Monday..Sunday) total. */
    val weekTopCosts: List<PeriodCost> = emptyList(),
    /** Top 3 ACTIVE subscriptions by current-calendar-month total. */
    val monthTopCosts: List<PeriodCost> = emptyList(),
    /** Top 3 ACTIVE subscriptions by current-calendar-year total. */
    val yearTopCosts: List<PeriodCost> = emptyList(),
    /**
     * Top 3 subscriptions — ALL statuses (ACTIVE / SUSPENDED / TERMINATED) — by
     * lifetime paid (from [Subscription.startDate] to min(now, contract
     * expiry)). No prediction: [PeriodCost.predictedRemainingInBaseCurrency] is
     * always 0.0 and [PeriodCost.totalInBaseCurrency] equals the accrued amount.
     */
    val lifetimeTopCosts: List<PeriodCost> = emptyList()
)

/** One subscription expiring within the current week, with pre-computed display values. */
data class WeeklyExpiry(
    val subscription: Subscription,
    val monthlyCost: Double,
    val daysUntilExpiry: Int
)

/**
 * Per-service accrual breakdown for one dashboard period (or "All time"),
 * with all amounts CONVERTED into [DashboardAggregates.baseCurrency].
 *
 * For period views the three fields are:
 *  - [accruedInBaseCurrency]: costs incurred so far in the period;
 *  - [predictedRemainingInBaseCurrency]: projected costs from today
 *    (inclusive) until the period end (ACTIVE subscriptions only — 0.0
 *    otherwise);
 *  - [totalInBaseCurrency]: accrued + predicted, the ranking key for the
 *    week/month/year top lists.
 *
 * For [DashboardAggregates.lifetimeTopCosts] there is no period end: the
 * prediction component is always 0.0 and [totalInBaseCurrency] equals
 * [accruedInBaseCurrency].
 */
data class PeriodCost(
    val subscription: Subscription,
    val accruedInBaseCurrency: Double,
    val predictedRemainingInBaseCurrency: Double,
    val totalInBaseCurrency: Double
)

/**
 * Pure computation of [DashboardAggregates] from a subscription list.
 * Extracted so it can be unit-tested without Android/ViewModel plumbing.
 */
object DashboardAggregation {

    /**
     * Lifetime spend of [sub] up to [now], expressed in the subscription's own
     * currency.
     *
     * The effective end of the billing window is `min(now, contract expiry)`, so:
     *  - INDEFINITE contracts (expiry = Long.MAX_VALUE) count up to `now`.
     *  - Contracts that already ended count up to their expiry date.
     *  - A future `startDate` (or a contract that ended on/before its start day)
     *    yields `days <= 0` and therefore `0.0`.
     *
     * Deliberate approximations:
     *  - Only COMPLETED periods count (floor): a partially elapsed period is not
     *    billed. DAILY counts whole days, WEEKLY whole 7-day weeks, MONTHLY whole
     *    calendar months (day-of-month aware), YEARLY whole calendar years
     *    (day-of-month aware).
     *  - Suspending or terminating mid-period is NOT accounted for — the data
     *    model stores no suspend/resume timestamps, so the full period span is
     *    assumed to have been paid.
     *
     * Pure function: no Android framework APIs beyond [Calendar].
     */
    fun lifetimeSpent(sub: Subscription, now: Calendar): Double {
        val effectiveEnd = minOf(now.timeInMillis, sub.getContractExpirationDate())
        val days = DateUtils.daysBetween(sub.startDate, effectiveEnd)
        if (days <= 0) return 0.0

        return when (sub.paymentFrequency) {
            PaymentFrequency.DAILY -> days * sub.paymentAmount
            PaymentFrequency.WEEKLY -> (days / 7) * sub.paymentAmount
            PaymentFrequency.MONTHLY -> {
                val startCal = Calendar.getInstance().apply { timeInMillis = DateUtils.startOfDay(sub.startDate) }
                val endCal = Calendar.getInstance().apply { timeInMillis = effectiveEnd }
                val startDay = startCal.get(Calendar.DAY_OF_MONTH)
                val endDay = endCal.get(Calendar.DAY_OF_MONTH)
                val months = (endCal.get(Calendar.YEAR) - startCal.get(Calendar.YEAR)) * 12 +
                    (endCal.get(Calendar.MONTH) - startCal.get(Calendar.MONTH))
                // Day-of-month aware: only count a month once the end day has
                // reached (or passed) the start day of the month.
                val wholeMonths = if (endDay < startDay) months - 1 else months
                wholeMonths.coerceAtLeast(0) * sub.paymentAmount
            }
            PaymentFrequency.YEARLY -> {
                val startCal = Calendar.getInstance().apply { timeInMillis = DateUtils.startOfDay(sub.startDate) }
                val endCal = Calendar.getInstance().apply { timeInMillis = effectiveEnd }
                val years = endCal.get(Calendar.YEAR) - startCal.get(Calendar.YEAR)
                val endM = endCal.get(Calendar.MONTH)
                val startM = startCal.get(Calendar.MONTH)
                val endDay = endCal.get(Calendar.DAY_OF_MONTH)
                val startDay = startCal.get(Calendar.DAY_OF_MONTH)
                // Day-of-month aware: only count a year once the end month/day has
                // reached (or passed) the start month/day.
                val wholeYears = if (endM < startM || (endM == startM && endDay < startDay)) years - 1 else years
                wholeYears.coerceAtLeast(0) * sub.paymentAmount
            }
        }
    }

    // ==================== Accrual cost model ====================

    /**
     * Pro-rata daily cost rate of [sub] around [referenceDate], in the
     * subscription's own currency.
     *
     * Deliberate approximations (documented per spec):
     *  - DAILY  -> the payment amount itself.
     *  - WEEKLY -> payment / 7 (a fixed 7-day week, not calendar weeks).
     *  - MONTHLY -> payment / actual days in the calendar month containing
     *    [referenceDate] (28..31), so leap years and short months are handled.
     *  - YEARLY -> payment / actual days in the calendar year containing
     *    [referenceDate] (365 or 366).
     *
     * Pure function: no Android framework APIs beyond [Calendar].
     */
    fun dailyRate(sub: Subscription, referenceDate: Calendar): Double {
        return when (sub.paymentFrequency) {
            PaymentFrequency.DAILY -> sub.paymentAmount
            PaymentFrequency.WEEKLY -> sub.paymentAmount / 7.0
            PaymentFrequency.MONTHLY -> sub.paymentAmount / referenceDate.getActualMaximum(Calendar.DAY_OF_MONTH)
            PaymentFrequency.YEARLY -> sub.paymentAmount / referenceDate.getActualMaximum(Calendar.DAY_OF_YEAR)
        }
    }

    /**
     * Costs actually incurred by [sub] within the window
     * [periodStart] .. [periodEnd], pro-rata (partial periods count).
     *
     * The effective billing window is:
     *  - start: max(startDate, periodStart) — a future startDate yields 0.0;
     *  - end:   min(now, contract expiry, periodEnd) — contracts ending
     *    mid-period stop accruing at expiry, INDEFINITE contracts run to
     *    min(now, periodEnd).
     *
     * Day counting uses [DateUtils.daysBetween] (start-of-day normalized,
     * DST-safe — no raw millisecond math). Returns 0.0 when the window is
     * empty or entirely in the future.
     *
     * Pure function: no Android framework APIs beyond [Calendar].
     */
    fun accruedUntil(sub: Subscription, now: Calendar, periodStart: Calendar, periodEnd: Calendar): Double {
        val effectiveEnd = minOf(now.timeInMillis, sub.getContractExpirationDate(), periodEnd.timeInMillis)
        val effectiveStart = maxOf(sub.startDate, periodStart.timeInMillis)
        val days = DateUtils.daysBetween(effectiveStart, effectiveEnd)
        if (days <= 0) return 0.0
        return dailyRate(sub, calendarOf(effectiveEnd)) * days
    }

    /**
     * Projected costs of [sub] from today (inclusive) until the end of
     * [periodEnd].
     *
     * Only ACTIVE subscriptions are projected — SUSPENDED / TERMINATED ones
     * return 0.0. The projection window runs from max(now, startDate) until
     * min(periodEnd, contract expiry), counting today INCLUSIVELY, so a
     * contract ending mid-period stops its prediction at expiry, INDEFINITE
     * contracts project all the way to [periodEnd], and a contract whose last
     * day is today (or today is the last projected day) projects exactly
     * 1 day. An empty window (start after end, e.g. a future startDate beyond
     * the period or expiry before now) yields 0.0. Uses the daily rate at
     * [periodEnd] (the month/year the period ends in).
     *
     * The inclusive semantics are over start-of-day normalization (see
     * [DateUtils.daysBetween]), so this is DST-safe: a raw timestamp of
     * 15:00 on the last projected day still counts as that full day.
     *
     * Pure function: no Android framework APIs beyond [Calendar].
     */
    fun predictedRemaining(sub: Subscription, now: Calendar, periodEnd: Calendar): Double {
        if (!sub.isActive) return 0.0
        val start = maxOf(now.timeInMillis, sub.startDate)
        val end = minOf(periodEnd.timeInMillis, sub.getContractExpirationDate())
        val days = DateUtils.daysBetween(start, end)
        if (days < 0) return 0.0
        return dailyRate(sub, periodEnd) * (days + 1)
    }

    // ==================== Period helpers (pure, Calendar-only) ====================

    /** Wrap a timestamp in a [Calendar] (default timezone — same convention as the rest of the app). */
    private fun calendarOf(millis: Long): Calendar = Calendar.getInstance().apply { timeInMillis = millis }

    /** Start of the week containing [now]: Monday, start-of-day (Monday-start convention). */
    private fun weekStart(now: Calendar): Calendar {
        val start = DateUtils.startOfDay(now.timeInMillis)
        val dayOfWeek = Calendar.getInstance().apply { timeInMillis = start }.get(Calendar.DAY_OF_WEEK)
        // Calendar.DAY_OF_WEEK: SUNDAY=1 .. SATURDAY=7. Monday-start week:
        // Monday..Saturday shift back 0..5 days, Sunday shifts back 6.
        val offset = if (dayOfWeek == Calendar.SUNDAY) -6 else -(dayOfWeek - Calendar.MONDAY)
        return calendarOf(DateUtils.shiftDays(start, offset))
    }

    /** First day of [now]'s calendar month, start-of-day. */
    private fun monthStart(now: Calendar): Calendar = Calendar.getInstance().apply {
        set(now.get(Calendar.YEAR), now.get(Calendar.MONTH), 1, 0, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }

    /** Last day of [now]'s calendar month (day-of-month aware: 28..31), start-of-day. */
    private fun monthEnd(now: Calendar): Calendar {
        val start = monthStart(now)
        val maxDay = start.getActualMaximum(Calendar.DAY_OF_MONTH)
        return Calendar.getInstance().apply {
            set(start.get(Calendar.YEAR), start.get(Calendar.MONTH), maxDay, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    /** January 1st of [now]'s calendar year, start-of-day. */
    private fun yearStart(now: Calendar): Calendar = Calendar.getInstance().apply {
        set(now.get(Calendar.YEAR), Calendar.JANUARY, 1, 0, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }

    /** December 31st of [now]'s calendar year, start-of-day. */
    private fun yearEnd(now: Calendar): Calendar = Calendar.getInstance().apply {
        set(now.get(Calendar.YEAR), Calendar.DECEMBER, 31, 0, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }

    /** Far-future sentinel period end for "All time" accrual (no real date math on it). */
    private fun farFuture(): Calendar = Calendar.getInstance().apply {
        set(9999, Calendar.JANUARY, 1, 0, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }

    fun compute(
        subscriptions: List<Subscription>,
        now: Calendar = Calendar.getInstance(),
        baseCurrency: Currency = Currency.CZK,
        ratesToCzk: Map<String, Double> = ExchangeRateCalculator.DEFAULT_RATES_TO_CZK
    ): DashboardAggregates {
        val active = subscriptions.filter { it.isActive }

        val monthTotals = active
            .groupBy { it.currency }
            .mapValues { (_, subs) -> subs.sumOf { it.getRealMonthlyCost() } }

        // Rank by annualized cost CONVERTED into the base currency, so multi-currency
        // subscriptions are ranked fairly; the pair value is the converted cost used
        // for display and the relative-cost bar.
        val topAnnual = active
            .map { sub ->
                sub to ExchangeRateCalculator.convert(
                    sub.getAnnualizedCost(),
                    Currency.fromCode(sub.currency),
                    baseCurrency,
                    ratesToCzk
                )
            }
            .sortedByDescending { it.second }
            .take(3)

        val dated = active.filter { it.contractDurationType != ContractDurationType.INDEFINITE }

        val year = now.get(Calendar.YEAR)
        val month = now.get(Calendar.MONTH)

        val expiringThisWeek = dated
            .map { WeeklyExpiry(it, it.getRealMonthlyCost(), it.daysUntilContractExpiry()) }
            .filter { it.daysUntilExpiry in 0..7 }
            .sortedBy { it.daysUntilExpiry }

        // Active, non-indefinite contracts expiring within this calendar month
        // (days >= 0), sorted ascending by days until expiry. The days >= 0 filter
        // excludes contracts that already expired earlier this month, so
        // daysUntilExpiry is never negative here. Indefinite contracts
        // (expiry = Long.MAX_VALUE) are naturally excluded by the month check.
        val expiringThisMonth = dated
            .filter { sub ->
                val expiry = Calendar.getInstance().apply { timeInMillis = sub.getContractExpirationDate() }
                expiry.get(Calendar.YEAR) == year && expiry.get(Calendar.MONTH) == month &&
                    sub.daysUntilContractExpiry() >= 0
            }
            .map { WeeklyExpiry(it, it.getRealMonthlyCost(), it.daysUntilContractExpiry()) }
            .sortedBy { it.daysUntilExpiry }

        // Lifetime spend across ALL statuses, grouped by currency (never mixed).
        val lifetimeSpentByCurrency = subscriptions
            .groupBy { it.currency }
            .mapValues { (_, subs) -> subs.sumOf { lifetimeSpent(it, now) } }

        // Top 3 subscriptions by lifetime spend CONVERTED into the base currency,
        // across ALL statuses (same set as lifetimeSpentByCurrency): the "All time"
        // view covers the lifetime history of every tracked subscription.
        val topLifetime = subscriptions
            .map { sub ->
                sub to ExchangeRateCalculator.convert(
                    lifetimeSpent(sub, now),
                    Currency.fromCode(sub.currency),
                    baseCurrency,
                    ratesToCzk
                )
            }
            .sortedByDescending { it.second }
            .take(3)

        // ==================== Accrual model ====================
        // Calendar-based periods derived from `now`: week = Monday..Sunday,
        // month = current calendar month, year = current calendar year.

        val weekStartCal = weekStart(now)
        val weekEndCal = calendarOf(DateUtils.shiftDays(weekStartCal.timeInMillis, 6))
        val monthStartCal = monthStart(now)
        val monthEndCal = monthEnd(now)
        val yearStartCal = yearStart(now)
        val yearEndCal = yearEnd(now)

        /**
         * Accrued (ALL statuses) and predicted-remaining (ACTIVE only) for one
         * period, each summed per currency first and then converted into
         * [baseCurrency] via [ExchangeRateCalculator.convertAll] — the same
         * never-mix-currencies pattern used above.
         */
        fun periodInBaseCurrency(start: Calendar, end: Calendar): Triple<Double, Double, Double> {
            val accrued = subscriptions
                .groupBy { it.currency }
                .mapValues { (_, subs) -> subs.sumOf { accruedUntil(it, now, start, end) } }
            val predicted = active
                .groupBy { it.currency }
                .mapValues { (_, subs) -> subs.sumOf { predictedRemaining(it, now, end) } }
            val accruedBase = ExchangeRateCalculator.convertAll(accrued, baseCurrency, ratesToCzk)
            val predictedBase = ExchangeRateCalculator.convertAll(predicted, baseCurrency, ratesToCzk)
            return Triple(accruedBase, predictedBase, accruedBase + predictedBase)
        }

        val (weekAccrued, weekPredicted, weekTotal) = periodInBaseCurrency(weekStartCal, weekEndCal)
        val (monthAccrued, monthPredicted, monthTotal) = periodInBaseCurrency(monthStartCal, monthEndCal)
        val (yearAccrued, yearPredicted, yearTotal) = periodInBaseCurrency(yearStartCal, yearEndCal)

        // "All time": accrued only, ALL statuses, from startDate to
        // min(now, contract expiry) — no prediction component.
        val lifetimeAccrued = subscriptions
            .groupBy { it.currency }
            .mapValues { (_, subs) -> subs.sumOf { accruedUntil(it, now, calendarOf(it.startDate), farFuture()) } }

        // ==================== Per-service accrual top lists ====================
        //
        // Each subscription's accrued/predicted amounts are converted
        // individually into [baseCurrency] (same pattern as topAnnual /
        // topLifetime). Ranking: total DESCENDING, name ASCENDING as a stable
        // tiebreak.

        /** Rank by total DESC, then name ASC (deterministic tiebreak). */
        val topCostsOrder: Comparator<PeriodCost> =
            compareByDescending<PeriodCost> { it.totalInBaseCurrency }
                .thenBy { it.subscription.name }

        /**
         * Top 3 [subs] by period total over [start] .. [end]: accrued (all
         * statuses) + predicted (ACTIVE only, so 0.0 for suspended/terminated).
         */
        fun periodTopCosts(subs: List<Subscription>, start: Calendar, end: Calendar): List<PeriodCost> =
            subs
                .map { sub ->
                    val accrued = ExchangeRateCalculator.convert(
                        accruedUntil(sub, now, start, end),
                        Currency.fromCode(sub.currency),
                        baseCurrency,
                        ratesToCzk
                    )
                    val predicted = ExchangeRateCalculator.convert(
                        predictedRemaining(sub, now, end),
                        Currency.fromCode(sub.currency),
                        baseCurrency,
                        ratesToCzk
                    )
                    PeriodCost(sub, accrued, predicted, accrued + predicted)
                }
                .sortedWith(topCostsOrder)
                .take(3)

        val weekTopCosts = periodTopCosts(active, weekStartCal, weekEndCal)
        val monthTopCosts = periodTopCosts(active, monthStartCal, monthEndCal)
        val yearTopCosts = periodTopCosts(active, yearStartCal, yearEndCal)

        // Lifetime: ALL statuses, purely historical (no prediction), same
        // window as lifetimeAccruedInBaseCurrency per subscription.
        val lifetimeTopCosts = subscriptions
            .map { sub ->
                val accrued = ExchangeRateCalculator.convert(
                    accruedUntil(sub, now, calendarOf(sub.startDate), farFuture()),
                    Currency.fromCode(sub.currency),
                    baseCurrency,
                    ratesToCzk
                )
                PeriodCost(sub, accrued, 0.0, accrued)
            }
            .sortedWith(topCostsOrder)
            .take(3)

        return DashboardAggregates(
            activeSubs = active,
            monthTotalsByCurrency = monthTotals,
            topAnnual = topAnnual,
            expiringThisMonthCount = expiringThisMonth.size,
            expiringThisWeek = expiringThisWeek,
            baseCurrency = baseCurrency,
            monthTotalsInBaseCurrency = ExchangeRateCalculator.convertAll(monthTotals, baseCurrency, ratesToCzk),
            expiringThisMonth = expiringThisMonth,
            lifetimeSpentByCurrency = lifetimeSpentByCurrency,
            lifetimeSpentInBaseCurrency = ExchangeRateCalculator.convertAll(lifetimeSpentByCurrency, baseCurrency, ratesToCzk),
            topLifetime = topLifetime,
            totalTrackedCount = subscriptions.size,
            weekAccruedInBaseCurrency = weekAccrued,
            weekPredictedRemainingInBaseCurrency = weekPredicted,
            weekPredictedTotalInBaseCurrency = weekTotal,
            monthAccruedInBaseCurrency = monthAccrued,
            monthPredictedRemainingInBaseCurrency = monthPredicted,
            monthPredictedTotalInBaseCurrency = monthTotal,
            yearAccruedInBaseCurrency = yearAccrued,
            yearPredictedRemainingInBaseCurrency = yearPredicted,
            yearPredictedTotalInBaseCurrency = yearTotal,
            lifetimeAccruedInBaseCurrency = ExchangeRateCalculator.convertAll(lifetimeAccrued, baseCurrency, ratesToCzk),
            weekTopCosts = weekTopCosts,
            monthTopCosts = monthTopCosts,
            yearTopCosts = yearTopCosts,
            lifetimeTopCosts = lifetimeTopCosts
        )
    }
}