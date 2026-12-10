package com.substrack.data

import android.content.Context
import android.net.Uri
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.google.gson.JsonSyntaxException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.security.MessageDigest

// ══════════════════════════════════════════════════════════════════
// Exceptions
// ══════════════════════════════════════════════════════════════════

/**
 * Thrown when a backup file is unreadable or fails validation.
 * [message] is human-readable and safe to surface to the user.
 */
class BackupFormatException(message: String) : Exception(message)

// ══════════════════════════════════════════════════════════════════
// Result types
// ══════════════════════════════════════════════════════════════════

data class ExportResult(
    val success: Boolean,
    val subscriptionsExported: Int = 0,
    val historyExported: Int = 0,
    val error: String? = null,
    val warnings: List<String> = emptyList()
)

data class ImportResult(
    val success: Boolean,
    val mode: ImportMode? = null,
    val subscriptionsImported: Int = 0,
    val historyImported: Int = 0,
    val error: String? = null,
    val warnings: List<String> = emptyList()
)

/** How the import should treat existing rows. */
sealed class ImportMode {
    /** Delete all subscriptions + history, then insert the backup. */
    object Replace : ImportMode()

    /** Insert only; same-id rows are skipped (never overwritten). */
    object Merge : ImportMode()
}

// ══════════════════════════════════════════════════════════════════
// DTOs (wire format)
// ══════════════════════════════════════════════════════════════════

data class BackupCounts(
    val sub: Int = 0,
    val history: Int = 0
)

data class BackupSort(
    val key: String = "EXPIRY_DATE",
    val direction: String = "ASCENDING"
)

data class BackupPreferences(
    val theme: String = "SYSTEM",
    val language: String = "system",
    val currency: String = "CZK",
    val sort: BackupSort = BackupSort()
)

data class SubscriptionBackupDto(
    val id: Long = 0,
    val name: String = "",
    val paymentAmount: Double = 0.0,
    // Lifecycle state (ACTIVE/SUSPENDED/TERMINATED). Preferred field in new backups.
    val status: String? = null,
    // Legacy boolean state from old backups (pre-status). Kept for backward
    // compatibility: false -> TERMINATED, true -> ACTIVE. Ignored when [status] is present.
    val isActive: Boolean? = null,
    val startDate: Long = 0,
    val paymentFrequency: String = "MONTHLY",
    val contractDurationType: String = "MONTHS",
    val contractDurationValue: Int = 1,
    val contractEndDate: Long? = null,
    val icon: String = "",
    val currency: String = "CZK",
    val dismissedUntil: Long? = null,
    val lastNotifiedDate: Long? = null,
    val remindersEnabled: Boolean = true,
    val reminderType: String = "TWO_WEEKS",
    val customReminderDays: Int? = null
)

data class NotificationHistoryBackupDto(
    val id: Long = 0,
    val subscriptionId: Long = 0,
    val phase: String = "FINAL",
    val sentAt: Long = 0,
    val acknowledged: Boolean = false,
    val userAction: String? = null,
    val snoozeUntil: Long? = null,
    val actionDetails: String? = null,
    val dismissDuration: Int? = null,
    val channelId: String? = null
)

data class BackupFile(
    val schemaVersion: Int = 1,
    val app: String = "substrack",
    val appVersion: String = "",
    val createdAt: Long = 0,
    val counts: BackupCounts = BackupCounts(),
    val checksum: String = "",
    val preferences: BackupPreferences = BackupPreferences(),
    val subscriptions: List<SubscriptionBackupDto> = emptyList(),
    val notificationHistory: List<NotificationHistoryBackupDto> = emptyList(),
    val warnings: List<String> = emptyList()
)

// ══════════════════════════════════════════════════════════════════
// Backup manager
// ══════════════════════════════════════════════════════════════════

