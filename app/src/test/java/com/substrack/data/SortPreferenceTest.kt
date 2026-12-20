package com.substrack.data

import com.substrack.viewmodel.StubContext
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test

/**
 * Tests for [SortPreference] (SharedPreferences + StateFlow sort persistence).
 *
 * Singleton caveat: [SortPreference] keeps `prefsInitialized` and `_currentSort`
 * as object-level state that production never resets. To test both persistence
 * round-trips (simulated app restart) and to keep tests order-independent, this
 * suite resets the private singleton state reflectively between tests — the same
 * reflective technique other tests in this repo use (e.g. MigrationExecutionTest,
 * BackupStatusResolveTest).
 */
class SortPreferenceTest {

    private val prefsName = "sort_preferences"
    private val keySortKey = "sort_key"
    private val keySortDirection = "sort_direction"

    /** Reset the private singleton state so each test starts from a clean slate. */
    private fun resetSingleton() {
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

    @Before
    fun setUp() = resetSingleton()

    @After
    fun tearDown() = resetSingleton()

    /** Build a context whose in-memory prefs already contain the given stored values (null = absent). */
    private fun contextWithStoredValues(key: String?, direction: String?): StubContext {
        val ctx = StubContext()
        val editor = ctx.getSharedPreferences(prefsName, 0).edit()
        key?.let { editor.putString(keySortKey, it) }
        direction?.let { editor.putString(keySortDirection, it) }
        editor.apply()
        return ctx
    }

    // 1. Default value

    @Test
    fun `fresh context with no stored prefs emits default sort option`() {
        val ctx = StubContext()
        val flow = SortPreference.getSortFlow(ctx)
        assertEquals(
            SortOption(SortKey.EXPIRY_DATE, SortDirection.ASCENDING),
            flow.value
        )
        assertEquals(SortKey.EXPIRY_DATE, flow.value.key)
        assertEquals(SortDirection.ASCENDING, flow.value.direction)
    }

    @Test
    fun `getSortFlow returns the same StateFlow instance across calls`() {
        val ctx = StubContext()
        val first = SortPreference.getSortFlow(ctx)
        val second = SortPreference.getSortFlow(StubContext())
        assertSame("getSortFlow must always return the singleton StateFlow", first, second)
    }

    // 2. Save + reload (simulated app restart)

    @Test
    fun `saveSort updates flow immediately and persists to prefs`() {
        val ctx = StubContext()
        val flow = SortPreference.getSortFlow(ctx)

        SortPreference.saveSort(ctx, SortOption(SortKey.NAME, SortDirection.DESCENDING))

        assertEquals(SortOption(SortKey.NAME, SortDirection.DESCENDING), flow.value)

        val prefs = ctx.getSharedPreferences(prefsName, 0)
        assertEquals("NAME", prefs.getString(keySortKey, null))
        assertEquals("DESCENDING", prefs.getString(keySortDirection, null))
    }

    @Test
    fun `saved option survives simulated restart`() {
        val first = StubContext()
        val option = SortOption(SortKey.FREQUENCY, SortDirection.DESCENDING)
        SortPreference.saveSort(first, option)
        assertEquals(option, SortPreference.getSortFlow(first).value)

        // Simulate app restart: reset singleton state, create a fresh context
        // whose prefs already hold the persisted values.
        resetSingleton()
        val second = contextWithStoredValues("FREQUENCY", "DESCENDING")
        assertEquals(option, SortPreference.getSortFlow(second).value)
    }

    @Test
    fun `restart with empty prefs returns default`() {
        // Seed prefs with garbage that will be replaced below; instead simulate
        // a clean install: fresh context, nothing stored.
        resetSingleton()
        val ctx = StubContext()
        assertEquals(
            SortOption(SortKey.EXPIRY_DATE, SortDirection.ASCENDING),
            SortPreference.getSortFlow(ctx).value
        )
    }

    // 3. Invalid stored values

    @Test
    fun `garbage stored values fall back to defaults`() {
        resetSingleton()
        val ctx = contextWithStoredValues("BANANA", "sideways")
        assertEquals(
            SortOption(SortKey.EXPIRY_DATE, SortDirection.ASCENDING),
            SortPreference.getSortFlow(ctx).value
        )
    }

    @Test
    fun `valid key with garbage direction keeps key and defaults direction`() {
        resetSingleton()
        val ctx = contextWithStoredValues("PRICE", "??")
        assertEquals(
            SortOption(SortKey.PRICE, SortDirection.ASCENDING),
            SortPreference.getSortFlow(ctx).value
        )
    }

    @Test
    fun `garbage key with valid direction keeps direction and defaults key`() {
        resetSingleton()
        val ctx = contextWithStoredValues("nope", "DESCENDING")
        assertEquals(
            SortOption(SortKey.EXPIRY_DATE, SortDirection.DESCENDING),
            SortPreference.getSortFlow(ctx).value
        )
    }

    @Test
    fun `empty stored strings fall back to defaults`() {
        resetSingleton()
        val ctx = contextWithStoredValues("", "")
        assertEquals(
            SortOption(SortKey.EXPIRY_DATE, SortDirection.ASCENDING),
            SortPreference.getSortFlow(ctx).value
        )
    }

    @Test
    fun `lowercase enum names are rejected and defaults used`() {
        // valueOf is case-sensitive; lowercase must NOT be accepted.
        resetSingleton()
        val ctx = contextWithStoredValues("name", "descending")
        assertEquals(
            SortOption(SortKey.EXPIRY_DATE, SortDirection.ASCENDING),
            SortPreference.getSortFlow(ctx).value
        )
    }
}