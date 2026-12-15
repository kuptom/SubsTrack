package com.substrack

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.imePadding

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add

import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.Divider
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.activity.ComponentActivity
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.substrack.data.ThemePreference
import com.substrack.data.ThemeSetting
import com.substrack.data.Currency
import com.substrack.data.ExchangeRatePreference
import com.substrack.data.SortDirection
import com.substrack.data.SortKey
import com.substrack.data.SortOption
import com.substrack.data.SubscriptionFilter
import com.substrack.data.filterSubscriptions
import com.substrack.data.sortSubscriptions
import com.substrack.viewmodel.DashboardAggregates
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.substrack.data.ContractDurationType
import com.substrack.data.PaymentFrequency
import com.substrack.data.PredefinedService
import com.substrack.data.ReminderType
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionStatus
import com.substrack.data.SubscriptionDao
import com.substrack.data.SubscriptionDatabase
import com.substrack.data.CurrencyPreference
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.daysUntilNextPayment
import com.substrack.data.formatContractExpiryDate
import com.substrack.data.formatNextPaymentDate
import com.substrack.data.calculatePaymentsInContract
import com.substrack.data.getAnnualCost
import com.substrack.data.getAnnualizedCost
import com.substrack.data.getReminderConfig
import com.substrack.data.isReminderActive
import com.substrack.data.isRemindersEnabled
import com.substrack.data.isWithinCancellationWindow
import com.substrack.data.ReminderConfig
import com.substrack.ui.reminder.ReminderSettingsDialog
import com.substrack.util.DateUtils
import com.substrack.viewmodel.SubscriptionViewModel
import com.substrack.ui.settings.SettingsScreen
import com.substrack.ui.settings.BackupScreen
import com.substrack.ui.settings.EventHistoryScreen
import com.substrack.workers.ProlongationCheckWorker
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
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
     */
    data class StatusPalette(
        val ok: Color,
        val warn: Color,
        val urgent: Color,
        val paused: Color,
        val ended: Color,
    )

    val LightStatusPalette = StatusPalette(
        ok = Color(0xFF2E7D32),
        warn = Color(0xFF9A6700),
        urgent = Color(0xFFC62828),
        paused = Color(0xFF1565C0),
        ended = Color(0xFF616161),
    )

    val DarkStatusPalette = StatusPalette(
        ok = Color(0xFF81C784),
        warn = Color(0xFFFFB74D),
        urgent = Color(0xFFEF9A9A),
        paused = Color(0xFF90CAF9),
        ended = Color(0xFFB0B0B0),
    )
}

/** Theme-aware [SubsTrackTheme.StatusPalette], provided by [SubsTrackTheme]. */
val LocalStatusPalette = staticCompositionLocalOf { SubsTrackTheme.LightStatusPalette }

@Composable
fun SubsTrackTheme(
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val themeSetting by ThemePreference.getThemeSettingFlow(context).collectAsState(
        initial = ThemeSetting.SYSTEM
    )

    val isDark = when (themeSetting) {
        ThemeSetting.DARK -> true
        ThemeSetting.LIGHT -> false
        ThemeSetting.SYSTEM -> isSystemInDarkTheme()
    }

    // Keep the status bar icon appearance in sync with the app's theme setting
    // (enableEdgeToEdge() follows the system dark mode, not our own preference).
    val view = LocalView.current
    DisposableEffect(isDark) {
        val window = (view.context as? ComponentActivity)?.window
        if (window != null) {
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !isDark
        }
        onDispose { }
    }

    CompositionLocalProvider(
        LocalStatusPalette provides if (isDark) SubsTrackTheme.DarkStatusPalette else SubsTrackTheme.LightStatusPalette
    ) {
        MaterialTheme(
            colorScheme = if (isDark) SubsTrackTheme.DarkColorScheme else SubsTrackTheme.LightColorScheme,
            content = content
        )
    }
}

/**
 * Get the current color scheme based on theme setting.
 */
@Composable
fun getCurrentColorScheme(themeSetting: ThemeSetting): androidx.compose.material3.ColorScheme {
    val isDark = when (themeSetting) {
        ThemeSetting.DARK -> true
        ThemeSetting.LIGHT -> false
        ThemeSetting.SYSTEM -> isSystemInDarkTheme()
    }
    return if (isDark) SubsTrackTheme.DarkColorScheme else SubsTrackTheme.LightColorScheme
}

// ──── Icon Helper ──────────────────────────────────────────────────────────────

/**
 * Resolves an icon string to a drawable resource ID, or returns 0 if not a predefined service.
 */
