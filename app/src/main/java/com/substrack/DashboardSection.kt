package com.substrack

import android.content.Context
import com.substrack.data.DashboardPreference
import com.substrack.ui.theme.resolveIconResId
import android.os.Build
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import com.substrack.viewmodel.DashboardAggregates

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
    // Read the persisted page once and use it for both the pager and the
    // selected-page state, so the pager starts directly on the last-selected
    // page (no startup animation/flicker). Initialized from DashboardPreference
    // so the last selected page survives full app restarts (rememberSaveable
    // alone only covers config changes and process death).
    val context = LocalContext.current
    val initialPage = DashboardPreference.getSelectedPage(context)
    // Selected page is independent state: while collapsed the pager is not composed,
    // so pagerState.currentPage cannot be the source of truth (segment taps would
    // silently do nothing). The pager is kept in sync in both directions below.
    var selectedPage by rememberSaveable {
        mutableIntStateOf(initialPage)
    }
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { DashboardPage.entries.size })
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
            // Drop the initial snapshot: after process death the pagerState is fresh
            // (currentPage = 0) while selectedPage was restored from the saved state.
            // Without drop(1) this initial (false, 0) emission would immediately
            // overwrite the restored selectedPage, defeating rememberSaveable.
            .drop(1)
            .filter { (isScrolling, _) -> !isScrolling }
            .collect { (_, page) ->
                if (page != selectedPage) {
                    selectedPage = page
                    DashboardPreference.setSelectedPage(context, page)
                }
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
                    onClick = {
                        selectedPage = index
                        DashboardPreference.setSelectedPage(context, index)
                    },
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

// ──── Small helpers ───────────────────────────────────────────────────────────

@Composable
internal fun DashboardChip(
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
internal fun DashboardIcon(icon: String, contentDescription: String?, size: Dp) {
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