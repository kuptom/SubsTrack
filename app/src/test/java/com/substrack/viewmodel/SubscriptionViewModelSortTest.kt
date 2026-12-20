package com.substrack.viewmodel

import com.substrack.data.SortDirection
import com.substrack.data.SortKey
import com.substrack.data.SortOption
import com.substrack.data.SortPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for the ViewModel sorting API: [SubscriptionViewModel.setSortKey],
 * [SubscriptionViewModel.setSortDirection] and the persisted [SubscriptionViewModel.sortOption]
 * state.
 *
 * The ViewModel delegates persistence to the [SortPreference] singleton, whose private
 * state (`prefsInitialized`, `_currentSort`) is reset reflectively between tests so
 * each test starts from a clean slate (same technique other suites in this repo use).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SubscriptionViewModelSortTest {

    private fun resetSortPreferenceSingleton() {
        val klass = SortPreference::class.java
        val instance = klass.getDeclaredField("INSTANCE").get(null)

        val prefsInitializedField = klass.getDeclaredField("prefsInitialized")
        prefsInitializedField.isAccessible = true
        prefsInitializedField.set(instance, null)

        @Suppress("UNCHECKED_CAST")
        val flowField = klass.getDeclaredField("_currentSort")
        flowField.isAccessible = true
        val flow = flowField.get(instance) as MutableStateFlow<SortOption>
        flow.value = SortOption() // EXPIRY_DATE / ASCENDING
    }

    private fun viewModel(): SubscriptionViewModel =
        SubscriptionViewModel(StubSubscriptionDao(), StubContext())

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        resetSortPreferenceSingleton()
    }

    @After
    fun tearDown() {
        resetSortPreferenceSingleton()
        Dispatchers.resetMain()
    }

    @Test
    fun `initial sort option is the persisted or default one`() {
        val vm = viewModel()
        assertEquals(SortOption(SortKey.EXPIRY_DATE, SortDirection.ASCENDING), vm.sortOption.value)
    }

    @Test
    fun `setSortKey on a new key starts ascending`() {
        val vm = viewModel()
        vm.setSortKey(SortKey.NAME)
        assertEquals(SortOption(SortKey.NAME, SortDirection.ASCENDING), vm.sortOption.value)
    }

    @Test
    fun `setSortKey on the active key toggles direction`() {
        val vm = viewModel()
        vm.setSortKey(SortKey.NAME) // NAME ASC
        vm.setSortKey(SortKey.NAME) // toggle -> NAME DESC
        assertEquals(SortOption(SortKey.NAME, SortDirection.DESCENDING), vm.sortOption.value)
        vm.setSortKey(SortKey.NAME) // toggle -> NAME ASC
        assertEquals(SortOption(SortKey.NAME, SortDirection.ASCENDING), vm.sortOption.value)
    }

    @Test
    fun `setSortKey on a different key resets to ascending`() {
        val vm = viewModel()
        vm.setSortKey(SortKey.NAME) // NAME ASC
        vm.setSortKey(SortKey.NAME) // NAME DESC
        vm.setSortKey(SortKey.PRICE) // new key -> PRICE ASC (not DESC)
        assertEquals(SortOption(SortKey.PRICE, SortDirection.ASCENDING), vm.sortOption.value)

        // Switching back to NAME must also start ascending (previous DESC is gone).
        vm.setSortKey(SortKey.NAME)
        assertEquals(SortOption(SortKey.NAME, SortDirection.ASCENDING), vm.sortOption.value)
    }

    @Test
    fun `setSortDirection flips direction keeping the key`() {
        val vm = viewModel()
        vm.setSortKey(SortKey.FREQUENCY) // FREQUENCY ASC
        vm.setSortDirection(SortDirection.DESCENDING)
        assertEquals(SortOption(SortKey.FREQUENCY, SortDirection.DESCENDING), vm.sortOption.value)

        vm.setSortDirection(SortDirection.ASCENDING)
        assertEquals(SortOption(SortKey.FREQUENCY, SortDirection.ASCENDING), vm.sortOption.value)
    }

    @Test
    fun `sort changes are persisted to prefs`() {
        val ctx = StubContext()
        val vm = SubscriptionViewModel(StubSubscriptionDao(), ctx)
        vm.setSortKey(SortKey.PRICE) // PRICE ASC
        vm.setSortDirection(SortDirection.DESCENDING)

        val prefs = ctx.getSharedPreferences("sort_preferences", 0)
        assertEquals("PRICE", prefs.getString("sort_key", null))
        assertEquals("DESCENDING", prefs.getString("sort_direction", null))
    }

    @Test
    fun `view model reads persisted sort on construction`() {
        // Simulate a previous session that left FREQUENCY/DESCENDING stored.
        val ctx = StubContext()
        val editor = ctx.getSharedPreferences("sort_preferences", 0).edit()
        editor.putString("sort_key", "FREQUENCY")
        editor.putString("sort_direction", "DESCENDING")
        editor.apply()

        // Singleton was reset in setUp(); construction triggers the lazy load.
        val vm = SubscriptionViewModel(StubSubscriptionDao(), ctx)
        assertEquals(SortOption(SortKey.FREQUENCY, SortDirection.DESCENDING), vm.sortOption.value)

        // And toggling continues from the persisted state.
        vm.setSortKey(SortKey.FREQUENCY)
        assertEquals(SortOption(SortKey.FREQUENCY, SortDirection.ASCENDING), vm.sortOption.value)
    }
}