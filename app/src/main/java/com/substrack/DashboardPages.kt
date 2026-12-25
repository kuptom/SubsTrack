package com.substrack

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.substrack.data.Currency
import com.substrack.viewmodel.DashboardAggregates
import com.substrack.viewmodel.WeeklyExpiry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ──── YEAR page ───────────────────────────────────────────────────────────────

@Composable
internal fun YearPage(
    aggregates: DashboardAggregates,
    reduceMotion: Boolean
) {
    val currentYear = remember { java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Safety valve: the pager has a fixed height (300dp portrait /
            // 200dp landscape); at large font scales content can exceed it,
            // so allow scrolling instead of clipping.
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(
                R.string.dashboard_year_header,
                stringResource(R.string.dashboard_year_title),
                currentYear
            ),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Normal
        )

        Spacer(modifier = Modifier.height(12.dp))

        PeriodHeaderFigure(
            accrued = aggregates.yearAccruedInBaseCurrency,
            predicted = aggregates.yearPredictedTotalInBaseCurrency,
            baseCurrency = aggregates.baseCurrency,
            showPrediction = true
        )

        // Inline methodology note: these figures are cost estimates, not payment records.
        Text(
            text = stringResource(R.string.dashboard_period_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp)
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Top 3 services by year cost (pre-computed in the ViewModel)
        TopCostsCard(
            title = stringResource(R.string.dashboard_top_by_annual),
            costs = aggregates.yearTopCosts,
            baseCurrency = aggregates.baseCurrency,
            showPrediction = true
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = pluralStringResource(R.plurals.dashboard_active_subs, aggregates.activeSubs.size, aggregates.activeSubs.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ──── MONTH page ──────────────────────────────────────────────────────────────

@Composable
internal fun MonthPage(
    aggregates: DashboardAggregates,
    reduceMotion: Boolean
) {
    // Month header: pattern comes from strings.xml, formatter created once.
    val headerPattern = stringResource(R.string.dashboard_month_header_pattern)
    val locale = remember { Locale.getDefault() }
    val monthHeader = remember(headerPattern, locale) {
        SimpleDateFormat(headerPattern, locale).format(Date())
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Safety valve: the pager has a fixed height (300dp portrait /
            // 200dp landscape); at large font scales content can exceed it,
            // so allow scrolling instead of clipping.
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = monthHeader,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Normal
        )

        Spacer(modifier = Modifier.height(12.dp))

        PeriodHeaderFigure(
            accrued = aggregates.monthAccruedInBaseCurrency,
            predicted = aggregates.monthPredictedTotalInBaseCurrency,
            baseCurrency = aggregates.baseCurrency,
            showPrediction = true
        )

        // Inline methodology note: these figures are cost estimates, not payment records.
        Text(
            text = stringResource(R.string.dashboard_period_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp)
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Top 3 services by month cost (pre-computed in the ViewModel)
        TopCostsCard(
            title = stringResource(R.string.dashboard_top_by_monthly),
            costs = aggregates.monthTopCosts,
            baseCurrency = aggregates.baseCurrency,
            showPrediction = true
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Footer chips
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DashboardChip(
                text = stringResource(R.string.dashboard_active_count, aggregates.activeSubs.size),
                backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                icon = Icons.Default.CheckCircle
            )
            DashboardChip(
                text = pluralStringResource(
                    R.plurals.dashboard_month_ending,
                    aggregates.expiringThisMonthCount,
                    aggregates.expiringThisMonthCount
                ),
                backgroundColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                icon = Icons.Default.Warning
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Expiring this month card: up to 4 upcoming expirations within the
        // current calendar month (days >= 0), ascending by days remaining.
        val monthExpiring = aggregates.expiringThisMonth
        val monthShown = remember(monthExpiring) { monthExpiring.take(4) }
        val monthMoreCount = monthExpiring.size - monthShown.size

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = stringResource(R.string.dashboard_month_ending_title),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (monthExpiring.isEmpty()) {
                    Text(
                        text = stringResource(R.string.dashboard_no_month_ending),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    monthShown.forEach { item ->
                        MonthRow(item)
                    }
                    if (monthMoreCount > 0) {
                        Text(
                            text = stringResource(R.string.dashboard_more, monthMoreCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * One row of the "Expiring this month" card. Urgency threshold is 3 days:
 * 0 → "Today" (error), 1–3 → urgent (tertiary), otherwise neutral.
 */
@Composable
private fun MonthRow(item: WeeklyExpiry) {
    val sub = item.subscription
    val currency = Currency.fromCode(sub.currency)
    val days = item.daysUntilExpiry
    val whenText = if (days == 0) {
        stringResource(R.string.dashboard_today)
    } else {
        pluralStringResource(R.plurals.dashboard_in_days, days, days)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .semantics(mergeDescendants = true) {}
    ) {
        DashboardIcon(sub.icon, contentDescription = sub.name, size = 24.dp)
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = sub.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = currency.format(item.monthlyCost),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = whenText,
            style = MaterialTheme.typography.bodySmall,
            color = when {
                days == 0 -> MaterialTheme.colorScheme.error
                days <= 3 -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            fontWeight = when {
                days == 0 -> FontWeight.Bold
                days <= 3 -> FontWeight.SemiBold
                else -> FontWeight.Normal
            }
        )
    }
}

// ──── WEEK page ───────────────────────────────────────────────────────────────

@Composable
internal fun WeekPage(
    aggregates: DashboardAggregates,
    reduceMotion: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Safety valve: the pager has a fixed height (300dp portrait /
            // 200dp landscape); at large font scales content can exceed it,
            // so allow scrolling instead of clipping.
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.dashboard_week_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Normal
        )

        Spacer(modifier = Modifier.height(12.dp))

        PeriodHeaderFigure(
            accrued = aggregates.weekAccruedInBaseCurrency,
            predicted = aggregates.weekPredictedTotalInBaseCurrency,
            baseCurrency = aggregates.baseCurrency,
            showPrediction = true
        )

        // Inline methodology note: these figures are cost estimates, not payment records.
        Text(
            text = stringResource(R.string.dashboard_period_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp)
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Top 3 services by week cost (pre-computed in the ViewModel)
        TopCostsCard(
            title = stringResource(R.string.dashboard_top_by_week),
            costs = aggregates.weekTopCosts,
            baseCurrency = aggregates.baseCurrency,
            showPrediction = true
        )
    }
}

// ──── ALL page ────────────────────────────────────────────────────────────────

/**
 * "All time" page: lifetime accrued costs across EVERY tracked subscription
 * (active, suspended and terminated alike), the top-3 services by lifetime
 * cost, and the total number of tracked services. Mirrors [YearPage]'s skeleton.
 *
 * The big total is [DashboardAggregates.lifetimeAccruedInBaseCurrency] —
 * pro-rata accrued costs, ALL statuses, NO prediction component (lifetime has
 * no period end), pre-converted into the base currency. The top-3 card uses
 * [DashboardAggregates.lifetimeTopCosts] (all statuses, lifetime paid, fully
 * solid bars).
 */
@Composable
internal fun AllPage(
    aggregates: DashboardAggregates
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // Safety valve: the pager has a fixed height (300dp portrait /
            // 200dp landscape); at large font scales content can exceed it,
            // so allow scrolling instead of clipping.
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.dashboard_all_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Normal
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Lifetime accrued (ALL statuses, no prediction) — pre-converted into
        // the base currency by DashboardAggregation.compute.
        PeriodHeaderFigure(
            accrued = aggregates.lifetimeAccruedInBaseCurrency,
            predicted = 0.0,
            baseCurrency = aggregates.baseCurrency,
            showPrediction = false
        )

        // Inline methodology note: the lifetime figure is an estimate of costs
        // incurred (pro-rata), NOT an accounting record of actual payments.
        Text(
            text = stringResource(R.string.dashboard_all_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp)
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Top 3 services by lifetime cost (pre-computed in the ViewModel, all statuses)
        TopCostsCard(
            title = stringResource(R.string.dashboard_top_lifetime),
            costs = aggregates.lifetimeTopCosts,
            baseCurrency = aggregates.baseCurrency,
            showPrediction = false
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = pluralStringResource(R.plurals.dashboard_tracked_count, aggregates.totalTrackedCount, aggregates.totalTrackedCount),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}