package com.substrack.ui.form

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.sp
import com.substrack.data.Currency
import com.substrack.ui.form.EnhancedServiceSelector
import com.substrack.ui.contract.ContractPeriodSection
import com.substrack.ui.contract.ReminderSettingsCard
import com.substrack.ui.contract.contractParamsToEndDate
import com.substrack.ui.contract.endDateToContractParams
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.substrack.data.ContractDurationType
import com.substrack.data.PaymentFrequency
import com.substrack.data.Subscription
import com.substrack.ui.reminder.ReminderFormState
import com.substrack.data.CurrencyPreference
import com.substrack.util.DateUtils
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import com.substrack.R

// ──── Add/Edit Subscription Dialogs (shared fullscreen modal) ─────────────────

@Composable
private fun SubscriptionFormModal(
    title: String,
    startName: String,
    startAmount: String,
    startFrequency: PaymentFrequency,
    startDate: Long,
    startEndDate: Long?,
    startReminderState: ReminderFormState,
    startRemindersEnabled: Boolean = true,
    startSelectedServiceIcon: String,
    startSelectedCurrency: String,
    isStartDateEditable: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (name: String, paymentAmount: Double, paymentFrequency: PaymentFrequency, contractDurationType: ContractDurationType, contractDurationValue: Int, contractEndDate: Long?, startDate: Long, reminderState: ReminderFormState, icon: String, currency: String, remindersEnabled: Boolean) -> Unit
) {
    // System Back closes the modal with the same action as the Cancel button.
    // This modal is composed after the screen-level BackHandlers (selection
    // mode, Settings/Backup/History), and the most recently registered enabled
    // BackHandler wins — so while the modal is open it takes precedence.
    BackHandler(enabled = true) { onDismiss() }

    // rememberSaveable keeps the whole draft across configuration changes and
    // process death (all value types below are auto-savable, enums included).
    var step by rememberSaveable { mutableStateOf(1) }
    var name by rememberSaveable { mutableStateOf(startName) }
    var paymentAmount by rememberSaveable { mutableStateOf(startAmount) }
    var paymentFrequency by rememberSaveable { mutableStateOf(startFrequency) }
    var startDateValue by rememberSaveable { mutableStateOf(startDate) }
    var endDate by rememberSaveable { mutableStateOf(startEndDate) }
    // Unified reminder form state (lead days, periodic interval value/unit,
    // time hour) — shared model with ReminderSettingsDialog.
    var reminderState by rememberSaveable { mutableStateOf(startReminderState) }
    // Reminder enable/disable — persisted as Subscription.remindersEnabled
    // (prefilled from the edited subscription, default enabled for new ones).
    var remindersEnabled by rememberSaveable { mutableStateOf(startRemindersEnabled) }
    var nameError by rememberSaveable { mutableStateOf(false) }
    var costError by rememberSaveable { mutableStateOf(false) }
    var selectedServiceIcon by rememberSaveable { mutableStateOf(startSelectedServiceIcon) }
    val currentContext = LocalContext.current
    var selectedCurrency by rememberSaveable { mutableStateOf(startSelectedCurrency) }

    val priceValid = paymentAmount.isNotEmpty() && paymentAmount.toDoubleOrNull()?.let { it > 0.0 } == true
    val isValid = name.isNotBlank() && priceValid

    // Rendered as a fullscreen overlay inside the ACTIVITY window, not as a
    // Compose Dialog. On some devices (verified on ASUS I006D, 1080x2400,
    // gesture nav) the dialog window's content frame stays inset by the system
    // bars while Compose measures the content against the full screen size,
    // which pushed the bottom bar (Cancel/Continue) off-screen. The activity
    // window is edge-to-edge and dispatches system-bar/IME insets correctly,
    // so the inset modifiers below position the bars on every display.
    Box(modifier = Modifier.fillMaxSize()) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // ── Top bar ─────────────────────────────────────────────
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 4.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.cancel),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val stepLabel = if (step == 1) stringResource(R.string.step_1) else stringResource(R.string.step_2)
                        LinearProgressIndicator(
                            progress = { step / 2f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .height(4.dp)
                                .semantics { contentDescription = stepLabel },
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            strokeCap = StrokeCap.Round
                        )
                    }
                    Spacer(modifier = Modifier.width(48.dp))
                }

                // ── Scrollable content ───────────────────────────────────
                // Both steps are top-aligned; the content Column scrolls
                // when the keyboard or a small screen makes it taller than
                // the viewport.
                if (step == 1) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .imePadding()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.service_tab),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                        )
                        EnhancedServiceSelector(
                            initialIcon = selectedServiceIcon,
                            initialName = name,
                            onSelectionChanged = { icon, serviceName ->
                                selectedServiceIcon = icon
                                name = serviceName
                                nameError = serviceName.isBlank()
                            }
                        )
                        if (nameError) {
                            Text(
                                text = stringResource(R.string.error_service_name_empty),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(start = 16.dp, top = 4.dp)
                            )
                        }

                        // ── "Platba" card: amount + frequency in one field ─
                        // The frequency selector moved INTO the MoneyInput's
                        // trailingIcon slot as a second dropdown suffix; the
                        // old standalone segmented row was removed.
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                            ),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.form_payment_card_title),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.form_payment_card_helper),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(8.dp))

                                var frequencyMenuExpanded by remember { mutableStateOf(false) }

                                com.substrack.ui.MoneyInput(
                                    value = paymentAmount,
                                    onValueChange = {
                                        paymentAmount = it
                                        costError = it.isNotEmpty() && it.toDoubleOrNull()?.let { v -> v > 0.0 } != true
                                    },
                                    // Card title acts as the label — avoid a doubled label.
                                    label = "",
                                    currency = selectedCurrency,
                                    onCurrencyChange = { newCode ->
                                        selectedCurrency = newCode
                                        CurrencyPreference.saveLastCurrency(currentContext, newCode)
                                    },
                                    isError = costError,
                                    modifier = Modifier.fillMaxWidth(),
                                    frequencySuffixLabel = stringResource(
                                        when (paymentFrequency) {
                                            PaymentFrequency.DAILY -> R.string.payment_frequency_daily
                                            PaymentFrequency.WEEKLY -> R.string.payment_frequency_weekly
                                            PaymentFrequency.MONTHLY -> R.string.payment_frequency_monthly
                                            PaymentFrequency.YEARLY -> R.string.payment_frequency_yearly
                                        }
                                    ),
                                    frequencySuffix = {
                                        // Frequency dropdown — same visual style
                                        // as the currency dropdown in MoneyInput.
                                        // Hoisted out of the semantics lambda
                                        // (stringResource is not callable there).
                                        val frequencyContentDescription = stringResource(R.string.payment_frequency)
                                        Box(contentAlignment = Alignment.Center) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .semantics {
                                                        contentDescription = frequencyContentDescription
                                                    }
                                                    .clickable { frequencyMenuExpanded = !frequencyMenuExpanded }
                                                    .padding(horizontal = 8.dp, vertical = 12.dp)
                                            ) {
                                                Text(
                                                    text = stringResource(
                                                        when (paymentFrequency) {
                                                            PaymentFrequency.DAILY -> R.string.payment_frequency_daily
                                                            PaymentFrequency.WEEKLY -> R.string.payment_frequency_weekly
                                                            PaymentFrequency.MONTHLY -> R.string.payment_frequency_monthly
                                                            PaymentFrequency.YEARLY -> R.string.payment_frequency_yearly
                                                        }
                                                    ),
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                                Spacer(modifier = Modifier.width(2.dp))
                                                Icon(
                                                    imageVector = Icons.Default.ArrowDropDown,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            DropdownMenu(
                                                expanded = frequencyMenuExpanded,
                                                onDismissRequest = { frequencyMenuExpanded = false }
                                            ) {
                                                val selectedDesc = stringResource(R.string.accessibility_selected)
                                                PaymentFrequency.entries.forEach { freq ->
                                                    val isSelected = freq == paymentFrequency
                                                    DropdownMenuItem(
                                                        onClick = {
                                                            paymentFrequency = freq
                                                            frequencyMenuExpanded = false
                                                        },
                                                        modifier = if (isSelected) {
                                                            Modifier.semantics { stateDescription = selectedDesc }
                                                        } else {
                                                            Modifier
                                                        },
                                                        text = {
                                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                                if (isSelected) {
                                                                    Icon(
                                                                        imageVector = Icons.Default.Check,
                                                                        contentDescription = null,
                                                                        tint = MaterialTheme.colorScheme.primary,
                                                                        modifier = Modifier.size(18.dp)
                                                                    )
                                                                    Spacer(modifier = Modifier.width(8.dp))
                                                                } else {
                                                                    Spacer(modifier = Modifier.width(26.dp))
                                                                }
                                                                Text(
                                                                    text = stringResource(
                                                                        when (freq) {
                                                                            PaymentFrequency.DAILY -> R.string.payment_frequency_daily
                                                                            PaymentFrequency.WEEKLY -> R.string.payment_frequency_weekly
                                                                            PaymentFrequency.MONTHLY -> R.string.payment_frequency_monthly
                                                                            PaymentFrequency.YEARLY -> R.string.payment_frequency_yearly
                                                                        }
                                                                    ),
                                                                    fontSize = 14.sp,
                                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                                                )
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                )
                            }
                        }

                        // ── Contract period (dates + presets + summary) ───
                        // The summary card already includes the annual-cost row,
                        // so the standalone preview card was removed.
                        ContractPeriodSection(
                            startDate = startDateValue,
                            endDate = endDate,
                            isStartDateEditable = isStartDateEditable,
                            onStartDateChanged = { startDateValue = it },
                            onEndDateChanged = { endDate = it },
                            onIndefiniteToggled = { endDate = null },
                            paymentFrequency = paymentFrequency,
                            paymentAmount = paymentAmount.toDoubleOrNull() ?: 0.0,
                            currency = Currency.fromCode(selectedCurrency)
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .imePadding()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                    ) {
                        ReminderSettingsCard(
                            startDate = startDateValue,
                            endDate = endDate,
                            reminderState = reminderState,
                            onReminderStateChange = { reminderState = it },
                            remindersEnabled = remindersEnabled,
                            onRemindersEnabledChange = { remindersEnabled = it }
                        )
                    }
                }

                // ── Bottom bar ────────────────────────────────────────────
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (step == 1) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.cancel))
                        }
                        Button(
                            onClick = { step = 2 },
                            enabled = isValid,
                            modifier = Modifier.weight(2f)
                        ) {
                            Text(stringResource(R.string.next_button))
                        }
                    } else {
                        TextButton(
                            onClick = { step = 1 },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.back_button))
                        }
                        Button(
                            onClick = {
                                val (contractParams, contractEndDate) = endDateToContractParams(startDateValue, endDate)
                                val amount = paymentAmount.toDoubleOrNull() ?: return@Button
                                onConfirm(
                                    name,
                                    amount,
                                    paymentFrequency,
                                    contractParams.first,
                                    contractParams.second,
                                    contractEndDate,
                                    startDateValue,
                                    // Clamp the periodic interval into the valid
                                    // per-unit range before handing it to the caller.
                                    reminderState.copy(intervalValue = reminderState.clampedInterval()),
                                    selectedServiceIcon,
                                    selectedCurrency,
                                    remindersEnabled
                                )
                            },
                            enabled = isValid,
                            modifier = Modifier.weight(2f)
                        ) {
                            Text(stringResource(R.string.save))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AddSubscriptionDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, paymentAmount: Double, paymentFrequency: PaymentFrequency, contractDurationType: ContractDurationType, contractDurationValue: Int, contractEndDate: Long?, startDate: Long, reminderState: ReminderFormState, icon: String, currency: String, remindersEnabled: Boolean) -> Unit
) {
    SubscriptionFormModal(
        title = stringResource(R.string.add_subscription),
        startName = "",
        startAmount = "",
        startFrequency = PaymentFrequency.MONTHLY,
        startDate = Calendar.getInstance().timeInMillis,
        startEndDate = null,
        startReminderState = ReminderFormState.DEFAULT,
        // New subscriptions default to reminders enabled.
        startRemindersEnabled = true,
        startSelectedServiceIcon = "",
        startSelectedCurrency = CurrencyPreference.getLastCurrency(LocalContext.current),
        isStartDateEditable = true,
        onDismiss = onDismiss,
        onConfirm = onConfirm
    )
}

