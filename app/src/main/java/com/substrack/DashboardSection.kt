package com.substrack

import android.content.Context
import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.filter
import com.substrack.data.Currency
import com.substrack.viewmodel.DashboardAggregates
import com.substrack.viewmodel.PeriodCost
import com.substrack.viewmodel.WeeklyExpiry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pages of the dashboard section.
 */
enum class DashboardPage { YEAR, MONTH, WEEK, ALL }

/**
 * Horizontally-scrolling dashboard: yearly / monthly / weekly / all-time summary.
 *
 * All business logic (filtering, sorting, summing) is pre-computed in
 * [SubscriptionViewModel.dashboardAggregates]; this composable only renders.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardSection(
    aggregates: DashboardAggregates,
    /**
     * Per-currency totals from the ViewModel. Kept for API compatibility with
     * MainActivity; the accrual model no longer uses it — all dashboard amounts
     * come pre-converted via [DashboardAggregates] base-currency fields.
     */
    totalsByCurrency: Map<String, Double>,
    /** Minimum height of the pager pages; pages grow with content. Reduced in landscape/two-pane layouts. */
    pagerHeight: Dp = 300.dp,
    /** When true, the pager is hidden and only a compact summary row is shown. */
    collapsed: Boolean = false,
    /** Toggles between the collapsed summary row and the full pager. */
    onToggleCollapse: () -> Unit = {},
    /** When false, the swipe-to-collapse gesture on the root Column is disabled
     *  (e.g. two-pane layouts where the pane itself scrolls vertically). */
    collapseGestureEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { DashboardPage.entries.size })
    // Selected page is independent state: while collapsed the pager is not composed,
    // so pagerState.currentPage cannot be the source of truth (segment taps would
    // silently do nothing). The pager is kept in sync in both directions below.
    var selectedPage by remember { mutableIntStateOf(0) }
    val reduceMotion = rememberReduceMotionEnabled()

    // When expanded, move the pager to the selected page (segment tap or expand).
    LaunchedEffect(selectedPage, collapsed) {
        if (!collapsed) {
            if (reduceMotion) {
                pagerState.scrollToPage(selectedPage)
            } else {
                pagerState.animateScrollToPage(selectedPage)
            }
        }
    }

    // Sync segment highlight to the pager's *settled* page. By capturing
    // isScrollInProgress alongside currentPage in the same snapshot and filtering
    // out intermediate scroll states, we avoid the feedback loop where
    // animateScrollToPage's intermediate values corrupt selectedPage. This works
    // for both programmatic (segment tap) and user-initiated (swipe) scrolls.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress to pagerState.currentPage }
            .filter { (isScrolling, _) -> !isScrolling }
            .collect { (_, page) ->
                if (page != selectedPage) selectedPage = page
            }
    }

    val density = LocalDensity.current
    val swipeThresholdPx = remember(density) { with(density) { 48.dp.toPx() } }

    Column(
        modifier = modifier
            .fillMaxWidth()
            // Direction-aware swipe-to-collapse/expand on the root Column. Because this
            // detector sits on the parent, it receives all vertical drags (the pager
            // pages no longer scroll vertically); clicks cancel on drag-slop and
            // let this detector fire. A downward swipe past the threshold expands the
            // collapsed dashboard; an upward swipe past it collapses the expanded one.
            // `triggered` prevents a second toggle within the same gesture.
            // Disabled in two-pane layouts where the pane scrolls instead.
            .then(
                if (collapseGestureEnabled) {
                    Modifier.pointerInput(collapsed) {
                        var accumulated = 0f
                        var triggered = false
                        detectVerticalDragGestures(
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                if (triggered) return@detectVerticalDragGestures
                                accumulated += dragAmount
                                if (accumulated >= swipeThresholdPx && collapsed) {
                                    triggered = true
                                    onToggleCollapse()
                                } else if (accumulated <= -swipeThresholdPx && !collapsed) {
                                    triggered = true
                                    onToggleCollapse()
                                }
                            }
                        )
                    }
                } else {
                    Modifier
                }
            )
    ) {
        // Segmented control (M3 SingleChoiceSegmentedButtonRow, ≥48.dp by default)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            DashboardPage.entries.forEachIndexed { index, page ->
                val label = when (page) {
                    DashboardPage.YEAR -> stringResource(R.string.dashboard_segment_year)
                    DashboardPage.MONTH -> stringResource(R.string.dashboard_segment_month)
                    DashboardPage.WEEK -> stringResource(R.string.dashboard_segment_week)
                    DashboardPage.ALL -> stringResource(R.string.dashboard_segment_all)
                }
                SegmentedButton(
                    selected = selectedPage == index,
                    onClick = { selectedPage = index },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = DashboardPage.entries.size
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(text = label, maxLines = 1)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Collapsed: compact summary row; expanded: full pager with a collapse button.
        // A single AnimatedContent swaps the two states inside one container, so only
        // one animated block runs at a time (no layout bounce). snap() (no animation)
        // when the user has reduce motion enabled.
        val sizeSpec: FiniteAnimationSpec<IntSize> = if (reduceMotion) snap() else tween(300)
        val alphaSpec: FiniteAnimationSpec<Float> = if (reduceMotion) snap() else tween(300)

        AnimatedContent(
            targetState = collapsed,
            transitionSpec = {
                val enter = expandVertically(sizeSpec) + fadeIn(alphaSpec)
                val exit = shrinkVertically(sizeSpec) + fadeOut(alphaSpec)
                enter togetherWith exit
            },
            label = "dashboard_collapse"
        ) { isCollapsed ->
            if (isCollapsed) {
                CompactSummaryRow(
                    aggregates = aggregates,
                    selectedPage = selectedPage,
                    onExpand = onToggleCollapse
                )
            } else {
                Box {
                    // Design note: the vertical axis is dedicated to the collapse/expand
                    // gesture handled by the root Column's pointerInput detector, so the
                    // pages intentionally do NOT scroll vertically and must fit within
                    // pagerHeight (content taller than pagerHeight may clip). The
                    // horizontal axis switches periods via HorizontalPager.
                    HorizontalPager(
                        state = pagerState,
                        pageSpacing = 8.dp,
                        modifier = Modifier.fillMaxWidth().heightIn(min = pagerHeight)
                    ) { page ->
                        // Map via the enum itself (not raw indices) so reordering
                        // DashboardPage cannot silently misroute pages.
                        when (DashboardPage.entries.getOrElse(page) { DashboardPage.ALL }) {
                            DashboardPage.YEAR -> YearPage(aggregates, reduceMotion)
                            DashboardPage.MONTH -> MonthPage(aggregates, reduceMotion)
                            DashboardPage.WEEK -> WeekPage(aggregates, reduceMotion)
                            DashboardPage.ALL -> AllPage(aggregates)
                        }
                    }
                    IconButton(
                        onClick = onToggleCollapse,
                        modifier = Modifier.align(Alignment.TopEnd)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ExpandLess,
                            contentDescription = stringResource(R.string.dashboard_collapse)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact one-row summary shown while the dashboard is collapsed:
 * current page label + combined "paid so far / projected total" figure
 * (converted to the base currency) + expand icon. The whole row acts as the
 * expand trigger. "All time" shows the lifetime paid amount only.
 * The figure is two-tone: paid so far in the palette's paid color (green),
 * predicted total in the palette's predicted color (amber).
 */
@Composable
private fun CompactSummaryRow(
    aggregates: DashboardAggregates,
    selectedPage: Int,
    onExpand: () -> Unit
) {
    val palette = LocalStatusPalette.current
    val label = when (selectedPage) {
        0 -> {
            val year = remember { java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) }
            stringResource(
                R.string.dashboard_year_header,
                stringResource(R.string.dashboard_year_title),
                year
            )
        }
        1 -> {
            val pattern = stringResource(R.string.dashboard_month_header_pattern)
            remember(pattern) { SimpleDateFormat(pattern, Locale.getDefault()).format(Date()) }
        }
        2 -> stringResource(R.string.dashboard_week_title)
        else -> stringResource(R.string.dashboard_all_title)
    }
    // Accrual model: period pages show the combined "paid so far / projected
    // total" figure; "All time" shows lifetime accrued only (no prediction).
    // All amounts are pre-converted into the base currency by
    // DashboardAggregation.compute — no currency mixing here.
    val paid = when (selectedPage) {
        0 -> aggregates.yearAccruedInBaseCurrency
        1 -> aggregates.monthAccruedInBaseCurrency
        2 -> aggregates.weekAccruedInBaseCurrency
        else -> aggregates.lifetimeAccruedInBaseCurrency
    }
    val predicted = when (selectedPage) {
        0 -> aggregates.yearPredictedTotalInBaseCurrency
        1 -> aggregates.monthPredictedTotalInBaseCurrency
        2 -> aggregates.weekPredictedTotalInBaseCurrency
        else -> null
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
                    Text(
                        text = aggregates.baseCurrency.format(predicted),
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.predicted,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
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

/**
 * Whether the user enabled "Remove animations" (reduce motion) at the OS level.
 * Read once per composition key; Compose UI 1.7.x has no LocalAccessibilityManager.
 */
@Composable
private fun rememberReduceMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            am?.let { manager ->
                // AccessibilityManager#isReduceMotionEnabled() (API 30+) is not present in the
                // compile SDK stub jar available here, so invoke it reflectively. On devices
                // without the method this safely resolves to false.
                runCatching {
                    manager.javaClass.getMethod("isReduceMotionEnabled").invoke(manager) as? Boolean
                }.getOrDefault(false)
            } == true
        } else {
            false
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
private fun PeriodHeaderFigure(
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
                maxLines = 1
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
                Text(
                    text = baseCurrency.format(predicted),
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.predicted,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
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
                Text(
                    text = stringResource(
                        R.string.dashboard_row_paid_label,
                        baseCurrency.format(cost.accruedInBaseCurrency)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
private fun TopCostsCard(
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

// ──── YEAR page ───────────────────────────────────────────────────────────────

@Composable
private fun YearPage(
    aggregates: DashboardAggregates,
    reduceMotion: Boolean
) {
    val currentYear = remember { java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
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
private fun MonthPage(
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
 * One row of the "Expiring this month" card. Same visual pattern as [WeekRow],
 * but the urgency threshold is 3 days: 0 → "Today" (error), 1–3 → urgent
 * (tertiary), otherwise neutral. [WeekRow] itself is unchanged for the week page.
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
private fun WeekPage(
    aggregates: DashboardAggregates,
    reduceMotion: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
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
private fun AllPage(
    aggregates: DashboardAggregates
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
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

// ──── Small helpers ───────────────────────────────────────────────────────────

@Composable
private fun DashboardChip(
    text: String,
    backgroundColor: Color,
    contentColor: Color,
    icon: ImageVector
) {
    Surface(
        shape = CircleShape,
        color = backgroundColor,
        contentColor = contentColor
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DashboardIcon(icon: String, contentDescription: String?, size: Dp) {
    val context = LocalContext.current
    val resId = context.resolveIconResId(icon)
    if (resId != 0) {
        androidx.compose.foundation.Image(
            painter = painterResource(resId),
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(size)
        )
    } else {
        val desc = contentDescription
        Text(
            text = icon.ifBlank { "📌" },
            fontSize = (size.value / 1.7).sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics {
                set(SemanticsProperties.ContentDescription, listOfNotNull(desc))
            }
        )
    }
}
