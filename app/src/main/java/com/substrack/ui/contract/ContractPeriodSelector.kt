package com.substrack.ui.contract

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Slider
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
import com.substrack.data.ReminderType
import com.substrack.data.Subscription
import com.substrack.data.calculatePaymentsInContract
import com.substrack.data.getAnnualizedCost
import com.substrack.util.DateUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Returns the appropriate label text for contract duration value input field
 * based on the selected contract duration type.
 */
@Composable
fun getContractDurationValueLabel(contractDurationType: ContractDurationType): String {
    return when (contractDurationType) {
        ContractDurationType.DAYS -> stringResource(R.string.contract_duration_days)
        ContractDurationType.MONTHS -> stringResource(R.string.contract_duration_months)
        ContractDurationType.YEARS -> stringResource(R.string.contract_duration_years)
        ContractDurationType.SPECIFIC_DATE -> stringResource(R.string.contract_end_date)
        ContractDurationType.INDEFINITE -> stringResource(R.string.contract_duration_indefinite)
    }
}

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

    return if (currentEndDate != null && currentEndDate < Long.MAX_VALUE) {
        val currentDays = DateUtils.daysBetween(startDate, currentEndDate)
        listOf(
            monthsText(3) to createEndDateByMonths(startDate, 3),
            monthsText(6) to createEndDateByMonths(startDate, 6),
            yearsText(1) to createEndDateByYears(startDate, 1),
            if (currentDays > 365 * 2) yearsText(5) to createEndDateByYears(startDate, 5)
            else yearsText(2) to createEndDateByYears(startDate, 2),
            "∞" to null
        )
    } else {
        listOf(
            monthsText(3) to createEndDateByMonths(startDate, 3),
            monthsText(6) to createEndDateByMonths(startDate, 6),
            yearsText(1) to createEndDateByYears(startDate, 1),
            yearsText(2) to createEndDateByYears(startDate, 2),
            "∞" to null
        )
    }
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
 * Main composable for selecting contract period with live summary.
 * Replaces the old ContractDurationType selector + start date + end date fields.
 */
@Composable
fun ContractPeriodSelector(
    startDate: Long,
    endDate: Long?,
    isStartDateEditable: Boolean,
    onStartDateChanged: (Long) -> Unit,
    onEndDateChanged: (Long?) -> Unit,
    onIndefiniteToggled: () -> Unit,
    reminderType: ReminderType,
    customReminderDays: Int?,
    onReminderTypeChanged: (ReminderType, Int?) -> Unit,
    reminderIntervalMonths: Int?,
    onReminderIntervalChanged: (Int?) -> Unit,
    paymentFrequency: PaymentFrequency,
    paymentAmount: Double,
    currency: Currency = Currency.CZK
) {
    var showStartDatePicker by remember { mutableStateOf(false) }
    var showEndDatePicker by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val dateFormat = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())

    Column(modifier = Modifier.fillMaxWidth()) {
        // ── Period row: Start date + End date ──────────────────────────────
        Text(
            text = stringResource(R.string.contract_duration),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp)
        )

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
            text = stringResource(R.string.contract_quick_presets),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 6.dp)
        )

        val presets = remember(startDate, endDate) {
            generateQuickPresets(context, startDate, endDate)
        }
        val selectedPresetIndex = presets.indexOfFirst { (_, presetDate) ->
            if (presetDate != null) endDate == presetDate
            else endDate == null || endDate == Long.MAX_VALUE
        }.takeIf { it >= 0 }

        SelectionSegmentedRow(
            segments = presets.map { (label, _) ->
                SelectionSegment(label = label)
            },
            selectedIndex = selectedPresetIndex,
            onSelect = { index ->
                val presetDate = presets[index].second
                presetDate?.let { onEndDateChanged(it) } ?: onIndefiniteToggled()
            }
        )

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
                            val sub = Subscription(
                                id = 0, name = "", paymentAmount = paymentAmount,
                                paymentFrequency = paymentFrequency, startDate = startDate,
                                contractDurationType = ContractDurationType.MONTHS,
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
                            val sub = Subscription(
                                id = 0, name = "", paymentAmount = paymentAmount,
                                paymentFrequency = paymentFrequency, startDate = startDate,
                                contractDurationType = ContractDurationType.MONTHS,
                                contractDurationValue = 0, contractEndDate = endDate, icon = ""
                            )
                            previewCurrency.format(sub.getAnnualizedCost())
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

        // ── Reminder settings ─────────────────────────────────────────────
        Spacer(modifier = Modifier.height(8.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
            ),
            shape = MaterialTheme.shapes.small
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = stringResource(R.string.reminder_label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))

                val isIndefiniteContract = endDate == null || endDate == Long.MAX_VALUE
                if (isIndefiniteContract) {
                    // INDEFINITE contracts: periodic reminder interval chips — the
                    // same options as ReminderSettingsDialog. The reminder fires
                    // reminderDaysBefore days before each anniversary of startDate.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(3, 6, 12).forEach { months ->
                            FilterChip(
                                selected = reminderIntervalMonths == months,
                                onClick = { onReminderIntervalChanged(months) },
                                label = {
                                    Text(
                                        when (months) {
                                            3 -> stringResource(R.string.reminder_interval_3_months)
                                            6 -> stringResource(R.string.reminder_interval_6_months)
                                            else -> stringResource(R.string.reminder_interval_12_months)
                                        }
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                } else {
                // Reminder type options (row-based, same pattern as Quick Presets).
                // Presets are derived from the shared ReminderType.presets list so this
                // wizard and the reminder settings dialog can never drift.
                val presetChips: @Composable (ReminderType) -> Unit = { preset ->
                    FilterChip(
                        selected = reminderType == preset && customReminderDays == null,
                        onClick = { onReminderTypeChanged(preset, null) },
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
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ReminderType.presets.take(3).forEach { presetChips(it) }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ReminderType.presets.drop(3).forEach { presetChips(it) }
                    FilterChip(
                        selected = reminderType == ReminderType.CUSTOM,
                        onClick = {
                            val days = customReminderDays ?: 14
                            onReminderTypeChanged(ReminderType.CUSTOM, days)
                        },
                        label = { Text(stringResource(R.string.reminder_custom)) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Custom days slider (only shown when CUSTOM is selected)
                if (reminderType == ReminderType.CUSTOM) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = context.resources.getQuantityString(R.plurals.duration_days, customReminderDays ?: 14, customReminderDays ?: 14),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.reminder_custom_days),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Slider(
                        value = (customReminderDays ?: 14).toFloat(),
                        onValueChange = {
                            val days = it.toInt().coerceIn(1, 90)
                            onReminderTypeChanged(ReminderType.CUSTOM, days)
                        },
                        valueRange = 1f..90f,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Help text (only for non-custom to avoid cluttering)
                if (reminderType != ReminderType.CUSTOM) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.reminder_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                } // end of else — finite contracts keep the days-before presets
            }
        }
    }

    // Start date picker
    if (showStartDatePicker && isStartDateEditable) {
        SimpleDatePickerDialog(
            initialDate = startDate,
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
            initialDate = endDate ?: startDate,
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
 * Returns the annual multiplier for a payment frequency.
 */
private fun getAnnualMultiplier(frequency: PaymentFrequency): Double = when (frequency) {
    PaymentFrequency.DAILY -> 365.0
    PaymentFrequency.WEEKLY -> 52.0
    PaymentFrequency.MONTHLY -> 12.0
    PaymentFrequency.YEARLY -> 1.0
}