/**
 * Creates and restores full-app backups (subscriptions, notification history,
 * and user preferences snapshot) as a single JSON document.
 *
 * The on-disk format is versioned ([BackupFile.schemaVersion]) and carries a
 * SHA-256 checksum of the canonical body (everything except the `checksum`
 * field itself). Validation never throws on unknown enum values — those are
 * surfaced as warnings and the offending entry is skipped or null-ed out.
 */
object BackupManager {

    // ── Versioning ─────────────────────────────────────────────────
    const val CURRENT_SCHEMA_VERSION = 1
    private const val APP_ID = "substrack"

    private val gson: Gson = GsonBuilder().serializeNulls().create()

    // ── Public API ─────────────────────────────────────────────────

    /**
     * Parses and validates a backup file.
     *
     * Hard failures (throws [BackupFormatException]):
     *  - JSON cannot be parsed
     *  - `app` is not "substrack"
     *  - `schemaVersion` is out of range (1..CURRENT_SCHEMA_VERSION)
     *  - checksum present but does not match the recomputed SHA-256
     *
     * Soft failures (warnings recorded on the returned file):
     *  - checksum absent
     *  - unknown enum value in an entry (entry skipped for required enums,
     *    null-ed for optional enums)
     *  - missing optional fields (defaulted by Gson)
     */
    fun loadAndValidate(json: String): BackupFile {
        val parsed: BackupFile = try {
            val tree = gson.fromJson(json, BackupFile::class.java)
            if (tree == null) throw BackupFormatException("JSON is empty or not a SubsTrack backup")
            tree
        } catch (e: BackupFormatException) {
            throw e
        } catch (e: Exception) {
            throw BackupFormatException("JSON is not parseable as a backup (${e.message})")
        }

        // Hard checks (read from the raw JsonObject to avoid NPE on null fields)
        val raw = gson.fromJson(json, JsonObject::class.java)
            ?: throw BackupFormatException("JSON is empty or not a SubsTrack backup")
        val app = raw.get("app")?.asString ?: throw BackupFormatException("missing required field: app")
        if (app != APP_ID) {
            throw BackupFormatException("not a SubsTrack backup (app = \"$app\")")
        }
        val schemaVersion = raw.get("schemaVersion")?.asInt
            ?: throw BackupFormatException("missing required field: schemaVersion")
        if (schemaVersion < 1 || schemaVersion > CURRENT_SCHEMA_VERSION) {
            throw BackupFormatException(
                "unsupported schema version $schemaVersion (max $CURRENT_SCHEMA_VERSION)"
            )
        }

        // Checksum verification (only if present)
        val warnings = mutableListOf<String>()
        val providedChecksum = raw.get("checksum")?.asString
        if (providedChecksum != null && providedChecksum.isNotBlank()) {
            val expected = sha256Hex(canonicalBodyJson(raw))
            if (!providedChecksum.equals(expected, ignoreCase = true)) {
                throw BackupFormatException("checksum mismatch (the file may be corrupted)")
            }
        } else {
            warnings.add("checksum missing — verification skipped")
        }

        // Graceful enum handling
        val subscriptions = mutableListOf<SubscriptionBackupDto>()
        for (dto in parsed.subscriptions ?: emptyList()) {
            val sanitized = sanitizeSubscription(dto, warnings)
            if (sanitized != null) subscriptions.add(sanitized)
        }
        val history = mutableListOf<NotificationHistoryBackupDto>()
        for (dto in parsed.notificationHistory ?: emptyList()) {
            val sanitized = sanitizeHistory(dto, warnings)
            if (sanitized != null) history.add(sanitized)
        }

        return parsed.copy(
            subscriptions = subscriptions,
            notificationHistory = history,
            warnings = warnings
        )
    }

