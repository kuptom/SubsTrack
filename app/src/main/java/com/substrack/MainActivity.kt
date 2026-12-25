package com.substrack

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding


import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width


import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add

import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme

import androidx.compose.material.icons.filled.FilterList

import com.substrack.ui.form.AddSubscriptionDialog
import com.substrack.ui.form.EditSubscriptionDialog
import com.substrack.ui.list.SubscriptionList
import com.substrack.ui.sort.SortFilterBottomSheet
import com.substrack.data.SortDirection
import com.substrack.data.SortKey
import com.substrack.data.SortOption
import com.substrack.data.SubscriptionFilter
import com.substrack.data.filterSubscriptions
import com.substrack.viewmodel.DashboardAggregates
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import com.substrack.scheduler.ReminderScheduler

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.substrack.data.ContractDurationType
import com.substrack.data.ExpiryState
import com.substrack.data.DashboardPreference
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionStatus
import com.substrack.data.SubscriptionDatabase
import com.substrack.data.getReminderConfig
import com.substrack.ui.reminder.ReminderFormState
import com.substrack.ui.reminder.ReminderSettingsDialog
import com.substrack.viewmodel.SubscriptionViewModel
import com.substrack.ui.settings.SettingsScreen
import com.substrack.ui.theme.SubsTrackTheme
import com.substrack.ui.settings.BackupScreen
import com.substrack.ui.settings.EventHistoryScreen
import com.substrack.util.NotificationHelper
import com.substrack.workers.ProlongationCheckWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.util.concurrent.TimeUnit

// ──── Theme ────────────────────────────────────────────────────────────────────

object SubsTrackTheme {
    val DarkColorScheme = darkColorScheme(
        primary = Color(0xFFBB86FC),
        secondary = Color(0xFF03DAC5),
        background = Color(0xFF121212),
        surface = Color(0xFF1E1E1E),
        onPrimary = Color.White,
        onSecondary = Color.White,
        onError = Color(0xFF690005),
        error = Color(0xFFCF667A),
    )

    val LightColorScheme = lightColorScheme(
        primary = Color(0xFF6750A4),
        secondary = Color(0xFF625B71),
        background = Color(0xFFFFFBFE),
        surface = Color(0xFFFFFBFE),
        onPrimary = Color.White,
        onSecondary = Color.White,
        onError = Color.White,
        error = Color(0xFFAB4543),
        surfaceVariant = Color(0xFFE7E0EC),
    )

    /**
     * Semantic subscription-state colors. Each state gets a dedicated hue so the
     * card (accent stripe, tint, chip, status dot) is recognizable at a glance;
     * light/dark variants are chosen for sufficient contrast on their surface.
     * Also carries dashboard chart colors: [paid] for confirmed/spent amounts,
     * [predicted] for projected amounts, and [chartTrack] for the neutral
     * background track line behind cost bars.
     */
    data class StatusPalette(
        val ok: Color,
        val warn: Color,
        val urgent: Color,
        val paused: Color,
        val ended: Color,
        val paid: Color,
        val predicted: Color,
        val chartTrack: Color,
    )

    val LightStatusPalette = StatusPalette(
        ok = Color(0xFF2E7D32),
        warn = Color(0xFF9A6700),
        urgent = Color(0xFFC62828),
        paused = Color(0xFF1565C0),
        ended = Color(0xFF616161),
        paid = Color(0xFF2E7D32),
        predicted = Color(0xFFB26A00),
        chartTrack = Color(0xFFE0DAE6),
    )

    val DarkStatusPalette = StatusPalette(
        ok = Color(0xFF81C784),
        warn = Color(0xFFFFB74D),
        urgent = Color(0xFFEF9A9A),
        paused = Color(0xFF90CAF9),
        ended = Color(0xFFB0B0B0),
        paid = Color(0xFF81C784),
        predicted = Color(0xFFFFB74D),
        chartTrack = Color(0xFF3A3A3A),
    )
}

/** Theme-aware [SubsTrackTheme.StatusPalette], provided by [SubsTrackTheme]. */
val LocalStatusPalette = staticCompositionLocalOf { SubsTrackTheme.LightStatusPalette }

// ──── Main Activity ────────────────────────────────────────────────────────────

class MainActivity : AppCompatActivity() {
    private lateinit var database: SubscriptionDatabase

