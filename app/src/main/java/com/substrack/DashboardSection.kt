package com.substrack

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.substrack.data.ContractDurationType
import com.substrack.data.Currency
import com.substrack.data.Subscription
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.getAnnualizedCost
import com.substrack.data.getContractExpirationDate
import com.substrack.data.getRealMonthlyCost
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Pages of the dashboard section.
 */
enum class DashboardPage { YEAR, MONTH, WEEK }

/**
 * Horizontally-scrolling dashboard: yearly / monthly / weekly summary.
 */
@Composable
fun DashboardSection(
    subscriptions: List<Subscription>,
    totalsByCurrency: Map<String, Double>,
    modifier: Modifier = Modifier
) {
    var selectedPage by remember { mutableStateOf(0) }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { DashboardPage.values().size })

    LaunchedEffect(selectedPage) {
        pagerState.animateScrollToPage(selectedPage)
    }

    val activeSubs = remember(subscriptions) { subscriptions.filter { it.isActive } }
    val monthTotals = remember(activeSubs) {
        activeSubs.groupBy { it.currency }.mapValues { (_, subs) -> subs.sumOf { it.getRealMonthlyCost() } }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // Segmented control
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 1.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                DashboardPage.values().forEachIndexed { index, page ->
                    SegmentButton(
                        label = when (page) {
                            DashboardPage.YEAR -> stringResource(R.string.dashboard_segment_year)
                            DashboardPage.MONTH -> stringResource(R.string.dashboard_segment_month)
                            DashboardPage.WEEK -> stringResource(R.string.dashboard_segment_week)
                        },
                        active = selectedPage == index,
                        onClick = { selectedPage = index },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        HorizontalPager(
            state = pagerState,
            pageSpacing = 8.dp,
            onPageChanged = { selectedPage = it },
            modifier = Modifier.fillMaxWidth().height(300.dp)
        ) { page ->
            when (page) {
                0 -> YearPage(activeSubs, totalsByCurrency)
                1 -> MonthPage(activeSubs, monthTotals)
                else -> WeekPage(activeSubs)
            }
        }
    }
}

// ──── Segmented control button ─────────────────────────────────────────────────

@Composable
private fun SegmentButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        animationSpec = tween(400),
        label = "segmentContainer"
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(400),
        label = "segmentContent"
    )

    Surface(
        modifier = modifier.height(36.dp).clip(RoundedCornerShape(18.dp)),
        color = containerColor,
        onClick = onClick
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                maxLines = 1,
                textAlign = TextAlign.Center,
                fontSize = 13.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                color = contentColor
            )
        }
    }
}

// ──── Shared animated totals ──────────────────────────────────────────────────

