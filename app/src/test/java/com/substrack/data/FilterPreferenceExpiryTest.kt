package com.substrack.data

import com.substrack.viewmodel.StubContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for [FilterPreference] persistence of the new expiry-state dimension
 * (prefs file "filter_preferences", key "filter_expiry_states").
 *
 * Singleton caveat: [FilterPreference] lazy-loads SharedPreferences exactly once
 * per JVM (private `prefsInitialized` flag). To test the load path (and the
 * backward-compatibility behavior for data stored by an older app version that
 * never wrote the expiry key), the tests reset that flag via reflection so
 * `ensureLoaded` re-reads the (stubbed) prefs store. This is the only way to
 * simulate an "app restart" without adding production reset hooks or new
 * dependencies.
 *
 * Every test establishes its own state explicitly, so the suite is
 * order-independent despite the shared object-level state; [tearDown] forces a
 * clean reload (empty prefs => empty filter) after each test.
 */
class FilterPreferenceExpiryTest {

    private val prefsName = "filter_preferences"
    private val keyStatuses = "filter_statuses"
    private val keyCurrencies = "filter_currencies"
    private val keyExpiryStates = "filter_expiry_states"

    /** Force the singleton to re-read SharedPreferences on the next access. */
    private fun forceReloadOnNextAccess() {
        val field = FilterPreference::class.java.getDeclaredField("prefsInitialized")
        field.isAccessible = true
        field.set(FilterPreference, null)
    }

    @After
    fun tearDown() {
        // Leave the singleton in a clean state: next getFilterFlow (with any
        // fresh StubContext whose prefs are empty) loads => no filter active.
        forceReloadOnNextAccess()
        assertEquals(SubscriptionFilter(), FilterPreference.getFilterFlow(StubContext()).value)
    }

    // ==================== save path ====================

    @Test
    fun `saveFilter persists all three dimensions under the expected keys`() {
        val ctx = StubContext()
        val filter = SubscriptionFilter(
            statuses = setOf(SubscriptionStatus.ACTIVE, SubscriptionStatus.SUSPENDED),
            currencies = setOf("EUR"),
            expiryStates = setOf(ExpiryState.EXPIRING_SOON)
        )
        FilterPreference.saveFilter(ctx, filter)

        // StateFlow updated immediately for UI feedback.
        assertEquals(filter, FilterPreference.getFilterFlow(ctx).value)

        // Persisted to disk under the documented keys.
        val prefs = ctx.getSharedPreferences(prefsName, 0)
        assertEquals("ACTIVE,SUSPENDED", prefs.getString(keyStatuses, null))
        assertEquals("EUR", prefs.getString(keyCurrencies, null))
        assertEquals("EXPIRING_SOON", prefs.getString(keyExpiryStates, null))
    }

    @Test
    fun `saveFilter with expiry-only filter leaves other dimensions blank`() {
        val ctx = StubContext()
        FilterPreference.saveFilter(
            ctx,
            SubscriptionFilter(expiryStates = setOf(ExpiryState.EXPIRED))
        )
        val prefs = ctx.getSharedPreferences(prefsName, 0)
        assertEquals("", prefs.getString(keyStatuses, null))
        assertEquals("", prefs.getString(keyCurrencies, null))
        assertEquals("EXPIRED", prefs.getString(keyExpiryStates, null))
    }

    // ==================== load path (simulated app restart) ====================

    @Test
    fun `saved expiry states survive a simulated restart`() {
        val ctx = StubContext()
        val filter = SubscriptionFilter(
            statuses = setOf(SubscriptionStatus.TERMINATED),
            currencies = setOf("GBP"),
            expiryStates = setOf(ExpiryState.EXPIRING_SOON, ExpiryState.EXPIRED)
        )
        FilterPreference.saveFilter(ctx, filter)

        // Simulate restart: the flag is reset, so getFilterFlow re-reads prefs.
        forceReloadOnNextAccess()
        assertEquals(filter, FilterPreference.getFilterFlow(ctx).value)
    }

    @Test
    fun `legacy data without expiry key loads as empty expiry set`() {
        // Backward compatibility: prefs written by an older app version that
        // had only statuses + currencies — the "filter_expiry_states" key is absent.
        val ctx = StubContext()
        val prefs = ctx.getSharedPreferences(prefsName, 0)
        prefs.edit()
            .putString(keyStatuses, "ACTIVE")
            .putString(keyCurrencies, "EUR")
            .apply()
        assertNull("fixture: legacy store must not contain the expiry key",
            prefs.getString(keyExpiryStates, null))

        forceReloadOnNextAccess()
        val loaded = FilterPreference.getFilterFlow(ctx).value

        assertEquals(setOf(SubscriptionStatus.ACTIVE), loaded.statuses)
        assertEquals(setOf("EUR"), loaded.currencies)
        assertEquals("missing expiry key => no expiry restriction", emptySet<ExpiryState>(), loaded.expiryStates)
        assertTrue("legacy filter is still active via its other dimensions", loaded.isActive)
    }

    @Test
    fun `blank expiry key loads as empty expiry set`() {
        val ctx = StubContext()
        val prefs = ctx.getSharedPreferences(prefsName, 0)
        prefs.edit()
            .putString(keyStatuses, "ACTIVE")
            .putString(keyExpiryStates, "")
            .apply()

        forceReloadOnNextAccess()
        val loaded = FilterPreference.getFilterFlow(ctx).value

        assertEquals(setOf(SubscriptionStatus.ACTIVE), loaded.statuses)
        assertEquals(emptySet<ExpiryState>(), loaded.expiryStates)
    }

    @Test
    fun `fully empty prefs load as inactive default filter`() {
        val ctx = StubContext() // fresh context => empty prefs store
        forceReloadOnNextAccess()
        val loaded = FilterPreference.getFilterFlow(ctx).value
        assertEquals(SubscriptionFilter(), loaded)
        assertFalse(loaded.isActive)
    }

    @Test
    fun `saved empty filter clears previously persisted expiry states`() {
        val ctx = StubContext()
        FilterPreference.saveFilter(
            ctx,
            SubscriptionFilter(expiryStates = setOf(ExpiryState.EXPIRING_SOON))
        )
        FilterPreference.saveFilter(ctx, SubscriptionFilter()) // user cleared filters

        val prefs = ctx.getSharedPreferences(prefsName, 0)
        assertEquals("", prefs.getString(keyExpiryStates, null))

        forceReloadOnNextAccess()
        assertEquals(SubscriptionFilter(), FilterPreference.getFilterFlow(ctx).value)
    }
}