    private val requestPostNotifications = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* grant/deny handled silently; notifications simply won't appear if denied */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize database directly in Activity for Waydroid compatibility
        database = SubscriptionDatabase.getDatabase(this)

        // Read the pending subscription id passed via notification intent (if any).
        // Consume the extra immediately so the intent is not re-read on activity
        // recreation; the pending id itself is rememberSaveable, so the deep link
        // survives configuration changes and opens the actions sheet exactly once
        // (LaunchedEffect clears it as soon as the sheet is opened).
        val openSubscriptionId = intent.getLongExtra("OPEN_SUBSCRIPTION_ID", -1L)
        if (openSubscriptionId != -1L) intent.removeExtra("OPEN_SUBSCRIPTION_ID")

        // Use singleton ViewModel from SubsTrackApp to ensure proper Flow observation and UI updates
        val viewModel = SubsTrackApp.getApp(this).viewModel

        // Request POST_NOTIFICATIONS at runtime (Android 13+). Without this,
        // notifications are silently dropped by the system.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPostNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        // Setup WorkManager for periodic prolongation checks
        setupProlongationWorker()

        enableEdgeToEdge()
        setContent {
            SubsTrackTheme {
                SubsTrackApp(viewModel = viewModel, initialOpenSubscriptionId = openSubscriptionId)
            }
        }
    }

    private fun setupProlongationWorker() {
        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
                .build()

            val workRequest = PeriodicWorkRequestBuilder<ProlongationCheckWorker>(
                12, TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                "prolongation_check",
                ExistingPeriodicWorkPolicy.KEEP,
                workRequest
            )
        } catch (e: Exception) {
            android.util.Log.e("MainActivity", "Failed to setup ProlongationWorker", e)
            // Worker failure is non-fatal — app continues without notifications
        }
    }
}

