package com.substrack

import android.app.Application
import com.substrack.data.SubscriptionDao
import com.substrack.data.SubscriptionDatabase
import com.substrack.viewmodel.SubscriptionViewModel

/**
 * Application class for SubsTrack.
 * Initializes the Room database singleton and ViewModel for background work.
 */
class SubsTrackApp : Application() {

    val database: SubscriptionDatabase by lazy {
        SubscriptionDatabase.getDatabase(this)
    }

    val viewModel: SubscriptionViewModel by lazy {
        SubscriptionViewModel(database.subscriptionDao())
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

