package com.substrack

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.substrack.data.Subscription
import com.substrack.ui.form.MonthGridCalendar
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
 * with a [MonthGridCalendar], and persists the chosen date via
 * [SubscriptionViewModel.prolongateUntil]. The estimate line ("= X days extra")
 * tracks the currently selected date live.
 *
 * Runs the mutation + undo snackbar on the caller-supplied [scope] so they
 * survive the sheet being dismissed (same contract as the rest of this sheet).
 */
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
    // Selected end date as LOCAL start-of-day millis — the month-grid calendar
    // works in local time end to end, so the UTC-midnight conversion the old M3
    // DatePicker needed is gone. Persisted across rotation via rememberSaveable.
    var selectedEnd by rememberSaveable(subscription.id) {
        mutableStateOf(suggestedEnd)
    }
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
                // Embedded (not a standalone Dialog). The calendar has a stable
                // height and no internal scrolling, so the outer verticalScroll
                // above is the only scroll container — no nesting. Past days are
                // disabled — prolonging to a past date is meaningless.
                MonthGridCalendar(
                    selectedDate = selectedEnd,
                    onDateSelected = { selectedEnd = it },
                    allowedRange = DateUtils.startOfDay(System.currentTimeMillis())..Long.MAX_VALUE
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
                // Strings resolved in callback; recomposition-sensitivity not applicable.
                @Suppress("LocalContextGetResourceValueCall")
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
                            actionLabel = context.getString(R.string.snackbar_undo),
                            duration = SnackbarDuration.Short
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