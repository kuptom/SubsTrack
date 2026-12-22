package com.substrack.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import kotlinx.coroutines.launch
import com.substrack.R
import com.substrack.util.RateConversion
import com.substrack.data.Currency
import com.substrack.data.ExchangeRatePreference
import com.substrack.data.LanguagePreference
import com.substrack.data.AppLanguage
import com.substrack.data.ThemePreference
import com.substrack.data.ThemeSetting

/**
 * Settings screen with theme selector.
 */
@OptIn(ExperimentalMaterial3Api::class)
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

    // Donation bottom sheet visibility (opened from the donation card / About row).
    var showDonation by remember { mutableStateOf(false) }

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
                    label = "${AppLanguage.SYSTEM.flag} ${AppLanguage.SYSTEM.displayName}",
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
                    label = "${AppLanguage.EN.flag} ${AppLanguage.EN.displayName}",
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
                    label = "${AppLanguage.CS.flag} ${AppLanguage.CS.displayName}",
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

                ThemeOptionRow(
                    label = "${AppLanguage.DE.flag} ${AppLanguage.DE.displayName}",
                    description = stringResource(R.string.settings_language_de_desc),
                    icon = Icons.Default.Language,
                    selected = currentLanguage == AppLanguage.DE,
                    onClick = {
                        scope.launch {
                            LanguagePreference.saveLanguageSetting(context, AppLanguage.DE)
                            com.substrack.util.NotificationHelper.createAllNotificationChannels(context.applicationContext)
                            (context as? androidx.activity.ComponentActivity)?.recreate()
                        }
                    }
                )

                ThemeOptionRow(
                    label = "${AppLanguage.PL.flag} ${AppLanguage.PL.displayName}",
                    description = stringResource(R.string.settings_language_pl_desc),
                    icon = Icons.Default.Language,
                    selected = currentLanguage == AppLanguage.PL,
                    onClick = {
                        scope.launch {
                            LanguagePreference.saveLanguageSetting(context, AppLanguage.PL)
                            com.substrack.util.NotificationHelper.createAllNotificationChannels(context.applicationContext)
                            (context as? androidx.activity.ComponentActivity)?.recreate()
                        }
                    }
                )

                ThemeOptionRow(
                    label = "${AppLanguage.HU.flag} ${AppLanguage.HU.displayName}",
                    description = stringResource(R.string.settings_language_hu_desc),
                    icon = Icons.Default.Language,
                    selected = currentLanguage == AppLanguage.HU,
                    onClick = {
                        scope.launch {
                            LanguagePreference.saveLanguageSetting(context, AppLanguage.HU)
                            com.substrack.util.NotificationHelper.createAllNotificationChannels(context.applicationContext)
                            (context as? androidx.activity.ComponentActivity)?.recreate()
                        }
                    }
                )

                ThemeOptionRow(
                    label = "${AppLanguage.IT.flag} ${AppLanguage.IT.displayName}",
                    description = stringResource(R.string.settings_language_it_desc),
                    icon = Icons.Default.Language,
                    selected = currentLanguage == AppLanguage.IT,
                    onClick = {
                        scope.launch {
                            LanguagePreference.saveLanguageSetting(context, AppLanguage.IT)
                            com.substrack.util.NotificationHelper.createAllNotificationChannels(context.applicationContext)
                            (context as? androidx.activity.ComponentActivity)?.recreate()
                        }
                    }
                )
            }
        }

        // Base currency selector card
        BaseCurrencyCard(context)

        // Exchange rates card
        ExchangeRatesCard(context)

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
                            text = stringResource(R.string.event_history_title),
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

        // Donation card
        DonationCard(onClick = { showDonation = true })

        // About card (last card in the scrolling column)
        AboutCard(context, onDonationClick = { showDonation = true })

        if (showDonation) {
            DonationBottomSheet(onDismiss = { showDonation = false })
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
 * Base currency card: dropdown selecting the currency that exchange rates are
 * expressed relative to. Persisted via [ExchangeRatePreference.saveBaseCurrency].
 */
@androidx.compose.material3.ExperimentalMaterial3Api
@Composable
private fun BaseCurrencyCard(context: Context) {
    val baseCurrency by ExchangeRatePreference.getBaseCurrencyFlow(context).collectAsState(
        initial = ExchangeRatePreference.getBaseCurrency(context)
    )
    var baseCurrencyExpanded by remember { mutableStateOf(false) }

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
            ExposedDropdownMenuBox(
                expanded = baseCurrencyExpanded,
                onExpandedChange = { baseCurrencyExpanded = it }
            ) {
                OutlinedTextField(
                    value = "${baseCurrency.flag} ${baseCurrency.code}",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(stringResource(R.string.settings_base_currency)) },
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = baseCurrencyExpanded)
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true)
                )
                DropdownMenu(
                    expanded = baseCurrencyExpanded,
                    onDismissRequest = { baseCurrencyExpanded = false }
                ) {
                    Currency.entries.forEach { currency ->
                        DropdownMenuItem(
                            text = { Text("${currency.flag} ${currency.code}") },
                            onClick = {
                                ExchangeRatePreference.saveBaseCurrency(context, currency)
                                baseCurrencyExpanded = false
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Exchange rates card: editable rates relative to the base currency
 * (auto-saved when all values are valid), and a reset button.
 */
@androidx.compose.material3.ExperimentalMaterial3Api
@Composable
private fun ExchangeRatesCard(context: Context) {
    val rates by ExchangeRatePreference.getRatesFlow(context).collectAsState(
        initial = ExchangeRatePreference.getRatesToCzk(context)
    )
    val baseCurrency by ExchangeRatePreference.getBaseCurrencyFlow(context).collectAsState(
        initial = ExchangeRatePreference.getBaseCurrency(context)
    )
    // Editable rate texts; expressed relative to the current base currency
    // (displayed value = "X per 1 base" = rates[base] / rates[X]). Recomputed when the base changes.
    var rateTexts by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    // Canonical rate codes the user has actually edited; untouched fields keep
    // their exact canonical values when persisting.
    var editedCodes by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(baseCurrency) {
        rateTexts = RateConversion.displayRateTexts(ExchangeRatePreference.getRatesToCzk(context), baseCurrency)
        editedCodes = emptySet()
    }

    // Collapsible card: collapsed by default; the header row toggles it.
    var expanded by remember { mutableStateOf(false) }
    val otherCurrencies = Currency.entries.filter { it != baseCurrency }

    // Compact summary of current rates for the collapsed header, e.g.
    // "EUR = 25.00 · USD = 23.00 · ...". Derived from the canonical rates so
    // it always reflects what is actually stored.
    val displayRates = RateConversion.displayRateTexts(rates, baseCurrency)
    val ratesSummary = Currency.entries
        .filter { it != baseCurrency }
        .joinToString(" · ") { currency ->
            "${currency.code} = ${displayRates[currency.code] ?: ""}"
        }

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
            // Header row: title + (collapsed) summary + expand/collapse chevron.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(),
                        onClick = { expanded = !expanded }
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_exchange_rates),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!expanded) {
                        Text(
                            text = ratesSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = stringResource(R.string.settings_rates_toggle_description),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = tween(200)) + fadeIn(animationSpec = tween(200)),
                exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(animationSpec = tween(200))
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    Text(
                        text = stringResource(R.string.settings_rates_relative_note, baseCurrency.code),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    // Clarify that the rates are indicative / user-maintained, not live market data.
                    Text(
                        text = stringResource(R.string.settings_rates_indicative_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    // Editable rates: "1 BASE = [rate] X", expressed relative to the base currency.
                    otherCurrencies.forEachIndexed { index, currency ->
                        val text = rateTexts[currency.code] ?: ""
                        val parsed = text.toDoubleOrNull()
                        OutlinedTextField(
                            value = text,
                            onValueChange = { raw ->
                                val updated = rateTexts + (currency.code to raw)
                                rateTexts = updated
                                editedCodes = editedCodes + currency.code
                                // Persist only when every displayed rate parses to a valid
                                // positive number.
                                val allValid = otherCurrencies.all { entry ->
                                    val value = updated[entry.code]?.toDoubleOrNull()
                                    value != null && value > 0.0 && !value.isNaN() && !value.isInfinite()
                                }
                                if (allValid) {
                                    // Overwrite only the edited entries; untouched fields keep
                                    // their exact canonical values. Convert edited values back
                                    // to the canonical "CZK per 1 unit" form.
                                    val edited = editedCodes.mapNotNull { code ->
                                        updated[code]?.toDoubleOrNull()?.let { code to it }
                                    }.toMap()
                                    val canonical = RateConversion.enteredToCanonical(rates, baseCurrency, edited)
                                    ExchangeRatePreference.saveRatesToCzk(context, canonical)
                                }
                            },
                            label = {
                                Text(
                                    stringResource(
                                        R.string.settings_rate_label,
                                        baseCurrency.code,
                                        currency.code
                                    )
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            isError = text.isNotBlank() && (parsed == null || parsed <= 0.0),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (index < otherCurrencies.lastIndex) {
                            Divider(modifier = Modifier.padding(vertical = 8.dp))
                        }
                    }

                    Text(
                        text = stringResource(R.string.settings_rates_auto_save),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )

                    // Last-change hint: shows when the custom rates were last
                    // saved, or states that the defaults are in effect.
                    val lastModified = ExchangeRatePreference.getRatesLastModified(context)
                    Text(
                        text = lastModified?.let { millis ->
                            stringResource(
                                R.string.settings_rates_last_changed,
                                java.text.DateFormat.getDateInstance().format(java.util.Date(millis))
                            )
                        } ?: stringResource(R.string.settings_rates_default_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    OutlinedButton(
                        onClick = {
                            ExchangeRatePreference.resetRatesToDefaults(context)
                            rateTexts = RateConversion.displayRateTexts(
                                ExchangeRatePreference.getRatesToCzk(context),
                                baseCurrency
                            )
                            editedCodes = emptySet()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.settings_reset_rates))
                    }
                }
            }
        }
    }
}

/**
 * About card at the bottom of the Settings screen: app name, version,
 * external links (GitHub, privacy policy, license), share action and
 * author attribution. Long-press on the version row copies it to the
 * clipboard.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AboutCard(
    context: Context,
    onDonationClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_about_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            Text(
                text = stringResource(
                    R.string.settings_about_version,
                    com.substrack.BuildConfig.VERSION_NAME,
                    com.substrack.BuildConfig.VERSION_CODE
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .combinedClickable(onClick = {}, onLongClick = { copyVersion(context) })
            )

            AboutLinkRow(
                icon = Icons.Default.Favorite,
                title = stringResource(R.string.settings_donation_title),
                description = stringResource(R.string.settings_donation_desc),
                onClick = onDonationClick
            )
            AboutLinkRow(
                icon = Icons.Default.Code,
                title = stringResource(R.string.settings_about_github),
                description = stringResource(R.string.settings_about_github_desc),
                onClick = {
                    openUrl(context, "https://github.com/kuptom/SubsTrack")
                }
            )
            AboutLinkRow(
                icon = Icons.Default.Policy,
                title = stringResource(R.string.settings_about_privacy),
                description = stringResource(R.string.settings_about_privacy_desc),
                onClick = {
                    openUrl(
                        context,
                        "https://github.com/kuptom/SubsTrack/blob/main/docs/PRIVACY.md"
                    )
                }
            )
            AboutLinkRow(
                icon = Icons.Default.Description,
                title = stringResource(R.string.settings_about_license),
                description = stringResource(R.string.settings_about_license_desc),
                onClick = {
                    openUrl(
                        context,
                        "https://github.com/kuptom/SubsTrack/blob/main/LICENSE"
                    )
                }
            )
            AboutLinkRow(
                icon = Icons.Default.IosShare,
                title = stringResource(R.string.settings_about_share),
                description = stringResource(R.string.settings_about_share_desc),
                onClick = {
                    shareApp(context)
                }
            )

            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_about_created_by),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.settings_about_author),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.settings_about_license_badge),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * A single tappable row inside [AboutCard]: icon + title (+ optional
 * description), opening [url] in the browser. Follows the Backup card row
 * pattern (ripple indication, primary-tinted icon, bodyLarge/bodySmall text).
 */
@Composable
private fun AboutLinkRow(
    icon: ImageVector,
    title: String,
    description: String?,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple()
            ) { onClick() },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** Open [url] in an external browser, showing a toast if no app can handle it. */
private fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        showNoAppToast(context)
    } catch (e: SecurityException) {
        showNoAppToast(context)
    }
}

/** Share the app link via a chooser; toast if no app can handle the intent. */
private fun shareApp(context: Context) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(
            Intent.EXTRA_TEXT,
            "SubsTrack — https://github.com/kuptom/SubsTrack"
        )
    }
    try {
        context.startActivity(Intent.createChooser(sendIntent, null))
    } catch (e: ActivityNotFoundException) {
        showNoAppToast(context)
    } catch (e: SecurityException) {
        showNoAppToast(context)
    }
}

/** Copy the formatted version string ("name (code)") to the system clipboard. */
private fun copyVersion(context: Context) {
    val text = context.getString(
        R.string.settings_about_version,
        com.substrack.BuildConfig.VERSION_NAME,
        com.substrack.BuildConfig.VERSION_CODE
    )
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("version", text))
    Toast.makeText(
        context,
        context.getString(R.string.settings_about_version_copied),
        Toast.LENGTH_SHORT
    ).show()
}

private fun showNoAppToast(context: Context) {
    Toast.makeText(
        context,
        context.getString(R.string.settings_about_no_app),
        Toast.LENGTH_SHORT
    ).show()
}

@Composable
private fun ThemeOptionRow(
    label: String,
    description: String?,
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
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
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
