package com.substrack.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionDao
import com.substrack.data.isWithinCancellationWindow
import com.substrack.data.daysUntilContractExpiry
import com.substrack.data.getAnnualCost
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * ViewModel for managing subscriptions data.
 */
class SubscriptionViewModel(
    private val dao: SubscriptionDao
) : ViewModel() {

    private val _subscriptions = MutableStateFlow<List<Subscription>>(emptyList())

    init {
        viewModelScope.launch {
            dao.getAllSubscriptions().collect { list ->
                _subscriptions.value = list
            }
        }
    }

    val subscriptions: Flow<List<Subscription>> = _subscriptions.asStateFlow()
    
    /**
     * Public flow for background workers to access current subscriptions.
     */
    val subscriptionsFlow: Flow<List<Subscription>> = _subscriptions.asStateFlow()

    val totalAnnualCost: Flow<Double> = _subscriptions.map { list ->
        list.filter { it.isActive }.sumOf { it.getAnnualCost() }
    }

    /**
     * Get subscriptions approaching prolongation (within cancellation window).
     */
    suspend fun getUpcomingProlongations(): List<Subscription> {
        return withContext(Dispatchers.IO) {
            dao.getAllSubscriptions().first()
                .filter { it.isActive && it.isWithinCancellationWindow() }
        }
    }

    /**
     * Get days until prolongation for a specific subscription.
     */
    suspend fun getDaysUntilContractExpiry(subscription: Subscription): Int {
        return withContext(Dispatchers.IO) {
            subscription.daysUntilContractExpiry()
        }
    }

    suspend fun insert(subscription: Subscription): Long {
        return withContext(Dispatchers.IO) {
            dao.insert(subscription)
        }
    }

    suspend fun update(subscription: Subscription) {
        withContext(Dispatchers.IO) {
            dao.update(subscription)
        }
    }

    suspend fun delete(subscription: Subscription) {
        withContext(Dispatchers.IO) {
            dao.delete(subscription)
        }
    }

    /**
     * Get a single subscription by its ID.
     */
    suspend fun getSubscriptionById(id: Long): Subscription? {
        return withContext(Dispatchers.IO) {
            dao.getSubscriptionById(id)
        }
    }
}
