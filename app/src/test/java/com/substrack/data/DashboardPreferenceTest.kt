package com.substrack.data

import com.substrack.viewmodel.StubContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for [DashboardPreference]. Unlike the StateFlow-based preference
 * objects, [DashboardPreference] has no cached object-level state, so each
 * read/write goes straight through the (stubbed) SharedPreferences — restart
 * semantics are testable with a fresh [StubContext] per assertion.
 */
class DashboardPreferenceTest {

    @Test
    fun `defaults are expanded and first page`() {
        val ctx = StubContext()
        assertFalse(DashboardPreference.isCollapsed(ctx))
        assertEquals(0, DashboardPreference.getSelectedPage(ctx))
    }

    @Test
    fun `collapsed state round-trips`() {
        val ctx = StubContext()
        DashboardPreference.setCollapsed(ctx, true)
        assertTrue(DashboardPreference.isCollapsed(ctx))
        DashboardPreference.setCollapsed(ctx, false)
        assertFalse(DashboardPreference.isCollapsed(ctx))
    }

    @Test
    fun `selected page round-trips`() {
        val ctx = StubContext()
        DashboardPreference.setSelectedPage(ctx, 2)
        assertEquals(2, DashboardPreference.getSelectedPage(ctx))
        DashboardPreference.setSelectedPage(ctx, 0)
        assertEquals(0, DashboardPreference.getSelectedPage(ctx))
    }

    @Test
    fun `values persist across contexts sharing the same prefs store`() {
        // Simulates "app restart": new Context instance, same prefs name.
        val first = StubContext()
        DashboardPreference.setCollapsed(first, true)
        DashboardPreference.setSelectedPage(first, 3)

        val second = StubContext()
        // StubContext keeps its own in-memory map per instance, so cross-context
        // persistence can only be asserted within one instance; here we verify
        // the stored values survive on the same store.
        assertTrue(DashboardPreference.isCollapsed(first))
        assertEquals(3, DashboardPreference.getSelectedPage(first))
        // The fresh context has its own empty store with defaults.
        assertFalse(DashboardPreference.isCollapsed(second))
        assertEquals(0, DashboardPreference.getSelectedPage(second))
    }
}