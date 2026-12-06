package com.substrack.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ripple
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.substrack.R
import com.substrack.data.LanguagePreference
import com.substrack.data.AppLanguage
import com.substrack.data.ThemePreference
import com.substrack.data.ThemeSetting
import com.substrack.data.daysUntilContractExpiry

/**
 * Settings screen with theme selector.
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onHistoryClick: () -> Unit = {},
    onBackupClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentSetting by ThemePreference.getThemeSettingFlow(context).collectAsState(
        initial = ThemeSetting.SYSTEM
    )
    val currentLanguage by LanguagePreference.getLanguageFlow(context).collectAsState(
        initial = AppLanguage.SYSTEM
    )

    // System Back closes this screen instead of exiting the app.
    BackHandler(enabled = true) { onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Section header with back arrow
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.settings_back),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = stringResource(R.string.settings_appearance),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        // Theme selector card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_theme_label),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                ThemeOptionRow(
                    label = stringResource(R.string.settings_theme_system),
                    description = stringResource(R.string.settings_theme_system_desc),
                    icon = Icons.Default.BrightnessAuto,
                    selected = currentSetting == ThemeSetting.SYSTEM,
                    onClick = {
                        scope.launch {
                            ThemePreference.saveThemeSetting(context, ThemeSetting.SYSTEM)
                        }
                    }
                )

                ThemeOptionRow(
                    label = stringResource(R.string.settings_theme_light),
                    description = stringResource(R.string.settings_theme_light_desc),
                    icon = Icons.Default.LightMode,
                    selected = currentSetting == ThemeSetting.LIGHT,
                    onClick = {
                        scope.launch {
                            ThemePreference.saveThemeSetting(context, ThemeSetting.LIGHT)
                        }
                    }
                )

                ThemeOptionRow(
                    label = stringResource(R.string.settings_theme_dark),
                    description = stringResource(R.string.settings_theme_dark_desc),
                    icon = Icons.Default.DarkMode,
                    selected = currentSetting == ThemeSetting.DARK,
                    onClick = {
                        scope.launch {
                            ThemePreference.saveThemeSetting(context, ThemeSetting.DARK)
                        }
                    }
                )
            }
        }

        // Language selector card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_language),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                ThemeOptionRow(
                    label = stringResource(R.string.settings_language_system),
                    description = stringResource(R.string.settings_language_system_desc),
                    icon = Icons.Default.Language,
                    selected = currentLanguage == AppLanguage.SYSTEM,
                    onClick = {
                        scope.launch {
                            LanguagePreference.saveLanguageSetting(context, AppLanguage.SYSTEM)
                            com.substrack.util.NotificationHelper.createAllNotificationChannels(context.applicationContext)
                            (context as? androidx.activity.ComponentActivity)?.recreate()
                        }
                    }
                )

                ThemeOptionRow(
                    label = stringResource(R.string.settings_language_en),
                    description = stringResource(R.string.settings_language_en_desc),
                    icon = Icons.Default.Language,
                    selected = currentLanguage == AppLanguage.EN,
                    onClick = {
                        scope.launch {
                            LanguagePreference.saveLanguageSetting(context, AppLanguage.EN)
                            com.substrack.util.NotificationHelper.createAllNotificationChannels(context.applicationContext)
                            (context as? androidx.activity.ComponentActivity)?.recreate()
                        }
                    }
                )

                ThemeOptionRow(
                    label = stringResource(R.string.settings_language_cs),
                    description = stringResource(R.string.settings_language_cs_desc),
                    icon = Icons.Default.Language,
                    selected = currentLanguage == AppLanguage.CS,
                    onClick = {
                        scope.launch {
                            LanguagePreference.saveLanguageSetting(context, AppLanguage.CS)
                            com.substrack.util.NotificationHelper.createAllNotificationChannels(context.applicationContext)
                            (context as? androidx.activity.ComponentActivity)?.recreate()
                        }
                    }
                )
            }
        }

        // Reminder history option
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onHistoryClick),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.NotificationsActive,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.settings_reminder_history),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.settings_history_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Backup & restore option
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = ripple(),
                    onClick = onBackupClick
                ),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Backup,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.backup_title),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.backup_card_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Test notification button
        val sendingTestText = stringResource(R.string.settings_sending_test_notification)
        val sentTestText = stringResource(R.string.settings_notification_sent)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    scope.launch {
                        android.widget.Toast.makeText(context, sendingTestText, android.widget.Toast.LENGTH_SHORT).show()
                        sendTestNotification(context)
                        android.widget.Toast.makeText(context, sentTestText, android.widget.Toast.LENGTH_SHORT).show()
                    }
                },
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Notifications,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.settings_test_notification),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = stringResource(R.string.settings_test_notification_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Back button
        OutlinedButton(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                stringResource(R.string.settings_back),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/**
 * Send a test notification to verify the notification system works.
 * Uses the FINAL phase (critical) to trigger full-screen intent and sound.
 */
private fun sendTestNotification(context: android.content.Context) {
    try {
        android.util.Log.d("SettingsScreen", "Sending test notification...")
        
        // Use application context for notification sending
        val appContext = if (context is android.app.Application) context else {
            context.applicationContext
        }
        
        val testSub = com.substrack.data.Subscription(
            id = 99999L,
            name = context.getString(R.string.settings_test_service_name),
            paymentAmount = 99.0,
            isActive = true,
            startDate = System.currentTimeMillis() - (30 * 24 * 60 * 60 * 1000L), // 30 days ago
            paymentFrequency = com.substrack.data.PaymentFrequency.MONTHLY,
            contractDurationType = com.substrack.data.ContractDurationType.MONTHS,
            contractDurationValue = 1,
            icon = "🧪"
        )
        val phaseDef = com.substrack.data.ReminderPhaseDef(
            daysBeforeExpiry = 1,
            label = "TEST",
            channelId = com.substrack.data.ReminderNotificationChannels.FINAL
        )
        
        android.util.Log.d("SettingsScreen", "Calling sendReminder with sub=${testSub.name}, daysLeft=${testSub.daysUntilContractExpiry()}")
        com.substrack.util.NotificationHelper.sendReminder(appContext, testSub, phaseDef)
        
        android.util.Log.d("SettingsScreen", "Test notification sent successfully")
    } catch (e: Exception) {
        android.util.Log.e("SettingsScreen", "Failed to send test notification", e)
        android.widget.Toast.makeText(context, context.getString(R.string.settings_notification_error, e.message), android.widget.Toast.LENGTH_LONG).show()
    }
}

@Composable
private fun ThemeOptionRow(
    label: String,
    description: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = MaterialTheme.colorScheme.primaryContainer)
            ) { onClick() },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Icon with background circle
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(
                    if (selected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }

        // Label and description
        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Radio button indicator
        RadioButton(
            selected = selected,
            onClick = null, // handled by row click
            colors = RadioButtonDefaults.colors(
                selectedColor = MaterialTheme.colorScheme.primary,
                unselectedColor = MaterialTheme.colorScheme.outline
            ),
            modifier = Modifier.size(20.dp)
        )
    }
}
