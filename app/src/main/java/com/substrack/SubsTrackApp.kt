package com.substrack

import android.app.Application
import android.os.Build
import android.util.Log

import androidx.appcompat.app.AppCompatDelegate
import com.substrack.data.LanguagePreference
import com.substrack.data.ThemePreference
import com.substrack.data.ThemeSetting
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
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

        // Synchronize the Android resource night mode (which drives -night resource
        // qualifiers, e.g. drawable-night icon variants) with the in-app theme setting.
        // The Compose-only MaterialTheme color scheme does NOT affect resource
        // qualifiers, so without this, drawable-night icons would never load when the
        // user selects "Tmavý" while the system is light. AppCompatDelegate recreates
        // activities automatically when the mode actually changes.
        //
        // Dispatchers.Main.immediate + StateFlow means this runs synchronously at
        // startup (before any activity is created) and again on every runtime change
        // (settings screen, backup restore).
        themeScope.launch(Dispatchers.Main.immediate) {
            ThemePreference.getThemeSettingFlow(this@SubsTrackApp).collect { setting ->
                AppCompatDelegate.setDefaultNightMode(
                    when (setting) {
                        ThemeSetting.DARK -> AppCompatDelegate.MODE_NIGHT_YES
                        ThemeSetting.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                        ThemeSetting.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                    }
                )
            }
        }
    }

    // Application-lifetime scope for theme night-mode synchronization.
    private val themeScope = CoroutineScope(SupervisorJob())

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
                this,
                database.subscriptionEventDao()
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize ViewModel", e)
            throw e
        }
    }
}