fun Context.resolveIconResId(icon: String): Int {
    if (!PredefinedService.isPredefinedIcon(icon)) return 0
    try {
        val resId = resources.getIdentifier(
            icon,
            "drawable",
            packageName
        )
        return if (resId > 0) resId else 0
    } catch (e: Exception) {
        return 0
    }
}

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
        // Consume the extra immediately so it does not replay on configuration change;
        // the actions-sheet state is rememberSaveable, so a replay would re-open the
        // sheet the user may have just dismissed.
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

    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    // Saveable identity (not the entity) so the edit dialog survives process death
    var editingSubscriptionId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Saveable identity (not the entity) so the subscription actions sheet survives process death
    var actionsSheetSubscriptionId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showReminderSettings by remember { mutableStateOf<Subscription?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showBackupScreen by remember { mutableStateOf(false) }
    var showHistoryScreen by remember { mutableStateOf(false) }

    var pendingOpenSubscriptionId by remember { mutableStateOf(initialOpenSubscriptionId) }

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

    showReminderSettings?.let { sub ->
        // Get the actual reminder config from the subscription
        val initialConfig = sub.getReminderConfig()
        
        ReminderSettingsDialog(
            initialConfig = initialConfig,
            initialDaysBefore = sub.reminderDaysBefore,
            initialTimeHour = sub.reminderTimeHour,
            onDismiss = { showReminderSettings = null },
            onConfirm = { config, daysBefore, timeHour ->
                scope.launch {
                    // Save the updated reminder config to database
                    viewModel.updateReminderConfig(sub.id, config)
                    // Persist the single-trigger settings and reschedule the reminder
                    // alarm so the new timing takes effect (same pattern as the prolong
                    // action).
                    viewModel.updateReminderSettings(sub.id, daysBefore, timeHour)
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
                onSortKeyClick = { viewModel.setSortKey(it) },
                onSortDirectionChange = { viewModel.setSortDirection(it) },
                filterOption = filterOption,
                onToggleStatus = { viewModel.toggleStatusFilter(it) },
                onToggleCurrency = { viewModel.toggleCurrencyFilter(it) },
                onClearStatusFilter = { viewModel.clearStatusFilter() },
                onResetFilters = { viewModel.resetFilters() },
                onAddClick = { showAddDialog = true },
                onSubscriptionClick = { actionsSheetSubscriptionId = it.id },
                onSettingsClick = { showSettings = true },
                snackbarHostState = snackbarHostState,
                modifier = modifier.fillMaxSize()
            )
        }

        // Fullscreen modal overlays — rendered after the screen chain so they
        // draw on top of it.
        if (showAddDialog) {
            AddSubscriptionDialog(
                onDismiss = { showAddDialog = false },
                onConfirm = { name, paymentAmount, paymentFrequency, contractDurationType, contractDurationValue, contractEndDate, startDate, reminderType, customReminderDays, icon, currency ->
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
                                // Legacy columns kept for backward compatibility only;
                                // reminderDaysBefore is the single source of truth for
                                // reminder lead time (single-trigger model).
                                reminderType = reminderType,
                                customReminderDays = customReminderDays,
                                reminderDaysBefore = reminderType.getReminderDays(customReminderDays),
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
                onConfirm = { name, paymentAmount, paymentFrequency, contractDurationType, contractDurationValue, contractEndDate, startDate, reminderType, customReminderDays, icon, currency ->
                    scope.launch {
                        // Copy the existing subscription and override only the fields
                        // the wizard edits, so reminder/snooze state (dismissedUntil,
                        // lastNotifiedDate, remindersEnabled, reminderTimeHour) and
                        // anything else not edited here is preserved.
                        viewModel.editSubscription(
                            sub.copy(
                                name = name,
                                paymentAmount = paymentAmount,
                                paymentFrequency = paymentFrequency,
                                contractDurationType = contractDurationType,
                                contractDurationValue = contractDurationValue,
                                contractEndDate = contractEndDate,
                                startDate = startDate,
                                // Legacy columns kept for backward compatibility only;
                                // reminderDaysBefore is the single source of truth for
                                // reminder lead time (single-trigger model).
                                reminderType = reminderType,
                                customReminderDays = customReminderDays,
                                reminderDaysBefore = reminderType.getReminderDays(customReminderDays),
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
    onSortKeyClick: (SortKey) -> Unit,
    onSortDirectionChange: (SortDirection) -> Unit,
    filterOption: SubscriptionFilter,
    onToggleStatus: (SubscriptionStatus) -> Unit,
    onToggleCurrency: (String) -> Unit,
    onClearStatusFilter: () -> Unit,
    onResetFilters: () -> Unit,
    onAddClick: () -> Unit,
    onSubscriptionClick: (Subscription) -> Unit,
    onSettingsClick: () -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    var showSortSheet by remember { mutableStateOf(false) }
    // Dashboard collapse state survives configuration changes and process death.
    var dashboardCollapsed by rememberSaveable { mutableStateOf(false) }

    // Apply the list filter before sorting/rendering. The raw list drives the
    // dashboard and the "filtered-empty" empty state; the filtered list feeds
    // the subscription list itself.
    val filteredSubscriptions = remember(subscriptions, filterOption) {
        filterSubscriptions(subscriptions, filterOption)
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
            TopAppBar(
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
            BoxWithConstraints(
                modifier = modifier
                    .padding(padding)
                    .padding(16.dp)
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
                                onToggleCollapse = { dashboardCollapsed = !dashboardCollapsed },
                                modifier = Modifier
                                    .width(320.dp)
                                    .fillMaxHeight()
                            )

                            Spacer(modifier = Modifier.width(16.dp))
                        }

                        SubscriptionList(
                            subscriptions = filteredSubscriptions,
                            sortOption = sortOption,
                            // The "filtered-empty" state only applies when the raw list
                            // is non-empty; a truly empty list keeps the generic EmptyState.
                            filterActive = filterOption.isActive && subscriptions.isNotEmpty(),
                            onResetFilters = onResetFilters,
                            onSubscriptionClick = onSubscriptionClick,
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
                                onToggleCollapse = { dashboardCollapsed = !dashboardCollapsed }
                            )

                            Spacer(modifier = Modifier.height(16.dp))
                        }

                        // Subscription list
                        SubscriptionList(
                            subscriptions = filteredSubscriptions,
                            sortOption = sortOption,
                            // The "filtered-empty" state only applies when the raw list
                            // is non-empty; a truly empty list keeps the generic EmptyState.
                            filterActive = filterOption.isActive && subscriptions.isNotEmpty(),
                            onResetFilters = onResetFilters,
                            onSubscriptionClick = onSubscriptionClick
                        )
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
            onToggleCurrency = onToggleCurrency,
            onClearStatusFilter = onClearStatusFilter,
            onResetFilters = onResetFilters,
            onDismiss = { showSortSheet = false }
        )
    }
}

// ──── Subscription List ────────────────────────────────────────────────────────

@Composable
fun SubscriptionList(
    subscriptions: List<Subscription>,
    sortOption: SortOption,
    filterActive: Boolean = false,
    onResetFilters: () -> Unit = {},
    onSubscriptionClick: (Subscription) -> Unit,
    modifier: Modifier = Modifier.fillMaxSize()
) {
    if (subscriptions.isEmpty()) {
        if (filterActive) {
            // Raw list is non-empty but the filter removed everything —
            // offer a dedicated state with a one-tap reset.
            FilterEmptyState(onResetFilters = onResetFilters)
        } else {
            EmptyState()
        }
    } else {
        // PRICE sorting must compare costs converted into the user's base currency
        // (same source of truth the dashboard uses), not raw amounts.
        val context = LocalContext.current
        val baseCurrency by ExchangeRatePreference.getBaseCurrencyFlow(context).collectAsState(
            initial = ExchangeRatePreference.getBaseCurrency(context)
        )
        val ratesToCzk by ExchangeRatePreference.getRatesFlow(context).collectAsState(
            initial = ExchangeRatePreference.getRatesToCzk(context)
        )
        val sortedSubscriptions = sortSubscriptions(subscriptions, sortOption, baseCurrency, ratesToCzk)
        LazyColumn(
            modifier = modifier,
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(sortedSubscriptions, key = { it.id }) { subscription ->
                SubscriptionItem(
                    subscription = subscription,
                    onCardClick = { onSubscriptionClick(subscription) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * Empty state shown when the subscription list is non-empty but the active
 * filter excludes everything. Offers a one-tap reset instead of the generic
 * "no subscriptions" state.
 */
@Composable
fun FilterEmptyState(onResetFilters: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp)
    ) {
        Icon(
            imageVector = Icons.Default.FilterList,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.filter_empty_title),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            style = MaterialTheme.typography.bodyLarge
        )
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = onResetFilters) {
            Text(stringResource(R.string.filter_reset))
        }
    }
}

@Composable
fun EmptyState() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp)
    ) {
        Icon(
            imageVector = Icons.Default.CalendarMonth,
            contentDescription = null,
            modifier = Modifier.size(64.dp),
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.no_subscriptions),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

// ──── Subscription Item ────────────────────────────────────────────────────────

@Composable
fun SubscriptionItem(
    subscription: Subscription,
    onCardClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val daysLeft = subscription.daysUntilContractExpiry()
    val cardState = resolveCardState(subscription)
    val statusColor = cardState.color
    val isActive = subscription.status == SubscriptionStatus.ACTIVE

    // Whole card opens the Subscription actions sheet (edit / delete live there).
    Card(
        modifier = modifier.clickable(onClick = onCardClick),
        colors = CardDefaults.cardColors(
            // Opaque blend of the state color into the surface: a subtle tint that
            // reads as healthy / warning / urgent / paused / ended in both themes.
            containerColor = lerp(MaterialTheme.colorScheme.surface, statusColor, 0.07f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        // IntrinsicSize.Min lets the wrap-content Card give the Row a definite
        // height so the accent stripe can fill it (fillMaxHeight alone is a no-op
        // under infinite max-height constraints).
        Row(modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
        ) {
            // Accent stripe: the strongest at-a-glance state signal; the Card clips
            // it to its rounded corners.
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(5.dp)
                    .background(statusColor)
            )
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    // Icon (drawable for predefined services, emoji for custom).
                    // Desaturated + dimmed while the subscription is not ACTIVE.
                    if (subscription.icon.isNotBlank()) {
                        val context = LocalContext.current
                        val iconResId = context.resolveIconResId(subscription.icon)
                        if (iconResId != 0) {
                            Image(
                                painter = painterResource(iconResId),
                                contentDescription = null,
                                colorFilter = if (isActive) null else ColorFilter.colorMatrix(
                                    ColorMatrix().apply { setToSaturation(0f) }
                                ),
                                modifier = Modifier
                                    .size(32.dp)
                                    .then(if (isActive) Modifier else Modifier.alpha(0.6f))
                            )
                        } else {
                            Text(
                                text = subscription.icon,
                                fontSize = 32.sp,
                                modifier = Modifier
                                    .width(48.dp)
                                    .then(if (isActive) Modifier else Modifier.alpha(0.6f)),
                                textAlign = TextAlign.Center
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                    Column(
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = subscription.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        val curr = com.substrack.data.Currency.fromCode(subscription.currency)
                        Text(
                            text = "${curr.format(subscription.paymentAmount)} / ${
                                when (subscription.paymentFrequency) {
                                    PaymentFrequency.DAILY -> stringResource(R.string.payment_frequency_daily)
                                    PaymentFrequency.WEEKLY -> stringResource(R.string.payment_frequency_weekly)
                                    PaymentFrequency.MONTHLY -> stringResource(R.string.payment_frequency_monthly)
                                    PaymentFrequency.YEARLY -> stringResource(R.string.payment_frequency_yearly)
                                }
                            } · ${curr.format(subscription.getAnnualizedCost())}${stringResource(R.string.per_year_suffix)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    // Status chip: colored pill naming the lifecycle / urgency state.
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .background(statusColor.copy(alpha = 0.16f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = cardState.chipLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = statusColor,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Status row: prolongation + reminder state for ACTIVE contracts with
                // an end date. INDEFINITE contracts carry no expiry info (chip only);
                // expired contracts show just their expiry date in the urgent color.
                // SUSPENDED / TERMINATED are covered by the chip alone.
                val showStatusRow = isActive &&
                    subscription.contractDurationType != ContractDurationType.INDEFINITE
                if (showStatusRow) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(statusColor, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        if (daysLeft < 0) {
                            // Expired: only the expiry date, in the urgent color.
                            Text(
                                text = subscription.formatContractExpiryDate(),
                                style = MaterialTheme.typography.bodySmall,
                                color = statusColor,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            // Single source of truth: reminderDaysBefore (the legacy
                            // reminderType/customReminderDays columns no longer drive
                            // reminder behavior).
                            val reminderDays = subscription.reminderDaysBefore
                            val snoozedUntil = subscription.dismissedUntil?.takeIf { it > System.currentTimeMillis() }
                            // daysUntilContractExpiry returns 0 for "expires today", so the
                            // "today" boundary is daysLeft == 0 (was off-by-one at == 1).
                            val prolongationPart = if (daysLeft == 0) {
                                stringResource(R.string.prolongation_today)
                            } else {
                                pluralStringResource(R.plurals.prolongation_upcoming, daysLeft, daysLeft)
                            }
                            val reminderPart = if (snoozedUntil != null) {
                                stringResource(R.string.reminder_snoozed_until, DateUtils.formatDateTime(snoozedUntil))
                            } else if (daysLeft <= reminderDays) {
                                if (subscription.lastNotifiedDate != null) {
                                    stringResource(R.string.reminder_sent)
                                } else {
                                    stringResource(R.string.reminder_active)
                                }
                            } else {
                                pluralStringResource(R.plurals.reminder_in_days, daysLeft - reminderDays, daysLeft - reminderDays)
                            }
                            Text(
                                text = "$prolongationPart · $reminderPart",
                                style = MaterialTheme.typography.bodySmall,
                                color = statusColor,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = subscription.formatContractExpiryDate(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Visual state of a subscription card: the single source of truth for the accent
 * stripe, card tint, status chip and status-row dot, so every card visual agrees
 * on the state in both light and dark themes.
 */
private data class CardVisualState(
    val color: Color,
    val chipLabel: String,
)

@Composable
private fun resolveCardState(subscription: Subscription): CardVisualState {
    val palette = LocalStatusPalette.current
    val daysLeft = subscription.daysUntilContractExpiry()
    val isInWindow = subscription.isWithinCancellationWindow()
    return when {
        subscription.status == SubscriptionStatus.SUSPENDED ->
            CardVisualState(palette.paused, stringResource(R.string.status_suspended))
        subscription.status == SubscriptionStatus.TERMINATED ->
            CardVisualState(palette.ended, stringResource(R.string.status_terminated))
        subscription.contractDurationType == ContractDurationType.INDEFINITE ->
            CardVisualState(palette.ok, stringResource(R.string.contract_duration_indefinite))
        daysLeft < 0 ->
            CardVisualState(palette.urgent, stringResource(R.string.status_expired))
        isInWindow && daysLeft <= 1 ->
            CardVisualState(palette.urgent, stringResource(R.string.status_urgent))
        isInWindow ->
            CardVisualState(palette.warn, stringResource(R.string.status_warning))
        else ->
            CardVisualState(palette.ok, stringResource(R.string.status_active))
    }
}

// ──── Helpers ───────────────────────────────────────────────────────────────────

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
private data class SelectionSegment(
    val label: String
)

/**
 * Shared Material 3 segmented-control row used for single-choice selections
 * (payment frequency, contract quick presets). Selected segment gets a
 * secondaryContainer fill + check icon; unselected segments keep an outline.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionSegmentedRow(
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
    paymentFrequency: PaymentFrequency,
    paymentAmount: Double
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

                val previewCurrency = com.substrack.data.Currency.CZK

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
    startSelectedServiceIcon: String,
    startSelectedCurrency: String,
    isStartDateEditable: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (name: String, paymentAmount: Double, paymentFrequency: PaymentFrequency, contractDurationType: ContractDurationType, contractDurationValue: Int, contractEndDate: Long?, startDate: Long, reminderType: ReminderType, customReminderDays: Int?, icon: String, currency: String) -> Unit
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
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (step == 1) stringResource(R.string.step_1) else stringResource(R.string.step_2),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(48.dp))
                }

                // ── Scrollable content ───────────────────────────────────
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                        .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                ) {
                    if (step == 1) {
                        // ── Service selector ─────────────────────────────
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
                    } else {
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
                            paymentFrequency = paymentFrequency,
                            paymentAmount = paymentAmount.toDoubleOrNull() ?: 0.0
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
                            onClick = {
                                if (isValid) {
                                    step = 2
                                } else {
                                    nameError = name.isBlank()
                                    costError = !priceValid
                                }
                            },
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
                                if (isValid) {
                                    val (contractParams, contractEndDate) = endDateToContractParams(startDateValue, endDate)
                                    onConfirm(
                                        name,
                                        paymentAmount.toDouble(),
                                        paymentFrequency,
                                        contractParams.first,
                                        contractParams.second,
                                        contractEndDate,
                                        startDateValue,
                                        reminderType,
                                        customReminderDays,
                                        selectedServiceIcon,
                                        selectedCurrency
                                    )
                                } else {
                                    // Jump back to the step where the error lives
                                    nameError = name.isBlank()
                                    costError = !priceValid
                                    step = 1
                                }
                            },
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
    onConfirm: (name: String, paymentAmount: Double, paymentFrequency: PaymentFrequency, contractDurationType: ContractDurationType, contractDurationValue: Int, contractEndDate: Long?, startDate: Long, reminderType: ReminderType, customReminderDays: Int?, icon: String, currency: String) -> Unit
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
    onConfirm: (name: String, paymentAmount: Double, paymentFrequency: PaymentFrequency, contractDurationType: ContractDurationType, contractDurationValue: Int, contractEndDate: Long?, startDate: Long, reminderType: ReminderType, customReminderDays: Int?, icon: String, currency: String) -> Unit
) {
    SubscriptionFormModal(
        title = stringResource(R.string.edit),
        startName = subscription.name,
        startAmount = subscription.paymentAmount.toString(),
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
    val dateFormat = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
    val datePickerState = rememberDatePickerState(
        // DatePicker expects UTC-midnight millis; convert the local timestamp.
        initialSelectedDateMillis = DateUtils.toUtcMillis(initialDate)
    )

    Dialog(onDismissRequest = onDismiss) {
        Box(modifier = Modifier.padding(16.dp)) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp)
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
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

// ──── Enhanced Service Selector with Inline Editing ─────────────────────────────

/**
 * Enhanced service selector that combines:
 * - Predefined service selection from scrollable list
 * - Inline custom service name editing
 * - Icon picker with emoji selection and custom icon input
 */
@Composable
fun EnhancedServiceSelector(
    initialIcon: String = "",
    initialName: String = "",
    onSelectionChanged: (icon: String, name: String) -> Unit
) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    var currentIcon by rememberSaveable { mutableStateOf(initialIcon) }
    var currentName by rememberSaveable { mutableStateOf(initialName) }

    // Sync with parent when initial values change
    LaunchedEffect(initialIcon, initialName) {
        currentIcon = initialIcon
        currentName = initialName
    }

    fun update(icon: String, name: String) {
        currentIcon = icon
        currentName = name
        onSelectionChanged(icon, name)
    }

    if (showPicker) {
        UnifiedServiceIconPicker(
            initialIcon = currentIcon,
            initialName = currentName,
            onDismiss = { showPicker = false },
            onApply = { icon, name ->
                update(icon, name)
            }
        )
    }

    // Single clickable card showing current state
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showPicker = true },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp)
        ) {
            // Large icon
            val iconContext = LocalContext.current
            val resolvedIconResId = if (currentIcon.isNotBlank()) iconContext.resolveIconResId(currentIcon) else 0
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape)
                    .padding(8.dp),
                contentAlignment = Alignment.Center
            ) {
                if (resolvedIconResId != 0) {
                    Image(
                        painter = painterResource(resolvedIconResId),
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onPrimary)
                    )
                } else {
                    Text(
                        text = currentIcon.ifBlank { "📌" },
                        fontSize = 26.sp
                    )
                }
            }

            Spacer(modifier = Modifier.width(16.dp))

            // Name only (label provided by parent)
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = currentName.ifBlank { stringResource(R.string.service_selected_placeholder) },
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (currentName.isNotBlank()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    fontWeight = if (currentName.isNotBlank()) FontWeight.Medium else FontWeight.Normal
                )
            }

            // Chevron
            Icon(
                Icons.Default.ArrowDropDown,
                contentDescription = stringResource(R.string.open_picker),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
fun UnifiedServiceIconPicker(
    initialIcon: String,
    initialName: String,
    onDismiss: () -> Unit,
    onApply: (icon: String, name: String) -> Unit
) {
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    // Selection is stored by service identity (name), never by index into the
    // filtered list — the index would point at a different service after a search change.
    var selectedServiceName by rememberSaveable { mutableStateOf<String?>(null) }
    var customIcon by rememberSaveable { mutableStateOf(initialIcon) }

    // Custom service state
    var currentServiceName by rememberSaveable { mutableStateOf(initialName) }
    var currentServiceIcon by rememberSaveable { mutableStateOf(initialIcon) }
    var showCustomInput by rememberSaveable { mutableStateOf(false) }

    // Resolve the selected service from the full (unfiltered) list by identity
    val selectedService = remember(selectedServiceName) {
        selectedServiceName?.let { sel -> PredefinedService.all.firstOrNull { it.name == sel } }
    }

    val filteredServices = remember(searchQuery) {
        val query = searchQuery.lowercase()
        PredefinedService.all.filter { service ->
            service.name.lowercase().contains(query) ||
                    service.iconResourceName.lowercase().contains(query)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.service_and_icon)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // TabRow
                TabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.primary
                ) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text(stringResource(R.string.service_tab)) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text(stringResource(R.string.icon_tab)) }
                    )
                }

                when (selectedTab) {
                    0 -> {
                        // ── Tab: Služba ──
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            // Search
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                label = { Text(stringResource(R.string.search_hint)) },
                                placeholder = { Text(stringResource(R.string.search_placeholder)) },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(onClick = { searchQuery = "" }) {
                                            Icon(Icons.Default.Close, stringResource(R.string.clear_search))
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )

                            // Service grid
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                modifier = Modifier.heightIn(max = 300.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(vertical = 4.dp)
                            ) {
                                items(filteredServices.size, { i -> filteredServices[i].name }) { index ->
                                    val service = filteredServices[index]
                                    val isSelected = selectedServiceName == service.name

                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedServiceName = service.name
                                                currentServiceName = service.name
                                                currentServiceIcon = service.iconResourceName
                                                showCustomInput = false
                                            },
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isSelected)
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                            else
                                                MaterialTheme.colorScheme.surface
                                        ),
                                        elevation = CardDefaults.cardElevation(
                                            defaultElevation = if (isSelected) 2.dp else 0.dp
                                        )
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp)
                                        ) {
                                            val context = LocalContext.current
                                            val iconResId = context.resolveIconResId(service.iconResourceName)
                                            if (iconResId != 0) {
                                                Image(
                                                    painter = painterResource(iconResId),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(32.dp)
                                                )
                                            } else if (service.iconResourceName.isNotBlank()) {
                                                Text(
                                                    text = service.iconResourceName,
                                                    fontSize = 28.sp
                                                )
                                            }
                                            Text(
                                                text = if (service === PredefinedService.Other) stringResource(R.string.service_other) else service.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = if (isSelected)
                                                    MaterialTheme.colorScheme.primary
                                                else
                                                    MaterialTheme.colorScheme.onSurface,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }

                            // Custom service button
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                                thickness = 1.dp,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showCustomInput = true }
                                    .padding(horizontal = 4.dp)
                            ) {
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = stringResource(R.string.add_custom_service),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(R.string.custom_service),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }

                            // Custom service input section
                            if (showCustomInput) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                                    ),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        // Name input
                                        OutlinedTextField(
                                            value = currentServiceName,
                                            onValueChange = { currentServiceName = it },
                                            label = { Text(stringResource(R.string.subscription_name)) },
                                            placeholder = { Text(stringResource(R.string.custom_service_name_hint)) },
                                            modifier = Modifier.fillMaxWidth(),
                                            singleLine = true
                                        )

                                        // Icon row
                                        val pickerContext = LocalContext.current
                                        val pickerIconResId = if (currentServiceIcon.isNotBlank()) pickerContext.resolveIconResId(currentServiceIcon) else 0
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            if (pickerIconResId != 0) {
                                                Image(
                                                    painter = painterResource(pickerIconResId),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(28.dp),
                                                    colorFilter = ColorFilter.tint(Color.White)
                                                )
                                            } else {
                                                Text(
                                                    text = currentServiceIcon.ifBlank { "📌" },
                                                    fontSize = 24.sp
                                                )
                                            }
                                            Text(
                                                text = stringResource(R.string.icon_label),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color.Gray
                                            )
                                            Spacer(modifier = Modifier.weight(1f))
                                            TextButton(onClick = { selectedTab = 1 }) {
                                                Text(stringResource(R.string.change))
                                            }
                                        }

                                        // Live preview
                                        if (currentServiceName.isNotBlank()) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = "→",
                                                    fontSize = 20.sp,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                if (pickerIconResId != 0) {
                                                    Image(
                                                        painter = painterResource(pickerIconResId),
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp),
                                                        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary)
                                                    )
                                                }
                                                Text(
                                                    text = currentServiceName,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.Medium,
                                                    modifier = Modifier.weight(1f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    softWrap = false
                                                )
                                            }
                                        }

                                        // Cancel button
                                        TextButton(
                                            onClick = { showCustomInput = false },
                                            modifier = Modifier.align(Alignment.End)
                                        ) {
                                            Text(stringResource(R.string.cancel))
                                        }
                                    }
                                }
                            }

                            // Unified preview row (predefined or custom)
                            val hasPredefinedSelection = selectedService != null
                            val hasCustomSelection = showCustomInput && currentServiceName.isNotBlank()
                            if (hasPredefinedSelection || hasCustomSelection) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp)
                                ) {
                                    val context = LocalContext.current
                                    if (hasCustomSelection) {
                                        val customResId = context.resolveIconResId(currentServiceIcon)
                                        if (customResId != 0) {
                                            Image(
                                                painter = painterResource(customResId),
                                                contentDescription = null,
                                                modifier = Modifier.size(28.dp),
                                                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary)
                                            )
                                        } else {
                                            Text(
                                                text = currentServiceIcon,
                                                fontSize = 24.sp
                                            )
                                        }
                                    } else if (selectedService != null) {
                                        val iconResId = context.resolveIconResId(selectedService.iconResourceName)
                                        if (iconResId != 0) {
                                            Image(
                                                painter = painterResource(iconResId),
                                                contentDescription = null,
                                                modifier = Modifier.size(28.dp),
                                                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary)
                                            )
                                        } else {
                                            Text(
                                                text = selectedService.iconResourceName,
                                                fontSize = 24.sp
                                            )
                                        }
                                    }
                                    Text(
                                        text = "→ ${if (hasCustomSelection) currentServiceName else selectedService?.let { if (it === PredefinedService.Other) stringResource(R.string.service_other) else it.name } }",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }

                    1 -> {
                        // ── Tab: Ikona ──
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            // Custom emoji input
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = customIcon,
                                    onValueChange = { customIcon = it },
                                    label = { Text(stringResource(R.string.custom_emoji)) },
                                    placeholder = { Text(stringResource(R.string.custom_emoji_placeholder)) },
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1
                                )
                                IconButton(onClick = {
                                    if (customIcon.isNotBlank()) {
                                        currentServiceIcon = customIcon
                                        onApply(customIcon, currentServiceName)
                                        onDismiss()
                                    }
                                }) {
                                    Icon(Icons.Default.Check, stringResource(R.string.apply_icon), tint = MaterialTheme.colorScheme.primary)
                                }
                            }

                            // Emoji grid
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(8),
                                modifier = Modifier.heightIn(max = 280.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                contentPadding = PaddingValues(vertical = 4.dp)
                            ) {
                                items(commonIconList.size) { index ->
                                    val emoji = commonIconList[index]
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .clickable {
                                                currentServiceIcon = emoji
                                                onApply(emoji, currentServiceName)
                                                onDismiss()
                                            }
                                            .background(
                                                if (emoji == currentServiceIcon)
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                                else
                                                    Color.Transparent,
                                                CircleShape
                                            )
                                            .padding(4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(text = emoji, fontSize = 22.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            val hasPredefinedSelection = selectedTab == 0 && selectedService != null
            val hasCustomSelection = showCustomInput && currentServiceName.isNotBlank()

            if (hasPredefinedSelection) {
                val service = selectedService
                TextButton(
                    onClick = {
                        onApply(service.iconResourceName, service.name)
                        onDismiss()
                    }
                ) {
                    Text(stringResource(R.string.apply_service))
                }
            } else if (hasCustomSelection) {
                TextButton(
                    onClick = {
                        onApply(currentServiceIcon, currentServiceName)
                        onDismiss()
                    }
                ) {
                    Text(stringResource(R.string.save_service))
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel))
                }
            }
        },
        dismissButton = {
            val dismissAllowed = (selectedTab == 0 && selectedService != null) || (showCustomInput && currentServiceName.isNotBlank())
            if (dismissAllowed) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel))
                }
            } else {
                // Already handled in confirmButton for icon tab
            }
        }
    )
}

