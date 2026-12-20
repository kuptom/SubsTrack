package com.substrack.ui.reminder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.substrack.R
import com.substrack.data.ReminderConfig
import com.substrack.data.ReminderIntervalUnit

/**
 * Dialog for configuring reminder settings — v3 unified structure, identical to
 * the Add/Edit wizard's reminder card (same shared components from
 * [ReminderFormComponents] so the two UIs can never drift):
 *
 *  1. enable/disable switch,
 *  2. title + blue why-box (finite vs INDEFINITE wording),
 *  3. "KDY PŘIPOMENOUT" — for FINITE contracts a single lead-time slider
 *     ([ReminderFiniteLeadTimeSlider], shared with the wizard card); for
 *     INDEFINITE contracts the preset chips + custom unit selector
 *     (DAYS/WEEKS/MONTHS/YEARS with per-unit validation),
 *  4. "ČAS UPOZORNĚNÍ" hour row,
 *  5. green live-preview row (computed, never static).
 *
 * Purely UI: reports the chosen config via [onConfirm]; persistence and
 * rescheduling are owned by the caller.
 */
@androidx.compose.material3.ExperimentalMaterial3Api
@Composable
fun ReminderSettingsDialog(
    initialConfig: ReminderConfig,
    initialState: ReminderFormState,
    startDate: Long,
    /** Contract end date for finite contracts (live preview); null/Long.MAX_VALUE = indefinite. */
    endDate: Long? = null,
    isIndefinite: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (ReminderConfig, ReminderFormState) -> Unit,
    modifier: Modifier = Modifier
) {
    var config by remember { mutableStateOf(initialConfig) }
    var state by remember { mutableStateOf(initialState) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Settings, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.reminder_settings_title))
            }
        },
        text = {
            // Plain Column (no LazyColumn): the content is short, and a lazy list
            // inside AlertDialog produced a stray scrollbar artifact.
            Column(
                modifier = modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Enable/disable reminders toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.reminder_settings_enable))
                    Switch(
                        checked = config.enabled,
                        onCheckedChange = { config = config.copy(enabled = it) }
                    )
                }

                if (config.enabled) {
                    // (a) Card title — finite vs INDEFINITE wording
                    Text(
                        text = stringResource(
                            if (isIndefinite) R.string.reminder_card_title_indefinite
                            else R.string.reminder_card_title_finite
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )

                    // (b) Why-box (blue strip)
                    ReminderWhyBox(
                        text = stringResource(
                            if (isIndefinite) R.string.reminder_why_indefinite
                            else R.string.reminder_why_finite
                        )
                    )

                    // (c) "KDY PŘIPOMENOUT"
                    Text(
                        text = stringResource(R.string.reminder_when_header),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (isIndefinite) {
                        // Periodic interval presets (magnitude + unit).
                        var customMode by remember { mutableStateOf(false) }

                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val intervalPresets = listOf(
                                Triple(7, ReminderIntervalUnit.DAYS, R.string.reminder_chip_7_days),
                                Triple(30, ReminderIntervalUnit.DAYS, R.string.reminder_thirty_days),
                                Triple(3, ReminderIntervalUnit.MONTHS, R.string.reminder_chip_3_months),
                                Triple(6, ReminderIntervalUnit.MONTHS, R.string.reminder_chip_6_months),
                                Triple(1, ReminderIntervalUnit.YEARS, R.string.reminder_chip_1_year)
                            )
                            intervalPresets.forEach { (value, unit, labelRes) ->
                                FilterChip(
                                    selected = !customMode &&
                                        state.intervalValue == value &&
                                        state.intervalUnit == unit,
                                    onClick = {
                                        customMode = false
                                        state = state.copy(intervalValue = value, intervalUnit = unit)
                                    },
                                    label = { Text(stringResource(labelRes)) }
                                )
                            }
                            FilterChip(
                                selected = customMode,
                                onClick = { customMode = true },
                                label = { Text(stringResource(R.string.reminder_custom_ellipsis)) }
                            )
                        }

                        if (customMode) {
                            // Numeric magnitude + unit selector (DAYS 1–365,
                            // WEEKS 1–52, MONTHS 1–60, YEARS 1–10).
                            val unit = state.intervalUnit
                            val range = ReminderFormState.intervalRange(unit)
                            ReminderIntervalCustomInput(
                                value = (state.intervalValue ?: range.first)
                                    .coerceIn(range.first, range.last),
                                unit = unit,
                                onValueChange = { newValue ->
                                    state = state.copy(intervalValue = newValue)
                                },
                                onUnitChange = { newUnit ->
                                    val newRange = ReminderFormState.intervalRange(newUnit)
                                    val currentValue = state.intervalValue
                                    state = state.copy(
                                        intervalUnit = newUnit,
                                        intervalValue = (currentValue ?: newRange.first)
                                            .coerceIn(newRange.first, newRange.last)
                                    )
                                }
                            )
                        }
                    } else if (endDate != null && endDate != Long.MAX_VALUE) {
                        // Finite contracts: single lead-time slider (shared
                        // with the wizard's ReminderSettingsCard so the two
                        // UIs cannot drift). Right end = contract end date,
                        // left end = observation day (future start, else today).
                        ReminderFiniteLeadTimeSlider(
                            startDate = startDate,
                            endDate = endDate,
                            daysBefore = state.daysBefore,
                            onDaysBeforeChange = { days -> state = state.copy(daysBefore = days) }
                        )
                    }

                    // (d) "ČAS UPOZORNĚNÍ" row (hour picker).
                    ReminderTimeRow(
                        timeHour = state.timeHour,
                        onTimeChange = { hour -> state = state.copy(timeHour = hour) }
                    )

                    // (e) Live preview — computed from the same day-resolution
                    // helpers the scheduler uses.
                    ReminderLivePreviewRow(
                        startDate = startDate,
                        endDate = endDate,
                        isIndefinite = isIndefinite,
                        state = state
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    // Clamp the periodic interval into the valid per-unit range;
                    // the lead time is floored at 0 — 0 = remind ON the contract
                    // end date itself (the finite slider's right edge). Negatives
                    // are corrected, never persisted.
                    val resolved = state.copy(
                        daysBefore = state.daysBefore.coerceAtLeast(0),
                        intervalValue = state.clampedInterval()
                    )
                    // Report all values; persistence/rescheduling is done by the caller.
                    onConfirm(config, resolved)
                }
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}