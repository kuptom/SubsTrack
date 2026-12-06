package com.substrack

import android.content.Context
import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.substrack.data.Currency
import com.substrack.viewmodel.DashboardAggregates
import com.substrack.viewmodel.WeeklyExpiry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pages of the dashboard section.
 */
enum class DashboardPage { YEAR, MONTH, WEEK }

/**
 * Horizontally-scrolling dashboard: yearly / monthly / weekly summary.
 *
 * All business logic (filtering, sorting, summing) is pre-computed in
 * [SubscriptionViewModel.dashboardAggregates]; this composable only renders.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardSection(
    aggregates: DashboardAggregates,
    totalsByCurrency: Map<String, Double>,
    modifier: Modifier = Modifier
) {
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { DashboardPage.values().size })
    val selectedPage = pagerState.currentPage
    val coroutineScope = rememberCoroutineScope()
    val reduceMotion = rememberReduceMotionEnabled()

    Column(modifier = modifier.fillMaxWidth()) {
        // Segmented control (M3 SingleChoiceSegmentedButtonRow, ≥48.dp by default)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            DashboardPage.values().forEachIndexed { index, page ->
                val label = when (page) {
                    DashboardPage.YEAR -> stringResource(R.string.dashboard_segment_year)
                    DashboardPage.MONTH -> stringResource(R.string.dashboard_segment_month)
                    DashboardPage.WEEK -> stringResource(R.string.dashboard_segment_week)
                }
                SegmentedButton(
                    selected = selectedPage == index,
                    onClick = {
                        coroutineScope.launch {
                            if (reduceMotion) {
                                pagerState.scrollToPage(index)
                            } else {
                                pagerState.animateScrollToPage(index)
                            }
                        }
                    },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = DashboardPage.values().size
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(text = label, maxLines = 1)
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        HorizontalPager(
            state = pagerState,
            pageSpacing = 8.dp,
            modifier = Modifier.fillMaxWidth().height(300.dp)
        ) { page ->
            when (page) {
                0 -> YearPage(aggregates, totalsByCurrency, reduceMotion)
                1 -> MonthPage(aggregates, reduceMotion)
                else -> WeekPage(aggregates)
            }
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

@Composable
private fun BigTotals(totalsByCurrency: Map<String, Double>, reduceMotion: Boolean) {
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

    val sortedEntries = remember(totalsByCurrency) {
        totalsByCurrency.entries.sortedByDescending { it.value }
    }
    val spec: AnimationSpec<Float> = if (reduceMotion) snap() else tween(700)
    sortedEntries.forEach { (code, total) ->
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
                color = if (sortedEntries.size == 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                fontSize = if (sortedEntries.size == 1) 36.sp else 28.sp
            )
        }
    }
}

// ──── YEAR page ───────────────────────────────────────────────────────────────

@Composable
private fun YearPage(
    aggregates: DashboardAggregates,
    totalsByCurrency: Map<String, Double>,
    reduceMotion: Boolean
) {
    val currentYear = remember { java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) }

    Column(
        modifier = Modifier
            .fillMaxSize()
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

        BigTotals(totalsByCurrency, reduceMotion)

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
                    aggregates.topAnnual.forEach { (sub, annualCost) ->
                        val currency = Currency.fromCode(sub.currency)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .semantics(mergeDescendants = true) {}
                        ) {
                            DashboardIcon(sub.icon, contentDescription = sub.name, size = 24.dp)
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
                                text = currency.format(annualCost),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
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
private fun MonthPage(aggregates: DashboardAggregates, reduceMotion: Boolean) {
    // Month header: pattern comes from strings.xml, formatter created once.
    val headerPattern = stringResource(R.string.dashboard_month_header_pattern)
    val locale = remember { Locale.getDefault() }
    val monthHeader = remember(headerPattern, locale) {
        SimpleDateFormat(headerPattern, locale).format(Date())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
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

        BigTotals(aggregates.monthTotalsByCurrency, reduceMotion)

        Spacer(modifier = Modifier.height(14.dp))

        // Footer chips
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DashboardChip(stringResource(R.string.dashboard_active_count, aggregates.activeSubs.size))
            DashboardChip(stringResource(R.string.dashboard_month_ending, aggregates.expiringThisMonthCount))
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Next expiry card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = stringResource(R.string.dashboard_next_expiry),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                val nearest = aggregates.nearestExpiry
                if (nearest == null) {
                    Text(
                        text = stringResource(R.string.dashboard_no_expiry),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val (earliest, days) = nearest
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics(mergeDescendants = true) {}
                    ) {
                        DashboardIcon(earliest.icon, contentDescription = earliest.name, size = 26.dp)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = earliest.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = stringResource(R.string.dashboard_days_left, days),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

// ──── WEEK page ───────────────────────────────────────────────────────────────

@Composable
private fun WeekPage(aggregates: DashboardAggregates) {
    val expiring = aggregates.expiringThisWeek
    val shown = remember(expiring) { expiring.take(4) }
    val moreCount = expiring.size - shown.size

    Column(
        modifier = Modifier
            .fillMaxSize()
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

        Text(
            text = stringResource(R.string.dashboard_weekly_ending, expiring.size),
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

@Composable
private fun WeekRow(item: WeeklyExpiry) {
    val sub = item.subscription
    val currency = Currency.fromCode(sub.currency)
    val whenText = if (item.daysUntilExpiry == 0) {
        stringResource(R.string.dashboard_today)
    } else {
        stringResource(R.string.dashboard_in_days, item.daysUntilExpiry)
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
            color = if (item.daysUntilExpiry == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (item.daysUntilExpiry == 0) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

// ──── Small helpers ───────────────────────────────────────────────────────────

@Composable
private fun DashboardChip(text: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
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
        Text(
            text = icon.ifBlank { "📌" },
            fontSize = (size.value / 1.7).sp,
            textAlign = TextAlign.Center
        )
    }
}