    /**
     * Writes a full backup (subscriptions + history + preferences snapshot)
     * to [outputUri]. IO-safe. Never throws — returns [ExportResult].
     */
    suspend fun exportBackup(context: Context, outputUri: Uri): ExportResult = withContext(Dispatchers.IO) {
        try {
            val db = SubscriptionDatabase.getDatabase(context)
            val subs = db.subscriptionDao().getAllSubscriptions().first()
            val history = db.notificationHistoryDao().getAllHistory()
            val preferences = readPreferences(context)
            val appVersion = readAppVersion(context)

            var backup = BackupFile(
                schemaVersion = CURRENT_SCHEMA_VERSION,
                app = APP_ID,
                appVersion = appVersion,
                createdAt = System.currentTimeMillis(),
                counts = BackupCounts(sub = subs.size, history = history.size),
                checksum = "",
                preferences = preferences,
                subscriptions = subs.map { it.toBackupDto() },
                notificationHistory = history.map { it.toBackupDto() },
                warnings = emptyList()
            )

            val tree = gson.toJsonTree(backup.copy(checksum = "")) as JsonObject
            tree.remove("warnings")
            tree.remove("checksum")
            val checksum = sha256Hex(canonicalize(tree))
            backup = backup.copy(checksum = checksum)

            val finalTree = gson.toJsonTree(backup) as JsonObject
            finalTree.remove("warnings")
            val json = gson.toJson(finalTree)
            writeTextToUri(context, outputUri, json)

            ExportResult(
                success = true,
                subscriptionsExported = subs.size,
                historyExported = history.size
            )
        } catch (e: Exception) {
            ExportResult(success = false, error = e.message ?: "export failed")
        }
    }

    /**
     * Restores [inputUri] into the database.
     *
     * [Mode] Replace — delete all rows, insert the backup, all atomically. A
     *   failure rolls the transaction back — no partial data.
     * [Mode] Merge — insert only subscriptions that do NOT already exist locally
     *   (same-id rows are skipped, never overwritten); history rows referencing
     *   unknown subscriptions are skipped.
     *
     * Ids are preserved in both modes so notification_history FK references stay valid.
     * Per-entry skip-with-warning happens strictly as pre-flight validation, before
     * entering the transaction — the transaction itself never skips.
     * Never throws — returns [ImportResult].
     */
    suspend fun importBackup(context: Context, inputUri: Uri, mode: ImportMode): ImportResult =
        withContext(Dispatchers.IO) {
            val raw: String = try {
                readTextFromUri(context, inputUri)
            } catch (e: Exception) {
                return@withContext ImportResult(
                    success = false,
                    mode = mode,
                    error = "Could not read file: ${e.message}"
                )
            }

            val backup = try {
                loadAndValidate(raw)
            } catch (e: BackupFormatException) {
                return@withContext ImportResult(
                    success = false,
                    mode = mode,
                    error = e.message ?: "backup validation failed"
                )
            }

            val warnings = mutableListOf<String>()
            val db = SubscriptionDatabase.getDatabase(context)
            val subDao = db.subscriptionDao()

            // ── Pre-flight validation: filter + warn BEFORE any transaction ──
            val seenSubIds = mutableSetOf<Long>()
            val subsToInsert = mutableListOf<Subscription>()
            for (dto in backup.subscriptions) {
                if (!seenSubIds.add(dto.id)) {
                    warnings.add("Subscription \"${dto.name}\" (id ${dto.id}) skipped: duplicate id in backup file")
                    continue
                }
                val entity = try {
                    dto.toEntity()
                } catch (e: Exception) {
                    warnings.add("Subscription \"${dto.name}\" (id ${dto.id}) skipped: ${e.message}")
                    continue
                }
                subsToInsert.add(entity)
            }

            if (mode is ImportMode.Replace) {
                val allowedIds = subsToInsert.mapTo(mutableSetOf()) { it.id }
                val historyToInsert = filterHistoryEntries(backup.notificationHistory, allowedIds, warnings)
                return@withContext try {
                    val counts = subDao.replaceAllAndImport(subsToInsert, historyToInsert)
                    ImportResult(
                        success = true,
                        mode = mode,
                        subscriptionsImported = counts.subscriptions,
                        historyImported = counts.history,
                        warnings = backup.warnings + warnings
                    )
                } catch (e: Exception) {
                    ImportResult(
                        success = false,
                        mode = mode,
                        error = friendlyImportError(e),
                        warnings = backup.warnings + warnings
                    )
                }
            }

            // ── Merge mode: never INSERT OR REPLACE a local subscription ──
            val existingIds = try {
                subDao.getAllSubscriptions().first().mapTo(mutableSetOf()) { it.id }
            } catch (e: Exception) {
                warnings.add("Could not read existing subscriptions: ${e.message}")
                mutableSetOf()
            }
            val mergeSubs = mutableListOf<Subscription>()
            for (sub in subsToInsert) {
                if (existingIds.contains(sub.id)) {
                    warnings.add("Subscription \"${sub.name}\" (id ${sub.id}) already exists, skipped")
                } else {
                    mergeSubs.add(sub)
                }
            }
            val allowedMergeIds = existingIds + mergeSubs.mapTo(mutableSetOf()) { it.id }
            val existingHistoryIds = try {
                db.notificationHistoryDao().getAllHistoryIds().toSet()
            } catch (e: Exception) {
                warnings.add("Could not read existing history ids: ${e.message}")
                emptySet()
            }
            val mergeHistory = filterHistoryEntries(backup.notificationHistory, allowedMergeIds, warnings)
                .filter { h ->
                    if (h.id in existingHistoryIds) {
                        warnings.add("History entry (id ${h.id}) already exists, skipped")
                        false
                    } else {
                        true
                    }
                }
            try {
                val counts = subDao.mergeAllImports(mergeSubs, mergeHistory)
                ImportResult(
                    success = true,
                    mode = mode,
                    subscriptionsImported = counts.subscriptions,
                    historyImported = counts.history,
                    warnings = backup.warnings + warnings
                )
            } catch (e: Exception) {
                ImportResult(
                    success = false,
                    mode = mode,
                    error = friendlyImportError(e),
                    warnings = backup.warnings + warnings
                )
            }
        }