// ──── Main App ─────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubsTrackApp(
    viewModel: SubscriptionViewModel,
    modifier: Modifier = Modifier,
    initialOpenSubscriptionId: Long = -1L
) {
    val scope = rememberCoroutineScope()
    val subscriptions by viewModel.subscriptions.collectAsState(initial = emptyList())
    val totalsByCurrency by viewModel.currencyGroupedTotals.collectAsState(initial = emptyMap())
    val dashboardAggregates by viewModel.dashboardAggregates.collectAsState()
    val sortOption by viewModel.sortOption.collectAsState()
    val filterOption by viewModel.filterOption.collectAsState()
    // Sorted/converted list is produced by the ViewModel; the UI only filters + renders.
    val sortedSubscriptions by viewModel.sortedSubscriptions.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()

    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    // Saveable identity (not the entity) so the edit dialog survives process death
    var editingSubscriptionId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Saveable identity (not the entity) so the subscription actions sheet survives process death
    var actionsSheetSubscriptionId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showReminderSettings by remember { mutableStateOf<Subscription?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showBackupScreen by rememberSaveable { mutableStateOf(false) }
    var showHistoryScreen by rememberSaveable { mutableStateOf(false) }

    var pendingOpenSubscriptionId by rememberSaveable { mutableStateOf(initialOpenSubscriptionId) }

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    // Notification deep link: open the Subscription actions sheet for the target
    // subscription (previously this opened the edit dialog — wrong destination).
    LaunchedEffect(subscriptions, pendingOpenSubscriptionId) {
        val pendingId = pendingOpenSubscriptionId
        if (pendingId == -1L) return@LaunchedEffect
        val match = subscriptions.firstOrNull { it.id == pendingId }
        if (match != null) {
            actionsSheetSubscriptionId = match.id
            pendingOpenSubscriptionId = -1L
        } else if (subscriptions.isNotEmpty()) {
            // Stale deep link (subscription deleted, or DB replaced/reset during
            // process death) — drop the pending id so it cannot linger.
            pendingOpenSubscriptionId = -1L
        }
    }

    // Clear a stale editingSubscriptionId once the list is loaded (non-empty) if
    // the referenced subscription no longer exists (deleted, or DB replaced/reset
    // during process death) — otherwise the id would linger non-null forever.
    LaunchedEffect(subscriptions, editingSubscriptionId) {
        val id = editingSubscriptionId ?: return@LaunchedEffect
        if (subscriptions.isNotEmpty() && subscriptions.none { it.id == id }) {
            editingSubscriptionId = null
        }
    }

    // Same stale-id cleanup for the subscription actions sheet.
    LaunchedEffect(subscriptions, actionsSheetSubscriptionId) {
        val id = actionsSheetSubscriptionId ?: return@LaunchedEffect
        if (subscriptions.isNotEmpty() && subscriptions.none { it.id == id }) {
            actionsSheetSubscriptionId = null
        }
    }

    // ── Bulk selection (multi-select mode) ──────────────────────────────────
    // Both are plain remember on purpose: selectedIds is transient in-session
    // UI state (Set<Long> has no built-in Saver), and selectionMode is kept in
    // sync with it (the cleanup effect below exits selection mode whenever the
    // selection becomes empty — including right after recreation with an empty
    // selection). So configuration changes / process death simply clear the
    // selection and leave selection mode; nothing is intentionally persisted.
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }

    fun exitSelectionMode() {
        selectionMode = false
        selectedIds = emptySet()
    }

    // Back exits selection mode instead of the system default.
    BackHandler(enabled = selectionMode) { exitSelectionMode() }

    // Stale-selection cleanup — same pattern as actionsSheetSubscriptionId:
    // drop selected ids that no longer exist in the list; once the selection
    // becomes empty (including via manual deselection), leave selection mode.
    LaunchedEffect(subscriptions, selectedIds) {
        if (selectedIds.isEmpty()) {
            if (selectionMode) selectionMode = false
            return@LaunchedEffect
        }
        val aliveIds = subscriptions.map { it.id }.toSet()
        val stale = selectedIds.filterNot { it in aliveIds }
        if (stale.isNotEmpty()) selectedIds = selectedIds - stale.toSet()
    }

    val selectedSubs = subscriptions.filter { it.id in selectedIds }

    // Bulk actions run on bulkScope — a long-lived scope owned by SubsTrackApp,
    // unlike rememberCoroutineScope() it is NOT cancelled on composable teardown,
    // so a bulk delete cannot be aborted half-way. Process death cannot be
    // survived by any means (the loop is plain in-memory work) — that is a known
    // limitation, not something this scope solves. State transitions still go
    // through the ViewModel guards: pre-filtering below only makes the snackbar /
    // dialog counts match the real transitions; the guards stay as a second
    // layer (wrong state = safe no-op), so no transition logic is duplicated.
    val bulkScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }

    fun bulkSuspend() {
        // Prefilter to states that actually transition (VM guard is the safety net).
        val targets = selectedSubs.filter { it.status == SubscriptionStatus.ACTIVE }
        if (targets.isEmpty()) return
        bulkScope.launch {
            targets.forEach { sub ->
                viewModel.suspendSubscription(sub.id)
                ReminderScheduler.cancelReminder(context, sub.id)
                NotificationHelper.cancelReminderNotification(context, sub.id)
            }
            snackbarHostState.showSnackbar(
                message = context.resources.getQuantityString(
                    R.plurals.bulk_suspended, targets.size, targets.size
                )
            )
        }
    }

    fun bulkTerminate() {
        val targets = selectedSubs.filter {
            it.status == SubscriptionStatus.ACTIVE || it.status == SubscriptionStatus.SUSPENDED
        }
        if (targets.isEmpty()) return
        bulkScope.launch {
            targets.forEach { sub ->
                viewModel.terminateSubscription(sub.id)
                ReminderScheduler.cancelReminder(context, sub.id)
                NotificationHelper.cancelReminderNotification(context, sub.id)
                // No undo notification here on purpose — a bulk action would
                // spam the notification tray with one per subscription.
            }
            snackbarHostState.showSnackbar(
                message = context.resources.getQuantityString(
                    R.plurals.bulk_terminated, targets.size, targets.size
                )
            )
        }
    }

    fun bulkResume() {
        val targets = selectedSubs.filter { it.status == SubscriptionStatus.SUSPENDED }
        if (targets.isEmpty()) return
        bulkScope.launch {
            targets.forEach { viewModel.resumeSubscription(it.id) }
            ReminderScheduler.scheduleAllReminders(context, viewModel)
            snackbarHostState.showSnackbar(
                message = context.resources.getQuantityString(
                    R.plurals.bulk_activated, targets.size, targets.size
                )
            )
        }
    }

    fun bulkRestore() {
        val targets = selectedSubs.filter { it.status == SubscriptionStatus.TERMINATED }
        if (targets.isEmpty()) return
        bulkScope.launch {
            targets.forEach { viewModel.restoreSubscription(it.id) }
            ReminderScheduler.scheduleAllReminders(context, viewModel)
            snackbarHostState.showSnackbar(
                message = context.resources.getQuantityString(
                    R.plurals.bulk_restored, targets.size, targets.size
                )
            )
        }
    }

    fun bulkDelete() {
        // Delete applies to any state — no prefilter needed.
        val targets = selectedSubs
        if (targets.isEmpty()) return
        bulkScope.launch {
            targets.forEach { sub ->
                viewModel.delete(sub)
                ReminderScheduler.cancelReminder(context, sub.id)
                NotificationHelper.cancelReminderNotification(context, sub.id)
            }
            snackbarHostState.showSnackbar(
                message = context.resources.getQuantityString(
                    R.plurals.bulk_deleted, targets.size, targets.size
                )
            )
        }
        // Selected rows disappear — leave selection mode immediately.
        exitSelectionMode()
    }

    showReminderSettings?.let { sub ->
        // Get the actual reminder config from the subscription
        val initialConfig = sub.getReminderConfig()
        
        ReminderSettingsDialog(
            initialConfig = initialConfig,
            initialState = ReminderFormState(
                daysBefore = sub.reminderDaysBefore,
                intervalValue = sub.reminderIntervalValue,
                intervalUnit = sub.reminderIntervalUnit,
                timeHour = sub.reminderTimeHour,
                timeMinutes = sub.reminderTimeMinutes
            ),
            startDate = sub.startDate,
            endDate = com.substrack.ui.contract.contractParamsToEndDate(
                sub.startDate,
                sub.contractDurationType,
                sub.contractDurationValue,
                sub.contractEndDate
            ).takeIf { it != Long.MAX_VALUE },
            isIndefinite = sub.contractDurationType == ContractDurationType.INDEFINITE,
            onDismiss = { showReminderSettings = null },
            onConfirm = { config, state ->
                scope.launch {
                    // Save the updated reminder config to database
                    viewModel.updateReminderConfig(sub.id, config)
                    // Persist the reminder settings and reschedule the alarm so
                    // the new timing takes effect (same pattern as prolong).
                    val clamped = state.clampForPersistence()
                    viewModel.updateReminderSettings(sub.id, clamped.daysBefore, clamped.timeHour, clamped.timeMinutes)
                    // INDEFINITE contracts: persist the generalized periodic
                    // interval (value + unit); null clears it (no reminder).
                    if (sub.contractDurationType == ContractDurationType.INDEFINITE) {
                        viewModel.updateReminderInterval(sub.id, clamped.intervalValue, clamped.intervalUnit)
                    }
                    ReminderScheduler.cancelReminder(context, sub.id)
                    ReminderScheduler.scheduleAllReminders(context, viewModel)
                }
                showReminderSettings = null
            }
        )
    }

    // Subscription actions sheet — opened by tapping a subscription card or by
    // the reminder-notification deep link. Looks up the live entity from the
    // observed list so it reacts to data updates; disappears when the
    // subscription no longer exists (see the stale-id cleanup above).
    subscriptions.firstOrNull { it.id == actionsSheetSubscriptionId }?.let { sub ->
        SubscriptionActionsSheet(
            subscription = sub,
            viewModel = viewModel,
            snackbarHostState = snackbarHostState,
            scope = scope,
            onDismiss = { actionsSheetSubscriptionId = null },
            onEdit = { editingSubscriptionId = sub.id },
            onOpenReminderSettings = { showReminderSettings = sub }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (showHistoryScreen) {
            EventHistoryScreen(onBack = { showHistoryScreen = false }, viewModel = viewModel)
        } else if (showBackupScreen) {
            BackupScreen(onBack = { showBackupScreen = false }, viewModel = viewModel)
        } else if (showSettings) {
            SettingsScreen(
                onBack = { showSettings = false },
                onBackupClick = { showBackupScreen = true },
                onHistoryClick = { showHistoryScreen = true }
            )
        } else {
            SubsTrackScreen(
                subscriptions = subscriptions,
                totalsByCurrency = totalsByCurrency,
                dashboardAggregates = dashboardAggregates,
                sortOption = sortOption,
                sortedSubscriptions = sortedSubscriptions,
                isLoading = isLoading,
                onSortKeyClick = { viewModel.setSortKey(it) },
                onSortDirectionChange = { viewModel.setSortDirection(it) },
                filterOption = filterOption,
                onToggleStatus = { viewModel.toggleStatusFilter(it) },
                onToggleExpiry = { viewModel.toggleExpiryFilter(it) },
                onToggleCurrency = { viewModel.toggleCurrencyFilter(it) },
                onClearStatusFilter = { viewModel.clearStatusFilter() },
                onResetFilters = { viewModel.resetFilters() },
                onAddClick = { showAddDialog = true },
                onSubscriptionClick = { sub ->
                    if (selectionMode) {
                        // In selection mode a tap toggles selection instead of
                        // opening the actions sheet.
                        selectedIds = if (sub.id in selectedIds) selectedIds - sub.id
                        else selectedIds + sub.id
                    } else {
                        actionsSheetSubscriptionId = sub.id
                    }
                },
                onSubscriptionLongClick = { sub ->
                    if (!selectionMode) {
                        // Long press activates selection mode and selects the card.
                        selectionMode = true
                        selectedIds = selectedIds + sub.id
                    }
                },
                onSettingsClick = { showSettings = true },
                selectionMode = selectionMode,
                selectedIds = selectedIds,
                selectionTopBar = if (selectionMode) {
                    {
                        // Bulk-selection toolbar replaces the app bar while active.
                        SelectionToolbar(
                            selectedCount = selectedSubs.size,
                            anyActive = selectedSubs.any { it.status == SubscriptionStatus.ACTIVE },
                            anySuspended = selectedSubs.any { it.status == SubscriptionStatus.SUSPENDED },
                            anyTerminated = selectedSubs.any { it.status == SubscriptionStatus.TERMINATED },
                            onSelectAll = {
                                // Select all currently visible (filtered) services;
                                // tapping again clears the selection.
                                val visibleIds = filterSubscriptions(subscriptions, filterOption)
                                    .map { it.id }.toSet()
                                selectedIds = if (visibleIds.isNotEmpty() && selectedIds.containsAll(visibleIds)) {
                                    emptySet()
                                } else {
                                    visibleIds
                                }
                            },
                            onExit = { exitSelectionMode() },
                            onSuspend = { bulkSuspend() },
                            onTerminate = { bulkTerminate() },
                            onResume = { bulkResume() },
                            onRestore = { bulkRestore() },
                            onDelete = { bulkDelete() }
                        )
                    }
                } else null,
                snackbarHostState = snackbarHostState,
                modifier = modifier.fillMaxSize()
            )
        }

        // Fullscreen modal overlays — rendered after the screen chain so they
        // draw on top of it.
        if (showAddDialog) {
            AddSubscriptionDialog(
                onDismiss = { showAddDialog = false },
                onConfirm = { name, paymentAmount, paymentFrequency, contractDurationType, contractDurationValue, contractEndDate, startDate, reminderState, icon, currency, remindersEnabled ->
                    scope.launch {
                        viewModel.insert(
                            Subscription(
                                name = name,
                                paymentAmount = paymentAmount,
                                paymentFrequency = paymentFrequency,
                                contractDurationType = contractDurationType,
                                contractDurationValue = contractDurationValue,
                                contractEndDate = contractEndDate,
                                startDate = startDate,
                                // The wizard's explicit toggle (default: enabled
                                // for new subscriptions); the scheduler/worker
                                // gates read this flag.
                                remindersEnabled = remindersEnabled,
                                // Clamp once at the persistence boundary so the wizard,
                                // the dialog and the scheduler all agree on the values.
                                reminderDaysBefore = reminderState.clampForPersistence().daysBefore,
                                reminderTimeHour = reminderState.timeHour.coerceIn(0, 23),
                                reminderTimeMinutes = if (reminderState.timeMinutes >= 30) 30 else 0,
                                // Generalized periodic interval (value + unit) — only
                                // INDEFINITE contracts use it (finite contracts get null).
                                reminderIntervalValue = if (contractDurationType == ContractDurationType.INDEFINITE) reminderState.clampForPersistence().intervalValue else null,
                                reminderIntervalUnit = reminderState.intervalUnit,
                                icon = icon,
                                currency = currency
                            )
                        )
                        // Arm the reminder alarm for the new row. scheduleAllReminders
                        // reads the DAO directly, so no explicit id is needed here.
                        ReminderScheduler.scheduleAllReminders(context, viewModel)
                    }
                    showAddDialog = false
                }
            )
        }
        subscriptions.firstOrNull { it.id == editingSubscriptionId }?.let { sub ->
            EditSubscriptionDialog(
                subscription = sub,
                onDismiss = { editingSubscriptionId = null },
                onConfirm = { name, paymentAmount, paymentFrequency, contractDurationType, contractDurationValue, contractEndDate, startDate, reminderState, icon, currency, remindersEnabled ->
                    scope.launch {
                        // Copy the existing subscription and override only the fields
                        // the wizard edits — the wizard's explicit enable/disable
                        // toggle wins here. Everything else not edited in the form
                        // (dismissedUntil, lastNotifiedDate, …) is preserved.
                        viewModel.editSubscription(
                            sub.copy(
                                name = name,
                                paymentAmount = paymentAmount,
                                paymentFrequency = paymentFrequency,
                                contractDurationType = contractDurationType,
                                contractDurationValue = contractDurationValue,
                                contractEndDate = contractEndDate,
                                startDate = startDate,
                                // Wizard toggle: OFF cancels reminders (the
                                // scheduler/worker gates skip disabled
                                // subscriptions), ON re-arms them — both handled
                                // by the cancelReminder + scheduleAllReminders
                                // below.
                                remindersEnabled = remindersEnabled,
                                // Clamp once at the persistence boundary so the wizard,
                                // the dialog and the scheduler all agree on the values.
                                reminderDaysBefore = reminderState.clampForPersistence().daysBefore,
                                reminderTimeHour = reminderState.timeHour.coerceIn(0, 23),
                                reminderTimeMinutes = if (reminderState.timeMinutes >= 30) 30 else 0,
                                // Generalized periodic interval (value + unit) — only
                                // INDEFINITE contracts use it; switching a finite
                                // contract to INDEFINITE (or vice versa) clears/sets
                                // the interval accordingly.
                                reminderIntervalValue = if (contractDurationType == ContractDurationType.INDEFINITE) reminderState.clampForPersistence().intervalValue else null,
                                reminderIntervalUnit = reminderState.intervalUnit,
                                icon = icon,
                                currency = currency
                            )
                        )
                        // Re-arm the reminder alarm so edited reminder settings /
                        // contract end date take effect immediately (same pattern as
                        // the reminder settings dialog and SubscriptionActionsSheet).
                        ReminderScheduler.cancelReminder(context, sub.id)
                        ReminderScheduler.scheduleAllReminders(context, viewModel)
                    }
                    editingSubscriptionId = null
                }
            )
        }
    }
}

