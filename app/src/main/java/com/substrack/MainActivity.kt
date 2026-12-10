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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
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
import com.substrack.data.SortDirection
import com.substrack.data.SortKey
import com.substrack.data.SortOption
import com.substrack.data.sortSubscriptions
import com.substrack.viewmodel.DashboardAggregates
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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
import com.substrack.ui.settings.ReminderHistoryScreen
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
}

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

    MaterialTheme(
        colorScheme = if (isDark) SubsTrackTheme.DarkColorScheme else SubsTrackTheme.LightColorScheme,
        content = content
    )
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

    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf<Subscription?>(null) }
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
                            reminderType = reminderType,
                            customReminderDays = customReminderDays,
                            icon = icon,
                            currency = currency
                        )
                    )
                }
                showAddDialog = false
            }
        )
    }

    showDeleteDialog?.let { sub ->
        DeleteConfirmationDialog(
            onDismiss = { showDeleteDialog = null },
            onConfirm = {
                scope.launch {
                    viewModel.delete(sub)
                }
                showDeleteDialog = null
            }
        )
    }

    subscriptions.firstOrNull { it.id == editingSubscriptionId }?.let { sub ->
        EditSubscriptionDialog(
            subscription = sub,
            onDismiss = { editingSubscriptionId = null },
            onConfirm = { name, paymentAmount, paymentFrequency, contractDurationType, contractDurationValue, contractEndDate, startDate, reminderType, customReminderDays, icon, currency ->
                scope.launch {
                    viewModel.editSubscription(
                        Subscription(
                            id = sub.id,
                            name = name,
                            paymentAmount = paymentAmount,
                            paymentFrequency = paymentFrequency,
                            contractDurationType = contractDurationType,
                            contractDurationValue = contractDurationValue,
                            contractEndDate = contractEndDate,
                            status = sub.status,
                            startDate = startDate,
                            reminderType = reminderType,
                            customReminderDays = customReminderDays,
                            icon = icon,
                            currency = currency
                        )
                    )
                }
                editingSubscriptionId = null
            }
        )
    }

    showReminderSettings?.let { sub ->
        // Get the actual reminder config from the subscription
        val initialConfig = sub.getReminderConfig()
        
        ReminderSettingsDialog(
            initialConfig = initialConfig,
            initialReminderType = sub.reminderType,
            onDismiss = { showReminderSettings = null },
            onConfirm = { config, reminderType ->
                scope.launch {
                    // Save the updated reminder config to database
                    viewModel.updateReminderConfig(sub.id, config)
                    // Persist a timing change and reschedule the reminder alarm so the
                    // new lead time takes effect (same pattern as the prolong action).
                    if (reminderType != sub.reminderType) {
                        viewModel.updateReminderType(sub.id, reminderType)
                        ReminderScheduler.cancelReminder(context, sub.id)
                        ReminderScheduler.scheduleAllReminders(context, viewModel)
                    }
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

    if (showHistoryScreen) {
        ReminderHistoryScreen(onBack = { showHistoryScreen = false }, viewModel = viewModel)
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
            onAddClick = { showAddDialog = true },
            onEditClick = { editingSubscriptionId = it.id },
            onDeleteClick = { showDeleteDialog = it },
            onSubscriptionClick = { actionsSheetSubscriptionId = it.id },
            onSettingsClick = { showSettings = true },
            snackbarHostState = snackbarHostState,
            modifier = modifier.fillMaxSize()
        )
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
    onAddClick: () -> Unit,
    onEditClick: (Subscription) -> Unit,
    onDeleteClick: (Subscription) -> Unit,
    onSubscriptionClick: (Subscription) -> Unit,
    onSettingsClick: () -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    var showSortSheet by remember { mutableStateOf(false) }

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
                            contentDescription = stringResource(R.string.sort_title),
                            tint = MaterialTheme.colorScheme.onSurface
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
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Dashboard (year/month/week summary) — hidden when there are no subscriptions
                if (subscriptions.isNotEmpty()) {
                    DashboardSection(
                        aggregates = dashboardAggregates,
                        totalsByCurrency = totalsByCurrency
                    )

                    Spacer(modifier = Modifier.height(16.dp))
                }

                // Subscription list
                SubscriptionList(
                    subscriptions = subscriptions,
                    sortOption = sortOption,
                    onEditClick = onEditClick,
                    onDeleteClick = onDeleteClick,
                    onSubscriptionClick = onSubscriptionClick
                )
            }
        }
    )

    if (showSortSheet) {
        SortBottomSheet(
            sortOption = sortOption,
            onSortKeyClick = onSortKeyClick,
            onSortDirectionChange = onSortDirectionChange,
            onDismiss = { showSortSheet = false }
        )
    }
}

