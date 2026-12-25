package com.substrack.ui.contract

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.substrack.R
import com.substrack.ui.form.SimpleDatePickerDialog
import com.substrack.data.ContractDurationType
import com.substrack.data.Currency
import com.substrack.data.PaymentFrequency
import com.substrack.data.ReminderIntervalUnit
import com.substrack.data.Subscription
import com.substrack.ui.reminder.ReminderFiniteLeadTimeSlider
import com.substrack.ui.reminder.ReminderFormState
import com.substrack.ui.reminder.ReminderIntervalCustomInput
import com.substrack.ui.reminder.ReminderLivePreviewRow
import com.substrack.ui.reminder.ReminderTimeRow
import com.substrack.ui.reminder.ReminderWhyBox
import com.substrack.data.calculatePaymentsInContract
import com.substrack.util.DateUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ──── Contract Period Helpers (new UX) ────────────────────────────────────────

/**
 * Converts startDate + endDate into ContractDurationType, contractDurationValue, and contractEndDate.
 * Used when saving to persist the old data model.
 * Day-granularity, inclusive, local-calendar-based — see [com.substrack.util.DateUtils].
 */
fun endDateToContractParams(
    startDate: Long,
    endDate: Long?
): Pair<Pair<ContractDurationType, Int>, Long?> = DateUtils.endDateToContractParams(startDate, endDate)

/**
 * Converts contract parameters back to an end date.
 * Day-granularity, inclusive, local-calendar-based — see [com.substrack.util.DateUtils].
 */
fun contractParamsToEndDate(
    startDate: Long,
    contractDurationType: ContractDurationType,
    contractDurationValue: Int,
    contractEndDate: Long?
): Long = DateUtils.contractParamsToEndDate(startDate, contractDurationType, contractDurationValue, contractEndDate)

/**
 * Formats duration between two dates for display.
 * Returns plain strings like "1 den", "3 dny", "6 měsíců", "2 roky", "5 let".
 */
fun formatDuration(context: Context, startDate: Long, endDate: Long): String {
    if (endDate == Long.MAX_VALUE) return ""

    val resources = context.resources
    val startCal = java.util.Calendar.getInstance().apply { timeInMillis = startDate }
    val endCal = java.util.Calendar.getInstance().apply { timeInMillis = endDate }

    val yearsDiff = endCal.get(java.util.Calendar.YEAR) - startCal.get(java.util.Calendar.YEAR)
    val monthsDiff = endCal.get(java.util.Calendar.MONTH) - startCal.get(java.util.Calendar.MONTH)
    val totalMonths = yearsDiff * 12 + monthsDiff
    val daysDiff = DateUtils.daysBetween(startDate, endDate)

    fun yearsText(count: Int): String = resources.getQuantityString(R.plurals.duration_years, count, count)
    fun monthsText(count: Int): String = resources.getQuantityString(R.plurals.duration_months, count, count)
    fun daysText(count: Int): String = resources.getQuantityString(R.plurals.duration_days, count, count)

    return when {
        totalMonths >= 12 -> {
            val years = totalMonths / 12
            val remMonths = totalMonths % 12
            when {
                remMonths == 0 -> yearsText(years)
                else -> resources.getString(R.string.duration_years_months, yearsText(years), monthsText(remMonths))
            }
        }
        totalMonths > 0 -> monthsText(totalMonths)
        else -> daysText(daysDiff.toInt().coerceAtLeast(1))
    }
}

/**
 * Generates quick-end-date presets appropriate for the current context.
 * Returns list of (label, endDateMillis?) pairs where null means indefinite.
 */