// ──── Screen ───────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubsTrackScreen(
    subscriptions: List<Subscription>,
    totalsByCurrency: Map<String, Double>,
    dashboardAggregates: DashboardAggregates,
    sortOption: SortOption,
    /** ViewModel-sorted (currency-converted) list — what the list renders. */
    sortedSubscriptions: List<Subscription>,
    /** True until the first data emission; suppresses the empty-state flash. */
    isLoading: Boolean,
    onSortKeyClick: (SortKey) -> Unit,
    onSortDirectionChange: (SortDirection) -> Unit,
    filterOption: SubscriptionFilter,
    onToggleStatus: (SubscriptionStatus) -> Unit,
    onToggleExpiry: (ExpiryState) -> Unit,
    onToggleCurrency: (String) -> Unit,
    onClearStatusFilter: () -> Unit,
    onResetFilters: () -> Unit,
    onAddClick: () -> Unit,
    onSubscriptionClick: (Subscription) -> Unit,
    onSubscriptionLongClick: (Subscription) -> Unit = {},
    selectionMode: Boolean = false,
    selectedIds: Set<Long> = emptySet(),
    onSettingsClick: () -> Unit,
    /** Replaces the app bar while non-null (bulk-selection toolbar). */
    selectionTopBar: (@Composable () -> Unit)? = null,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    var showSortSheet by rememberSaveable { mutableStateOf(false) }
    // Dashboard collapse state survives configuration changes and process death
    // (rememberSaveable) and, via DashboardPreference, also full app restarts
    // (swipe away from recents, force stop).
    val context = LocalContext.current
    var dashboardCollapsed by rememberSaveable {
        mutableStateOf(DashboardPreference.isCollapsed(context))
    }


    // Apply the list filter to the ViewModel-sorted list. The raw list drives
    // the dashboard and the "filtered-empty" empty state; the filtered list
    // feeds the subscription list itself. Sorting/conversion happen in the
    // ViewModel (sortedSubscriptions), so filtering preserves the sort order.
    val filteredSubscriptions = remember(sortedSubscriptions, filterOption) {
        filterSubscriptions(sortedSubscriptions, filterOption)
    }

    // Distinct currency codes present in the list — the currency filter chips
    // are only offered when there is more than one currency to choose from.
    val distinctCurrencies = remember(subscriptions) {
        subscriptions.map { it.currency }.distinct().sorted()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (selectionTopBar != null) {
                // Bulk-selection toolbar replaces the app bar while active.
                selectionTopBar()
            } else TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                actions = {
                    IconButton(onClick = { showSortSheet = true }) {
                        Icon(
                            imageVector = Icons.Default.FilterList,
                            // Highlight the icon while any filter constraint is active
                            // so the user can tell the list is filtered at a glance.
                            contentDescription = stringResource(R.string.sort_filter_title),
                            tint = if (filterOption.isActive) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(onClick = onSettingsClick) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = stringResource(R.string.settings_appearance),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                colors = androidx.compose.material3.TopAppBarDefaults.mediumTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddClick,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(56.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.add_subscription),
                    modifier = Modifier.size(24.dp)
                )
            }
        },
        content = { padding ->
            Column(
                modifier = modifier
                    .padding(padding)
                    .padding(16.dp)
            ) {
                // Recovery path for denied POST_NOTIFICATIONS (API 33+): shown
                // only while the permission is missing, disappears automatically
                // on resume once the user enables notifications in settings.
                NotificationPermissionBanner()

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                if (maxWidth >= 600.dp) {
                    // ── Landscape / tablet: two-pane layout ──
                    // Left: dashboard (fixed ~320dp, scrollable). Right: subscription list.
                    Row(modifier = Modifier.fillMaxSize()) {
                        if (subscriptions.isNotEmpty()) {
                            DashboardSection(
                                aggregates = dashboardAggregates,
                                totalsByCurrency = totalsByCurrency,
                                pagerHeight = 200.dp,
                                collapsed = dashboardCollapsed,
                                onToggleCollapse = {
                                    val newValue = !dashboardCollapsed
                                    dashboardCollapsed = newValue
                                    DashboardPreference.setCollapsed(context, newValue)
                                },
                                collapseGestureEnabled = false,
                                modifier = Modifier
                                    .width(320.dp)
                                    .fillMaxHeight()
                                    .verticalScroll(rememberScrollState())
                            )

                            Spacer(modifier = Modifier.width(16.dp))
                        }

                        SubscriptionList(
                            subscriptions = filteredSubscriptions,
                            // The "filtered-empty" state only applies when the raw list
                            // is non-empty; a truly empty list keeps the generic EmptyState.
                            filterActive = filterOption.isActive && subscriptions.isNotEmpty(),
                            isLoading = isLoading,
                            onResetFilters = onResetFilters,
                            onSubscriptionClick = onSubscriptionClick,
                            onSubscriptionLongClick = onSubscriptionLongClick,
                            selectionMode = selectionMode,
                            selectedIds = selectedIds,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                } else {
                    // ── Portrait: dashboard on top, list below (unchanged) ──
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Dashboard (year/month/week summary) — hidden when there are no subscriptions
                        if (subscriptions.isNotEmpty()) {
                            DashboardSection(
                                aggregates = dashboardAggregates,
                                totalsByCurrency = totalsByCurrency,
                                collapsed = dashboardCollapsed,
                                onToggleCollapse = {
                                    val newValue = !dashboardCollapsed
                                    dashboardCollapsed = newValue
                                    DashboardPreference.setCollapsed(context, newValue)
                                }
                            )

                            Spacer(modifier = Modifier.height(16.dp))
                        }

                        // Subscription list
                        SubscriptionList(
                            subscriptions = filteredSubscriptions,
                            // The "filtered-empty" state only applies when the raw list
                            // is non-empty; a truly empty list keeps the generic EmptyState.
                            filterActive = filterOption.isActive && subscriptions.isNotEmpty(),
                            isLoading = isLoading,
                            onResetFilters = onResetFilters,
                            onSubscriptionClick = onSubscriptionClick,
                            onSubscriptionLongClick = onSubscriptionLongClick,
                            selectionMode = selectionMode,
                            selectedIds = selectedIds
                        )
                    }
                }
                }
            }
        }
    )

    if (showSortSheet) {
        SortFilterBottomSheet(
            sortOption = sortOption,
            onSortKeyClick = onSortKeyClick,
            onSortDirectionChange = onSortDirectionChange,
            filterOption = filterOption,
            distinctCurrencies = distinctCurrencies,
            onToggleStatus = onToggleStatus,
            onToggleExpiry = onToggleExpiry,
            onToggleCurrency = onToggleCurrency,
            onClearStatusFilter = onClearStatusFilter,
            onDismiss = { showSortSheet = false }
        )
    }
}

