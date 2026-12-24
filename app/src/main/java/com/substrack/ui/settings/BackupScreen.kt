package com.substrack.ui.settings

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.substrack.R
import com.substrack.data.AppLanguage
import com.substrack.data.BackupFile
import com.substrack.data.BackupCrypto
import com.substrack.data.BackupManager
import com.substrack.data.BackupFormatException
import com.substrack.data.CurrencyPreference
import com.substrack.data.ImportMode
import com.substrack.data.LanguagePreference
import com.substrack.data.SortDirection
import com.substrack.data.SortKey
import com.substrack.data.ThemePreference
import com.substrack.data.ThemeSetting
import com.substrack.scheduler.ReminderScheduler
import com.substrack.util.NotificationHelper
import com.substrack.viewmodel.SubscriptionViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val BACKUP_PREFS = "backup_preferences"
private const val KEY_LAST_EXPORT_TS = "backup_last_export_ts"

private fun readLastExportTs(context: Context): Long? {
    val ts = context.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE)
        .getLong(KEY_LAST_EXPORT_TS, -1L)
    return if (ts > 0) ts else null
}

private fun writeLastExportTs(context: Context, ts: Long) {
    context.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putLong(KEY_LAST_EXPORT_TS, ts)
        .apply()
}

private fun formatTimestamp(ts: Long): String =
    SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(ts))

private fun backupFileName(): String =
    "substrack_backup_" +
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date()) + ".json"

/**
 * Backup & restore screen.
 * Export writes a JSON backup via the system file picker; import reads and
 * validates a backup file, confirms, then applies preferences + reminders.
 */