fun generateQuickPresets(context: Context, startDate: Long, currentEndDate: Long?): List<Pair<String, Long?>> {
    val resources = context.resources
    fun monthsText(count: Int): String = resources.getString(R.string.preset_months, count)
    fun yearsText(count: Int): String = resources.getQuantityString(R.plurals.duration_years, count, count)

    // v3 scenario A+B: 1 week | 1 month | 3 months | 6 months | 1 year | 2 years | ∞
    // ("Vlastní…" duration = the KONČÍ card's date picker, no extra preset needed.)
    return listOf(
        resources.getString(R.string.preset_week) to createEndDateByDays(startDate, 7),
        resources.getString(R.string.preset_month) to createEndDateByMonths(startDate, 1),
        monthsText(3) to createEndDateByMonths(startDate, 3),
        monthsText(6) to createEndDateByMonths(startDate, 6),
        yearsText(1) to createEndDateByYears(startDate, 1),
        yearsText(2) to createEndDateByYears(startDate, 2),
        "∞" to null
    )
}

private fun createEndDateByDays(startDate: Long, days: Int): Long {
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = startDate }
    cal.add(java.util.Calendar.DAY_OF_MONTH, days)
    return cal.timeInMillis
}

private fun createEndDateByMonths(startDate: Long, months: Int): Long {
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = startDate }
    cal.add(java.util.Calendar.MONTH, months)
    return cal.timeInMillis
}

private fun createEndDateByYears(startDate: Long, years: Int): Long {
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = startDate }
    cal.add(java.util.Calendar.YEAR, years)
    return cal.timeInMillis
}

// ──── Contract Period Selector ─────────────────────────────────────────────────

/** Single segment in a [SelectionSegmentedRow]. */
internal data class SelectionSegment(
    val label: String
)

