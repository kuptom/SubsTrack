package com.substrack.ui.reminder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.substrack.data.ReminderConfig
import com.substrack.viewmodel.SubscriptionViewModel
import kotlinx.coroutines.launch

/**
 * Simplified dialog for configuring reminder settings for a subscription.
 * Just a toggle for enabling/disabling reminders.
 */
@Composable
fun ReminderSettingsDialog(
    subscriptionId: Long,
    initialConfig: ReminderConfig,
    viewModel: SubscriptionViewModel,
    onDismiss: () -> Unit,
    onConfirm: (ReminderConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    var config by remember { mutableStateOf(initialConfig) }
    val scope = rememberCoroutineScope()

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

                // Sound & vibration (only if enabled)
                if (config.enabled) {
                    item {
                        ConfigSection(title = stringResource(R.string.reminder_settings_sound_vibration)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(stringResource(R.string.reminder_settings_sound))
                                Switch(
                                    checked = config.soundEnabled,
                                    onCheckedChange = { config = config.copy(soundEnabled = it) }
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(stringResource(R.string.reminder_settings_vibration))
                                Switch(
                                    checked = config.vibrationEnabled,
                                    onCheckedChange = { config = config.copy(vibrationEnabled = it) }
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
                    // Persist the updated reminder config (sound/vibration enabled flags) in a coroutine
                    scope.launch {
                        viewModel.updateReminderConfig(subscriptionId, config)
                    }
                    onConfirm(config)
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