@Composable
fun EditSubscriptionDialog(
    subscription: Subscription,
    onDismiss: () -> Unit,
    onConfirm: (name: String, paymentAmount: Double, paymentFrequency: PaymentFrequency, contractDurationType: ContractDurationType, contractDurationValue: Int, contractEndDate: Long?, startDate: Long, reminderState: ReminderFormState, icon: String, currency: String, remindersEnabled: Boolean) -> Unit
) {
    SubscriptionFormModal(
        title = stringResource(R.string.edit_subscription_title, subscription.name),
        startName = subscription.name,
        // Canonical dot-based value ("20.00"): MoneyInput displays it with the
        // locale separator ("20,00") and parses it with toDoubleOrNull(), so the
        // stored string must never use the locale separator itself.
        startAmount = String.format(java.util.Locale.US, "%.2f", subscription.paymentAmount),
        startFrequency = subscription.paymentFrequency,
        startDate = subscription.startDate,
        startEndDate = contractParamsToEndDate(
            subscription.startDate,
            subscription.contractDurationType,
            subscription.contractDurationValue,
            subscription.contractEndDate
        ).takeIf { it != Long.MAX_VALUE },
        // Prefill from the generalized reminder fields (source of truth).
        startReminderState = ReminderFormState(
            daysBefore = subscription.reminderDaysBefore,
            intervalValue = subscription.reminderIntervalValue,
            intervalUnit = subscription.reminderIntervalUnit,
            timeHour = subscription.reminderTimeHour,
            timeMinutes = subscription.reminderTimeMinutes
        ),
        // Prefill the enable/disable toggle from the existing subscription.
        startRemindersEnabled = subscription.remindersEnabled,
        startSelectedServiceIcon = subscription.icon,
        startSelectedCurrency = subscription.currency,
        isStartDateEditable = true,
        onDismiss = onDismiss,
        onConfirm = onConfirm
    )
}

