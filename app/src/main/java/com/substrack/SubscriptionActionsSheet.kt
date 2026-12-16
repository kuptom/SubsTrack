package com.substrack

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.substrack.data.ContractDurationType
import com.substrack.data.Currency
import com.substrack.data.PaymentFrequency
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionStatus
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.formatContractExpiryDate
import com.substrack.data.getContractExpirationDate
import com.substrack.data.isReminderActive
import com.substrack.data.prolongedByContractPeriod
import com.substrack.scheduler.ReminderScheduler
import com.substrack.util.DateUtils
import com.substrack.util.NotificationHelper
import com.substrack.viewmodel.SubscriptionViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * "Subscription actions" bottom sheet — the single place where the
 * snooze / prolong / terminate / delete / edit / reminder-settings decisions live.
 *
 * Opened by tapping a subscription card and from the reminder-notification
 * deep link. The offered actions depend on the subscription's lifecycle
 * [com.substrack.data.SubscriptionStatus]:
 * - ACTIVE — prolong / snooze (while the reminder is active), suspend,
 *   terminate, delete, edit, reminder settings.
 * - SUSPENDED — resume, terminate, delete, edit (reminders are inert while suspended).
 * - TERMINATED — restore, delete, edit.
 * Edit and delete are always available.
 *
 * All data mutations go through [SubscriptionViewModel]; alarm re-arming and
 * snackbar feedback are coordinated here with [ReminderScheduler] and
 * [NotificationHelper], mirroring the notification-action behaviour. The
 * caller owns [scope] (the sheet's own coroutine scope would be cancelled as
 * soon as the sheet dismisses, killing the undo snackbar work).
 *
 * @param subscription live entity — look it up from the observed subscription
 *        list by id so the sheet reacts to data updates.
 * @param onDismiss closes the sheet (no action taken).
 * @param onEdit opens the edit dialog for this subscription.
 * @param onOpenReminderSettings opens the reminder-settings dialog.
 */