// Shared emoji list used by the Icon tab
private val commonIconList = listOf(
    "🎵", "🎶", "🎧", "🎤", "🎹", "🎺", "🎸", "🥁",
    "📺", "🎬", "🎭", "🎪", "🎮", "🕹️", "🎯", "🎳",
    "☁️", "💾", "💿", "📀", "💻", "🖥️", "⌨️", "🖱️", "📱", "📲",
    "💳", "💰", "💵", "💶", "💷", "🏦", "💼",
    "✈️", "🚀", "🚂", "🚢", "🚲", "🏨",
    "🍕", "🍔", "🍟", "🌮", "🍣", "🛵",
    "📚", "📖", "🎨",
    "⚽", "🏀", "🏋️", "💪",
    "👾", "🎲", "♟️",
    "🔴", "🟢", "🟡", "🟠", "🟣", "🔵", "⚫", "⚪", "🟤", "🟥", "🟧", "🟨", "🟩", "🟦", "🟪",
    "⭐", "🌟", "✨", "💫", "💥", "🔥", "💯", "💎", "🏆",
    "🌊", "🌈", "⚡", "❄️", "☀️", "🌙", "🌸", "🌺", "🌻"
)



// ──── Sort & Filter Bottom Sheet ──────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortFilterBottomSheet(
    sortOption: SortOption,
    onSortKeyClick: (SortKey) -> Unit,
    onSortDirectionChange: (SortDirection) -> Unit,
    filterOption: SubscriptionFilter,
    distinctCurrencies: List<String>,
    onToggleStatus: (SubscriptionStatus) -> Unit,
    onToggleCurrency: (String) -> Unit,
    onClearStatusFilter: () -> Unit,
    onResetFilters: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // skipPartiallyExpanded: without this the sheet rests at the PartiallyExpanded anchor
        // (fullHeight / 2) instead of sizing to its content, which pushed the direction buttons
        // under the system navigation bar. With it, the sheet expands to wrap its content and
        // Material3's default bottom safe-area inset (safeDrawing, Bottom) keeps it above the navbar.
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        // The sheet stacks filter chips + sort rows + direction buttons, which can
        // exceed the viewport on small screens or large font scales — scroll it.
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Text(
            text = stringResource(R.string.sort_filter_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 8.dp)
        )

        // ── Filter section ──────────────────────────────────────────────────
        Text(
            text = stringResource(R.string.filter_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 4.dp)
        )

        // Status chips. "Vše" is selected when no status constraint is active;
        // tapping a status chip toggles it (which deselects "Vše").
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = filterOption.statuses.isEmpty(),
                // Status-only reset: the currency filter is intentionally kept.
                onClick = onClearStatusFilter,
                label = { Text(stringResource(R.string.filter_all)) }
            )
            FilterChip(
                selected = SubscriptionStatus.ACTIVE in filterOption.statuses,
                onClick = { onToggleStatus(SubscriptionStatus.ACTIVE) },
                label = { Text(stringResource(R.string.status_active)) }
            )
            FilterChip(
                selected = SubscriptionStatus.SUSPENDED in filterOption.statuses,
                onClick = { onToggleStatus(SubscriptionStatus.SUSPENDED) },
                label = { Text(stringResource(R.string.status_suspended)) }
            )
            FilterChip(
                selected = SubscriptionStatus.TERMINATED in filterOption.statuses,
                onClick = { onToggleStatus(SubscriptionStatus.TERMINATED) },
                label = { Text(stringResource(R.string.status_terminated)) }
            )
        }

        // Currency chips — offered when the list contains more than one currency,
        // or whenever a currency filter is already active (so a persisted filter
        // stays visible and clearable even if the list now holds a single currency).
        if (distinctCurrencies.size >= 2 || filterOption.currencies.isNotEmpty()) {
            Text(
                text = stringResource(R.string.filter_currency_title),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, top = 12.dp, end = 24.dp, bottom = 4.dp)
            )
            // Prefer symbols, but fall back to the code when two currencies
            // share the same symbol so the chips stay distinguishable.
            val symbolCounts = distinctCurrencies.groupingBy { code ->
                Currency.fromCode(code).symbol
            }.eachCount()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                distinctCurrencies.forEach { code ->
                    val currency = Currency.fromCode(code)
                    val label = if (symbolCounts[currency.symbol] == 1) currency.symbol else code
                    FilterChip(
                        selected = code in filterOption.currencies,
                        onClick = { onToggleCurrency(code) },
                        label = { Text(label) }
                    )
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))

        // ── Sort section (unchanged behaviour) ──────────────────────────────
        Text(
            text = stringResource(R.string.sort_section_title),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 24.dp, top = 4.dp, end = 24.dp, bottom = 4.dp)
        )

        SortKey.entries.forEach { key ->
            SortKeyRow(
                label = stringResource(sortKeyLabelRes(key)),
                selected = sortOption.key == key,
                onClick = { onSortKeyClick(key) }
            )
        }

        HorizontalDivider(modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp))

        Row(
            // Explicit navigation-bar inset so the direction buttons stay above the system
            // navbar regardless of ModalBottomSheet's default contentWindowInsets behavior.
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)
                .navigationBarsPadding(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SortDirection.entries.forEach { direction ->
                val selected = sortOption.direction == direction
                OutlinedButton(
                    onClick = { onSortDirectionChange(direction) },
                    modifier = Modifier.weight(1f),
                    colors = if (selected) ButtonDefaults.buttonColors() else ButtonDefaults.outlinedButtonColors()
                ) {
                    Icon(
                        imageVector = if (direction == SortDirection.ASCENDING) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(if (direction == SortDirection.ASCENDING) R.string.sort_ascending else R.string.sort_descending))
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        } // end scrollable Column
    }
}

@Composable
private fun SortKeyRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = MaterialTheme.colorScheme.primary,
                unselectedColor = MaterialTheme.colorScheme.outline
            )
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )
    }
}

private fun sortKeyLabelRes(key: SortKey): Int = when (key) {
    SortKey.EXPIRY_DATE -> R.string.sort_expiry_date
    SortKey.NAME -> R.string.sort_name
    SortKey.PRICE -> R.string.sort_price
    SortKey.FREQUENCY -> R.string.sort_frequency
}