    /** Map raw storage errors to a short, user-readable message. */
    private fun friendlyImportError(e: Exception): String {
        val raw = e.message ?: "import failed"
        return when {
            raw.contains("UNIQUE constraint failed") ->
                "Some imported rows conflict with existing data (id already exists)"
            raw.contains("FOREIGN KEY constraint failed") ->
                "Some imported rows reference data that is not present"
            else -> raw
        }
    }

    /**
     * Pre-flight history filter: keeps only rows referencing [allowedSubscriptionIds],
     * dedupes by id, and converts each entry to an entity. Any problems become warnings.
     */
    private fun filterHistoryEntries(
        history: List<NotificationHistoryBackupDto>,
        allowedSubscriptionIds: Set<Long>,
        warnings: MutableList<String>
    ): List<NotificationHistory> {
        val seenIds = mutableSetOf<Long>()
        val result = mutableListOf<NotificationHistory>()
        for (dto in history) {
            if (dto.subscriptionId !in allowedSubscriptionIds) {
                warnings.add("History entry (id ${dto.id}) skipped: references unknown subscription ${dto.subscriptionId}")
                continue
            }
            if (!seenIds.add(dto.id)) {
                warnings.add("History entry (id ${dto.id}) skipped: duplicate id in backup file")
                continue
            }
            val entity = try {
                dto.toEntity()
            } catch (e: Exception) {
                warnings.add("History entry (id ${dto.id}) skipped: ${e.message}")
                continue
            }
            result.add(entity)
        }
        return result
    }

    // ── Mapping helpers ────────────────────────────────────────────

    private fun Subscription.toBackupDto() = SubscriptionBackupDto(
        id = id,
        name = name,
        paymentAmount = paymentAmount,
        status = status.name,
        // Legacy mirror for old app versions reading new backups (SUSPENDED maps to false,
        // matching the old "not active" semantics).
        isActive = status == SubscriptionStatus.ACTIVE,
        startDate = startDate,
        paymentFrequency = paymentFrequency.name,
        contractDurationType = contractDurationType.name,
        contractDurationValue = contractDurationValue,
        contractEndDate = contractEndDate,
        icon = icon,
        currency = currency,
        dismissedUntil = dismissedUntil,
        lastNotifiedDate = lastNotifiedDate,
        remindersEnabled = remindersEnabled,
        reminderType = reminderType.name,
        customReminderDays = customReminderDays
    )

