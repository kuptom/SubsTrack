package com.substrack.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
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
    val eventsExported: Int = 0,
    val error: String? = null,
    val warnings: List<String> = emptyList()
)

data class ImportResult(
    val success: Boolean,
    val mode: ImportMode? = null,
    val subscriptionsImported: Int = 0,
    val eventsImported: Int = 0,
    val error: String? = null,
    val warnings: List<String> = emptyList()
)

/** How the import should treat existing rows. */
sealed class ImportMode {
    /** Delete all subscriptions, then insert the backup. */
    object Replace : ImportMode()

    /** Insert only; same-id rows are skipped (never overwritten). */
    object Merge : ImportMode()
}

// ══════════════════════════════════════════════════════════════════
// DTOs (wire format)
// ══════════════════════════════════════════════════════════════════

data class BackupCounts(
    val sub: Int = 0,
    val events: Int = 0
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
    // Legacy reminder fields — kept for forward compatibility with old app
    // versions; they no longer drive reminder behavior (reminderDaysBefore is
    // the single source of truth).
    val reminderType: String = "TWO_WEEKS",
    val customReminderDays: Int? = null,
    /**
     * Single source of truth for the reminder lead time (single-trigger model).
     * Old backups without this field default to 14 via Gson.
     */
    val reminderDaysBefore: Int = 14,
    /** Hour of day (0–23) at which the reminder fires. Old backups default to 12. */
    val reminderTimeHour: Int = 12,
    /**
     * Periodic reminder interval in months for INDEFINITE contracts (3, 6, 12).
     * Old backups without this field import cleanly (Gson default = null → no
     * periodic reminder, legacy behavior).
     */
    val reminderIntervalMonths: Int? = null
)

/**
 * Wire-format entry for the event history. [eventType] is the
 * [SubscriptionEventType] enum name; [subscriptionId] may be null
 * (events survive subscription deletion).
 */
data class SubscriptionEventBackupDto(
    val id: Long = 0,
    val subscriptionId: Long? = null,
    val subscriptionName: String = "",
    val eventType: String = "",
    val timestamp: Long = 0,
    val details: String? = null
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
    // Old backups without this field import cleanly (Gson default = empty list).
    val events: List<SubscriptionEventBackupDto> = emptyList(),
    val warnings: List<String> = emptyList()
)

// ══════════════════════════════════════════════════════════════════
// Backup manager
// ══════════════════════════════════════════════════════════════════

