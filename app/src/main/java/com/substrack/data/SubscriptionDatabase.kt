package com.substrack.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Room database for subscriptions.
 */
@Database(entities = [Subscription::class], version = 7, exportSchema = true)
abstract class SubscriptionDatabase : RoomDatabase() {

    abstract fun subscriptionDao(): SubscriptionDao

    companion object {
        @Volatile
        private var INSTANCE: SubscriptionDatabase? = null

        // Migration from version 1 to 2: add start_date and days_before_prolongation columns
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN start_date INTEGER NOT NULL DEFAULT ${(System.currentTimeMillis())}")
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN days_before_prolongation INTEGER NOT NULL DEFAULT 5")
            }
        }

        // Migration from version 2 to 3: add payment_frequency, contract_duration_type, contract_duration_value, contract_end_date; rename cost to payment_amount
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN payment_frequency TEXT NOT NULL DEFAULT 'MONTHLY'")
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN contract_duration_type TEXT NOT NULL DEFAULT 'MONTHS'")
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN contract_duration_value INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN contract_end_date INTEGER")
                db.execSQL("ALTER TABLE subscriptions RENAME COLUMN cost TO payment_amount")
            }
        }

        // Migration from version 3 to 4: add icon column for service icons
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN icon TEXT DEFAULT ''")
            }
        }

        // Migration from version 4 to 5: replace days_before_prolongation with reminder_type + custom_reminder_days
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN reminder_type TEXT NOT NULL DEFAULT 'TWO_WEEKS'")
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN custom_reminder_days INTEGER")

                // Migrate old days_before_prolongation values to new enum-based system
                db.execSQL("UPDATE subscriptions SET reminder_type = 'ONE_WEEK' WHERE days_before_prolongation <= 7")
                db.execSQL("UPDATE subscriptions SET reminder_type = 'TWO_WEEKS' WHERE days_before_prolongation > 7 AND days_before_prolongation <= 14")
                db.execSQL("UPDATE subscriptions SET reminder_type = 'THIRTY_DAYS' WHERE days_before_prolongation > 14 AND days_before_prolongation <= 30")
                db.execSQL("UPDATE subscriptions SET reminder_type = 'SIXTY_DAYS' WHERE days_before_prolongation > 30 AND days_before_prolongation <= 60")
                db.execSQL("UPDATE subscriptions SET reminder_type = 'CUSTOM', custom_reminder_days = days_before_prolongation WHERE days_before_prolongation > 60")

                // Keep old column temporarily (cleaned up in migration 5->6)
            }
        }

        // Migration from version 5 to 6: add currency column
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN currency TEXT NOT NULL DEFAULT 'CZK'")
            }
        }

        // Migration from version 6 to 7: add notification tracking columns
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN dismissed_until INTEGER")
                db.execSQL("ALTER TABLE subscriptions ADD COLUMN last_notified_date INTEGER")
            }
        }

        fun getDatabase(context: Context): SubscriptionDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = try {
                    Room.databaseBuilder(
                        context.applicationContext,
                        SubscriptionDatabase::class.java,
                        "subscription_database"
                    )
                        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                        // On migration failure, fallback to fresh database (data loss) rather than crash
                        .fallbackToDestructiveMigration()
                        .build()
                } catch (e: Exception) {
                    android.util.Log.e("SubscriptionDatabase", "Failed to create database, attempting destructive rebuild", e)
                    // Try to delete corrupted database and recreate
                    try {
                        context.deleteDatabase("subscription_database")
                        Room.databaseBuilder(
                            context.applicationContext,
                            SubscriptionDatabase::class.java,
                            "subscription_database"
                        )
                            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                            .fallbackToDestructiveMigration()
                            .build()
                    } catch (e2: Exception) {
                        android.util.Log.e("SubscriptionDatabase", "Destructive rebuild also failed", e2)
                        throw e2 // Re-throw if all attempts fail
                    }
                }
                INSTANCE = instance
                instance
            }
        }
    }
}