// ──── Notification permission recovery (API 33+) ──────────────────────────────

/** True when the app runs on API 33+ and POST_NOTIFICATIONS is not granted. */
private fun notificationPermissionMissing(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED

/**
 * Opens the app's notification settings, falling back to the app details
 * settings page when the notification-settings intent is unavailable
 * (rare OEM/legacy devices). Both attempts are wrapped in [runCatching] so a
 * missing activity can never crash the app.
 */
private fun openAppNotificationSettings(context: Context) {
    val packageName = context.packageName
    val notificationsIntent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
        putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    }
    runCatching { context.startActivity(notificationsIntent) }.getOrElse {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null)
                )
            )
        }
    }
}

/**
 * Persistent recovery banner for denied POST_NOTIFICATIONS (API 33+ only):
 * explains that renewal reminders will not arrive and offers a shortcut to the
 * system notification settings. The permission state is re-checked on every
 * ON_RESUME ([LifecycleResumeEffect]), so the banner disappears automatically
 * once the user enables notifications and returns to the app.
 */
@Composable
private fun NotificationPermissionBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var permissionMissing by remember { mutableStateOf(notificationPermissionMissing(context)) }

    // Re-check whenever the app returns to the foreground (e.g. after the user
    // toggles notifications in system settings).
    LifecycleResumeEffect(Unit) {
        permissionMissing = notificationPermissionMissing(context)
        onPauseOrDispose { }
    }

    if (!permissionMissing) return

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.notification_banner_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.notification_banner_message),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(onClick = { openAppNotificationSettings(context) }) {
                Text(stringResource(R.string.notification_banner_open_settings))
            }
        }
    }
}

