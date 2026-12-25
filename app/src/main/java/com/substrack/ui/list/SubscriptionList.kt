package com.substrack.ui.list

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.substrack.LocalStatusPalette
import com.substrack.R
import com.substrack.data.ContractDurationType
import com.substrack.data.PaymentFrequency
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionStatus
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.formatContractExpiryDate
import com.substrack.data.getAnnualizedCost
import com.substrack.data.isWithinCancellationWindow
import com.substrack.ui.theme.resolveIconResId
import com.substrack.util.DateUtils

// ──── Subscription List ────────────────────────────────────────────────────────
@Composable
fun SubscriptionList(
    subscriptions: List<Subscription>,
    filterActive: Boolean = false,
    onResetFilters: () -> Unit = {},
    onSubscriptionClick: (Subscription) -> Unit,
    onSubscriptionLongClick: (Subscription) -> Unit = {},
    selectionMode: Boolean = false,
    selectedIds: Set<Long> = emptySet(),
    modifier: Modifier = Modifier.fillMaxSize(),
    /** True until the ViewModel has emitted data — suppresses the empty-state flash. */
    isLoading: Boolean = false
) {
    // While loading, render nothing instead of the "no subscriptions" empty
    // state (cold-start would otherwise flash it before the first DAO emission).
    if (isLoading) return

    if (subscriptions.isEmpty()) {
        if (filterActive) {
            // Raw list is non-empty but the filter removed everything —
            // offer a dedicated state with a one-tap reset.
            FilterEmptyState(onResetFilters = onResetFilters)
        } else {
            EmptyState()
        }
    } else {
        // Sorting and currency conversion happen in SubscriptionViewModel
        // (sortedSubscriptions) — the UI layer only renders the list as given.
        val hapticFeedback = LocalHapticFeedback.current
        LazyColumn(
            modifier = modifier,
            // Extra bottom padding so the last card can scroll fully above the
            // FAB (56.dp) + Scaffold margins; shared by portrait and two-pane.
            contentPadding = PaddingValues(top = 8.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(subscriptions, key = { it.id }) { subscription ->
                SubscriptionItem(
                    subscription = subscription,
                    selectionMode = selectionMode,
                    selected = subscription.id in selectedIds,
                    onCardClick = { onSubscriptionClick(subscription) },
                    onCardLongClick = {
                        // Haptic feedback fires only when the long press actually
                        // starts selection (already in selection mode it's a no-op).
                        if (!selectionMode) {
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            onSubscriptionLongClick(subscription)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * Empty state shown when the subscription list is non-empty but the active
 * filter excludes everything. Offers a one-tap reset instead of the generic
 * "no subscriptions" state.
 */
@Composable
fun FilterEmptyState(onResetFilters: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp)
    ) {
        Icon(
            imageVector = Icons.Default.FilterList,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.filter_empty_title),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            style = MaterialTheme.typography.bodyLarge
        )
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = onResetFilters) {
            Text(stringResource(R.string.filter_reset))
        }
    }
}

@Composable
fun EmptyState() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp)
    ) {
        Icon(
            imageVector = Icons.Default.CalendarMonth,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.no_subscriptions),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

// ──── Subscription Item ────────────────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SubscriptionItem(
    subscription: Subscription,
    onCardClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onCardLongClick: () -> Unit = {}
) {
    val daysLeft = subscription.daysUntilContractExpiry()
    // Captured outside the semantics lambda: inside it, `selected` would
    // resolve to the SemanticsPropertyReceiver property, not the parameter.
    val isSelected = selected
    val cardState = resolveCardState(subscription)
    val statusColor = cardState.color
    val isActive = subscription.status == SubscriptionStatus.ACTIVE

    // Whole card opens the Subscription actions sheet (edit / delete live there).
    // In selection mode a tap toggles selection (caller decides) and the long
    // press is disabled — selection mode is exited via the toolbar / Back.
    Card(
        modifier = modifier
            .combinedClickable(
                onClick = onCardClick,
                onLongClick = if (selectionMode) null else onCardLongClick
            )
            // Expose the selection state so TalkBack announces "Selected" on
            // checked cards (a11y equivalent of the visual checkbox/border).
            .semantics(mergeDescendants = true) {
                if (selectionMode) this.selected = isSelected
            },
        colors = CardDefaults.cardColors(
            // Opaque blend of the state color into the surface: a subtle tint that
            // reads as healthy / warning / urgent / paused / ended in both themes.
            // Selected cards get a stronger primary tint so the selection stands
            // out over the status tint.
            containerColor = if (selected) {
                lerp(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.primary, 0.12f)
            } else {
                lerp(MaterialTheme.colorScheme.surface, statusColor, 0.07f)
            }
        ),
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        // IntrinsicSize.Min lets the wrap-content Card give the Row a definite
        // height so the accent stripe can fill it (fillMaxHeight alone is a no-op
        // under infinite max-height constraints).
        Row(modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
        ) {
            // Accent stripe: the strongest at-a-glance state signal; the Card clips
            // it to its rounded corners.
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(5.dp)
                    .background(statusColor)
            )
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    // Selection checkbox — only rendered in bulk-selection mode.
                    if (selectionMode) {
                        Checkbox(checked = selected, onCheckedChange = null)
                    }
                    // Icon (drawable for predefined services, emoji for custom).
                    // Desaturated + dimmed while the subscription is not ACTIVE.
                    if (subscription.icon.isNotBlank()) {
                        val context = LocalContext.current
                        val iconResId = context.resolveIconResId(subscription.icon)
                        if (iconResId != 0) {
                            Image(
                                painter = painterResource(iconResId),
                                contentDescription = null,
                                colorFilter = if (isActive) null else ColorFilter.colorMatrix(
                                    ColorMatrix().apply { setToSaturation(0f) }
                                ),
                                modifier = Modifier
                                    .size(32.dp)
                                    .then(if (isActive) Modifier else Modifier.alpha(0.6f))
                            )
                        } else {
                            Text(
                                text = subscription.icon,
                                fontSize = 32.sp,
                                modifier = Modifier
                                    .width(48.dp)
                                    .then(if (isActive) Modifier else Modifier.alpha(0.6f)),
                                textAlign = TextAlign.Center
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                    Column(
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = subscription.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val curr = com.substrack.data.Currency.fromCode(subscription.currency)
                        Text(
                            text = "${curr.format(subscription.paymentAmount)} / ${
                                when (subscription.paymentFrequency) {
                                    PaymentFrequency.DAILY -> stringResource(R.string.payment_frequency_daily)
                                    PaymentFrequency.WEEKLY -> stringResource(R.string.payment_frequency_weekly)
                                    PaymentFrequency.MONTHLY -> stringResource(R.string.payment_frequency_monthly)
                                    PaymentFrequency.YEARLY -> stringResource(R.string.payment_frequency_yearly)
                                }
                            } · ${curr.format(subscription.getAnnualizedCost())}${stringResource(R.string.per_year_suffix)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    // Status chip: colored pill naming the lifecycle / urgency state.
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .background(statusColor.copy(alpha = 0.16f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = cardState.chipLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = statusColor,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Status row: prolongation + reminder state for ACTIVE contracts with
                // an end date. INDEFINITE contracts carry no expiry info (chip only);
                // expired contracts show just their expiry date in the urgent color.
                // SUSPENDED / TERMINATED are covered by the chip alone.
                val showStatusRow = isActive &&
                    subscription.contractDurationType != ContractDurationType.INDEFINITE
                if (showStatusRow) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(statusColor, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        if (daysLeft < 0) {
                            // Expired: only the expiry date, in the urgent color.
                            Text(
                                text = subscription.formatContractExpiryDate(),
                                style = MaterialTheme.typography.bodySmall,
                                color = statusColor,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            // Single source of truth: reminderDaysBefore (the legacy
                            // reminderType/customReminderDays columns no longer drive
                            // reminder behavior).
                            val reminderDays = subscription.reminderDaysBefore
                            val snoozedUntil = subscription.dismissedUntil?.takeIf { it > System.currentTimeMillis() }
                            // daysUntilContractExpiry returns 0 for "expires today", so the
                            // "today" boundary is daysLeft == 0 (was off-by-one at == 1).
                            val prolongationPart = if (daysLeft == 0) {
                                stringResource(R.string.prolongation_today)
                            } else {
                                pluralStringResource(R.plurals.prolongation_upcoming, daysLeft, daysLeft)
                            }
                            // Compact reminder suffix: the full sentences
                            // ("Prodloužení dnes! · Připomenutí ODESLÁNO") ellipsize
                            // mid-word on narrow cards, so use short language-neutral
                            // markers when inside the reminder window and keep the
                            // explicit date only for the snoozed case.
                            val reminderPart = if (snoozedUntil != null) {
                                stringResource(R.string.reminder_snoozed_until, DateUtils.formatDateTime(snoozedUntil))
                            } else if (daysLeft <= reminderDays) {
                                if (subscription.lastNotifiedDate != null) "✓" else "⏰"
                            } else {
                                pluralStringResource(R.plurals.reminder_in_days, daysLeft - reminderDays, daysLeft - reminderDays)
                            }
                            // TalkBack reads "✓"/"⏰" literally; when a glyph marker is
                            // shown, override the announced text with the spoken form.
                            val spokenMarker: String? = if (snoozedUntil == null && daysLeft <= reminderDays) {
                                if (subscription.lastNotifiedDate != null) {
                                    stringResource(R.string.reminder_marker_sent)
                                } else {
                                    stringResource(R.string.reminder_marker_active)
                                }
                            } else {
                                null
                            }
                            Text(
                                text = "$prolongationPart · $reminderPart",
                                style = MaterialTheme.typography.bodySmall,
                                color = statusColor,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .then(
                                        if (spokenMarker != null) {
                                            Modifier.semantics {
                                                contentDescription = "$prolongationPart · $spokenMarker"
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = subscription.formatContractExpiryDate(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Visual state of a subscription card: the single source of truth for the accent
 * stripe, card tint, status chip and status-row dot, so every card visual agrees
 * on the state in both light and dark themes.
 */
private data class CardVisualState(
    val color: Color,
    val chipLabel: String,
)

@Composable
private fun resolveCardState(subscription: Subscription): CardVisualState {
    val palette = LocalStatusPalette.current
    val daysLeft = subscription.daysUntilContractExpiry()
    val isInWindow = subscription.isWithinCancellationWindow()
    return when {
        subscription.status == SubscriptionStatus.SUSPENDED ->
            CardVisualState(palette.paused, stringResource(R.string.status_suspended))
        subscription.status == SubscriptionStatus.TERMINATED ->
            CardVisualState(palette.ended, stringResource(R.string.status_terminated))
        subscription.contractDurationType == ContractDurationType.INDEFINITE ->
            CardVisualState(palette.ok, stringResource(R.string.contract_duration_indefinite))
        daysLeft < 0 ->
            CardVisualState(palette.urgent, stringResource(R.string.status_expired))
        isInWindow && daysLeft <= 1 ->
            CardVisualState(palette.urgent, stringResource(R.string.status_urgent))
        isInWindow ->
            CardVisualState(palette.warn, stringResource(R.string.status_warning))
        else ->
            CardVisualState(palette.ok, stringResource(R.string.status_active))
    }
}
