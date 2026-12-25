package com.substrack.ui.settings

import androidx.activity.ComponentActivity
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
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.substrack.util.NotificationHelper
import com.substrack.util.RateConversion
import com.substrack.data.Currency
import com.substrack.data.ExchangeRatePreference
import com.substrack.data.LanguagePreference
import com.substrack.data.AppLanguage
import com.substrack.data.ThemePreference
import com.substrack.data.ThemeSetting

/**
 * Settings screen: theme selector, language, currencies / exchange rates,
 * data (history, backup, donation) and about sections.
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

    // Donation bottom sheet visibility (opened from the donation row in AboutCard).
    var showDonation by remember { mutableStateOf(false) }

    // Shared language-switch handler: persists the choice, rebuilds notification
    // channels and recreates the activity so the new locale takes effect.
    val onLanguageSelected: (AppLanguage) -> Unit = { language ->
        scope.launch {
            LanguagePreference.saveLanguageSetting(context, language)
            NotificationHelper.createAllNotificationChannels(context.applicationContext)
            (context as? ComponentActivity)?.recreate()
        }
    }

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
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        SettingsSectionHeader(stringResource(R.string.settings_section_appearance_language))

        // Theme selector card (collapsible; current theme shown as a header summary)
        ThemeCard(context, currentSetting)

        // Language selector card (collapsible; options generated from AppLanguage.entries)
        LanguageCard(context, currentLanguage, onLanguageSelected = onLanguageSelected)

        // Combined base-currency + exchange-rates card. The card title itself
        // ("Měny a kurzy" / "Currencies & rates") acts as the section label,
        // so a separate section header would only duplicate it.
        CurrenciesCard(context)

        SettingsSectionHeader(stringResource(R.string.settings_section_data))

        // Reminder history option
        SettingsNavRow(
            icon = Icons.Default.NotificationsActive,
            title = stringResource(R.string.event_history_title),
            description = stringResource(R.string.settings_history_desc),
            onClick = onHistoryClick
        )

        // Backup & restore option
        SettingsNavRow(
            icon = Icons.Default.Backup,
            title = stringResource(R.string.backup_title),
            description = stringResource(R.string.backup_card_desc),
            onClick = onBackupClick
        )

        SettingsSectionHeader(stringResource(R.string.settings_section_about))

        // About card (last card in the scrolling column)
        AboutCard(context, onDonationClick = { showDonation = true })

        if (showDonation) {
            DonationBottomSheet(onDismiss = { showDonation = false })
        }
    }
}

/** Small subtle section header grouping related cards on the Settings screen. */
@Composable
private fun SettingsSectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp)
    )
}

/**
 * Shared collapsible-card primitive used by the settings cards (theme,
 * language, currencies): a surfaceContainerHighest card with a clickable
 * header row (title + optional collapsed summary line with an optional
 * leading icon, and a trailing expand/collapse chevron) and animated content.
 * Collapsed state is owned by the caller so callers can decide where to
 * persist it (e.g. rememberSaveable).
 *
 * @param toggleContentDescription localized content description for the chevron.
 * @param summary optional one-line summary shown in the header while collapsed.
 * @param summaryIcon optional small leading icon rendered next to [summary].
 */
@Composable
private fun SettingsCollapsibleCard(
    title: String,
    summary: String?,
    toggleContentDescription: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    summaryIcon: ImageVector? = null,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            // Header row: title + (collapsed) summary + expand/collapse chevron.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(),
                        onClick = onToggle
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!expanded && summary != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (summaryIcon != null) {
                                Icon(
                                    imageVector = summaryIcon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = toggleContentDescription,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = tween(200)) + fadeIn(animationSpec = tween(200)),
                exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(animationSpec = tween(200))
            ) {
                Column {
                    content()
                }
            }
        }
    }
}

/** Localized description resource for a language entry. */
@androidx.annotation.StringRes
private fun AppLanguage.descriptionRes(): Int = when (this) {
    AppLanguage.SYSTEM -> R.string.settings_language_system_desc
    AppLanguage.EN -> R.string.settings_language_en_desc
    AppLanguage.CS -> R.string.settings_language_cs_desc
    AppLanguage.DE -> R.string.settings_language_de_desc
    AppLanguage.PL -> R.string.settings_language_pl_desc
    AppLanguage.HU -> R.string.settings_language_hu_desc
    AppLanguage.IT -> R.string.settings_language_it_desc
}

/**
 * Collapsible language selector card: header shows the current language
 * (flag + display name) with an expand/collapse chevron; expanding reveals
 * one [SelectableOptionRow] per [AppLanguage] entry.
 */
@Composable
private fun LanguageCard(
    context: Context,
    currentLanguage: AppLanguage,
    onLanguageSelected: (AppLanguage) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    SettingsCollapsibleCard(
        title = stringResource(R.string.settings_language),
        summary = "${currentLanguage.flag} ${currentLanguage.displayName}",
        toggleContentDescription = stringResource(R.string.settings_language_toggle_description),
        expanded = expanded,
        onToggle = { expanded = !expanded }
    ) {
        AppLanguage.entries.forEach { language ->
            SelectableOptionRow(
                // No circle icon: the flag in the label already
                // identifies the language (see SelectableOptionRow).
                label = "${language.flag} ${language.displayName}",
                description = stringResource(language.descriptionRes()),
                icon = null,
                selected = currentLanguage == language,
                onClick = { onLanguageSelected(language) }
            )
        }
    }
}

