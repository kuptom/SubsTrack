package com.substrack

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.substrack.data.Currency
import com.substrack.viewmodel.DashboardAggregates
import com.substrack.viewmodel.PeriodCost
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Compact one-row summary shown while the dashboard is collapsed:
 * current page label + combined "paid so far / projected total" figure
 * (converted to the base currency) + expand icon. The whole row acts as the
 * expand trigger. "All time" shows the lifetime paid amount only.
 * The figure is two-tone: paid so far in the palette's paid color (green),
 * predicted total in the palette's predicted color (amber).
 */
@Composable
internal fun CompactSummaryRow(
    aggregates: DashboardAggregates,
    selectedPage: Int,
    onExpand: () -> Unit
) {
    val palette = LocalStatusPalette.current
    // Map via the enum itself (not raw indices) so reordering/adding
    // DashboardPage entries can't desync this row from the pager.
    val page = DashboardPage.entries.getOrElse(selectedPage) { DashboardPage.ALL }
    val label = when (page) {
        DashboardPage.YEAR -> {
            val year = remember { java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) }
            stringResource(
                R.string.dashboard_year_header,
                stringResource(R.string.dashboard_year_title),
                year
            )
        }
        DashboardPage.MONTH -> {
            val pattern = stringResource(R.string.dashboard_month_header_pattern)
            remember(pattern) { SimpleDateFormat(pattern, Locale.getDefault()).format(Date()) }
        }
        DashboardPage.WEEK -> stringResource(R.string.dashboard_week_title)
        DashboardPage.ALL -> stringResource(R.string.dashboard_all_title)
    }
    // Accrual model: period pages show the combined "paid so far / projected
    // total" figure; "All time" shows lifetime accrued only (no prediction).
    // All amounts are pre-converted into the base currency by
    // DashboardAggregation.compute — no currency mixing here.
    val paid = when (page) {
        DashboardPage.YEAR -> aggregates.yearAccruedInBaseCurrency
        DashboardPage.MONTH -> aggregates.monthAccruedInBaseCurrency
        DashboardPage.WEEK -> aggregates.weekAccruedInBaseCurrency
        DashboardPage.ALL -> aggregates.lifetimeAccruedInBaseCurrency
    }
    val predicted = when (page) {
        DashboardPage.YEAR -> aggregates.yearPredictedTotalInBaseCurrency
        DashboardPage.MONTH -> aggregates.monthPredictedTotalInBaseCurrency
        DashboardPage.WEEK -> aggregates.weekPredictedTotalInBaseCurrency
        DashboardPage.ALL -> null
    }
    // Figure is rendered as two separately colored Texts (see below); no
    // pre-concatenated string here.

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onExpand),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            // Two-tone figure: green paid amount, amber predicted amount.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.weight(3f)
            ) {
                Text(
                    text = aggregates.baseCurrency.format(paid),
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.paid,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                if (predicted != null) {
                    Text(
                        text = " / ",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    // Currency is stated once (on the paid figure); the
                    // predicted figure shows the plain number to avoid
                    // clipping on narrow screens ("32 054,19 CZK / 32 630,54").
                    Text(
                        text = aggregates.baseCurrency.formatNumber(predicted),
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.predicted,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
            Icon(
                imageVector = Icons.Default.ExpandMore,
                contentDescription = stringResource(R.string.dashboard_expand),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ──── Period header figure + top-costs card ───────────────────────────────────

/**
 * Combined paid/predicted header figure for one dashboard period.
 *
 * Renders the amount paid so far and (optionally) the predicted total for the
 * period, e.g. "10 100 Kč / 16 497 Kč", each with a small label underneath.
 * Amounts must already be converted into [baseCurrency] — no currency mixing.
 * The paid amount uses the palette's paid color (green), the predicted amount
 * the palette's predicted color (amber). Rendered directly, no entrance
 * animation.
 */
@Composable
internal fun PeriodHeaderFigure(
    accrued: Double,
    predicted: Double,
    baseCurrency: Currency,
    showPrediction: Boolean
) {
    val palette = LocalStatusPalette.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = baseCurrency.format(accrued),
                style = MaterialTheme.typography.headlineSmall,
                color = palette.paid,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(R.string.dashboard_chart_paid_so_far),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        if (showPrediction) {
            Text(
                text = "/",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // Currency is stated once (on the accrued figure); the
                // predicted figure shows the plain number so both fit on a
                // single line ("32 054,19 Kč / 32 630,54").
                Text(
                    text = baseCurrency.formatNumber(predicted),
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.predicted,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.dashboard_chart_projected_total),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Proportional cost bar. Total length is proportional to this service's period
 * total relative to the largest total in the list ([maxTotal]), so bar length
 * encodes cost magnitude. A neutral chart-track line is drawn across the full
 * bar width; on top of it: SOLID (paid, green) segment =
 * paid so far, DASHED (predicted, amber) segment = predicted remainder until
 * the period end. When [showPrediction] is false (lifetime view) the bar is
 * fully solid. Guards against division by zero (total <= 0 or maxTotal <= 0
 * draws nothing).
 */
@Composable
private fun PeriodCostBar(
    accrued: Double,
    predictedRemaining: Double,
    maxTotal: Double,
    showPrediction: Boolean
) {
    val palette = LocalStatusPalette.current
    val solidColor = palette.paid
    val predictedColor = palette.predicted
    val total = accrued + predictedRemaining
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
    ) {
        if (total <= 0.0 || maxTotal <= 0.0) return@Canvas
        val y = size.height / 2f
        val stroke = size.height
        val barWidth = size.width * (total / maxTotal).toFloat().coerceIn(0f, 1f)
        val paidWidth = barWidth * (accrued / total).toFloat().coerceIn(0f, 1f)
        // Neutral track behind both segments, across the full bar width.
        drawLine(
            color = palette.chartTrack,
            start = Offset(0f, y),
            end = Offset(barWidth, y),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        if (paidWidth > 0f) {
            drawLine(
                color = solidColor,
                start = Offset(0f, y),
                end = Offset(paidWidth, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
        if (showPrediction && predictedRemaining > 0.0) {
            drawLine(
                color = predictedColor,
                start = Offset(paidWidth, y),
                end = Offset(barWidth, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx()))
            )
        }
    }
}

/**
 * One top-3 cost row: rank badge, service name, the period TOTAL as the single
 * prominent amount, and a two-segment bar (paid vs predicted remainder).
 * The "(paid)" split is only surfaced as a subtle secondary label when there
 * is a predicted remainder — never repeat the identical number twice.
 */
@Composable
private fun TopCostsRow(
    index: Int,
    cost: PeriodCost,
    baseCurrency: Currency,
    showPrediction: Boolean,
    maxTotal: Double
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .semantics(mergeDescendants = true) {}
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${index + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = cost.subscription.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            // Show the paid split only when a predicted remainder exists;
            // otherwise the total alone is shown (avoids "317.11 €  317.11 €").
            if (cost.predictedRemainingInBaseCurrency > 0.005) {
                // Weighted + end-aligned so it can't starve the name column;
                // plain number only (no "dosud"/currency — the green bar encodes
                // paid-vs-projected and the total column states the currency),
                // e.g. "3 568,81".
                Text(
                    text = baseCurrency.formatNumber(cost.accruedInBaseCurrency),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = baseCurrency.format(cost.totalInBaseCurrency),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        PeriodCostBar(
            accrued = cost.accruedInBaseCurrency,
            predictedRemaining = cost.predictedRemainingInBaseCurrency,
            maxTotal = maxTotal,
            showPrediction = showPrediction
        )
    }
}

/**
 * Top-3 services card with per-service paid/predicted amounts and two-segment
 * bars. [showPrediction] = false renders the lifetime view (fully solid bars,
 * no predicted segment).
 */
@Composable
internal fun TopCostsCard(
    title: String,
    costs: List<PeriodCost>,
    baseCurrency: Currency,
    showPrediction: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (costs.isEmpty()) {
                Text(
                    text = stringResource(R.string.dashboard_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val maxTotal = costs.maxOfOrNull { it.totalInBaseCurrency } ?: 0.0
                costs.forEachIndexed { index, cost ->
                    TopCostsRow(index, cost, baseCurrency, showPrediction, maxTotal)
                }
            }
        }
    }
}