@Composable
private fun BigTotals(totalsByCurrency: Map<String, Double>) {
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

    val sortedEntries = totalsByCurrency.entries.sortedByDescending { it.value }
    sortedEntries.forEach { (code, total) ->
        val currency = Currency.fromCode(code)
        val animated = animateFloatAsState(
            targetValue = total.toFloat(),
            animationSpec = tween(700),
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

// ──── YEAR page ───────────────────────────────────────────────────────────────

@Composable
private fun YearPage(
    activeSubs: List<Subscription>,
    totalsByCurrency: Map<String, Double>
) {
    val currentYear = Calendar.getInstance().get(Calendar.YEAR)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "${stringResource(R.string.dashboard_year_title)} $currentYear",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Normal
        )

        Spacer(modifier = Modifier.height(12.dp))

        BigTotals(totalsByCurrency)

        Spacer(modifier = Modifier.height(14.dp))

        // Top 3 by annualized cost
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
                if (activeSubs.isEmpty()) {
                    Text(
                        text = stringResource(R.string.dashboard_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    activeSubs
                        .sortedByDescending { it.getAnnualizedCost() }
                        .take(3)
                        .forEach { sub ->
                            val currency = Currency.fromCode(sub.currency)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            ) {
                                DashboardIcon(sub.icon, size = 24.dp)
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
                                    text = currency.format(sub.getAnnualizedCost()),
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
            text = stringResource(R.string.dashboard_active_subs, activeSubs.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ──── MONTH page ──────────────────────────────────────────────────────────────

@Composable
private fun MonthPage(
    activeSubs: List<Subscription>,
    monthTotals: Map<String, Double>
) {
    val now = Calendar.getInstance()
    val monthName = SimpleDateFormat("MMMM", Locale("cs")).format(now.time)
    val year = now.get(Calendar.YEAR)
    val month = now.get(Calendar.MONTH)

    val expiringThisMonth = activeSubs.count { sub ->
        if (sub.contractDurationType == ContractDurationType.INDEFINITE) return@count false
        val expiry = sub.getContractExpirationDate()
        val expCal = Calendar.getInstance().apply { timeInMillis = expiry }
        expCal.get(Calendar.YEAR) == year && expCal.get(Calendar.MONTH) == month
    }

    val earliest = activeSubs
        .filter { it.contractDurationType != ContractDurationType.INDEFINITE }
        .minByOrNull { it.daysUntilContractExpiry() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "$monthName $year",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Normal
        )

        Spacer(modifier = Modifier.height(12.dp))

        BigTotals(monthTotals)

        Spacer(modifier = Modifier.height(14.dp))

        // Footer chips
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DashboardChip(stringResource(R.string.dashboard_active_count, activeSubs.size))
            DashboardChip(stringResource(R.string.dashboard_month_ending, expiringThisMonth))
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
                if (earliest == null) {
                    Text(
                        text = "Žádná expirace",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val days = earliest.daysUntilContractExpiry()
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        DashboardIcon(earliest.icon, size = 26.dp)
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
private fun WeekPage(activeSubs: List<Subscription>) {
    val expiring = activeSubs
        .filter { it.contractDurationType != ContractDurationType.INDEFINITE }
        .map { it to it.daysUntilContractExpiry() }
        .filter { (_, days) -> days in 0..7 }
        .sortedBy { (_, days) -> days }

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
            expiring.take(4).forEach { (sub, days) ->
                WeekRow(sub, days)
            }
            if (expiring.size > 4) {
                Text(
                    text = "+${expiring.size - 4} další",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun WeekRow(sub: Subscription, days: Int) {
    val currency = Currency.fromCode(sub.currency)
    val whenText = if (days == 0) "Dnes" else "v $days dnech"

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        DashboardIcon(sub.icon, size = 24.dp)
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
                text = currency.format(sub.getRealMonthlyCost()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = whenText,
            style = MaterialTheme.typography.bodySmall,
            color = if (days == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (days == 0) FontWeight.SemiBold else FontWeight.Normal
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
private fun DashboardIcon(icon: String, size: Dp) {
    val context = LocalContext.current
    val resId = context.resolveIconResId(icon)
    if (resId != 0) {
        Icon(
            Icons.Default.Subscriptions,
            contentDescription = null,
            modifier = Modifier.size(size),
            tint = Color.Unspecified
        )
    } else {
        Text(
            text = icon.ifBlank { "📌" },
            fontSize = (size.value / 1.7).sp,
            textAlign = TextAlign.Center
        )
    }
}
package com.substrack

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.substrack.data.ContractDurationType
import com.substrack.data.Currency
import com.substrack.data.Subscription
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.getAnnualizedCost
import com.substrack.data.getContractExpirationDate
import com.substrack.data.getRealMonthlyCost
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Pages of the dashboard section.
 */
enum class DashboardPage { YEAR, MONTH, WEEK }

/**
 * Horizontally-scrolling dashboard: yearly / monthly / weekly summary.
 */
@Composable
fun DashboardSection(
    subscriptions: List<Subscription>,
    totalsByCurrency: Map<String, Double>,
    modifier: Modifier = Modifier
) {
    var selectedPage by remember { mutableStateOf(0) }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { DashboardPage.values().size })

    LaunchedEffect(selectedPage) {
        pagerState.animateScrollToPage(selectedPage)
    }

    val activeSubs = remember(subscriptions) { subscriptions.filter { it.isActive } }
    val monthTotals = remember(activeSubs) {
        activeSubs.groupBy { it.currency }.mapValues { (_, subs) -> subs.sumOf { it.getRealMonthlyCost() } }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // Segmented control
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 1.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                DashboardPage.values().forEachIndexed { index, page ->
                    SegmentButton(
                        label = when (page) {
                            DashboardPage.YEAR -> stringResource(R.string.dashboard_segment_year)
                            DashboardPage.MONTH -> stringResource(R.string.dashboard_segment_month)
                            DashboardPage.WEEK -> stringResource(R.string.dashboard_segment_week)
                        },
                        active = selectedPage == index,
                        onClick = { selectedPage = index },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        HorizontalPager(
            state = pagerState,
            pageSpacing = 8.dp,
            onPageChanged = { selectedPage = it },
            modifier = Modifier.fillMaxWidth().height(300.dp)
        ) { page ->
            when (page) {
                0 -> YearPage(activeSubs, totalsByCurrency)
                1 -> MonthPage(activeSubs, monthTotals)
                else -> WeekPage(activeSubs)
            }
        }
    }
}

// ──── Segmented control button ─────────────────────────────────────────────────

@Composable
private fun SegmentButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        animationSpec = tween(400),
        label = "segmentContainer"
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(400),
        label = "segmentContent"
    )

    Surface(
        modifier = modifier.height(36.dp).clip(RoundedCornerShape(18.dp)),
        color = containerColor,
        onClick = onClick
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                maxLines = 1,
                textAlign = TextAlign.Center,
                fontSize = 13.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                color = contentColor
            )
        }
    }
}

// ──── Shared animated totals ──────────────────────────────────────────────────

@Composable
private fun BigTotals(totalsByCurrency: Map<String, Double>) {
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

    val sortedEntries = totalsByCurrency.entries.sortedByDescending { it.value }
    sortedEntries.forEach { (code, total) ->
        val currency = Currency.fromCode(code)
        val animated = animateFloatAsState(
            targetValue = total.toFloat(),
            animationSpec = tween(700),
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

// ──── YEAR page ───────────────────────────────────────────────────────────────

@Composable
private fun YearPage(
    activeSubs: List<Subscription>,
    totalsByCurrency: Map<String, Double>
) {
    val currentYear = Calendar.getInstance().get(Calendar.YEAR)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "${stringResource(R.string.dashboard_year_title)} $currentYear",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Normal
        )

        Spacer(modifier = Modifier.height(12.dp))

        BigTotals(totalsByCurrency)

        Spacer(modifier = Modifier.height(14.dp))

        // Top 3 by annualized cost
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
                if (activeSubs.isEmpty()) {
                    Text(
                        text = stringResource(R.string.dashboard_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    activeSubs
                        .sortedByDescending { it.getAnnualizedCost() }
                        .take(3)
                        .forEach { sub ->
                            val currency = Currency.fromCode(sub.currency)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            ) {
                                DashboardIcon(sub.icon, size = 24.dp)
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
                                    text = currency.format(sub.getAnnualizedCost()),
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
            text = stringResource(R.string.dashboard_active_subs, activeSubs.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ──── MONTH page ──────────────────────────────────────────────────────────────

@Composable
private fun MonthPage(
    activeSubs: List<Subscription>,
    monthTotals: Map<String, Double>
) {
    val now = Calendar.getInstance()
    val monthName = SimpleDateFormat("MMMM", Locale("cs")).format(now.time)
    val year = now.get(Calendar.YEAR)
    val month = now.get(Calendar.MONTH)

    val expiringThisMonth = activeSubs.count { sub ->
        if (sub.contractDurationType == ContractDurationType.INDEFINITE) return@count false
        val expiry = sub.getContractExpirationDate()
        val expCal = Calendar.getInstance().apply { timeInMillis = expiry }
        expCal.get(Calendar.YEAR) == year && expCal.get(Calendar.MONTH) == month
    }

    val earliest = activeSubs
        .filter { it.contractDurationType != ContractDurationType.INDEFINITE }
        .minByOrNull { it.daysUntilContractExpiry() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "$monthName $year",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Normal
        )

        Spacer(modifier = Modifier.height(12.dp))

        BigTotals(monthTotals)

        Spacer(modifier = Modifier.height(14.dp))

        // Footer chips
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DashboardChip(stringResource(R.string.dashboard_active_count, activeSubs.size))
            DashboardChip(stringResource(R.string.dashboard_month_ending, expiringThisMonth))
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
                if (earliest == null) {
                    Text(
                        text = "Žádná expirace",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val days = earliest.daysUntilContractExpiry()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DashboardIcon(earliest.icon, size = 26.dp)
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
private fun WeekPage(activeSubs: List<Subscription>) {
    val expiring = activeSubs
        .filter { it.contractDurationType != ContractDurationType.INDEFINITE }
        .map { it to it.daysUntilContractExpiry() }
        .filter { (_, days) -> days in 0..7 }
        .sortedBy { (_, days) -> days }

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
            expiring.take(4).forEach { (sub, days) ->
                WeekRow(sub, days)
            }
            if (expiring.size > 4) {
                Text(
                    text = "+${expiring.size - 4} další",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun WeekRow(sub: Subscription, days: Int) {
    val currency = Currency.fromCode(sub.currency)
    val whenText = if (days == 0) "Dnes" else "v $days dnech"

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        DashboardIcon(sub.icon, size = 24.dp)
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
                text = currency.format(sub.getRealMonthlyCost()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = whenText,
            style = MaterialTheme.typography.bodySmall,
            color = if (days == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (days == 0) FontWeight.SemiBold else FontWeight.Normal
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
private fun DashboardIcon(icon: String, size: Dp) {
    val context = LocalContext.current
    val resId = context.resolveIconResId(icon)
    if (resId != 0) {
        androidx.compose.foundation.Image(
            painter = painterResource(resId),
            contentDescription = null,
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
