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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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
import com.substrack.data.isReminderActive
import com.substrack.scheduler.ReminderScheduler
import com.substrack.util.DateUtils
import com.substrack.util.NotificationHelper
import com.substrack.viewmodel.SubscriptionViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * "Subscription actions" bottom sheet — the single place where the
 * snooze / prolong / terminate / edit / reminder-settings decisions live.
 *
 * Opened by tapping a subscription card and from the reminder-notification
 * deep link. The offered actions depend on the subscription's lifecycle
 * [com.substrack.data.SubscriptionStatus]:
 * - ACTIVE — prolong / snooze (while the reminder is active), suspend,
 *   terminate, edit, reminder settings.
 * - SUSPENDED — resume, terminate, edit (reminders are inert while suspended).
 * - TERMINATED — restore, edit.
 * Edit is always available.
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
            if (canProlong) {
                Button(
                    onClick = {
                        onDismiss()
                        scope.launch {
                            // Snapshot for undo — captured before the mutation.
                            val snapshot = subscription
                            val prolonged = viewModel.prolongateSubscription(subscription.id, 1)
                            if (prolonged) {
                                ReminderScheduler.cancelReminder(context, subscription.id)
                                ReminderScheduler.scheduleAllReminders(context, viewModel)
                                NotificationHelper.cancelReminderNotification(context, subscription.id)
                                val result = snackbarHostState.showSnackbar(
                                    message = context.getString(R.string.snackbar_prolonged),
                                    actionLabel = context.getString(R.string.snackbar_undo)
                                )
                                if (result == SnackbarResult.ActionPerformed) {
                                    // Undo: restore only the fields prolongedContract changed
                                    // (duration/end-date and the cleared snooze/notify markers),
                                    // re-reading the current entity so concurrent edits made
                                    // while the snackbar was visible are not clobbered. History
                                    // is an append-only audit trail — the prolong entry is
                                    // intentionally left behind as a record that it happened.
                                    val current = viewModel.getSubscriptionById(subscription.id)
                                    if (current != null) {
                                        viewModel.update(
                                            current.copy(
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
                    },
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
                    SnoozeChip(
                        label = stringResource(R.string.actions_snooze_tomorrow_noon),
                        onClick = {
                            snoozeAndReschedule(
                                scope = scope,
                                viewModel = viewModel,
                                snackbarHostState = snackbarHostState,
                                context = context,
                                subscription = subscription,
                                onDismiss = onDismiss,
                                snackbarMessage = context.getString(R.string.snackbar_snoozed_tomorrow)
                            ) { id -> viewModel.snoozeUntilTomorrowNoon(id) }
                        }
                    )
                    SnoozeChip(
                        label = stringResource(R.string.actions_snooze_7_days),
                        onClick = {
                            snoozeAndReschedule(
                                scope = scope,
                                viewModel = viewModel,
                                snackbarHostState = snackbarHostState,
                                context = context,
                                subscription = subscription,
                                onDismiss = onDismiss,
                                snackbarMessage = context.getString(R.string.snackbar_snoozed_days, 7)
                            ) { id -> viewModel.dismissForDays(id, 7) }
                        }
                    )
                    SnoozeChip(
                        label = stringResource(R.string.actions_snooze_30_days),
                        onClick = {
                            snoozeAndReschedule(
                                scope = scope,
                                viewModel = viewModel,
                                snackbarHostState = snackbarHostState,
                                context = context,
                                subscription = subscription,
                                onDismiss = onDismiss,
                                snackbarMessage = context.getString(R.string.snackbar_snoozed_days, 30)
                            ) { id -> viewModel.dismissForDays(id, 30) }
                        }
                    )
                }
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

            // ── Terminate (destructive, ACTIVE/SUSPENDED, confirmed) ──
            if (status == SubscriptionStatus.ACTIVE || status == SubscriptionStatus.SUSPENDED) {
                SheetActionRow(
                    icon = Icons.Default.Delete,
                    label = stringResource(R.string.actions_terminate),
                    destructive = true,
                    onClick = { showTerminateDialog = true }
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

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
        }
    }

    if (showTerminateDialog) {
        AlertDialog(
            onDismissRequest = { showTerminateDialog = false },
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
                        text = stringResource(R.string.notification_action_confirm_cancel),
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
                            stringResource(R.string.prolongation_upcoming, daysLeft)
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