    private fun NotificationHistory.toBackupDto() = NotificationHistoryBackupDto(
        id = id,
        subscriptionId = subscriptionId,
        phase = phase.name,
        sentAt = sentAt,
        acknowledged = acknowledged,
        userAction = userAction?.name,
        snoozeUntil = snoozeUntil,
        actionDetails = actionDetails,
        dismissDuration = dismissDuration,
        channelId = channelId
    )

    /**
     * Resolves the lifecycle state from a backup DTO.
     * Prefers the new `status` field (validated by [sanitize]); falls back to the
     * legacy `isActive` boolean: false -> TERMINATED, true/missing -> ACTIVE.
     */
    private fun SubscriptionBackupDto.resolveStatus(): SubscriptionStatus {
        status?.let { return SubscriptionStatus.valueOf(it) }
        return if (isActive == false) SubscriptionStatus.TERMINATED else SubscriptionStatus.ACTIVE
    }

    /** Map a validated backup DTO to an entity. Throws on unparseable enums. */
    private fun SubscriptionBackupDto.toEntity() = Subscription(
        id = id,
        name = name,
        paymentAmount = paymentAmount,
        status = resolveStatus(),
        startDate = startDate,
        paymentFrequency = PaymentFrequency.valueOf(paymentFrequency),
        contractDurationType = ContractDurationType.valueOf(contractDurationType),
        contractDurationValue = contractDurationValue,
        contractEndDate = contractEndDate,
        icon = icon,
        currency = currency,
        dismissedUntil = dismissedUntil,
        lastNotifiedDate = lastNotifiedDate,
        remindersEnabled = remindersEnabled,
        reminderType = ReminderType.valueOf(reminderType),
        customReminderDays = customReminderDays
    )

    /** Map a validated backup DTO to an entity. Throws on unparseable enums. */
    private fun NotificationHistoryBackupDto.toEntity() = NotificationHistory(
        id = id,
        subscriptionId = subscriptionId,
        phase = ReminderPhase.valueOf(phase),
        sentAt = sentAt,
        acknowledged = acknowledged,
        userAction = userAction?.let { NotificationAction.valueOf(it) },
        snoozeUntil = snoozeUntil,
        actionDetails = actionDetails,
        dismissDuration = dismissDuration,
        channelId = channelId
    )

    /** Parses a DTO to an entity, or null (with a warning) when enums are unknown. */
    private fun SubscriptionBackupDto.sanitize(warnings: MutableList<String>): SubscriptionBackupDto? {
        if (!enumNameExists(paymentFrequency, PaymentFrequency.entries)) {
            warnings.add("Subscription \"$name\" (id $id) skipped: unknown paymentFrequency '$paymentFrequency'")
            return null
        }
        if (!enumNameExists(contractDurationType, ContractDurationType.entries)) {
            warnings.add("Subscription \"$name\" (id $id) skipped: unknown contractDurationType '$contractDurationType'")
            return null
        }
        if (!enumNameExists(reminderType, ReminderType.entries)) {
            warnings.add("Subscription \"$name\" (id $id) skipped: unknown reminderType '$reminderType'")
            return null
        }
        if (status != null && !enumNameExists(status, SubscriptionStatus.entries)) {
            warnings.add("Subscription \"$name\" (id $id): unknown status '$status' — falling back to legacy isActive/default")
            return copy(status = null)
        }
        return this
    }

    private fun NotificationHistoryBackupDto.sanitize(warnings: MutableList<String>): NotificationHistoryBackupDto? {
        if (!enumNameExists(phase, ReminderPhase.entries)) {
            warnings.add("History entry (id $id) skipped: unknown phase '$phase'")
            return null
        }
        if (userAction != null && !enumNameExists(userAction, NotificationAction.entries)) {
            warnings.add("History entry (id $id): unknown userAction '$userAction' — treated as null")
            return copy(userAction = null)
        }
        return this
    }

