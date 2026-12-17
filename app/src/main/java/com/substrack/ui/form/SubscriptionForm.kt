package com.substrack.ui.form

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.substrack.data.Currency
import com.substrack.ui.form.EnhancedServiceSelector
import com.substrack.ui.contract.ContractPeriodSelector
import com.substrack.ui.contract.SelectionSegment
import com.substrack.ui.contract.SelectionSegmentedRow
import com.substrack.ui.contract.contractParamsToEndDate
import com.substrack.ui.contract.endDateToContractParams
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.substrack.data.ContractDurationType
import com.substrack.data.PaymentFrequency
import com.substrack.data.ReminderType
import com.substrack.data.Subscription
import com.substrack.data.CurrencyPreference
import com.substrack.util.DateUtils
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
    startReminderType: ReminderType,
    startCustomReminderDays: Int?,
    startReminderIntervalMonths: Int?,
    startSelectedServiceIcon: String,
    startSelectedCurrency: String,
    isStartDateEditable: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (name: String, paymentAmount: Double, paymentFrequency: PaymentFrequency, contractDurationType: ContractDurationType, contractDurationValue: Int, contractEndDate: Long?, startDate: Long, reminderType: ReminderType, customReminderDays: Int?, reminderIntervalMonths: Int?, icon: String, currency: String) -> Unit
) {
    // rememberSaveable keeps the whole draft across configuration changes and
    // process death (all value types below are auto-savable, enums included).
    var step by rememberSaveable { mutableStateOf(1) }
    var name by rememberSaveable { mutableStateOf(startName) }
    var paymentAmount by rememberSaveable { mutableStateOf(startAmount) }
    var paymentFrequency by rememberSaveable { mutableStateOf(startFrequency) }
    var startDateValue by rememberSaveable { mutableStateOf(startDate) }
    var endDate by rememberSaveable { mutableStateOf(startEndDate) }
    var reminderType by rememberSaveable { mutableStateOf(startReminderType) }
    var customReminderDays by rememberSaveable { mutableStateOf(startCustomReminderDays) }
    // Periodic reminder interval (months) — only meaningful for INDEFINITE contracts.
    var reminderIntervalMonths by rememberSaveable { mutableStateOf(startReminderIntervalMonths) }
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

                        // ── Payment frequency ─────────────────────────────
                        Text(
                            text = stringResource(R.string.payment_frequency),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                        )
                        val frequencyLabels = listOf(
                            stringResource(R.string.payment_frequency_daily),
                            stringResource(R.string.payment_frequency_weekly),
                            stringResource(R.string.payment_frequency_monthly),
                            stringResource(R.string.payment_frequency_yearly)
                        )
                        SelectionSegmentedRow(
                            segments = PaymentFrequency.entries.map { freq ->
                                SelectionSegment(label = frequencyLabels[freq.ordinal])
                            },
                            selectedIndex = paymentFrequency.ordinal,
                            onSelect = { index -> paymentFrequency = PaymentFrequency.entries[index] }
                        )

                        // ── Price ─────────────────────────────────────────
                        com.substrack.ui.MoneyInput(
                            value = paymentAmount,
                            onValueChange = {
                                paymentAmount = it
                                costError = it.isNotEmpty() && it.toDoubleOrNull()?.let { v -> v > 0.0 } != true
                            },
                            label = stringResource(R.string.subscription_cost),
                            currency = selectedCurrency,
                            onCurrencyChange = { newCode ->
                                selectedCurrency = newCode
                                CurrencyPreference.saveLastCurrency(currentContext, newCode)
                            },
                            isError = costError,
                                modifier = Modifier.fillMaxWidth()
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
                        ContractPeriodSelector(
                            startDate = startDateValue,
                            endDate = endDate,
                            isStartDateEditable = isStartDateEditable,
                            onStartDateChanged = { startDateValue = it },
                            onEndDateChanged = { endDate = it },
                            onIndefiniteToggled = { endDate = null },
                            reminderType = reminderType,
                            customReminderDays = customReminderDays,
                            onReminderTypeChanged = { newType, customDays ->
                                reminderType = newType
                                customReminderDays = customDays
                            },
                            reminderIntervalMonths = reminderIntervalMonths,
                            onReminderIntervalChanged = { reminderIntervalMonths = it },
                            paymentFrequency = paymentFrequency,
                            paymentAmount = paymentAmount.toDoubleOrNull() ?: 0.0,
                            currency = Currency.fromCode(selectedCurrency)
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
                                    reminderType,
                                    customReminderDays,
                                    reminderIntervalMonths,
                                    selectedServiceIcon,
                                    selectedCurrency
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
    onConfirm: (name: String, paymentAmount: Double, paymentFrequency: PaymentFrequency, contractDurationType: ContractDurationType, contractDurationValue: Int, contractEndDate: Long?, startDate: Long, reminderType: ReminderType, customReminderDays: Int?, reminderIntervalMonths: Int?, icon: String, currency: String) -> Unit
) {
    SubscriptionFormModal(
        title = stringResource(R.string.add_subscription),
        startName = "",
        startAmount = "",
        startFrequency = PaymentFrequency.MONTHLY,
        startDate = Calendar.getInstance().timeInMillis,
        startEndDate = null,
        startReminderType = ReminderType.TWO_WEEKS,
        startCustomReminderDays = null,
        startReminderIntervalMonths = null,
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
    onConfirm: (name: String, paymentAmount: Double, paymentFrequency: PaymentFrequency, contractDurationType: ContractDurationType, contractDurationValue: Int, contractEndDate: Long?, startDate: Long, reminderType: ReminderType, customReminderDays: Int?, reminderIntervalMonths: Int?, icon: String, currency: String) -> Unit
) {
    SubscriptionFormModal(
        title = stringResource(R.string.edit_subscription_title, subscription.name),
        startName = subscription.name,
        startAmount = String.format(java.util.Locale.US, "%.2f", subscription.paymentAmount),
        startFrequency = subscription.paymentFrequency,
        startDate = subscription.startDate,
        startEndDate = contractParamsToEndDate(
            subscription.startDate,
            subscription.contractDurationType,
            subscription.contractDurationValue,
            subscription.contractEndDate
        ).takeIf { it != Long.MAX_VALUE },
        startReminderType = subscription.reminderType,
        startCustomReminderDays = subscription.customReminderDays,
        startReminderIntervalMonths = subscription.reminderIntervalMonths,
        startSelectedServiceIcon = subscription.icon,
        startSelectedCurrency = subscription.currency,
        isStartDateEditable = true,
        onDismiss = onDismiss,
        onConfirm = onConfirm
    )
}

// ──── Date Picker Dialog ───────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimpleDatePickerDialog(
    initialDate: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit
) {
    val datePickerState = rememberDatePickerState(
        // DatePicker expects UTC-midnight millis; convert the local timestamp.
        initialSelectedDateMillis = DateUtils.toUtcMillis(initialDate)
    )

    Dialog(onDismissRequest = onDismiss) {
        Box(modifier = Modifier.padding(16.dp)) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .heightIn(max = 560.dp)
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                // Scrollable middle section; buttons below stay pinned.
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = stringResource(R.string.date_selection_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    DatePicker(
                        state = datePickerState,
                        title = { Text(stringResource(R.string.date_picker_title)) },
                        colors = DatePickerDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface,
                            headlineContentColor = MaterialTheme.colorScheme.onSurface,
                            subheadContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            todayDateBorderColor = Color.Transparent,
                            todayContentColor = MaterialTheme.colorScheme.primary,
                            selectedDayContainerColor = MaterialTheme.colorScheme.primary,
                            selectedDayContentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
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
                    TextButton(
                        onClick = {
                            datePickerState.selectedDateMillis?.let { millis ->
                                // DatePicker millis are UTC midnight; normalize to local
                                // start-of-day so the picked calendar day is preserved.
                                onConfirm(DateUtils.startOfDayFromUtc(millis))
                            } ?: onDismiss()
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




