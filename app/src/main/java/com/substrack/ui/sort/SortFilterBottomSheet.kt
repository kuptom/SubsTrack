package com.substrack.ui.sort

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.substrack.R
import com.substrack.data.Currency
import com.substrack.data.ExpiryState
import com.substrack.data.SortDirection
import com.substrack.data.SortKey
import com.substrack.data.SortOption
import com.substrack.data.SubscriptionFilter
import com.substrack.data.SubscriptionStatus

// ──── Sort & Filter Bottom Sheet ──────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SortFilterBottomSheet(
    sortOption: SortOption,
    onSortKeyClick: (SortKey) -> Unit,
    onSortDirectionChange: (SortDirection) -> Unit,
    filterOption: SubscriptionFilter,
    distinctCurrencies: List<String>,
    onToggleStatus: (SubscriptionStatus) -> Unit,
    /**
     * Toggles a contract-validity constraint (EXPIRING_SOON / EXPIRED). Independent of the
     * status and currency dimensions; deselecting both chips clears the dimension (emptySet = no constraint),
     * so this section intentionally has no "All" chip.
     */
    onToggleExpiry: (ExpiryState) -> Unit,
    onToggleCurrency: (String) -> Unit,
    onClearStatusFilter: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // skipPartiallyExpanded: without this the sheet rests at the PartiallyExpanded anchor
        // (fullHeight / 2) instead of sizing to its content, which pushed the direction buttons
        // under the system navigation bar. With it, the sheet expands to wrap its content and
        // Material3's default bottom safe-area inset (safeDrawing, Bottom) keeps it above the navbar.
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        // The sheet stacks filter chips + sort rows + direction buttons, which can
        // exceed the viewport on small screens or large font scales — scroll it.
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Text(
            text = stringResource(R.string.sort_filter_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 8.dp)
        )

        // ── Filter section ──────────────────────────────────────────────────
        Text(
            text = stringResource(R.string.filter_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 4.dp)
        )

        // Status chips. "Vše" is selected when no status constraint is active;
        // tapping a status chip toggles it (which deselects "Vše").
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = filterOption.statuses.isEmpty(),
                // Status-only reset: the currency filter is intentionally kept.
                onClick = onClearStatusFilter,
                label = { Text(stringResource(R.string.filter_all)) }
            )
            FilterChip(
                selected = SubscriptionStatus.ACTIVE in filterOption.statuses,
                onClick = { onToggleStatus(SubscriptionStatus.ACTIVE) },
                label = { Text(stringResource(R.string.status_active)) }
            )
            FilterChip(
                selected = SubscriptionStatus.SUSPENDED in filterOption.statuses,
                onClick = { onToggleStatus(SubscriptionStatus.SUSPENDED) },
                label = { Text(stringResource(R.string.status_suspended)) }
            )
            FilterChip(
                selected = SubscriptionStatus.TERMINATED in filterOption.statuses,
                onClick = { onToggleStatus(SubscriptionStatus.TERMINATED) },
                label = { Text(stringResource(R.string.status_terminated)) }
            )
        }

        // Contract-validity chips — multi-select toggle without an "All" chip: clearing both
        // chips (emptySet) removes the constraint, which is how the dimension self-resets.
        Text(
            text = stringResource(R.string.filter_expiry_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp, top = 12.dp, end = 24.dp, bottom = 4.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = ExpiryState.EXPIRING_SOON in filterOption.expiryStates,
                onClick = { onToggleExpiry(ExpiryState.EXPIRING_SOON) },
                label = { Text(stringResource(R.string.filter_expiring_soon)) }
            )
            FilterChip(
                selected = ExpiryState.EXPIRED in filterOption.expiryStates,
                onClick = { onToggleExpiry(ExpiryState.EXPIRED) },
                label = { Text(stringResource(R.string.filter_expired)) }
            )
        }

        // Currency chips — offered when the list contains more than one currency,
        // or whenever a currency filter is already active (so a persisted filter
        // stays visible and clearable even if the list now holds a single currency).
        if (distinctCurrencies.size >= 2 || filterOption.currencies.isNotEmpty()) {
            Text(
                text = stringResource(R.string.filter_currency_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, top = 12.dp, end = 24.dp, bottom = 4.dp)
            )
            // Use ISO codes for consistency with the rest of the app.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                distinctCurrencies.forEach { code ->
                    val currency = Currency.fromCode(code)
                    val label = currency.code
                    FilterChip(
                        selected = code in filterOption.currencies,
                        onClick = { onToggleCurrency(code) },
                        label = { Text(label) }
                    )
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))

        // ── Sort section (unchanged behaviour) ──────────────────────────────
        Text(
            text = stringResource(R.string.sort_section_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp, top = 4.dp, end = 24.dp, bottom = 4.dp)
        )

        SortKey.entries.forEach { key ->
            SortKeyRow(
                label = stringResource(sortKeyLabelRes(key)),
                selected = sortOption.key == key,
                onClick = { onSortKeyClick(key) }
            )
        }

        HorizontalDivider(modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))

        Row(
            // Explicit navigation-bar inset so the direction buttons stay above the system
            // navbar regardless of ModalBottomSheet's default contentWindowInsets behavior.
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)
                .navigationBarsPadding(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SortDirection.entries.forEach { direction ->
                val selected = sortOption.direction == direction
                OutlinedButton(
                    onClick = { onSortDirectionChange(direction) },
                    modifier = Modifier.weight(1f),
                    colors = if (selected) ButtonDefaults.buttonColors() else ButtonDefaults.outlinedButtonColors()
                ) {
                    Icon(
                        imageVector = if (direction == SortDirection.ASCENDING) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(if (direction == SortDirection.ASCENDING) R.string.sort_ascending else R.string.sort_descending))
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        } // end scrollable Column
    }
}

@Composable
private fun SortKeyRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = MaterialTheme.colorScheme.primary,
                unselectedColor = MaterialTheme.colorScheme.outline
            )
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )
    }
}

private fun sortKeyLabelRes(key: SortKey): Int = when (key) {
    SortKey.EXPIRY_DATE -> R.string.sort_expiry_date
    SortKey.NAME -> R.string.sort_name
    SortKey.PRICE -> R.string.sort_price
    SortKey.FREQUENCY -> R.string.sort_frequency
}