package com.substrack

import android.app.Application
import android.os.Build
import android.util.Log

import com.substrack.data.LanguagePreference
import com.substrack.data.SubscriptionDatabase
import com.substrack.util.NotificationHelper
import com.substrack.viewmodel.SubscriptionViewModel

private const val TAG = "SubsTrackApp"

/**
 * Application class for SubsTrack.
 * Initializes the Room database singleton, ViewModel, and notification channels.
 */
class SubsTrackApp : Application() {

    override fun onCreate() {
        super.onCreate()
        INSTANCE = this
        // Apply the persisted language before any activity is created
        LanguagePreference.applyPersistedLocale(this)
        // Initialize notification channels early so Android recognizes this app
        // in notification settings
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationHelper.createAllNotificationChannels(this)
                Log.d(TAG, "Notification channels initialized")
            } else {
                Log.w(TAG, "Notification channels skipped (API < O)")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize notification channels", e)
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: SubsTrackApp? = null

        fun getApp(context: android.content.Context): SubsTrackApp {
            return INSTANCE ?: synchronized(this) {
                val app = context.applicationContext as SubsTrackApp
                INSTANCE = app
                app
            }
        }
    }

    // ThemePreference is now lazily loaded on first access via getThemeSettingFlow(context).
    // No explicit initialization needed here.

    val database: SubscriptionDatabase by lazy {
        try {
            SubscriptionDatabase.getDatabase(this)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize Room database", e)
            throw e // Let it crash — database is essential
        }
    }

    val viewModel: SubscriptionViewModel by lazy {
        try {
            SubscriptionViewModel(
                database.subscriptionDao(),
                database.notificationHistoryDao(),
                this,
                database.subscriptionEventDao()
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize ViewModel", e)
            throw e
        }
    }
}

