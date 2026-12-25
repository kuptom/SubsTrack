package com.substrack.data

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
     * Minute component (0 or 30 — the analog dial snaps to 30-minute steps) of
     * the reminder time. Old backups without this field default to 0 via Gson,
     * matching the previous hour-only behavior.
     */
    val reminderTimeMinutes: Int = 0,
    /**
     * DEPRECATED — superseded by [reminderIntervalValue] + [reminderIntervalUnit].
     * Periodic reminder interval in months for INDEFINITE contracts (3, 6, 12).
     * Kept for backward compatibility with old backups/app versions; new exports
     * also write the generalized fields below.
     */
    @Deprecated("Use reminderIntervalValue + reminderIntervalUnit instead.")
    val reminderIntervalMonths: Int? = null,
    /**
     * Generalized periodic reminder interval magnitude for INDEFINITE contracts,
     * expressed in [reminderIntervalUnit] units. Old backups without this field
     * import cleanly (Gson default = null → falls back to the months alias).
     */
    val reminderIntervalValue: Int? = null,
    /** Unit of [reminderIntervalValue] (ReminderIntervalUnit enum name). */
    val reminderIntervalUnit: String = "MONTHS"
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