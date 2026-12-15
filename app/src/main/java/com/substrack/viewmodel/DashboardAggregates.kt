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
    val totalTrackedCount: Int = 0
)

/** One subscription expiring within the current week, with pre-computed display values. */
data class WeeklyExpiry(
    val subscription: Subscription,
    val monthlyCost: Double,
    val daysUntilExpiry: Int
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
            totalTrackedCount = subscriptions.size
        )
    }
}