    /** Sanitize with Kotlin-friendlier null-tolerant access. */
    private fun sanitizeSubscription(dto: SubscriptionBackupDto, warnings: MutableList<String>): SubscriptionBackupDto? {
        val safe = dto.copy(
            name = dto.name ?: "",
            icon = dto.icon ?: "",
            currency = dto.currency ?: "CZK",
            paymentFrequency = dto.paymentFrequency ?: "MONTHLY",
            contractDurationType = dto.contractDurationType ?: "MONTHS",
            reminderType = dto.reminderType ?: "TWO_WEEKS"
        )
        return safe.sanitize(warnings)
    }

    private fun sanitizeHistory(dto: NotificationHistoryBackupDto, warnings: MutableList<String>): NotificationHistoryBackupDto? {
        val safe = dto.copy(phase = dto.phase ?: "FINAL")
        return safe.sanitize(warnings)
    }

    private inline fun <reified T : Enum<T>> enumNameExists(value: String, entries: List<T>): Boolean =
        entries.any { it.name == value }

    // ── Preferences snapshot ───────────────────────────────────────

    private suspend fun readPreferences(context: Context): BackupPreferences {
        val theme = try {
            ThemePreference.getThemeSettingFlow(context).first().name
        } catch (e: Exception) {
            "SYSTEM"
        }
        val language = try {
            AppLanguage.storedValue(LanguagePreference.getLanguageFlow(context).first())
        } catch (e: Exception) {
            "system"
        }
        val currency = try {
            CurrencyPreference.getLastCurrency(context)
        } catch (e: Exception) {
            "CZK"
        }
        // NOTE: the app does not persist the sort option in SharedPreferences
        // today (it lives in-memory in SubscriptionViewModel), so the backup
        // captures the historical default. The UI layer owns restoring it.
        val sort = BackupSort(key = "EXPIRY_DATE", direction = "ASCENDING")
        return BackupPreferences(
            theme = theme,
            language = language,
            currency = currency,
            sort = sort
        )
    }

    private fun readAppVersion(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
    } catch (e: Exception) {
        "unknown"
    }

    // ── Checksum ───────────────────────────────────────────────────

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /**
     * Deterministic canonical form: object keys sorted recursively, arrays in
     * order, numbers/booleans/strings per Gson. Used for checksum verification.
     */
    private fun canonicalize(element: JsonElement): String = when (element) {
        is JsonObject -> {
            val sortedKeys = element.keySet().sorted()
            sortedKeys.joinToString(prefix = "{", postfix = "}", separator = ",") { k ->
                "${gson.toJson(k)}:${canonicalize(element[k])}"
            }
        }
        is JsonArray -> element.joinToString(prefix = "[", postfix = "]") { canonicalize(it) }
        else -> gson.toJson(element)
    }

    /**
     * SHA-256 hex of the canonical body: everything except the `checksum`
     * field (and the ephemeral `warnings` field).
     */
    private fun canonicalBodyJson(raw: JsonObject): String {
        val tree = JsonObject()
        for ((k, v) in raw.entrySet()) {
            if (k == "checksum" || k == "warnings") continue
            tree.add(k, v)
        }
        return canonicalize(tree)
    }

    // ── URI helpers ────────────────────────────────────────────────

    private fun writeTextToUri(context: Context, uri: Uri, text: String) {
        context.contentResolver.openOutputStream(uri)?.use {
            it.write(text.toByteArray(Charsets.UTF_8))
        } ?: throw BackupFormatException("could not write backup to $uri")
    }

    private fun readTextFromUri(context: Context, uri: Uri): String {
        context.contentResolver.openInputStream(uri)?.use {
            return it.readBytes().toString(Charsets.UTF_8)
        } ?: throw BackupFormatException("could not read backup from $uri")
    }
}