// ──── Bulk selection toolbar ───────────────────────────────────────────────────

/**
 * Top bar shown instead of the app bar while bulk-selection mode is active:
 * selection count, "select all", exit, and the bulk actions offered according
 * to the lifecycle states of the selected subscriptions. The actual state
 * transitions are guarded by the ViewModel (see the bulk* functions in
 * [SubsTrackApp]) — this toolbar only decides which actions are offered.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectionToolbar(
    selectedCount: Int,
    anyActive: Boolean,
    anySuspended: Boolean,
    anyTerminated: Boolean,
    onSelectAll: () -> Unit,
    onExit: () -> Unit,
    onSuspend: () -> Unit,
    onTerminate: () -> Unit,
    onResume: () -> Unit,
    onRestore: () -> Unit,
    onDelete: () -> Unit
) {
    var showDeleteDialog by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onExit) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.selection_cancel)
                )
            }
            Text(
                text = pluralStringResource(R.plurals.selection_count, selectedCount, selectedCount),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onSelectAll) {
                Text(stringResource(R.string.selection_select_all))
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            if (anyActive) {
                Button(onClick = onSuspend) { Text(stringResource(R.string.bulk_suspend)) }
            }
            if (anyActive || anySuspended) {
                Button(onClick = onTerminate) { Text(stringResource(R.string.bulk_terminate)) }
            }
            if (anySuspended) {
                Button(onClick = onResume) { Text(stringResource(R.string.bulk_resume)) }
            }
            if (anyTerminated) {
                Button(onClick = onRestore) { Text(stringResource(R.string.bulk_restore)) }
            }
            // Destructive — confirmed via AlertDialog with the affected count.
            Button(
                onClick = { showDeleteDialog = true },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text(stringResource(R.string.bulk_delete))
            }
        }
    }

    if (showDeleteDialog) {
        // Hard delete — warning tone, with the affected count.
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = {
                Text(
                    pluralStringResource(R.plurals.bulk_delete_confirm, selectedCount, selectedCount)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    onDelete()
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

