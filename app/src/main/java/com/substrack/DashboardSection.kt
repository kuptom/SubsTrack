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
import androidx.compose.material.icons.filled.Subscriptions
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.substrack.data.ExchangeRateCalculator
import com.substrack.data.ExchangeRatePreference
import com.substrack.viewmodel.DashboardAggregates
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
    totalsByCurrency: Map<String, Double>,
    /** Minimum height of the pager pages; pages grow with content. Reduced in landscape/two-pane layouts. */
    pagerHeight: Dp = 300.dp,
    /** When true, the pager is hidden and only a compact summary row is shown. */
    collapsed: Boolean = false,
    /** Toggles between the collapsed summary row and the full pager. */
    onToggleCollapse: () -> Unit = {},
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

    // User-editable exchange rates ("CZK per 1 unit of currency") used to convert
    // multi-currency totals into [DashboardAggregates.baseCurrency]. Collected here
    // so callers (MainActivity) don't need to thread them through.
    val context = LocalContext.current
    val ratesToCzk by ExchangeRatePreference.getRatesFlow(context).collectAsState(
        initial = ExchangeRatePreference.getRatesToCzk(context)
    )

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
            .pointerInput(collapsed) {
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
                    totalsByCurrency = totalsByCurrency,
                    ratesToCzk = ratesToCzk,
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
                            DashboardPage.YEAR -> YearPage(aggregates, totalsByCurrency, ratesToCzk, reduceMotion)
                            DashboardPage.MONTH -> MonthPage(aggregates, ratesToCzk, reduceMotion)
                            DashboardPage.WEEK -> WeekPage(aggregates, ratesToCzk, reduceMotion)
                            DashboardPage.ALL -> AllPage(aggregates, ratesToCzk, reduceMotion)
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
 * current page label + total amount (converted to the base currency) + expand icon.
 * The whole row acts as the expand trigger.
 */
@Composable
private fun CompactSummaryRow(
    aggregates: DashboardAggregates,
    totalsByCurrency: Map<String, Double>,
    ratesToCzk: Map<String, Double>,
    selectedPage: Int,
    onExpand: () -> Unit
) {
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
    // Total shown must match the selected page: year → annual cost,
    // month → real monthly cost, week → monthly cost of contracts expiring this week,
    // all → lifetime spend across every tracked subscription.
    // All converted into the base currency.
    val total = remember(selectedPage, totalsByCurrency, aggregates, ratesToCzk) {
        when (selectedPage) {
            0 -> ExchangeRateCalculator.convertAll(totalsByCurrency, aggregates.baseCurrency, ratesToCzk)
            1 -> aggregates.monthTotalsInBaseCurrency
            2 -> aggregates.expiringThisWeek.sumOf { item ->
                ExchangeRateCalculator.convert(
                    item.monthlyCost,
                    Currency.fromCode(item.subscription.currency),
                    aggregates.baseCurrency,
                    ratesToCzk
                )
            }
            else -> aggregates.lifetimeSpentInBaseCurrency
        }
    }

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
            Text(
                text = aggregates.baseCurrency.format(total),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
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

// ──── Shared animated totals ──────────────────────────────────────────────────

/**
 * Renders the dashboard total as ONE animated number.
 *
 * - Empty totals → "—" placeholder.
 * - Single currency → formatted in that currency (unchanged behaviour).
 * - Multiple currencies → converted into [baseCurrency] via
 *   [ExchangeRateCalculator.convertAll] and shown as a single number, with a
 *   small caption explaining the conversion.
 */
@Composable
private fun BigTotals(
    totalsByCurrency: Map<String, Double>,
    baseCurrency: Currency,
    ratesToCzk: Map<String, Double>,
    reduceMotion: Boolean,
    /**
     * Pre-computed converted total (e.g. [DashboardAggregates.monthTotalsInBaseCurrency]).
     * When non-null, it is used instead of recomputing the conversion here, keeping
     * the ViewModel as the single source of truth.
     */
    precomputedTotal: Double? = null
) {
    if (totalsByCurrency.isEmpty()) {
        Text(
            text = "—",
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
            fontSize = 36.sp
        )
        return
    }

    val spec: AnimationSpec<Float> = if (reduceMotion) snap() else tween(700)

    if (totalsByCurrency.size == 1) {
        val (code, total) = totalsByCurrency.entries.first()
        val currency = Currency.fromCode(code)
        // Key by currency code so the animator is never reassigned by list position.
        key(code) {
            val animated = animateFloatAsState(
                targetValue = total.toFloat(),
                animationSpec = spec,
                label = "total_$code"
            )
            Text(
                text = currency.format(animated.value.toDouble()),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                fontSize = 36.sp
            )
        }
        return
    }

    // Multiple currencies: convert everything into the base currency and show one number.
    val computed = remember(totalsByCurrency, baseCurrency, ratesToCzk) {
        ExchangeRateCalculator.convertAll(totalsByCurrency, baseCurrency, ratesToCzk)
    }
    val converted = precomputedTotal ?: computed
    val animated = animateFloatAsState(
        targetValue = converted.toFloat(),
        animationSpec = spec,
        label = "total_base"
    )
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = baseCurrency.format(animated.value.toDouble()),
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            fontSize = 36.sp
        )
        Text(
            text = stringResource(R.string.dashboard_totals_converted_note, baseCurrency.code),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ──── YEAR page ───────────────────────────────────────────────────────────────

@Composable
private fun YearPage(
    aggregates: DashboardAggregates,
    totalsByCurrency: Map<String, Double>,
    ratesToCzk: Map<String, Double>,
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

        BigTotals(totalsByCurrency, aggregates.baseCurrency, ratesToCzk, reduceMotion)

        Spacer(modifier = Modifier.height(14.dp))

        // Top 3 by annualized cost (pre-computed in the ViewModel)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = stringResource(R.string.dashboard_top_by_annual),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (aggregates.topAnnual.isEmpty()) {
                    Text(
                        text = stringResource(R.string.dashboard_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val maxAnnual = aggregates.topAnnual.maxOfOrNull { it.second } ?: 0.0
                    // annualCost is already converted into the base currency by
                    // DashboardAggregation.compute; rank, bar and amount all use it.
                    aggregates.topAnnual.forEachIndexed { index, (sub, annualCost) ->
                        val fraction = if (maxAnnual > 0) {
                            (annualCost / maxAnnual).toFloat().coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .semantics(mergeDescendants = true) {}
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // Rank badge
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
                                    text = sub.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = aggregates.baseCurrency.format(annualCost),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            // Relative-cost bar (relative to the most expensive of the top 3)
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f),
                                gapSize = 0.dp
                            )
                        }
                    }
                }
            }
        }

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
    ratesToCzk: Map<String, Double>,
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

        BigTotals(
            aggregates.monthTotalsByCurrency,
            aggregates.baseCurrency,
            ratesToCzk,
            reduceMotion,
            precomputedTotal = aggregates.monthTotalsInBaseCurrency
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
    ratesToCzk: Map<String, Double>,
    reduceMotion: Boolean
) {
    val expiring = aggregates.expiringThisWeek
    val shown = remember(expiring) { expiring.take(4) }
    val moreCount = expiring.size - shown.size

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

        Text(
            text = pluralStringResource(R.plurals.dashboard_weekly_ending, expiring.size, expiring.size),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )

        Spacer(modifier = Modifier.height(10.dp))

        if (expiring.isEmpty()) {
            Icon(
                imageVector = Icons.Default.Subscriptions,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.dashboard_no_weekly_ending),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            // Financial summary: total monthly cost of expiring subscriptions,
            // converted into the base currency by BigTotals.
            val weeklyTotals = remember(expiring) {
                expiring
                    .groupBy { it.subscription.currency }
                    .mapValues { (_, items) -> items.sumOf { it.monthlyCost } }
            }
            Text(
                text = stringResource(R.string.dashboard_weekly_total),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            BigTotals(weeklyTotals, aggregates.baseCurrency, ratesToCzk, reduceMotion)

            Spacer(modifier = Modifier.height(12.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    shown.forEach { item ->
                        WeekRow(item)
                    }
                    if (moreCount > 0) {
                        Text(
                            text = stringResource(R.string.dashboard_more, moreCount),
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

@Composable
private fun WeekRow(item: WeeklyExpiry) {
    val sub = item.subscription
    val currency = Currency.fromCode(sub.currency)
    val whenText = if (item.daysUntilExpiry == 0) {
        stringResource(R.string.dashboard_today)
    } else {
        pluralStringResource(R.plurals.dashboard_in_days, item.daysUntilExpiry, item.daysUntilExpiry)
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
            color = when (item.daysUntilExpiry) {
                0 -> MaterialTheme.colorScheme.error
                1 -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            fontWeight = when (item.daysUntilExpiry) {
                0 -> FontWeight.Bold
                1 -> FontWeight.SemiBold
                else -> FontWeight.Normal
            }
        )
    }
}

// ──── ALL page ────────────────────────────────────────────────────────────────

/**
 * "All time" page: lifetime totals across EVERY tracked subscription
 * (active, suspended and terminated alike), the top-3 services by lifetime
 * cost, and the total number of tracked services. Mirrors [YearPage]'s skeleton.
 *
 * All amounts come pre-computed from [DashboardAggregates]:
 * - [DashboardAggregates.lifetimeSpentByCurrency] / [DashboardAggregates.lifetimeSpentInBaseCurrency]
 * - [DashboardAggregates.topLifetime] (already converted into the base currency)
 * - [DashboardAggregates.totalTrackedCount]
 */
@Composable
private fun AllPage(
    aggregates: DashboardAggregates,
    ratesToCzk: Map<String, Double>,
    reduceMotion: Boolean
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

        BigTotals(
            aggregates.lifetimeSpentByCurrency,
            aggregates.baseCurrency,
            ratesToCzk,
            reduceMotion,
            precomputedTotal = aggregates.lifetimeSpentInBaseCurrency
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Top 3 by lifetime cost (pre-computed in the ViewModel, all statuses)
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = stringResource(R.string.dashboard_top_lifetime),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (aggregates.topLifetime.isEmpty()) {
                    Text(
                        text = stringResource(R.string.dashboard_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val maxLifetime = aggregates.topLifetime.maxOfOrNull { it.second } ?: 0.0
                    // Lifetime spend is already converted into the base currency by
                    // DashboardAggregation.compute; rank, bar and amount all use it.
                    aggregates.topLifetime.forEachIndexed { index, (sub, lifetimeCost) ->
                        val fraction = if (maxLifetime > 0) {
                            (lifetimeCost / maxLifetime).toFloat().coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .semantics(mergeDescendants = true) {}
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // Rank badge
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
                                    text = sub.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = aggregates.baseCurrency.format(lifetimeCost),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            // Relative-cost bar (relative to the most expensive of the top 3)
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f),
                                gapSize = 0.dp
                            )
                        }
                    }
                }
            }
        }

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