// ──── Subscription List ────────────────────────────────────────────────────────

@Composable
fun SubscriptionList(
    subscriptions: List<Subscription>,
    sortOption: SortOption,
    onEditClick: (Subscription) -> Unit,
    onDeleteClick: (Subscription) -> Unit,
    onSubscriptionClick: (Subscription) -> Unit
) {
    if (subscriptions.isEmpty()) {
        EmptyState()
    } else {
        val sortedSubscriptions = sortSubscriptions(subscriptions, sortOption)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(sortedSubscriptions, key = { it.id }) { subscription ->
                SubscriptionItem(
                    subscription = subscription,
                    onCardClick = { onSubscriptionClick(subscription) },
                    onEditClick = { onEditClick(subscription) },
                    onDeleteClick = { onDeleteClick(subscription) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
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
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val daysLeft = subscription.daysUntilContractExpiry()
    val isInWindow = subscription.isWithinCancellationWindow()
    
    val prolongationColor = when {
        isInWindow && daysLeft <= 1 -> Color(0xFFFF5252) // Red - urgent
        isInWindow -> Color(0xFFFFC107) // Yellow - warning
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    }

    // Whole card opens the Subscription actions sheet; the edit/delete
    // IconButtons below consume their own taps (nested clickables).
    Card(
        modifier = modifier.clickable(onClick = onCardClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                // Icon (drawable for predefined services, emoji for custom)
                if (subscription.icon.isNotBlank()) {
                    val context = LocalContext.current
                    val iconResId = context.resolveIconResId(subscription.icon)
                    if (iconResId != 0) {
                        Image(
                            painter = painterResource(iconResId),
                            contentDescription = null,
                            modifier = Modifier.size(32.dp)
                        )
                    } else {
                        Text(
                            text = subscription.icon,
                            fontSize = 32.sp,
                            modifier = Modifier.width(48.dp),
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

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onEditClick,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = stringResource(R.string.edit),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(
                        onClick = onDeleteClick,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.delete),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Status row: prolongation + reminder state. Tinted while the
            // subscription is inside its reminder window (actionable → tap the card
            // to open the Subscription actions sheet). No longer clickable itself —
            // reminder settings moved into the actions sheet. daysLeft >= 0 so a
            // contract expiring today still shows its status row ("Renewal today!").
            // SUSPENDED / TERMINATED subscriptions get a simple status badge instead
            // (expiry / days-left is misleading for them).
            if (subscription.status != SubscriptionStatus.ACTIVE) {
                val badgeLabel = if (subscription.status == SubscriptionStatus.SUSPENDED) {
                    stringResource(R.string.status_suspended)
                } else {
                    stringResource(R.string.status_terminated)
                }
                val badgeColor = if (subscription.status == SubscriptionStatus.SUSPENDED) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(badgeColor, androidx.compose.foundation.shape.CircleShape)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = badgeLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = badgeColor,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else if (daysLeft >= 0) {
                val reminderDays = subscription.reminderType.getReminderDays(subscription.customReminderDays)
                val reminderActive = subscription.isReminderActive()
                val snoozedUntil = subscription.dismissedUntil?.takeIf { it > System.currentTimeMillis() }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (reminderActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                            else Color.Transparent
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(prolongationColor, androidx.compose.foundation.shape.CircleShape)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    // daysUntilContractExpiry returns 0 for "expires today", so the
                    // "today" boundary is daysLeft == 0 (was off-by-one at == 1).
                    val prolongationPart = if (daysLeft == 0) {
                        stringResource(R.string.prolongation_today)
                    } else {
                        stringResource(R.string.prolongation_upcoming, daysLeft)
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
                        stringResource(R.string.reminder_in_days, daysLeft - reminderDays)
                    }
                    Text(
                        text = "$prolongationPart · $reminderPart",
                        style = MaterialTheme.typography.bodySmall,
                        color = prolongationColor,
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

        val presets = generateQuickPresets(context, startDate, endDate)
        val allPresetLabels = presets.map { it.first }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            presets.forEachIndexed { index, (label, presetDate) ->
                val isSelected = presetDate != null && endDate == presetDate

                OutlinedButton(
                    onClick = {
                        presetDate?.let { onEndDateChanged(it) } ?: onIndefiniteToggled()
                    },
                    modifier = Modifier.weight(1f).height(36.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    shape = MaterialTheme.shapes.extraSmall
                ) {
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1
                    )
                }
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

                // Reminder type options (row-based, same pattern as Quick Presets)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = reminderType == ReminderType.ONE_WEEK && customReminderDays == null,
                        onClick = { onReminderTypeChanged(ReminderType.ONE_WEEK, null) },
                        label = { Text(stringResource(R.string.reminder_one_week)) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = reminderType == ReminderType.TWO_WEEKS && customReminderDays == null,
                        onClick = { onReminderTypeChanged(ReminderType.TWO_WEEKS, null) },
                        label = { Text(stringResource(R.string.reminder_two_weeks)) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = reminderType == ReminderType.THIRTY_DAYS && customReminderDays == null,
                        onClick = { onReminderTypeChanged(ReminderType.THIRTY_DAYS, null) },
                        label = { Text(stringResource(R.string.reminder_thirty_days)) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = reminderType == ReminderType.SIXTY_DAYS && customReminderDays == null,
                        onClick = { onReminderTypeChanged(ReminderType.SIXTY_DAYS, null) },
                        label = { Text(stringResource(R.string.reminder_sixty_days)) },
                        modifier = Modifier.weight(1f)
                    )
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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // ── Top bar ─────────────────────────────────────────────
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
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
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            PaymentFrequency.entries.forEach { freq ->
                                OutlinedButton(
                                    onClick = { paymentFrequency = freq },
                                    modifier = Modifier.weight(1f).height(36.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = if (paymentFrequency == freq)
                                            MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    shape = MaterialTheme.shapes.extraSmall
                                ) {
                                    Text(
                                        text = when (freq) {
                                            PaymentFrequency.DAILY -> stringResource(R.string.payment_frequency_daily)
                                            PaymentFrequency.WEEKLY -> stringResource(R.string.payment_frequency_weekly)
                                            PaymentFrequency.MONTHLY -> stringResource(R.string.payment_frequency_monthly)
                                            PaymentFrequency.YEARLY -> stringResource(R.string.payment_frequency_yearly)
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = if (paymentFrequency == freq) FontWeight.Medium else FontWeight.Normal,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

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
        isStartDateEditable = false,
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
        initialSelectedDateMillis = initialDate
    )

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.width(420.dp)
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



// ──── Delete Confirmation Dialog ───────────────────────────────────────────────

@Composable
fun DeleteConfirmationDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.confirm_delete_title),
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Text(
                text = stringResource(R.string.confirm_delete_message),
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    stringResource(R.string.yes),
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.no))
            }
        }
    )
}

// ──── Sort Bottom Sheet ───────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SortBottomSheet(
    sortOption: SortOption,
    onSortKeyClick: (SortKey) -> Unit,
    onSortDirectionChange: (SortDirection) -> Unit,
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
        Text(
            text = stringResource(R.string.sort_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 24.dp, top = 8.dp, end = 24.dp, bottom = 8.dp)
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