/**
 * Shared Material 3 segmented-control row used for single-choice selections
 * (payment frequency, contract quick presets). Selected segment gets a
 * secondaryContainer fill + check icon; unselected segments keep an outline.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SelectionSegmentedRow(
    segments: List<SelectionSegment>,
    selectedIndex: Int?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    SingleChoiceSegmentedButtonRow(
        modifier = modifier.fillMaxWidth(),
        space = 6.dp
    ) {
        segments.forEachIndexed { index, segment ->
            val isSelected = index == selectedIndex
            SegmentedButton(
                selected = isSelected,
                onClick = { onSelect(index) },
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize(),
                shape = SegmentedButtonDefaults.itemShape(index = index, count = segments.size),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    activeContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    inactiveContainerColor = MaterialTheme.colorScheme.surface,
                    inactiveContentColor = MaterialTheme.colorScheme.onSurface
                ),
                icon = {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            ) {
                Text(
                    text = segment.label,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * "TRVÁNÍ KONTRAKTU" section: start/end date cards, quick preset chips and
 * the live summary card (duration, payments, total, annual cost, remaining
 * days). The date-picker dialogs live here as well.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContractPeriodSection(
    startDate: Long,
    endDate: Long?,
    isStartDateEditable: Boolean,
    onStartDateChanged: (Long) -> Unit,
    onEndDateChanged: (Long?) -> Unit,
    onIndefiniteToggled: () -> Unit,
    paymentFrequency: PaymentFrequency,
    paymentAmount: Double,
    currency: Currency = Currency.CZK
) {
    var showStartDatePicker by remember { mutableStateOf(false) }
    var showEndDatePicker by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // Display formatting only; runtime locale changes are not a concern here.
    @Suppress("NonObservableLocale")
    val dateFormat = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
    ) {
        // ── "Kontrakt" card ─────────────────────────────────────────────────
        // Same visual style as the "Platba" card in SubscriptionForm and the
        // reminder card below: subtle surfaceVariant tint, small shape.
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
            ),
            shape = MaterialTheme.shapes.small
        ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Card title + helper (replaces the old standalone section label).
            Text(
                text = stringResource(R.string.form_contract_card_title),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.form_contract_card_helper),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))

        // NOTE: the old standalone "Délka kontraktu" section label was removed
        // — the card title + helper above replace it.

        // ── Period row: Start date + End date ──────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top
        ) {
            // Start date button
            Box(modifier = Modifier.weight(1f)) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = isStartDateEditable) { showStartDatePicker = true },
                    colors = CardDefaults.cardColors(
                        containerColor = if (isStartDateEditable)
                            MaterialTheme.colorScheme.surface
                        else
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    shape = MaterialTheme.shapes.small
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text(
                            text = stringResource(R.string.contract_period_start),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = dateFormat.format(Date(startDate)),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // End date button
            Box(modifier = Modifier.weight(1f)) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showEndDatePicker = true },
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    shape = MaterialTheme.shapes.small
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text(
                            text = stringResource(R.string.contract_period_end),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (endDate == null || endDate == Long.MAX_VALUE) {
                                stringResource(R.string.contract_period_indefinite)
                            } else {
                                dateFormat.format(Date(endDate))
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = if (endDate != null && endDate != Long.MAX_VALUE) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // ── Quick preset buttons ───────────────────────────────────────────
        Text(
            text = stringResource(R.string.contract_ends_in),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
        )

        val presets = remember(startDate, endDate) {
            generateQuickPresets(context, startDate, endDate)
        }
        val selectedPresetIndex = presets.indexOfFirst { (_, presetDate) ->
            if (presetDate != null) endDate == presetDate
            else endDate == null || endDate == Long.MAX_VALUE
        }.takeIf { it >= 0 }

        // FlowRow of FilterChips (same style as the reminder chips below):
        // single-choice semantics, but labels wrap instead of truncating.
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            presets.forEachIndexed { index, (label, presetDate) ->
                FilterChip(
                    selected = index == selectedPresetIndex,
                    onClick = {
                        presetDate?.let { onEndDateChanged(it) } ?: onIndefiniteToggled()
                    },
                    label = { Text(label) }
                )
            }
        }

        // ── Live summary panel ────────────────────────────────────────────
        Spacer(modifier = Modifier.height(12.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            shape = MaterialTheme.shapes.small
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                val displayEndDate = if (endDate != null && endDate != Long.MAX_VALUE) endDate else startDate
                // Indefinite contracts: only the Annual cost row is meaningful,
                // so hide the Duration / Payments / Total rows entirely.
                val isIndefinite = endDate == null || endDate == Long.MAX_VALUE
                val previewCurrency = currency

                if (!isIndefinite) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.contract_duration_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (endDate != null && endDate != Long.MAX_VALUE) {
                            formatDuration(context, startDate, displayEndDate)
                        } else {
                            "∞"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.contract_payments_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (endDate != null && endDate != Long.MAX_VALUE) {
                            // Derive payments from the actual selected end date:
                            // SPECIFIC_DATE uses daysBetween/30 (min 1), so the
                            // value reflects the real contract period instead of
                            // being coerced to a 1-month MONTHS contract.
                            val sub = Subscription(
                                id = 0, name = "", paymentAmount = paymentAmount,
                                paymentFrequency = paymentFrequency, startDate = startDate,
                                contractDurationType = ContractDurationType.SPECIFIC_DATE,
                                contractDurationValue = 0, contractEndDate = endDate, icon = ""
                            )
                            sub.calculatePaymentsInContract().toString()
                        } else {
                            "∞"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.contract_total_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (endDate != null && endDate != Long.MAX_VALUE) {
                            // Same SPECIFIC_DATE derivation as the payments row
                            // above, so both rows agree on the contract period.
                            val sub = Subscription(
                                id = 0, name = "", paymentAmount = paymentAmount,
                                paymentFrequency = paymentFrequency, startDate = startDate,
                                contractDurationType = ContractDurationType.SPECIFIC_DATE,
                                contractDurationValue = 0, contractEndDate = endDate, icon = ""
                            )
                            // Total for the contract period: payment amount × number
                            // of payments within the contract (same count as the row
                            // above), NOT the annualized cost.
                            val payments = sub.calculatePaymentsInContract()
                            previewCurrency.format(paymentAmount * payments)
                        } else {
                            "∞"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.contract_annual_cost_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = previewCurrency.format(paymentAmount * getAnnualMultiplier(paymentFrequency)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                // Remaining days (only for finite contracts)
                if (endDate != null && endDate != Long.MAX_VALUE) {
                    Spacer(modifier = Modifier.height(4.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.contract_remaining_days),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val daysLeft = DateUtils.daysBetween(System.currentTimeMillis(), endDate)
                        Text(
                            text = if (daysLeft > 0) context.resources.getQuantityString(R.plurals.duration_days, daysLeft.toInt(), daysLeft)
                                else if (daysLeft == 0L) stringResource(R.string.expires_today)
                                else stringResource(R.string.ended),
                            style = MaterialTheme.typography.bodySmall,
                            // Inclusive-day convention: the expiry day is still active,
                            // so daysLeft == 0 ("Expires today") gets the same warning
                            // color as the amber window (0..7) instead of red "Ended".
                            color = if (daysLeft <= 7 && daysLeft >= 0) Color(0xFFFFAB00)
                                else if (daysLeft < 0) Color.Red
                                else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        } // end "Kontrakt" card inner Column
        } // end "Kontrakt" card
    }

    // Start date picker
    if (showStartDatePicker && isStartDateEditable) {
        SimpleDatePickerDialog(
            initialDate = startDate,
            title = stringResource(R.string.contract_period_start),
            onDismiss = { showStartDatePicker = false },
            onConfirm = { selectedDate ->
                startDate.let { currentStart ->
                    // Ensure end date is not before start date
                    if (endDate != null && endDate != Long.MAX_VALUE && selectedDate > endDate) {
                        onEndDateChanged(null) // Clear end date if it's before new start
                    }
                    onStartDateChanged(selectedDate)
                }
                showStartDatePicker = false
            }
        )
    }

    // End date picker
    if (showEndDatePicker) {
        SimpleDatePickerDialog(
            // Normalize Long.MAX_VALUE (indefinite sentinel) to the start date
            // so the picker never receives an overflow timestamp.
            initialDate = endDate?.takeIf { it != Long.MAX_VALUE } ?: startDate,
            title = stringResource(R.string.contract_period_end),
            // Reject dates before the contract starts; the dialog validates this
            // and shows an inline error instead of doing nothing.
            allowedRange = startDate..Long.MAX_VALUE,
            onDismiss = { showEndDatePicker = false },
            onConfirm = { selectedDate ->
                // Don't allow end date before start date
                if (selectedDate >= startDate) {
                    onEndDateChanged(selectedDate)
                }
                showEndDatePicker = false
            }
        )
    }
}

/**
 * Reminder settings card (v3 scenarios A+B): enable/disable toggle →
 * title → why-box →
 * "KDY PŘIPOMENOUT" — for FINITE contracts a single lead-time slider
 * ([ReminderFiniteLeadTimeSlider], shared with ReminderSettingsDialog); for
 * INDEFINITE contracts the interval preset chips + custom unit input —
 * then "ČAS UPOZORNĚNÍ" row → live preview. The [startDate]/[endDate] pair
 * decides which variant applies (indefinite vs finite).
 *
 * The top toggle mirrors ReminderSettingsDialog exactly (same row, same
 * string): when OFF, the whole card content below it is hidden. The caller
 * persists [remindersEnabled] as Subscription.remindersEnabled — the
 * scheduler/worker gates read it, so turning it off cancels reminders and
 * turning it on re-arms them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderSettingsCard(
    startDate: Long,
    endDate: Long?,
    /**
     * Unified reminder form state (lead days, periodic interval value/unit,
     * time hour) shared with ReminderSettingsDialog via
     * [com.substrack.ui.reminder.ReminderFormState] so both UIs cannot drift.
     */
    reminderState: ReminderFormState,
    onReminderStateChange: (ReminderFormState) -> Unit,
    /** Reminder enable/disable state — persisted as [Subscription.remindersEnabled]. */
    remindersEnabled: Boolean,
    onRemindersEnabledChange: (Boolean) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        ),
        shape = MaterialTheme.shapes.small
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            val isIndefiniteContract = endDate == null || endDate == Long.MAX_VALUE

            // Enable/disable reminders toggle — identical row/wording to the
            // one in ReminderSettingsDialog (shared reminder_settings_enable
            // string); when OFF, the rest of the card is hidden, mirroring
            // the dialog. Persistence + rescheduling are owned by the caller.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.reminder_settings_enable))
                Switch(
                    checked = remindersEnabled,
                    onCheckedChange = onRemindersEnabledChange
                )
            }

            if (remindersEnabled) {
                // (a) Card title
                Text(
                    text = stringResource(
                        if (isIndefiniteContract) R.string.reminder_card_title_indefinite
                        else R.string.reminder_card_title_finite
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))

                // (b) Why-box (blue strip)
                ReminderWhyBox(
                    text = stringResource(
                        if (isIndefiniteContract) R.string.reminder_why_indefinite
                        else R.string.reminder_why_finite
                    )
                )
                Spacer(modifier = Modifier.height(10.dp))

                // (c) "KDY PŘIPOMENOUT" — presets + custom input (no slider)
                Text(
                    text = stringResource(R.string.reminder_when_header),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))

                if (isIndefiniteContract) {
                    // Periodic interval presets (magnitude + unit) — the reminder
                    // fires every N units from the startDate anchor.
                    var customMode by remember { mutableStateOf(false) }

                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                    reminderState.intervalValue == value &&
                                    reminderState.intervalUnit == unit,
                                onClick = {
                                    customMode = false
                                    onReminderStateChange(
                                        reminderState.copy(
                                            intervalValue = value,
                                            intervalUnit = unit
                                        )
                                    )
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
                        Spacer(modifier = Modifier.height(8.dp))
                        // Numeric magnitude + segmented unit selector with
                        // per-unit range validation (DAYS 1–365, WEEKS 1–52,
                        // MONTHS 1–60, YEARS 1–10).
                        val unit = reminderState.intervalUnit
                        val range = ReminderFormState.intervalRange(unit)
                        ReminderIntervalCustomInput(
                            value = (reminderState.intervalValue ?: range.first)
                                .coerceIn(range.first, range.last),
                            unit = unit,
                            onValueChange = { newValue ->
                                onReminderStateChange(reminderState.copy(intervalValue = newValue))
                            },
                            onUnitChange = { newUnit ->
                                val newRange = ReminderFormState.intervalRange(newUnit)
                                val currentValue = reminderState.intervalValue
                                onReminderStateChange(
                                    reminderState.copy(
                                        intervalUnit = newUnit,
                                        intervalValue = (currentValue ?: newRange.first)
                                            .coerceIn(newRange.first, newRange.last)
                                    )
                                )
                            }
                        )
                    }
                } else if (endDate != null) {
                    // Finite contracts: single lead-time slider (shared with
                    // ReminderSettingsDialog so the two UIs cannot drift). The
                    // right end is the contract end date, the left end is the
                    // observation day (future start, else today).
                    ReminderFiniteLeadTimeSlider(
                        startDate = startDate,
                        endDate = endDate,
                        daysBefore = reminderState.daysBefore,
                        onDaysBeforeChange = { days ->
                            onReminderStateChange(reminderState.copy(daysBefore = days))
                        }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // (d) "ČAS UPOZORNĚNÍ" row (analog 12h dial, 30-min snap).
                ReminderTimeRow(
                    timeHour = reminderState.timeHour,
                    timeMinutes = reminderState.timeMinutes,
                    onTimeChange = { hour, minutes ->
                        onReminderStateChange(
                            reminderState.copy(timeHour = hour, timeMinutes = minutes)
                        )
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                // (e) Live preview — computed via the scheduler's day-resolution
                // helpers, never static text.
                ReminderLivePreviewRow(
                    startDate = startDate,
                    endDate = endDate,
                    isIndefinite = isIndefiniteContract,
                    state = reminderState
                )
            }
        }
    }
}

/**
 * Returns the annual multiplier for a payment frequency.
 */
private fun getAnnualMultiplier(frequency: PaymentFrequency): Double = when (frequency) {
    PaymentFrequency.DAILY -> 365.0
    PaymentFrequency.WEEKLY -> 52.0
    PaymentFrequency.MONTHLY -> 12.0
    PaymentFrequency.YEARLY -> 1.0
}