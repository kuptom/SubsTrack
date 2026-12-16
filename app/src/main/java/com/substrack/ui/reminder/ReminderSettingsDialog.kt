package com.substrack.ui.reminder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import com.substrack.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.substrack.data.ReminderConfig
import com.substrack.data.ReminderType

/**
 * Preset "days before expiry" options offered as chips (custom is separate).
 * Derived from [ReminderType] so this dialog always offers the same preset set
 * as the Add/Edit wizard (which is driven by the same enum).
 */
private val PRESET_DAYS = ReminderType.presets.map { it.getReminderDays(null) }

/**
 * Periodic reminder interval options (months) offered as chips for INDEFINITE
 * contracts. The reminder fires reminderDaysBefore days before each anniversary
 * of startDate (see Subscription.getPeriodicReminderTriggerDayMillis).
 */
private val INTERVAL_OPTIONS = listOf(3, 6, 12)

/**
 * Dialog for configuring reminder settings under the single-trigger model:
 * how many days before contract expiry the reminder fires and the hour of day
 * (0–23) it is sent. Purely UI: reports the chosen config and timing via
 * [onConfirm]; persistence and rescheduling are owned by the caller.
 */
@androidx.compose.material3.ExperimentalMaterial3Api
@Composable
fun ReminderSettingsDialog(
    initialConfig: ReminderConfig,
    initialDaysBefore: Int,
    initialTimeHour: Int,
    isIndefinite: Boolean = false,
    initialIntervalMonths: Int? = null,
    onDismiss: () -> Unit,
    onConfirm: (ReminderConfig, daysBefore: Int, timeHour: Int, intervalMonths: Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    var config by remember { mutableStateOf(initialConfig) }
    var daysBefore by remember { mutableStateOf(initialDaysBefore) }
    // Periodic interval selection — only used for INDEFINITE contracts.
    var selectedIntervalMonths by remember { mutableStateOf(initialIntervalMonths) }
    var customMode by remember { mutableStateOf(initialDaysBefore !in PRESET_DAYS) }
    var customText by remember {
        mutableStateOf(if (initialDaysBefore !in PRESET_DAYS) initialDaysBefore.toString() else "")
    }
    var timeHour by remember { mutableStateOf(initialTimeHour) }
    var timeMenuExpanded by remember { mutableStateOf(false) }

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
                ConfigSection(title = stringResource(R.string.reminder_settings_section_reminders)) {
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
                }

                // Reminder options (only if enabled)
                if (config.enabled) {
                    if (isIndefinite) {
                        // INDEFINITE contracts: periodic reminder interval selector.
                        // The reminder fires reminderDaysBefore days before each
                        // anniversary of startDate; this dialog picks the interval.
                        ConfigSection(title = stringResource(R.string.reminder_interval_title)) {
                            @OptIn(ExperimentalLayoutApi::class)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                INTERVAL_OPTIONS.forEach { months ->
                                    FilterChip(
                                        selected = selectedIntervalMonths == months,
                                        onClick = { selectedIntervalMonths = months },
                                        label = {
                                            Text(
                                                when (months) {
                                                    3 -> stringResource(R.string.reminder_interval_3_months)
                                                    6 -> stringResource(R.string.reminder_interval_6_months)
                                                    else -> stringResource(R.string.reminder_interval_12_months)
                                                }
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    } else {
                        // Days-before-expiry selector: presets + custom input.
                        ConfigSection(title = stringResource(R.string.reminder_settings_when)) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                // Single wrapping flow: presets and Custom chip wrap together,
                                // so there is no fixed-height row gap or dead space.
                                @OptIn(ExperimentalLayoutApi::class)
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ReminderType.presets.forEach { preset ->
                                        val presetDays = preset.getReminderDays(null)
                                        FilterChip(
                                            selected = !customMode && daysBefore == presetDays,
                                            onClick = {
                                                customMode = false
                                                daysBefore = presetDays
                                            },
                                            label = {
                                                Text(
                                                    when (preset) {
                                                        ReminderType.ONE_WEEK -> stringResource(R.string.reminder_one_week)
                                                        ReminderType.TWO_WEEKS -> stringResource(R.string.reminder_two_weeks)
                                                        ReminderType.THIRTY_DAYS -> stringResource(R.string.reminder_thirty_days)
                                                        ReminderType.SIXTY_DAYS -> stringResource(R.string.reminder_sixty_days)
                                                        ReminderType.CUSTOM -> stringResource(R.string.reminder_custom)
                                                    }
                                                )
                                            }
                                        )
                                    }
                                    FilterChip(
                                        selected = customMode,
                                        onClick = { customMode = true },
                                        label = { Text(stringResource(R.string.reminder_custom)) }
                                    )
                                }
                                if (customMode) {
                                    OutlinedTextField(
                                        value = customText,
                                        onValueChange = { customText = it },
                                        label = { Text(stringResource(R.string.reminder_custom_days)) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }

                    // Notification hour selector (0–23).
                    ConfigSection(title = stringResource(R.string.reminder_settings_time)) {
                            ExposedDropdownMenuBox(
                                expanded = timeMenuExpanded,
                                onExpandedChange = { timeMenuExpanded = it }
                            ) {
                                OutlinedTextField(
                                    value = "%02d:00".format(timeHour),
                                    onValueChange = {},
                                    readOnly = true,
                                    trailingIcon = {
                                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = timeMenuExpanded)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .menuAnchor()
                                )
                                DropdownMenu(
                                    expanded = timeMenuExpanded,
                                    onDismissRequest = { timeMenuExpanded = false }
                                ) {
                                    (0..23).forEach { hour ->
                                        DropdownMenuItem(
                                            text = { Text("%02d:00".format(hour)) },
                                            onClick = {
                                                timeHour = hour
                                                timeMenuExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    // Custom input is clamped to the documented 1–90 range; blank or
                    // invalid input falls back to the default (14 days).
                    val resolvedDays = if (customMode) {
                        customText.toIntOrNull()?.coerceIn(1, 90) ?: 14
                    } else {
                        daysBefore
                    }
                    // Report all values; persistence/rescheduling is done by the caller.
                    // intervalMonths is only meaningful for INDEFINITE contracts.
                    onConfirm(
                        config,
                        resolvedDays,
                        timeHour,
                        if (isIndefinite) selectedIntervalMonths else null
                    )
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

@Composable
private fun ConfigSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(4.dp))
        content()
    }
}