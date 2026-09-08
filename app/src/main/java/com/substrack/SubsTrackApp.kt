package com.substrack

import android.app.Application
import android.util.Log
import com.substrack.data.SubscriptionDao
import com.substrack.data.SubscriptionDatabase
import com.substrack.viewmodel.SubscriptionViewModel

private const val TAG = "SubsTrackApp"

/**
 * Application class for SubsTrack.
 * Initializes the Room database singleton and ViewModel for background work.
 */
class SubsTrackApp : Application() {

    init {
        // Set uncaught exception handler to catch crashes early
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Log.e(TAG, "Uncaught exception on thread ${thread.name}", throwable)
            // Let the default handler take over for crash reporting
            android.os.Process.killProcess(android.os.Process.myPid())
            System.exit(10)
        }

        // ThemePreference is now lazily loaded on first access via getThemeSettingFlow(context).
        // No explicit initialization needed here.
    }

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
            SubscriptionViewModel(database.subscriptionDao())
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize ViewModel", e)
            throw e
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
}

