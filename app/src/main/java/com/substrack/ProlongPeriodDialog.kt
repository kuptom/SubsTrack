package com.substrack

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.substrack.data.Subscription
import com.substrack.data.getContractExpirationDate
import com.substrack.data.prolongedByContractPeriod
import com.substrack.scheduler.ReminderScheduler
import com.substrack.util.DateUtils
import com.substrack.util.NotificationHelper
import com.substrack.viewmodel.SubscriptionViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * "Prolong by 1 period" dialog — shows the end date the automatic prolongation
 * would produce ([Subscription.prolongedByContractPeriod] on the current
 * entity — one full contract period, not one month), lets the user adjust it
 * with a DatePicker, and persists the chosen date via
 * [SubscriptionViewModel.prolongateUntil]. The estimate line ("= X days extra")
 * tracks the currently selected date live.
 *
 * Runs the mutation + undo snackbar on the caller-supplied [scope] so they
 * survive the sheet being dismissed (same contract as the rest of this sheet).
 */
@androidx.compose.material3.ExperimentalMaterial3Api
@Composable
internal fun ProlongPeriodDialog(
    subscription: Subscription,
    viewModel: SubscriptionViewModel,
    snackbarHostState: androidx.compose.material3.SnackbarHostState,
    scope: CoroutineScope,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    // Suggested end date — exactly what the automatic prolongation computes,
    // so the prolongation logic is not duplicated in the UI layer.
    val suggestedEnd = remember(subscription) {
        subscription.prolongedByContractPeriod().getContractExpirationDate()
    }
    // DatePicker expects UTC-midnight millis; convert the local timestamp.
    // The selected date is persisted across rotation via rememberSaveable;
    // DatePickerState itself is recreated with the restored value as its
    // initial selection (this Compose version has no DatePickerState Saver).
    val suggestedEndUtc = DateUtils.toUtcMillis(suggestedEnd)
    val selectedDateUtc = rememberSaveable(subscription.id) {
        mutableStateOf(suggestedEndUtc)
    }
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = selectedDateUtc.value
    )
    // Track the user's selection so it survives rotation/config changes.
    val currentSelection = datePickerState.selectedDateMillis ?: selectedDateUtc.value
    LaunchedEffect(currentSelection) {
        selectedDateUtc.value = currentSelection
    }
    // Currently selected date (local start-of-day); falls back to the suggestion
    // until the user picks something. DatePicker millis are UTC midnight.
    val selectedEnd = datePickerState.selectedDateMillis
        ?.let { DateUtils.startOfDayFromUtc(it) }
        ?: suggestedEnd
    val extraDays = DateUtils.daysBetween(System.currentTimeMillis(), selectedEnd).toInt()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.prolong_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(
                        R.string.prolong_dialog_new_end_date,
                        DateUtils.formatDate(selectedEnd)
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                DatePicker(
                    state = datePickerState,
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
                // Hide the estimate when the selected date is today (0 extra
                // days) — "= 0 dní navíc" is meaningless.
                if (extraDays > 0) {
                    Text(
                        text = "= " + pluralStringResource(R.plurals.prolong_extra_days, extraDays, extraDays),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                scope.launch {
                    // Snapshot for undo — captured before the mutation.
                    val snapshot = subscription
                    val prolonged = viewModel.prolongateUntil(subscription.id, selectedEnd)
                    if (prolonged) {
                        ReminderScheduler.cancelReminder(context, subscription.id)
                        ReminderScheduler.scheduleAllReminders(context, viewModel)
                        NotificationHelper.cancelReminderNotification(context, subscription.id)
                        val result = snackbarHostState.showSnackbar(
                            message = context.getString(
                                R.string.snackbar_prolonged_until,
                                DateUtils.formatDate(selectedEnd)
                            ),
                            actionLabel = context.getString(R.string.snackbar_undo)
                        )
                        if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                            // Undo: restore every field prolongateUntil can change —
                            // duration type/value, end date, and the cleared
                            // snooze/notify markers — re-reading the current entity so
                            // concurrent edits made while the snackbar was visible are
                            // not clobbered. History is an append-only audit trail — the
                            // prolong entry is intentionally left behind as a record that
                            // it happened.
                            val current = viewModel.getSubscriptionById(subscription.id)
                            if (current != null) {
                                viewModel.update(
                                    current.copy(
                                        contractDurationType = snapshot.contractDurationType,
                                        contractDurationValue = snapshot.contractDurationValue,
                                        contractEndDate = snapshot.contractEndDate,
                                        lastNotifiedDate = snapshot.lastNotifiedDate,
                                        dismissedUntil = snapshot.dismissedUntil
                                    )
                                )
                            }
                            ReminderScheduler.cancelReminder(context, subscription.id)
                            ReminderScheduler.scheduleAllReminders(context, viewModel)
                        }
                    } else {
                        // INDEFINITE contracts or a stale entity — prolong is a no-op.
                        snackbarHostState.showSnackbar(
                            context.getString(R.string.snackbar_prolong_unavailable)
                        )
                    }
                }
            }) {
                Text(stringResource(R.string.prolong_confirm_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}