// ──── Date Picker Dialog ───────────────────────────────────────────────────────

/**
 * Date-selection dialog built on [MonthGridCalendar]. The Material 3 DatePicker
 * was removed because it could not highlight weekends or disable arbitrary days
 * and its internal scrolling conflicted with the dialog layout.
 *
 * All timestamps are LOCAL start-of-day millis (see [DateUtils]); no UTC
 * conversions are involved anywhere in this path.
 */
@Composable
fun SimpleDatePickerDialog(
    initialDate: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    /** Optional dialog heading; defaults to [R.string.date_selection_title]. */
    title: String? = null,
    /**
     * Inclusive bounds (local start-of-day millis). Days outside the range are
     * disabled in the calendar grid up front; the OK handler keeps a defensive
     * check that surfaces [R.string.date_picker_out_of_range] in case the range
     * changes while the dialog is open.
     */
    allowedRange: LongRange? = null,
    /** Row of quick-select buttons (label → local timestamp) above the calendar. */
    quickActions: List<Pair<String, Long>> = emptyList()
) {
    var selectedDate by remember { mutableStateOf(DateUtils.startOfDay(initialDate)) }
    var outOfRangeError by remember { mutableStateOf(false) }

    // Prominent selected-date heading. The formatter is hoisted so it is not
    // reallocated on every recomposition.
    val dateFormatter = remember { SimpleDateFormat("EEEE d. MMMM yyyy", Locale.getDefault()) }
    val selectedDateText = dateFormatter.format(Date(selectedDate))

    Dialog(onDismissRequest = onDismiss) {
        Box(modifier = Modifier.padding(16.dp)) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                // Safety net for small screens/landscape: content scrolls, the
                // Cancel/OK row below stays pinned.
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                // Single dialog heading.
                Text(
                    text = title ?: stringResource(R.string.date_selection_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                // Autosizing selected-date heading: starts at titleLarge size
                // and shrinks 1sp per recomposition until the string fits on
                // one line (hasVisualOverflow is true exactly when an ellipsis
                // would be drawn). 14sp is the floor — beyond that the ellipsis
                // is a last resort. Plain remember: the composable is recreated
                // on each dialog entry, so no saveable state is needed.
                var headingFontSize by remember { mutableStateOf(22.sp) }
                Text(
                    text = selectedDateText,
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = headingFontSize),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { result ->
                        if (result.hasVisualOverflow && headingFontSize > 14.sp) {
                            headingFontSize = (headingFontSize.value - 1).sp
                        }
                    }
                )
                Spacer(modifier = Modifier.height(16.dp))
                if (quickActions.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        quickActions.forEach { (label, timestamp) ->
                            // Quick actions must respect the same range as the
                            // calendar: out-of-range timestamps are ignored
                            // instead of confirmed.
                            val inRange = allowedRange == null || timestamp in allowedRange
                            Button(
                                onClick = { if (inRange) onConfirm(timestamp) },
                                enabled = inRange,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(label, maxLines = 1)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
                // No nested scrolling: the calendar has a stable height and
                // disables out-of-range days instead of rejecting them at OK.
                MonthGridCalendar(
                    selectedDate = selectedDate,
                    onDateSelected = { day ->
                        selectedDate = day
                        // The grid disables out-of-range days, so this error can
                        // only appear via the defensive OK check below.
                        outOfRangeError = false
                    },
                    allowedRange = allowedRange,
                    modifier = Modifier.fillMaxWidth()
                )
                // Defensive range error — see the OK button below.
                if (outOfRangeError) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.date_picker_out_of_range),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                } // end of scrollable content
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.cancel))
                    }
                    Button(
                        onClick = {
                            // Defensive safety net: the calendar already disables
                            // out-of-range days, so this can only trigger if the
                            // range changes while the dialog is open.
                            if (allowedRange != null && selectedDate !in allowedRange) {
                                outOfRangeError = true
                            } else {
                                onConfirm(selectedDate)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.ok))
                    }
                }
            }
        }
        }
    }
}




