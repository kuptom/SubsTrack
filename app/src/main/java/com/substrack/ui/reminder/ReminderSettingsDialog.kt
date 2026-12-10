package com.substrack.ui.reminder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import com.substrack.data.ReminderConfig
import com.substrack.data.ReminderType

/**
 * Simplified dialog for configuring reminder settings for a subscription.
 * Purely UI: reports the chosen config and reminder type via [onConfirm];
 * persistence and rescheduling are owned by the caller.
 */
@Composable
fun ReminderSettingsDialog(
    initialConfig: ReminderConfig,
    initialReminderType: ReminderType,
    onDismiss: () -> Unit,
    onConfirm: (ReminderConfig, ReminderType) -> Unit,
    modifier: Modifier = Modifier
) {
    var config by remember { mutableStateOf(initialConfig) }
    var reminderType by remember { mutableStateOf(initialReminderType) }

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
            LazyColumn(
                modifier = modifier,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Enable/disable reminders toggle
                item {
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
                }

                // Reminder options (only if enabled)
                // Sound/vibration switches were removed: those flags are never persisted
                // (no Room columns), so they had no effect. See ReminderConfig for details.
                if (config.enabled) {
                    // Reminder lead-time (timing) selector — only presets, no CUSTOM here
                    item {
                        ConfigSection(title = stringResource(R.string.reminder_settings_timing)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = reminderType == ReminderType.ONE_WEEK,
                                    onClick = { reminderType = ReminderType.ONE_WEEK },
                                    label = { Text(stringResource(R.string.reminder_one_week)) }
                                )
                                FilterChip(
                                    selected = reminderType == ReminderType.TWO_WEEKS,
                                    onClick = { reminderType = ReminderType.TWO_WEEKS },
                                    label = { Text(stringResource(R.string.reminder_two_weeks)) }
                                )
                                FilterChip(
                                    selected = reminderType == ReminderType.THIRTY_DAYS,
                                    onClick = { reminderType = ReminderType.THIRTY_DAYS },
                                    label = { Text(stringResource(R.string.reminder_thirty_days)) }
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    // Report both values; persistence/rescheduling is done by the caller
                    onConfirm(config, reminderType)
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
