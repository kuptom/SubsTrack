package com.substrack.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File

/**
 * Room database for subscriptions.
 */
@Database(
    entities = [Subscription::class, SubscriptionEvent::class],
    version = 22,
    exportSchema = true
)
abstract class SubscriptionDatabase : RoomDatabase() {

    abstract fun subscriptionDao(): SubscriptionDao
    abstract fun subscriptionEventDao(): SubscriptionEventDao

    companion object {
        @Volatile
        private var INSTANCE: SubscriptionDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN start_date INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN days_before_prolongation INTEGER NOT NULL DEFAULT 5")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Table rebuild instead of `ALTER TABLE ... RENAME COLUMN cost TO
                // payment_amount`: RENAME COLUMN requires SQLite 3.25+ (Android API 24+)
                // and would crash on older devices, triggering destructive recovery
                // (data loss). The v2 schema is (id, name, cost, is_active, start_date,
                // days_before_prolongation) — reconstructed from the v11 schema minus
                // every column added by later migrations; no v1 column was dropped
                // before v11, so the derivation is exact. The original table is NOT
                // renamed (FK safety). New columns get the same defaults the original
                // ADD COLUMN ... DEFAULT used.
                db.execSQL("""
                    CREATE TABLE subscriptions_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        payment_amount REAL NOT NULL,
                        is_active INTEGER NOT NULL,
                        start_date INTEGER NOT NULL,
                        days_before_prolongation INTEGER NOT NULL,
                        payment_frequency TEXT NOT NULL,
                        contract_duration_type TEXT NOT NULL,
                        contract_duration_value INTEGER NOT NULL,
                        contract_end_date INTEGER
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO subscriptions_new (
                        id, name, payment_amount, is_active, start_date,
                        days_before_prolongation, payment_frequency, contract_duration_type,
                        contract_duration_value, contract_end_date
                    )
                    SELECT
                        id, name, cost, is_active, start_date,
                        days_before_prolongation, 'MONTHLY', 'MONTHS',
                        1, NULL
                    FROM subscriptions
                """.trimIndent())
                db.execSQL("DROP TABLE subscriptions")
                db.execSQL("ALTER TABLE subscriptions_new RENAME TO subscriptions")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN icon TEXT DEFAULT ''")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN reminder_type TEXT NOT NULL DEFAULT 'TWO_WEEKS'")
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN custom_reminder_days INTEGER")
                db.execSQL("UPDATE subscriptions SET reminder_type = 'ONE_WEEK' WHERE days_before_prolongation <= 7")
                db.execSQL("UPDATE subscriptions SET reminder_type = 'TWO_WEEKS' WHERE days_before_prolongation > 7 AND days_before_prolongation <= 14")
                db.execSQL("UPDATE subscriptions SET reminder_type = 'THIRTY_DAYS' WHERE days_before_prolongation > 14 AND days_before_prolongation <= 30")
                db.execSQL("UPDATE subscriptions SET reminder_type = 'SIXTY_DAYS' WHERE days_before_prolongation > 30 AND days_before_prolongation <= 60")
                db.execSQL("UPDATE subscriptions SET reminder_type = 'CUSTOM', custom_reminder_days = days_before_prolongation WHERE days_before_prolongation > 60")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN currency TEXT NOT NULL DEFAULT 'CZK'")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN dismissed_until INTEGER")
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN last_notified_date INTEGER")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN last_notified_phase TEXT")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE notification_history (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        subscription_id INTEGER NOT NULL,
                        phase TEXT NOT NULL,
                        sent_at INTEGER NOT NULL,
                        acknowledged INTEGER NOT NULL DEFAULT 0,
                        user_action TEXT,
                        snooze_until INTEGER,
                        action_details TEXT,
                        FOREIGN KEY (subscription_id) REFERENCES subscriptions(id) ON DELETE CASCADE
                    )
                """.trimIndent())
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN reminder_config TEXT NOT NULL DEFAULT '{}'")
                db.execSQL("ALTER TABLE notification_history ADD COLUMN dismiss_duration INTEGER")
                db.execSQL("ALTER TABLE notification_history ADD COLUMN channel_id TEXT")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions RENAME TO subscriptions_backup")
                db.execSQL("""
                    CREATE TABLE subscriptions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL DEFAULT '',
                        payment_amount REAL NOT NULL DEFAULT 0.0,
                        is_active INTEGER NOT NULL DEFAULT 1,
                        start_date INTEGER NOT NULL DEFAULT 0,
                        payment_frequency TEXT NOT NULL DEFAULT 'MONTHLY',
                        contract_duration_type TEXT NOT NULL DEFAULT 'MONTHS',
                        contract_duration_value INTEGER NOT NULL DEFAULT 1,
                        contract_end_date INTEGER,
                        icon TEXT NOT NULL DEFAULT '',
                        currency TEXT NOT NULL DEFAULT 'CZK',
                        dismissed_until INTEGER,
                        last_notified_date INTEGER,
                        last_notified_phase TEXT,
                        reminder_config TEXT NOT NULL DEFAULT '{}'
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO subscriptions (
                        id, name, payment_amount, is_active, start_date,
                        payment_frequency, contract_duration_type, contract_duration_value,
                        contract_end_date, icon, currency,
                        dismissed_until, last_notified_date, last_notified_phase,
                        reminder_config
                    )
                    SELECT
                        id, name, payment_amount, is_active, start_date,
                        payment_frequency, contract_duration_type, contract_duration_value,
                        contract_end_date, icon, currency,
                        dismissed_until, last_notified_date, last_notified_phase,
                        reminder_config
                    FROM subscriptions_backup
                """.trimIndent())
                db.execSQL("DROP TABLE subscriptions_backup")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Table rebuild instead of ADD COLUMN preset + DROP COLUMN reminder_config:
                // DROP COLUMN requires SQLite 3.35+ (Android API 34+) and would crash on
                // older devices (destructive recovery = data loss). The v11 schema is the
                // exact one created by MIGRATION_10_11. The preset value is derived from
                // reminder_config exactly as the original UPDATE did. The original table is
                // NOT renamed (notification_history has an FK to `subscriptions` by name).
                db.execSQL("""
                    CREATE TABLE subscriptions_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL DEFAULT '',
                        payment_amount REAL NOT NULL DEFAULT 0.0,
                        is_active INTEGER NOT NULL DEFAULT 1,
                        start_date INTEGER NOT NULL DEFAULT 0,
                        payment_frequency TEXT NOT NULL DEFAULT 'MONTHLY',
                        contract_duration_type TEXT NOT NULL DEFAULT 'MONTHS',
                        contract_duration_value INTEGER NOT NULL DEFAULT 1,
                        contract_end_date INTEGER,
                        icon TEXT NOT NULL DEFAULT '',
                        currency TEXT NOT NULL DEFAULT 'CZK',
                        dismissed_until INTEGER,
                        last_notified_date INTEGER,
                        last_notified_phase TEXT,
                        preset TEXT NOT NULL DEFAULT 'STANDARD'
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO subscriptions_new (
                        id, name, payment_amount, is_active, start_date,
                        payment_frequency, contract_duration_type, contract_duration_value,
                        contract_end_date, icon, currency,
                        dismissed_until, last_notified_date, last_notified_phase, preset
                    )
                    SELECT
                        id, name, payment_amount, is_active, start_date,
                        payment_frequency, contract_duration_type, contract_duration_value,
                        contract_end_date, icon, currency,
                        dismissed_until, last_notified_date, last_notified_phase,
                        CASE
                            WHEN reminder_config LIKE '%MINIMAL%' THEN 'MINIMAL'
                            WHEN reminder_config LIKE '%EXTENDED%' THEN 'EXTENDED'
                            ELSE 'STANDARD'
                        END
                    FROM subscriptions
                """.trimIndent())
                db.execSQL("DROP TABLE subscriptions")
                db.execSQL("ALTER TABLE subscriptions_new RENAME TO subscriptions")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Table rebuild instead of ADD COLUMN reminders_enabled + DROP COLUMN
                // preset/last_notified_phase: DROP COLUMN requires SQLite 3.35+ (Android
                // API 34+) and would crash on older devices (destructive recovery = data
                // loss). The v12 schema is the one produced by MIGRATION_11_12. The
                // original table is NOT renamed (notification_history FK safety).
                // reminders_enabled defaults to 1, matching the original ADD COLUMN.
                db.execSQL("""
                    CREATE TABLE subscriptions_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL DEFAULT '',
                        payment_amount REAL NOT NULL DEFAULT 0.0,
                        is_active INTEGER NOT NULL DEFAULT 1,
                        start_date INTEGER NOT NULL DEFAULT 0,
                        payment_frequency TEXT NOT NULL DEFAULT 'MONTHLY',
                        contract_duration_type TEXT NOT NULL DEFAULT 'MONTHS',
                        contract_duration_value INTEGER NOT NULL DEFAULT 1,
                        contract_end_date INTEGER,
                        icon TEXT NOT NULL DEFAULT '',
                        currency TEXT NOT NULL DEFAULT 'CZK',
                        dismissed_until INTEGER,
                        last_notified_date INTEGER,
                        reminders_enabled INTEGER NOT NULL DEFAULT 1
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO subscriptions_new (
                        id, name, payment_amount, is_active, start_date,
                        payment_frequency, contract_duration_type, contract_duration_value,
                        contract_end_date, icon, currency,
                        dismissed_until, last_notified_date, reminders_enabled
                    )
                    SELECT
                        id, name, payment_amount, is_active, start_date,
                        payment_frequency, contract_duration_type, contract_duration_value,
                        contract_end_date, icon, currency,
                        dismissed_until, last_notified_date, 1
                    FROM subscriptions
                """.trimIndent())
                db.execSQL("DROP TABLE subscriptions")
                db.execSQL("ALTER TABLE subscriptions_new RENAME TO subscriptions")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN reminder_type TEXT NOT NULL DEFAULT 'TWO_WEEKS'")
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN custom_reminder_days INTEGER")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS notification_history")
                db.execSQL("""
                    CREATE TABLE notification_history (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        subscription_id INTEGER NOT NULL,
                        phase TEXT NOT NULL,
                        sent_at INTEGER NOT NULL,
                        acknowledged INTEGER NOT NULL DEFAULT 0,
                        user_action TEXT,
                        snooze_until INTEGER,
                        action_details TEXT,
                        dismiss_duration INTEGER,
                        channel_id TEXT,
                        FOREIGN KEY (subscription_id) REFERENCES subscriptions(id) ON DELETE CASCADE
                    )
                """.trimIndent())
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Replace the boolean is_active column with the three-state status column.
                // Data-preserving: is_active=0 rows become TERMINATED, is_active=1 rows
                // become ACTIVE.
                //
                // Implemented as a table rebuild (MIGRATION_10_11 pattern) rather than
                // ALTER TABLE ... ADD/DROP COLUMN: DROP COLUMN requires SQLite 3.35+
                // (Android API 34+), which would crash migrations on older devices and
                // trigger the destructive-recovery path (data loss). The original table
                // is deliberately NOT renamed — notification_history's FK references
                // `subscriptions` by name, and renaming would rewrite that reference.
                //
                // The `DROP TABLE subscriptions` step below is safe only because
                // Room/Android keep FK enforcement OFF by default: AOSP
                // SQLiteDatabaseConfiguration.foreignKeyConstraintsEnabled defaults to
                // false and this app never enables it. If FK enforcement were ever
                // enabled, the DROP would implicitly cascade-delete the
                // notification_history rows (its FK is ON DELETE CASCADE).
                db.execSQL("""
                    CREATE TABLE subscriptions_new (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        payment_amount REAL NOT NULL,
                        status TEXT NOT NULL,
                        start_date INTEGER NOT NULL,
                        payment_frequency TEXT NOT NULL,
                        contract_duration_type TEXT NOT NULL,
                        contract_duration_value INTEGER NOT NULL,
                        contract_end_date INTEGER,
                        icon TEXT NOT NULL,
                        currency TEXT NOT NULL,
                        dismissed_until INTEGER,
                        last_notified_date INTEGER,
                        reminders_enabled INTEGER NOT NULL,
                        reminder_type TEXT NOT NULL,
                        custom_reminder_days INTEGER
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO subscriptions_new (
                        id, name, payment_amount, status, start_date,
                        payment_frequency, contract_duration_type, contract_duration_value,
                        contract_end_date, icon, currency,
                        dismissed_until, last_notified_date,
                        reminders_enabled, reminder_type, custom_reminder_days
                    )
                    SELECT
                        id, name, payment_amount,
                        CASE WHEN is_active = 0 THEN 'TERMINATED' ELSE 'ACTIVE' END,
                        start_date,
                        payment_frequency, contract_duration_type, contract_duration_value,
                        contract_end_date, icon, currency,
                        dismissed_until, last_notified_date,
                        reminders_enabled, reminder_type, custom_reminder_days
                    FROM subscriptions
                """.trimIndent())
                db.execSQL("DROP TABLE subscriptions")
                db.execSQL("ALTER TABLE subscriptions_new RENAME TO subscriptions")
            }
        }

        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Create the unified event-history table ("Historie událostí").
                // The old notification_history table is intentionally left in place
                // for now (it is dropped in a later step, once the UI has moved to
                // the new screen). No DROP/ADD/RENAME COLUMN is used here.
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS subscription_events (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        subscription_id INTEGER,
                        subscription_name TEXT NOT NULL,
                        event_type TEXT NOT NULL,
                        timestamp INTEGER NOT NULL,
                        details TEXT
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS index_subscription_events_subscription_id ON subscription_events (subscription_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_subscription_events_timestamp ON subscription_events (timestamp)")
            }
        }

        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Drop the superseded notification_history table (replaced by the
                // unified subscription_events table). DROP TABLE is safe on all
                // SQLite versions (unlike DROP COLUMN, which needs API 34+).
                db.execSQL("DROP TABLE IF EXISTS notification_history")
            }
        }

        val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Phase-1 of the notification system rebuild: single-trigger
                // reminder settings. ADD COLUMN only (no DROP/RENAME — safe on all
                // SQLite versions). reminder_days_before is backfilled from the
                // legacy reminderType/customReminderDays pair (ReminderType mapping:
                // ONE_WEEK=7, TWO_WEEKS=14, THIRTY_DAYS=30, SIXTY_DAYS=60,
                // CUSTOM=custom_reminder_days; fallback 14 for unset/invalid).
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN reminder_days_before INTEGER NOT NULL DEFAULT 14")
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN reminder_time_hour INTEGER NOT NULL DEFAULT 12")
                db.execSQL("""
                    UPDATE subscriptions SET reminder_days_before = CASE reminder_type
                        WHEN 'ONE_WEEK' THEN 7
                        WHEN 'TWO_WEEKS' THEN 14
                        WHEN 'THIRTY_DAYS' THEN 30
                        WHEN 'SIXTY_DAYS' THEN 60
                        WHEN 'CUSTOM' THEN COALESCE(custom_reminder_days, 14)
                        ELSE 14
                    END
                """.trimIndent())
            }
        }

        val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Phase-1 of periodic reminders for INDEFINITE contracts:
                // ADD COLUMN only (additive change, safe on all SQLite versions —
                // no DROP/RENAME COLUMN). Nullable with no DEFAULT: null means
                // "no periodic reminder", which is the correct default for all
                // existing rows, so no backfill is needed.
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN reminder_interval_months INTEGER")
            }
        }

        val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Phase-1 of the generalized periodic-reminder interval:
                // ADD COLUMN only (additive change, safe on all SQLite versions —
                // no DROP/RENAME COLUMN; DROP COLUMN requires SQLite 3.35+/API 34+).
                // The deprecated reminder_interval_months column is KEPT (it is still
                // a persisted alias read/written by the UI during the transition);
                // existing months-based intervals are backfilled into the new
                // value/unit pair (unit = MONTHS).
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN reminder_interval_value INTEGER")
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN reminder_interval_unit TEXT NOT NULL DEFAULT 'MONTHS'")
                db.execSQL("""
                    UPDATE subscriptions SET reminder_interval_value = reminder_interval_months
                    WHERE reminder_interval_months IS NOT NULL
                """.trimIndent())
            }
        }

        val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Reminder-time upgrade (analog 12h dial with 30-minute steps):
                // ADD COLUMN only (additive change, safe on all SQLite versions —
                // no DROP/RENAME COLUMN). Existing rows default to :00, which is
                // exactly the old hour-only behavior, so no backfill is needed.
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN reminder_time_minutes INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATIONS = arrayOf(
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
            MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
            MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
            MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17,
            MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20,
            MIGRATION_20_21, MIGRATION_21_22
        )

        fun getDatabase(context: Context): SubscriptionDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildWithRecovery(context).also { INSTANCE = it }
            }
        }

        /**
         * Build the database and force-open it so that Room's schema validation
         * (identity hash check, migration validation) runs inside the try/catch here.
         * Note: build() alone is lazy and never throws, so the old try/catch around
         * build() was dead code. A missing migration now throws IllegalStateException
         * on open (no silent destructive fallback), so recovery is: best-effort file
         * backup, deleteDatabase, rebuild — and if that also fails, a fatal
         * IllegalStateException is thrown. No silent table drops.
         */
        private fun buildWithRecovery(context: Context): SubscriptionDatabase {
            return try {
                createAndOpen(context)
            } catch (e: Exception) {
                android.util.Log.e("SubscriptionDatabase", "First attempt failed, attempting destructive rebuild", e)
                backupDatabaseFile(context)
                val deleted = context.deleteDatabase("subscription_database")
                android.util.Log.w("SubscriptionDatabase", "deleteDatabase after failed open returned: $deleted")
                try {
                    createAndOpen(context)
                } catch (e2: Exception) {
                    android.util.Log.e("SubscriptionDatabase", "Database unrecoverable", e2)
                    val fatal = IllegalStateException("SubsTrack database is corrupted and could not be rebuilt", e2)
                    fatal.addSuppressed(e)
                    throw fatal
                }
            }
        }

        private fun createAndOpen(context: Context): SubscriptionDatabase {
            val db = Room.databaseBuilder(
                context.applicationContext,
                SubscriptionDatabase::class.java,
                "subscription_database"
            )
                .addMigrations(*MIGRATIONS)
                .build()
            // Force the DB open so schema validation happens before we return. If the
            // force-open throws (e.g. identity-hash mismatch), close the instance we already
            // built so we don't leak a half-opened handle, then rethrow for buildWithRecovery.
            try {
                db.openHelper.writableDatabase
            } catch (openError: Exception) {
                runCatching { db.close() }
                throw openError
            }
            return db
        }

        /**
         * Best-effort copy of the raw database file before a destructive rebuild.
         *
         * NOTE: .bak is a forensics baseline only — it is NOT a restorable backup because
         * WAL (-wal/-shm) files are not copied; restoring it would be inconsistent.
         */
        private fun backupDatabaseFile(context: Context) {
            runCatching {
                val dbFile = context.getDatabasePath("subscription_database")
                val backupFile = File(dbFile.parentFile, dbFile.name + ".bak")
                dbFile.copyTo(backupFile, overwrite = true)
            }.onFailure {
                android.util.Log.w("SubscriptionDatabase", "Best-effort file backup before rebuild failed", it)
            }
        }

        /**
         * Export current subscriptions to a backup table.
         *
         * NOTE: currently unused. There is no destructive migration fallback anymore
         * (a missing migration throws IllegalStateException on open instead of dropping
         * tables), so this helper has no automatic trigger. Kept for potential future use.
         */
        fun backupSubscriptions(context: Context) {
            try {
                val roomDb = Room.databaseBuilder(
                    context.applicationContext,
                    SubscriptionDatabase::class.java,
                    "subscription_database"
                ).build()
                val sqliteDb = roomDb.openHelper.writableDatabase
                sqliteDb.beginTransaction()
                try {
                    sqliteDb.execSQL("CREATE TABLE IF NOT EXISTS subscriptions_backup AS SELECT * FROM subscriptions")
                    sqliteDb.setTransactionSuccessful()
                } finally {
                    sqliteDb.endTransaction()
                }
            } catch (e: Exception) {
                android.util.Log.e("SubscriptionDatabase", "Backup before destructive migration failed", e)
            }
        }
    }
}