/**
 * Collapsible theme selector card: the header shows the current theme
 * (icon + name) with an expand/collapse chevron; expanding reveals the three
 * theme options. Collapsed by default, mirroring LanguageCard/CurrenciesCard.
 */
@Composable
private fun ThemeCard(context: Context, currentSetting: ThemeSetting) {
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable { mutableStateOf(false) }

    val (summaryLabelRes, summaryIcon) = when (currentSetting) {
        ThemeSetting.SYSTEM -> R.string.settings_theme_system to Icons.Default.BrightnessAuto
        ThemeSetting.LIGHT -> R.string.settings_theme_light to Icons.Default.LightMode
        ThemeSetting.DARK -> R.string.settings_theme_dark to Icons.Default.DarkMode
    }

    SettingsCollapsibleCard(
        title = stringResource(R.string.settings_theme_label),
        summary = stringResource(summaryLabelRes),
        summaryIcon = summaryIcon,
        toggleContentDescription = stringResource(R.string.settings_theme_toggle_description),
        expanded = expanded,
        onToggle = { expanded = !expanded }
    ) {
        SelectableOptionRow(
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

        SelectableOptionRow(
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

        SelectableOptionRow(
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

/**
 * True when [text] parses to a finite, positive exchange rate. Used for both
 * the save-validity check and the per-field error styling so the two can never
 * disagree (e.g. NaN/Infinity input).
 */
private fun isValidRateText(text: String?): Boolean =
    !text.isNullOrBlank() &&
        text.toDoubleOrNull()?.let { it > 0.0 && !it.isNaN() && !it.isInfinite() } == true

/**
 * Combined currencies card: base-currency dropdown plus editable exchange
 * rates (auto-saved with a confirmation toast once every value is valid) and
 * a reset button guarded by a confirmation dialog. Collapsible; collapsed by
 * default, with a one-line summary in the header.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CurrenciesCard(context: Context) {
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
    // Canonical rates as of the last successful auto-save; used to suppress the
    // "saved" toast when the persisted values do not actually change.
    var lastSavedRates by remember { mutableStateOf<Map<String, Double>>(emptyMap()) }

    var expanded by rememberSaveable { mutableStateOf(false) }
    // Transient popup state: intentionally not saved across rotation/recreate.
    var baseCurrencyExpanded by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    val otherCurrencies = Currency.entries.filter { it != baseCurrency }

    // Compact summary for the collapsed header, e.g.
    // "Základ: 🇨🇿 CZK · EUR = 25.00 · USD = 23.00". Derived from the canonical
    // rates so it always reflects what is actually stored.
    val displayRates = RateConversion.displayRateTexts(rates, baseCurrency)
    val ratesSummary = Currency.entries
        .filter { it != baseCurrency }
        .joinToString(" · ") { currency ->
            "${currency.code} = ${displayRates[currency.code] ?: ""}"
        }

    LaunchedEffect(baseCurrency) {
        val canonical = ExchangeRatePreference.getRatesToCzk(context)
        rateTexts = RateConversion.displayRateTexts(canonical, baseCurrency)
        lastSavedRates = canonical
        editedCodes = emptySet()
    }

    SettingsCollapsibleCard(
        title = stringResource(R.string.settings_section_currencies),
        // Compact collapsed-header summary; maxLines = 1 with ellipsis (handled
        // by SettingsCollapsibleCard). Derived from canonical rates.
        summary = stringResource(
            R.string.settings_currencies_base_summary,
            "${baseCurrency.flag} ${baseCurrency.code}"
        ) + " · $ratesSummary",
        toggleContentDescription = stringResource(R.string.settings_rates_toggle_description),
        expanded = expanded,
        onToggle = { expanded = !expanded }
    ) {
        // Base currency selector (dropdown).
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
                supportingText = {
                    Text(stringResource(R.string.settings_base_currency_hint))
                },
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

        Text(
            text = stringResource(R.string.settings_rates_relative_note, baseCurrency.code),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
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
            OutlinedTextField(
                value = text,
                onValueChange = { raw ->
                    val updated = rateTexts + (currency.code to raw)
                    rateTexts = updated
                    editedCodes = editedCodes + currency.code
                    // Persist only when every displayed rate is valid.
                    val allValid = otherCurrencies.all { entry ->
                        isValidRateText(updated[entry.code])
                    }
                    if (allValid) {
                        // Overwrite only the edited entries; untouched fields keep
                        // their exact canonical values. Convert edited values back
                        // to the canonical "CZK per 1 unit" form.
                        val edited = editedCodes.mapNotNull { code ->
                            updated[code]?.toDoubleOrNull()?.let { code to it }
                        }.toMap()
                        // Read current canonical rates directly (same pattern as
                        // getRatesLastModified below): the collected `rates` state
                        // updates asynchronously and may be stale if the user types
                        // in a second field before recomposition.
                        val currentRates = ExchangeRatePreference.getRatesToCzk(context)
                        val canonical = RateConversion.enteredToCanonical(currentRates, baseCurrency, edited)
                        // Toast only when the persisted values actually changed,
                        // so repeated keystrokes with the same result stay quiet.
                        if (canonical != lastSavedRates) {
                            // saveRatesToCzk returns false when values are invalid
                            // (non-finite), in which case nothing was persisted.
                            val saved = ExchangeRatePreference.saveRatesToCzk(context, canonical)
                            if (!saved) return@OutlinedTextField
                            lastSavedRates = canonical
                            Toast.makeText(
                                context,
                                context.getString(R.string.settings_rates_saved_toast),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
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
                // Flag invalid values only in fields the user has actually
                // edited, so untouched fields are never highlighted.
                isError = currency.code in editedCodes && !isValidRateText(text),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (index < otherCurrencies.lastIndex) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            }
        }

        // Hint replacing the auto-save note while any edited field is
        // invalid (auto-save is skipped until all rates are valid).
        val anyEditedInvalid = editedCodes.any { code -> !isValidRateText(rateTexts[code]) }
        if (anyEditedInvalid) {
            Text(
                text = stringResource(R.string.settings_rates_invalid_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        } else {
            Text(
                text = stringResource(R.string.settings_rates_auto_save),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }

        // Last-change hint: shows when the custom rates were last
        // saved, or states that the defaults are in effect.
        // Read directly (cheap SharedPreferences read, only while the
        // card is expanded): remember(rates) would go stale after a
        // reset because StateFlow dedupes same-value emissions.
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
            onClick = { showResetDialog = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.settings_reset_rates))
        }
    }

    // Confirmation before wiping user-maintained rates.
    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text(stringResource(R.string.settings_rates_reset_dialog_title)) },
            text = { Text(stringResource(R.string.settings_rates_reset_dialog_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        ExchangeRatePreference.resetRatesToDefaults(context)
                        val canonical = ExchangeRatePreference.getRatesToCzk(context)
                        rateTexts = RateConversion.displayRateTexts(canonical, baseCurrency)
                        lastSavedRates = canonical
                        editedCodes = emptySet()
                        showResetDialog = false
                    }
                ) {
                    Text(stringResource(R.string.settings_rates_reset_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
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
    // Collapsible group for the secondary links (GitHub / privacy / license),
    // keeping the card compact by default.
    var moreExpanded by rememberSaveable { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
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

            // Note: Icons.Default.Cafe is not available in the current
            // material-icons version, so Favorite is kept for the donation row.
            AboutLinkRow(
                icon = Icons.Default.Favorite,
                title = stringResource(R.string.settings_donation_title),
                description = stringResource(R.string.settings_donation_desc),
                onClick = onDonationClick
            )

            // "More information": collapsible group for the three secondary
            // links, keeping the default card height small.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple()
                    ) { moreExpanded = !moreExpanded },
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = stringResource(R.string.settings_about_more_info),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (moreExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = stringResource(R.string.settings_about_more_toggle),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(
                visible = moreExpanded,
                enter = expandVertically(animationSpec = tween(200)) + fadeIn(animationSpec = tween(200)),
                exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(animationSpec = tween(200))
            ) {
                Column {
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
                }
            }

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
                    style = MaterialTheme.typography.bodySmall,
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
 * Shared "icon + title + description" row geometry used by every row on the
 * Settings screen: 24dp primary-tinted icon, 16dp horizontal spacing,
 * bodyLarge Medium title, bodySmall description, 12dp vertical padding and a
 * ripple indication. An optional trailing icon (e.g. a chevron) renders at the
 * row's end.
 */
@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    description: String?,
    onClick: () -> Unit,
    trailingIcon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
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
        if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * A single tappable row inside [AboutCard]: icon + title + description with
 * no trailing chevron (thin wrapper over [SettingsRow]).
 */
@Composable
private fun AboutLinkRow(
    icon: ImageVector,
    title: String,
    description: String?,
    onClick: () -> Unit
) {
    SettingsRow(
        icon = icon,
        title = title,
        description = description,
        onClick = onClick
    )
}

/**
 * A tappable navigation card row: icon + title + description with a trailing
 * chevron (used by the History and Backup cards on the main settings screen).
 * Thin wrapper over [SettingsRow] inside a card surface.
 */
@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        SettingsRow(
            icon = icon,
            title = title,
            description = description,
            onClick = onClick,
            trailingIcon = Icons.Default.ChevronRight,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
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
private fun SelectableOptionRow(
    label: String,
    description: String?,
    // Null hides the circle icon entirely (e.g. language rows carry the flag
    // in the label instead).
    icon: ImageVector?,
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
                indication = ripple()
            ) { onClick() },
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Icon with background circle (omitted when icon == null)
        if (icon != null) {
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