@androidx.compose.material3.ExperimentalMaterial3Api
@Composable
fun SubscriptionActionsSheet(
    subscription: Subscription,
    viewModel: SubscriptionViewModel,
    snackbarHostState: SnackbarHostState,
    scope: CoroutineScope,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onOpenReminderSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showTerminateDialog by rememberSaveable(subscription.id) { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable(subscription.id) { mutableStateOf(false) }
    var showProlongDialog by rememberSaveable(subscription.id) { mutableStateOf(false) }

    val daysLeft = subscription.daysUntilContractExpiry()
    // Lifecycle state drives which actions are offered (see class KDoc).
    val status = subscription.status
    // Shared "reminder active" gate (see Subscription.isReminderActive) — the same
    // gate the notification code uses, so snooze/prolong semantics cannot drift.
    // Note: the gate does NOT consider lifecycle status, so reminder-related
    // actions are additionally gated on ACTIVE below.
    val reminderActive = subscription.isReminderActive()
    val canProlong = status == SubscriptionStatus.ACTIVE && reminderActive &&
        subscription.contractDurationType != ContractDurationType.INDEFINITE
    val snoozedUntil = subscription.dismissedUntil?.takeIf { it > System.currentTimeMillis() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // ── Header: icon, name, expiry date, days left, price ──
            SubscriptionActionsHeader(subscription, daysLeft)

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            // ── Prolong by one period (only while the reminder is active) ──
            // Opens the date-picker dialog; the suggested end date is computed
            // inside ProlongPeriodDialog via prolongedByContractPeriod() so the
            // prolongation logic is not duplicated here.
            if (canProlong) {
                Button(
                    onClick = { showProlongDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.EventAvailable,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.actions_prolong_period))
                }
            }

            // ── Edit (always available) ──
            SheetActionRow(
                icon = Icons.Default.Edit,
                label = stringResource(R.string.edit),
                onClick = {
                    onDismiss()
                    onEdit()
                }
            )

            // ── Reminder settings (ACTIVE only — reminders are inert otherwise) ──
            if (status == SubscriptionStatus.ACTIVE) {
                SheetActionRow(
                    icon = Icons.Default.NotificationsActive,
                    label = stringResource(R.string.reminder_settings_title),
                    onClick = {
                        onDismiss()
                        onOpenReminderSettings()
                    }
                )
            }

            // ── Snooze: one prominent state block when snoozed, chips otherwise ──
            // (reminder actions are ACTIVE-only — reminders are inert while suspended)
            if (status == SubscriptionStatus.ACTIVE && snoozedUntil != null) {
                // Active snooze — duration chips are hidden (cancelling restores them).
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = stringResource(
                                    R.string.reminder_snoozed_until,
                                    DateUtils.formatDateTime(snoozedUntil)
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Button(
                            onClick = {
                                onDismiss()
                                scope.launch {
                                    viewModel.cancelSnooze(subscription.id)
                                    // Re-arm the regular reminder schedule (dismissal cleared).
                                    ReminderScheduler.cancelReminder(context, subscription.id)
                                    ReminderScheduler.scheduleAllReminders(context, viewModel)
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.actions_cancel_snooze))
                        }
                    }
                }
            } else if (status == SubscriptionStatus.ACTIVE && reminderActive) {
                // Not snoozed — always-visible duration chips.
                Text(
                    text = stringResource(R.string.actions_snooze_reminder),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                )
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // New single-trigger model: snooze = remind again tomorrow at the
                    // subscription's reminderTimeHour (no fixed 7/30-day dismissals).
                    SnoozeChip(
                        label = stringResource(R.string.actions_snooze_tomorrow),
                        onClick = {
                            snoozeAndReschedule(
                                scope = scope,
                                viewModel = viewModel,
                                snackbarHostState = snackbarHostState,
                                context = context,
                                subscription = subscription,
                                onDismiss = onDismiss,
                                snackbarMessage = context.getString(R.string.snackbar_snoozed_tomorrow_time)
                            ) { id -> viewModel.snoozeUntilTomorrow(id) }
                        }
                    )
                }

                // ── Cancel reminders (permanent — disables reminders + cancels the alarm) ──
                SheetActionRow(
                    icon = Icons.Default.NotificationsOff,
                    label = stringResource(R.string.notification_action_cancel_reminders),
                    onClick = {
                        onDismiss()
                        scope.launch {
                            viewModel.updateReminderConfig(
                                subscription.id,
                                com.substrack.data.ReminderConfig(enabled = false)
                            )
                            ReminderScheduler.cancelReminder(context, subscription.id)
                            NotificationHelper.cancelReminderNotification(context, subscription.id)
                        }
                    }
                )
            }

            // ── Suspend (ACTIVE only, after snooze block, before Terminate) ──
            if (status == SubscriptionStatus.ACTIVE) {
                SheetActionRow(
                    icon = Icons.Default.Pause,
                    label = stringResource(R.string.actions_suspend),
                    onClick = {
                        onDismiss()
                        scope.launch {
                            viewModel.suspendSubscription(subscription.id)
                            ReminderScheduler.cancelReminder(context, subscription.id)
                            NotificationHelper.cancelReminderNotification(context, subscription.id)
                            snackbarHostState.showSnackbar(
                                message = context.getString(R.string.snackbar_suspended)
                            )
                        }
                    }
                )
            }

            // ── Resume (SUSPENDED) / Restore (TERMINATED) ──
            if (status == SubscriptionStatus.SUSPENDED || status == SubscriptionStatus.TERMINATED) {
                SheetActionRow(
                    icon = Icons.Default.PlayArrow,
                    label = stringResource(
                        if (status == SubscriptionStatus.SUSPENDED) R.string.actions_resume
                        else R.string.actions_restore
                    ),
                    onClick = {
                        onDismiss()
                        scope.launch {
                            if (status == SubscriptionStatus.SUSPENDED) {
                                viewModel.resumeSubscription(subscription.id)
                                ReminderScheduler.scheduleAllReminders(context, viewModel)
                                snackbarHostState.showSnackbar(
                                    message = context.getString(R.string.snackbar_resumed)
                                )
                            } else {
                                // Restore already records notification history inside the
                                // ViewModel; dedicated "restored" copy (vs. "resumed").
                                viewModel.restoreSubscription(subscription.id)
                                ReminderScheduler.scheduleAllReminders(context, viewModel)
                                snackbarHostState.showSnackbar(
                                    message = context.getString(R.string.snackbar_restored)
                                )
                            }
                        }
                    }
                )
            }

            // ── Terminate (soft delete — reversible, ACTIVE/SUSPENDED, confirmed) ──
            if (status == SubscriptionStatus.ACTIVE || status == SubscriptionStatus.SUSPENDED) {
                SheetActionRow(
                    icon = Icons.Default.Block,
                    label = stringResource(R.string.actions_terminate),
                    destructive = true,
                    onClick = { showTerminateDialog = true }
                )
            }

            // ── Delete (hard delete — removes the record permanently, confirmed) ──
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SheetActionRow(
                icon = Icons.Default.DeleteForever,
                label = stringResource(R.string.delete),
                destructive = true,
                onClick = { showDeleteDialog = true }
            )

        }
    }

    if (showProlongDialog) {
        // Prolong-by-one-period flow: suggest the automatic prolongation's end date,
        // let the user adjust it, then persist via prolongateUntil.
        ProlongPeriodDialog(
            subscription = subscription,
            viewModel = viewModel,
            snackbarHostState = snackbarHostState,
            scope = scope,
            onDismiss = { showProlongDialog = false }
        )
    }

    if (showTerminateDialog) {
        // Soft delete — informational tone: the subscription can be restored later.
        AlertDialog(
            onDismissRequest = { showTerminateDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = { Text(stringResource(R.string.notification_confirm_terminate_title, subscription.name)) },
            text = { Text(stringResource(R.string.terminate_confirmation_message, subscription.name)) },
            confirmButton = {
                TextButton(onClick = {
                    showTerminateDialog = false
                    onDismiss()
                    scope.launch {
                        viewModel.terminateSubscription(subscription.id)
                        ReminderScheduler.cancelReminder(context, subscription.id)
                        NotificationHelper.sendTerminationUndoNotification(context, subscription)
                        NotificationHelper.cancelReminderNotification(context, subscription.id)
                    }
                }) {
                    Text(
                        text = stringResource(R.string.terminate_confirm_button),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showTerminateDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showDeleteDialog) {
        // Hard delete — warning tone: the action is irreversible.
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text(stringResource(R.string.confirm_delete_title)) },
            text = { Text(stringResource(R.string.confirm_delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    onDismiss()
                    scope.launch {
                        viewModel.delete(subscription)
                        ReminderScheduler.cancelReminder(context, subscription.id)
                        NotificationHelper.cancelReminderNotification(context, subscription.id)
                        snackbarHostState.showSnackbar(
                            message = context.getString(R.string.snackbar_deleted)
                        )
                    }
                }) {
                    Text(
                        text = stringResource(R.string.delete_confirm_button),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

/**
 * Performs a snooze/dismiss action, re-arms the reminder alarm at the new
 * dismissal time (so the reminder re-fires when the snooze ends), closes the
 * sheet and offers an Undo action that restores the pre-action snapshot.
 *
 * Runs on the caller-supplied [scope] (owned by the screen, not the sheet) so
 * the snackbar and its Undo action survive the sheet being dismissed.
 *
 * @param snooze suspend action returning the new dismissedUntil timestamp,
 *        or null when the subscription no longer exists.
 */
private fun snoozeAndReschedule(
    scope: CoroutineScope,
    viewModel: SubscriptionViewModel,
    snackbarHostState: SnackbarHostState,
    context: Context,
    subscription: Subscription,
    onDismiss: () -> Unit,
    snackbarMessage: String,
    snooze: suspend (subscriptionId: Long) -> Long?
) {
    val snapshot = subscription
    scope.launch {
        val newDismissedUntil = snooze(subscription.id) ?: return@launch
        ReminderScheduler.cancelReminder(context, subscription.id)
        ReminderScheduler.scheduleReminderAfterSnooze(context, subscription.id, newDismissedUntil)
        NotificationHelper.cancelReminderNotification(context, subscription.id)
        onDismiss()
        val result = snackbarHostState.showSnackbar(
            message = snackbarMessage,
            actionLabel = context.getString(R.string.snackbar_undo)
        )
        if (result == SnackbarResult.ActionPerformed) {
            // Undo: restore the dismissedUntil and lastNotifiedDate fields the snooze
            // changed, re-reading the current entity so concurrent edits made while the
            // snackbar was visible are not clobbered. History is an append-only audit
            // trail — the snooze entry is intentionally left behind as a record that it
            // happened.
            val current = viewModel.getSubscriptionById(subscription.id)
            if (current != null) {
                viewModel.update(
                    current.copy(
                        dismissedUntil = snapshot.dismissedUntil,
                        lastNotifiedDate = snapshot.lastNotifiedDate
                    )
                )
            }
            ReminderScheduler.cancelReminder(context, subscription.id)
            val restored = snapshot.dismissedUntil
            if (restored != null && restored > System.currentTimeMillis()) {
                ReminderScheduler.scheduleReminderAfterSnooze(context, subscription.id, restored)
            } else {
                ReminderScheduler.scheduleAllReminders(context, viewModel)
            }
        }
    }
}

@Composable
private fun SubscriptionActionsHeader(subscription: Subscription, daysLeft: Int) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Same icon logic as the subscription card: drawable for predefined
        // services, emoji text for custom ones, initials as a fallback.
        if (subscription.icon.isNotBlank()) {
            val iconResId = context.resolveIconResId(subscription.icon)
            if (iconResId != 0) {
                androidx.compose.foundation.Image(
                    painter = painterResource(iconResId),
                    contentDescription = null,
                    modifier = Modifier.size(40.dp)
                )
            } else {
                Text(
                    text = subscription.icon,
                    fontSize = 32.sp,
                    modifier = Modifier.width(44.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        } else {
            Text(
                text = subscription.name.take(1).uppercase(),
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.width(44.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = subscription.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            val curr = Currency.fromCode(subscription.currency)
            val frequencyLabel = stringResource(
                when (subscription.paymentFrequency) {
                    PaymentFrequency.DAILY -> R.string.payment_frequency_daily
                    PaymentFrequency.WEEKLY -> R.string.payment_frequency_weekly
                    PaymentFrequency.MONTHLY -> R.string.payment_frequency_monthly
                    PaymentFrequency.YEARLY -> R.string.payment_frequency_yearly
                }
            )
            Text(
                text = "${curr.format(subscription.paymentAmount)} / $frequencyLabel",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            // Expiry / days-left line is misleading for SUSPENDED / TERMINATED
            // subscriptions — hidden for non-ACTIVE statuses (name + price remain).
            if (subscription.status != SubscriptionStatus.ACTIVE) {
                // no expiry line
            } else if (daysLeft >= 0) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subscription.formatContractExpiryDate() + " · " +
                        (if (daysLeft == 0) {
                            stringResource(R.string.prolongation_today)
                        } else {
                            pluralStringResource(R.plurals.prolongation_upcoming, daysLeft, daysLeft)
                        }),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (subscription.contractDurationType == ContractDurationType.INDEFINITE) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.contract_duration_indefinite),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** A full-width, labeled action row (icon + text, never a bare icon). */
@Composable
private fun SheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    destructive: Boolean = false,
    trailing: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    val contentColor = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = contentColor,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            Icon(
                imageVector = trailing,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/** A snooze duration chip (always visible while the reminder is not snoozed). */
@Composable
private fun SnoozeChip(
    label: String,
    onClick: () -> Unit
) {
    AssistChip(
        onClick = onClick,
        label = { Text(text = label) },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Schedule,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        }
    )
}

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
private fun ProlongPeriodDialog(
    subscription: Subscription,
    viewModel: SubscriptionViewModel,
    snackbarHostState: SnackbarHostState,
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
                        if (result == SnackbarResult.ActionPerformed) {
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