@Composable
fun BackupScreen(
    onBack: () -> Unit,
    viewModel: SubscriptionViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentSubs by viewModel.subscriptions.collectAsState(initial = emptyList())

    var lastExportTs by remember { mutableStateOf(readLastExportTs(context)) }
    var showExportConfirm by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var importPreview by remember { mutableStateOf<BackupFile?>(null) }
    var importUri by remember { mutableStateOf<Uri?>(null) }
    var isImporting by remember { mutableStateOf(false) }
    var showReplaceConfirm by remember { mutableStateOf(false) }
    var showMergeConfirm by remember { mutableStateOf(false) }
    var invalidBackupMessage by remember { mutableStateOf<String?>(null) }
    var importFailedMessage by remember { mutableStateOf<String?>(null) }
    var importFailedWarnings by remember { mutableStateOf<List<String>>(emptyList()) }

    // ── Password state (never persisted, cleared as soon as the operation ends) ──
    var encryptEnabled by remember { mutableStateOf(false) }
    var showExportPasswordDialog by remember { mutableStateOf(false) }
    var pendingExportPassword by remember { mutableStateOf<String?>(null) }
    var showImportPasswordDialog by remember { mutableStateOf(false) }
    var encryptedImportUri by remember { mutableStateOf<Uri?>(null) }
    var encryptedImportPassword by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val password = pendingExportPassword
        if (uri == null) {
            // User cancelled the picker — drop the staged password.
            pendingExportPassword = null
            return@rememberLauncherForActivityResult
        }
        isExporting = true
        // Strings resolved in callback; recomposition-sensitivity not applicable.
        @Suppress("LocalContextGetResourceValueCall")
        scope.launch {
            val result = BackupManager.exportBackup(context, uri, password)
            isExporting = false
            pendingExportPassword = null
            if (result.success) {
                val ts = System.currentTimeMillis()
                writeLastExportTs(context, ts)
                lastExportTs = ts
                Toast.makeText(
                    context,
                    context.getString(
                        R.string.backup_export_saved,
                        result.subscriptionsExported
                    ),
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                Toast.makeText(
                    context,
                    context.getString(R.string.backup_export_failed, result.error ?: ""),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) {
            // User cancelled the picker — nothing to do.
            return@rememberLauncherForActivityResult
        }
        isImporting = true
        // Strings resolved in callback; recomposition-sensitivity not applicable.
        @Suppress("LocalContextGetResourceValueCall")
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                } catch (e: Exception) {
                    null
                }
            }
            if (bytes == null) {
                isImporting = false
                importFailedMessage = context.getString(R.string.backup_cannot_read)
                return@launch
            }
            if (BackupCrypto.isEncryptedEnvelope(bytes)) {
                // Encrypted envelope: ask for the password first, then validate
                // the decrypted JSON through the existing preview flow.
                isImporting = false
                encryptedImportUri = uri
                showImportPasswordDialog = true
                return@launch
            }
            val json = bytes.toString(Charsets.UTF_8)
            val backup = try {
                withContext(Dispatchers.IO) { BackupManager.loadAndValidate(json) }
            } catch (e: BackupFormatException) {
                isImporting = false
                invalidBackupMessage = e.message ?: context.getString(R.string.backup_invalid_message)
                return@launch
            }
            isImporting = false
            encryptedImportUri = null
            encryptedImportPassword = null
            importUri = uri
            importPreview = backup
        }
    }

    // Strings resolved in callback; recomposition-sensitivity not applicable.
    @Suppress("LocalContextGetResourceValueCall")
    suspend fun performImport(mode: ImportMode) {
        val backup = importPreview ?: return
        val uri = importUri ?: return
        showReplaceConfirm = false
        showMergeConfirm = false
        importPreview = null
        isImporting = true
        importFailedWarnings = emptyList()
        // Ids of subscriptions that exist BEFORE the import — used to cancel their alarms
        // after the import wipes them (Replace mode).
        val previousSubscriptionIds = currentSubs.mapTo(mutableSetOf()) { it.id }

        // For encrypted backups BackupManager.importBackup decrypts the envelope
        // internally with the password entered in the import dialog. The preview
        // already decrypted+validated the same file; re-decrypting here keeps the
        // BackupManager API untouched (files are small) — minimal diff, identical
        // behavior. The password lives in memory only until the import finishes.
        val password = encryptedImportPassword
        val result = BackupManager.importBackup(context, uri, mode, password)
        isImporting = false
        importUri = null
        encryptedImportPassword = null
        encryptedImportUri = null

        if (!result.success) {
            importFailedMessage = result.error ?: context.getString(R.string.backup_import_error_title)
            importFailedWarnings = result.warnings
            return
        }

        // Apply preferences from the backup (only when different).
        val currentTheme = ThemePreference.getThemeSettingFlow(context).first()
        val themeTarget = ThemeSetting.entries.firstOrNull { it.name == backup.preferences.theme }
        if (themeTarget != null && themeTarget != currentTheme) {
            ThemePreference.saveThemeSetting(context, themeTarget)
        }

        val currentLanguage = LanguagePreference.getLanguageFlow(context).first()
        val languageTarget = AppLanguage.fromStoredValue(backup.preferences.language)
        val languageChanged = languageTarget != currentLanguage
        if (languageChanged) {
            LanguagePreference.saveLanguageSetting(context, languageTarget)
            NotificationHelper.createAllNotificationChannels(context.applicationContext)
        }

        CurrencyPreference.saveLastCurrency(context, backup.preferences.currency)

        val sortKey = SortKey.entries.firstOrNull { it.name == backup.preferences.sort.key }
        val sortDir = SortDirection.entries.firstOrNull { it.name == backup.preferences.sort.direction }
        if (sortKey != null && sortDir != null) {
            val current = viewModel.sortOption.value
            if (current.key != sortKey) {
                viewModel.setSortKey(sortKey) // resets direction to ASCENDING
                if (sortDir != SortDirection.ASCENDING) viewModel.setSortDirection(sortDir)
            } else if (current.direction != sortDir) {
                viewModel.setSortDirection(sortDir)
            }
        }

        // Cancel stale alarms for subscriptions deleted by the import, then re-schedule.
        ReminderScheduler.rescheduleAfterImport(context, viewModel, previousSubscriptionIds)

        val baseMessage = context.getString(R.string.backup_import_success, result.subscriptionsImported)
        if (result.warnings.isEmpty()) {
            Toast.makeText(context, baseMessage, Toast.LENGTH_SHORT).show()
        } else if (result.warnings.size <= 2) {
            val warningLine = result.warnings.joinToString("\n") { "• $it" }
            Toast.makeText(context, "$baseMessage\n$warningLine", Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(context, baseMessage, Toast.LENGTH_SHORT).show()
            Toast.makeText(
                context,
                context.getString(R.string.backup_import_warnings_summary, result.warnings.size),
                Toast.LENGTH_LONG
            ).show()
        }

        if (languageChanged) {
            (context as? androidx.activity.ComponentActivity)?.recreate()
        }
    }

    // System Back closes this screen instead of exiting the app.
    BackHandler(enabled = true) { onBack() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Section header with back arrow
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.settings_back),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = stringResource(R.string.backup_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = stringResource(R.string.backup_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // ── Export card ────────────────────────────────────────────
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudUpload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.backup_card_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.backup_export_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Opt-in encryption
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.backup_encrypt_switch_title),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = stringResource(R.string.backup_encrypt_switch_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Switch(
                        checked = encryptEnabled,
                        onCheckedChange = { encryptEnabled = it },
                        enabled = !isExporting
                    )
                }

                Text(
                    text = stringResource(R.string.backup_export_last),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (lastExportTs == null) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.backup_never_exported),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.backup_never_exported_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.backup_last_export_prefix, formatTimestamp(lastExportTs!!)),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Button(
                    onClick = {
                        // When encryption is enabled, collect the password first;
                        // the SAF picker launches only after successful validation.
                        if (encryptEnabled) {
                            showExportPasswordDialog = true
                        } else {
                            showExportConfirm = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isExporting
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.backup_export_button),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // ── Import card ────────────────────────────────────────────
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudDownload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.backup_import_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.backup_import_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Button(
                    onClick = { importLauncher.launch(arrayOf("application/json")) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isImporting
                ) {
                    if (isImporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.backup_import_button),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // ── Info card ──────────────────────────────────────────────
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.backup_info_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                listOf(
                    R.string.backup_info_1,
                    R.string.backup_info_2,
                    R.string.backup_info_3,
                    R.string.backup_info_4
                ).forEachIndexed { index, resId ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(resId),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Back button
        OutlinedButton(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.settings_back),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
        }
    }

    // ── Export confirmation dialog ──────────────────────────────────
    if (showExportConfirm) {
        AlertDialog(
            onDismissRequest = { showExportConfirm = false },
            icon = {
                Icon(
                    imageVector = Icons.Default.Backup,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.backup_export_confirm_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.backup_export_confirm_message),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showExportConfirm = false
                        exportLauncher.launch(backupFileName())
                    }
                ) {
                    Text(stringResource(R.string.next_button))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showExportConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // ── Export password dialog (opt-in encryption) ─────────────────
    if (showExportPasswordDialog) {
        var password by remember { mutableStateOf("") }
        var confirmPassword by remember { mutableStateOf("") }
        var passwordVisible by remember { mutableStateOf(false) }
        var dialogError by remember { mutableStateOf<String?>(null) }
        val transformation: VisualTransformation =
            if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation()
        AlertDialog(
            onDismissRequest = { showExportPasswordDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.backup_password_dialog_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.backup_password_dialog_desc),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; dialogError = null },
                        label = { Text(stringResource(R.string.backup_password_label)) },
                        singleLine = true,
                        visualTransformation = transformation,
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = null
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it; dialogError = null },
                        label = { Text(stringResource(R.string.backup_password_confirm_label)) },
                        singleLine = true,
                        visualTransformation = transformation,
                        modifier = Modifier.fillMaxWidth()
                    )
                    dialogError?.let { error ->
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    // Non-blocking hint for short passwords — still allowed to proceed.
                    if (password.length in 1..7) {
                        Text(
                            text = stringResource(R.string.backup_password_hint_short),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when {
                            password.isBlank() || confirmPassword.isBlank() ->
                                // Strings resolved in callback; recomposition-sensitivity not applicable.
                                dialogError = @Suppress("LocalContextGetResourceValueCall")
                                    context.getString(R.string.backup_password_blank)
                            password != confirmPassword ->
                                dialogError = @Suppress("LocalContextGetResourceValueCall")
                                    context.getString(R.string.backup_password_mismatch)
                            else -> {
                                showExportPasswordDialog = false
                                pendingExportPassword = password
                                exportLauncher.launch(backupFileName())
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.next_button))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showExportPasswordDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // ── Import password dialog (encrypted backups) ────────────────
    if (showImportPasswordDialog) {
        var password by remember { mutableStateOf("") }
        var passwordVisible by remember { mutableStateOf(false) }
        var dialogError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = {
                showImportPasswordDialog = false
                // Cancelled — drop the staged file/password (hygiene).
                encryptedImportUri = null
                encryptedImportPassword = null
            },
            title = {
                Text(
                    text = stringResource(R.string.backup_password_import_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.backup_password_import_desc),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(stringResource(R.string.backup_password_label)) },
                        singleLine = true,
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = null
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    dialogError?.let { error ->
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (password.isBlank()) {
                            // Blank check — same inline-error style as the export dialog.
                            // Strings resolved in callback; recomposition-sensitivity not applicable.
                            dialogError = @Suppress("LocalContextGetResourceValueCall")
                                context.getString(R.string.backup_password_blank)
                            return@Button
                        }
                        val targetUri = encryptedImportUri ?: return@Button
                        dialogError = null
                        showImportPasswordDialog = false
                        val entered = password
                        isImporting = true
                        // Strings resolved in callback; recomposition-sensitivity not applicable.
                        @Suppress("LocalContextGetResourceValueCall")
                        scope.launch {
                            // Decrypt for preview only — performImport re-decrypts via
                            // BackupManager (see the comment there).
                            val bytes = withContext(Dispatchers.IO) {
                                try {
                                    context.contentResolver.openInputStream(targetUri)?.use { it.readBytes() }
                                } catch (e: Exception) {
                                    null
                                }
                            }
                            if (bytes == null) {
                                isImporting = false
                                importFailedMessage = context.getString(R.string.backup_cannot_read)
                                return@launch
                            }
                            val backup = try {
                                val json = BackupCrypto.decrypt(bytes, entered)
                                BackupManager.loadAndValidate(json, context)
                            } catch (e: BackupCrypto.BackupCryptoException) {
                                // Wrong password / malformed envelope: localized error; the Uri
                                // stays staged so the error dialog can offer a retry, and the
                                // password is never stored in state (hygiene).
                                isImporting = false
                                importFailedMessage = when (e.reason) {
                                    BackupCrypto.FailureReason.WRONG_PASSWORD_OR_CORRUPT ->
                                        context.getString(R.string.backup_error_wrong_password)
                                    BackupCrypto.FailureReason.INVALID_ENVELOPE ->
                                        context.getString(R.string.backup_error_invalid_encvelope)
                                }
                                return@launch
                            } catch (e: BackupFormatException) {
                                isImporting = false
                                invalidBackupMessage = e.message ?: context.getString(R.string.backup_invalid_message)
                                return@launch
                            }
                            isImporting = false
                            // Only stage the password once decryption+validation succeeded —
                            // performImport needs it to re-decrypt via BackupManager.
                            encryptedImportPassword = entered
                            importUri = targetUri
                            importPreview = backup
                        }
                    }
                ) {
                    Text(stringResource(R.string.backup_ok))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = {
                    showImportPasswordDialog = false
                    encryptedImportUri = null
                    encryptedImportPassword = null
                }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // ── Import preview dialog ──────────────────────────────────────
    importPreview?.let { backup ->
        AlertDialog(
            onDismissRequest = {
                importPreview = null
                // Drop any staged encrypted-import state (password hygiene).
                encryptedImportUri = null
                encryptedImportPassword = null
            },
            title = {
                Text(
                    text = stringResource(R.string.backup_import_preview_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(
                            R.string.backup_counts_line,
                            backup.subscriptions.size
                        ),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = stringResource(R.string.backup_app_version_line, backup.appVersion),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (backup.createdAt > 0) {
                        Text(
                            text = stringResource(R.string.backup_created_at_line, formatTimestamp(backup.createdAt)),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.backup_prefs_line,
                            backup.preferences.theme,
                            backup.preferences.language,
                            backup.preferences.currency,
                            "${backup.preferences.sort.key} ${backup.preferences.sort.direction}"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (backup.warnings.isNotEmpty()) {
                        backup.warnings.take(3).forEach { warning ->
                            Text(
                                text = "• $warning",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { showMergeConfirm = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.backup_import_merge_button))
                    }
                }
            },
            confirmButton = {
                OutlinedButton(
                    onClick = {
                        showReplaceConfirm = true
                    }
                ) {
                    Text(
                        text = stringResource(R.string.backup_import_replace_button),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                OutlinedButton(onClick = {
                    importPreview = null
                    importUri = null
                    encryptedImportUri = null
                    encryptedImportPassword = null
                }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // ── Replace confirmation dialog ────────────────────────────────
    if (showReplaceConfirm && importPreview != null) {
        AlertDialog(
            onDismissRequest = { showReplaceConfirm = false },
            title = {
                Text(
                    text = stringResource(R.string.backup_import_confirm_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = stringResource(
                        R.string.backup_import_confirm_message,
                        currentSubs.size
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showReplaceConfirm = false
                        scope.launch { performImport(ImportMode.Replace) }
                    },
                    enabled = true,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.backup_import_delete_warning))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showReplaceConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // ── Merge confirmation dialog ──────────────────────────────────
    if (showMergeConfirm && importPreview != null) {
        AlertDialog(
            onDismissRequest = { showMergeConfirm = false },
            title = {
                Text(
                    text = stringResource(R.string.backup_merge_confirm_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.backup_merge_confirm_message),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showMergeConfirm = false
                        scope.launch { performImport(ImportMode.Merge) }
                    }
                ) {
                    Text(stringResource(R.string.backup_import_merge_button))
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showMergeConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // ── Invalid backup error dialog ────────────────────────────────
    invalidBackupMessage?.let { message ->
        AlertDialog(
            onDismissRequest = {
                invalidBackupMessage = null
                // Hygiene: drop any staged encrypted-import state — this dialog has no
                // retry affordance, so a lingering Uri/password would never be used.
                importUri = null
                importPreview = null
                encryptedImportUri = null
                encryptedImportPassword = null
            },
            title = {
                Text(
                    text = stringResource(R.string.backup_invalid_message),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = stringResource(R.string.backup_import_error_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    invalidBackupMessage = null
                    // Same hygiene as onDismissRequest: this dialog has no retry
                    // affordance, so drop any staged encrypted-import state.
                    importUri = null
                    importPreview = null
                    encryptedImportUri = null
                    encryptedImportPassword = null
                }) {
                    Text(stringResource(R.string.backup_ok))
                }
            }
        )
    }

    // ── Import error dialog ────────────────────────────────────────
    importFailedMessage?.let { message ->
        AlertDialog(
            onDismissRequest = {
                importFailedMessage = null
                importFailedWarnings = emptyList()
                // Scrim/back dismissal (the OK button intentionally keeps the Uri staged
                // for a password retry): drop any staged encrypted-import state instead.
                importUri = null
                importPreview = null
                encryptedImportUri = null
                encryptedImportPassword = null
            },
            title = {
                Text(
                    text = stringResource(R.string.backup_import_error_title),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            // Encrypted-backup errors keep the Uri staged so the user can retry
            // with a different password (see confirmButton below).
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = stringResource(R.string.backup_import_error_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (importFailedWarnings.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.backup_import_skipped_summary, importFailedWarnings.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        importFailedWarnings.take(3).forEach { warning ->
                            Text(
                                text = "• $warning",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    importFailedMessage = null
                    importFailedWarnings = emptyList()
                    if (encryptedImportUri != null) {
                        // Encrypted backup: offer a retry with a different password
                        // instead of only dismissing.
                        showImportPasswordDialog = true
                    }
                }) {
                    Text(stringResource(R.string.backup_ok))
                }
            }
        )
    }
}
