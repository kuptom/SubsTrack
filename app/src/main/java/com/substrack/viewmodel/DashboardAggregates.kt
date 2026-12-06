package com.substrack.viewmodel

import com.substrack.data.ContractDurationType
import com.substrack.data.Subscription
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.getAnnualizedCost
import com.substrack.data.getContractExpirationDate
import com.substrack.data.getRealMonthlyCost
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
    /** Top 3 active subscriptions by annualized cost (with pre-computed cost). */
    val topAnnual: List<Pair<Subscription, Double>> = emptyList(),
    /** Number of active contracts (non-indefinite) expiring in the current calendar month. */
    val expiringThisMonthCount: Int = 0,
    /** Nearest upcoming contract expiry (non-indefinite) and days left, or null. */
    val nearestExpiry: Pair<Subscription, Int>? = null,
    /** Active contracts expiring in 0..7 days, sorted ascending by days. */
    val expiringThisWeek: List<WeeklyExpiry> = emptyList()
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

    fun compute(subscriptions: List<Subscription>, now: Calendar = Calendar.getInstance()): DashboardAggregates {
        val active = subscriptions.filter { it.isActive }

        val monthTotals = active
            .groupBy { it.currency }
            .mapValues { (_, subs) -> subs.sumOf { it.getRealMonthlyCost() } }

        val topAnnual = active
            .sortedByDescending { it.getAnnualizedCost() }
            .take(3)
            .map { it to it.getAnnualizedCost() }

        val dated = active.filter { it.contractDurationType != ContractDurationType.INDEFINITE }

        val year = now.get(Calendar.YEAR)
        val month = now.get(Calendar.MONTH)
        val expiringThisMonthCount = dated.count { sub ->
            val expiry = Calendar.getInstance().apply { timeInMillis = sub.getContractExpirationDate() }
            expiry.get(Calendar.YEAR) == year && expiry.get(Calendar.MONTH) == month
        }

        val nearestExpiry = dated
            .minByOrNull { it.daysUntilContractExpiry() }
            ?.let { it to it.daysUntilContractExpiry() }

        val expiringThisWeek = dated
            .map { WeeklyExpiry(it, it.getRealMonthlyCost(), it.daysUntilContractExpiry()) }
            .filter { it.daysUntilExpiry in 0..7 }
            .sortedBy { it.daysUntilExpiry }

        return DashboardAggregates(
            activeSubs = active,
            monthTotalsByCurrency = monthTotals,
            topAnnual = topAnnual,
            expiringThisMonthCount = expiringThisMonthCount,
            nearestExpiry = nearestExpiry,
            expiringThisWeek = expiringThisWeek
        )
    }
}