/**
 * Creates and restores full-app backups (subscriptions and user preferences
 * snapshot) as a single JSON document.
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

        // Event history: skip unknown event types and duplicate ids with warnings.
        val seenEventIds = mutableSetOf<Long>()
        val events = mutableListOf<SubscriptionEventBackupDto>()
        for (dto in parsed.events ?: emptyList()) {
            if (!enumNameExists(dto.eventType, SubscriptionEventType.entries)) {
                warnings.add("Event (id ${dto.id}) skipped: unknown eventType '${dto.eventType}'")
                continue
            }
            if (!seenEventIds.add(dto.id)) {
                warnings.add("Event (id ${dto.id}) skipped: duplicate id in backup file")
                continue
            }
            events.add(dto)
        }

        return parsed.copy(
            subscriptions = subscriptions,
            events = events,
            warnings = warnings
        )
    }

    /**
     * Writes a full backup (subscriptions + preferences snapshot)
     * to [outputUri]. IO-safe. Never throws — returns [ExportResult].
     */
    suspend fun exportBackup(context: Context, outputUri: Uri): ExportResult = withContext(Dispatchers.IO) {
        try {
            val db = SubscriptionDatabase.getDatabase(context)
            val subs = db.subscriptionDao().getAllSubscriptions().first()
            val events = db.subscriptionEventDao().getAllEventsForBackup()
            val preferences = readPreferences(context)
            val appVersion = readAppVersion(context)

            var backup = BackupFile(
                schemaVersion = CURRENT_SCHEMA_VERSION,
                app = APP_ID,
                appVersion = appVersion,
                createdAt = System.currentTimeMillis(),
                counts = BackupCounts(sub = subs.size, events = events.size),
                checksum = "",
                preferences = preferences,
                subscriptions = subs.map { it.toBackupDto() },
                events = events.map { it.toBackupDto() },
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
                eventsExported = events.size
            )
        } catch (e: Exception) {
            ExportResult(success = false, error = e.message ?: "export failed")
        }
    }

    /**
     * Restores [inputUri] into the database (subscriptions + event history).
     *
     * [Mode] Replace — delete all subscription and event rows, insert the backup,
     *   all atomically in ONE transaction. A failure rolls the transaction back —
     *   no partial data.
     * [Mode] Merge — insert only rows that do NOT already exist locally
     *   (same-id rows are skipped, never overwritten).
     *
     * Ids are preserved in both modes so related subscription_events rows stay consistent.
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
            val eventDao = db.subscriptionEventDao()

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
            // Event enums were already validated in loadAndValidate; map to entities.
            val eventsToInsert = backup.events.map { it.toEntity() }

            if (mode is ImportMode.Replace) {
                return@withContext try {
                    // Single transaction for subscriptions + events: a failure
                    // rolls both back — no partial data. (Nested DAO @Transaction
                    // methods join the outer transaction.)
                    var subCounts = ImportCounts(subscriptions = 0)
                    var eventsImported = 0
                    db.withTransaction {
                        subCounts = subDao.replaceAllAndImport(subsToInsert)
                        eventsImported = eventDao.replaceAllEventsAndImport(eventsToInsert)
                    }
                    ImportResult(
                        success = true,
                        mode = mode,
                        subscriptionsImported = subCounts.subscriptions,
                        eventsImported = eventsImported,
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
            val existingEventIds = try {
                eventDao.getAllEventIds().toSet()
            } catch (e: Exception) {
                // Fail instead of proceeding with an empty set: insertEventRow is
                // INSERT OR REPLACE, so without pre-flighted ids local events
                // could be overwritten, violating the merge "never overwrite" contract.
                return@withContext ImportResult(
                    success = false,
                    mode = mode,
                    error = "Could not read existing events: ${e.message}",
                    warnings = backup.warnings + warnings
                )
            }
            val mergeEvents = mutableListOf<SubscriptionEvent>()
            for (event in eventsToInsert) {
                if (existingEventIds.contains(event.id)) {
                    warnings.add("Event (id ${event.id}) skipped: already exists")
                } else {
                    mergeEvents.add(event)
                }
            }
            try {
                // Single transaction for subscriptions + events (mirrors Replace
                // mode): a failure rolls both back — no partial data.
                var counts = ImportCounts(subscriptions = 0)
                var eventsImported = 0
                db.withTransaction {
                    counts = subDao.mergeAllImports(mergeSubs)
                    eventsImported = eventDao.mergeEventsImport(mergeEvents)
                }
                ImportResult(
                    success = true,
                    mode = mode,
                    subscriptionsImported = counts.subscriptions,
                    eventsImported = eventsImported,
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

    // ── Mapping helpers ────────────────────────────────────────────

    // internal (not private) so unit tests can verify the mapping directly.
    internal fun Subscription.toBackupDto() = SubscriptionBackupDto(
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
        // Legacy fields mirrored for old app versions reading new backups.
        reminderType = reminderType.name,
        customReminderDays = customReminderDays,
        // Single source of truth for reminder lead time (single-trigger model).
        reminderDaysBefore = reminderDaysBefore,
        reminderTimeHour = reminderTimeHour,
        // Periodic reminder interval (INDEFINITE contracts); null = legacy behavior.
        reminderIntervalMonths = reminderIntervalMonths
    )

    private fun SubscriptionEvent.toBackupDto() = SubscriptionEventBackupDto(
        id = id,
        subscriptionId = subscriptionId,
        subscriptionName = subscriptionName,
        eventType = eventType.name,
        timestamp = timestamp,
        details = details
    )

    /** Map a validated event DTO to an entity. eventType is pre-validated in loadAndValidate. */
    private fun SubscriptionEventBackupDto.toEntity() = SubscriptionEvent(
        id = id,
        subscriptionId = subscriptionId,
        subscriptionName = subscriptionName,
        eventType = SubscriptionEventType.valueOf(eventType),
        timestamp = timestamp,
        details = details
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
    // internal (not private) so unit tests can verify the mapping directly.
    internal fun SubscriptionBackupDto.toEntity() = Subscription(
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
        // Legacy fields — kept for backward compatibility only; reminderDaysBefore
        // and reminderTimeHour are the authoritative reminder settings.
        reminderType = ReminderType.valueOf(reminderType),
        customReminderDays = customReminderDays,
        reminderDaysBefore = reminderDaysBefore.coerceAtLeast(0),
        reminderTimeHour = reminderTimeHour.coerceIn(0, 23),
        // Non-positive or absent interval → null (no periodic reminders).
        reminderIntervalMonths = reminderIntervalMonths?.takeIf { it > 0 }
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
