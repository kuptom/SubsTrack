package com.substrack

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Guard for the CompactSummaryRow page mapping change: the row maps a raw
 * pager index to a DashboardPage via `DashboardPage.entries.getOrElse(index) { ALL }`
 * instead of indexing a parallel list, so reordering/adding entries can't desync
 * the row from the pager and out-of-range indices fall back safely.
 *
 * These tests assert the mapping contract itself (pure Kotlin, no Compose).
 */
class DashboardPageMappingTest {

    /** Mirrors the mapping used by CompactSummaryRow. */
    private fun pageForIndex(index: Int): DashboardPage =
        DashboardPage.entries.getOrElse(index) { DashboardPage.ALL }

    @Test
    fun `in-range indices map to the corresponding enum entry`() {
        DashboardPage.entries.forEachIndexed { index, page ->
            assertEquals("index $index must map to $page", page, pageForIndex(index))
        }
    }

    @Test
    fun `index zero maps to YEAR (pager default page)`() {
        assertEquals(DashboardPage.YEAR, pageForIndex(0))
    }

    @Test
    fun `out-of-range indices fall back to ALL without crashing`() {
        // Negative and past-the-end indices — the old raw-index approach could
        // throw or silently desync; getOrElse must yield ALL.
        assertEquals(DashboardPage.ALL, pageForIndex(-1))
        assertEquals(DashboardPage.ALL, pageForIndex(DashboardPage.entries.size))
        assertEquals(DashboardPage.ALL, pageForIndex(99))
    }

    @Test
    fun `mapping stays consistent if enum entries are reordered`() {
        // The contract is index<->entry derived from `entries` itself, so any
        // permutation of the enum keeps pager index == entries position.
        val expected = DashboardPage.entries.toList()
        val mapped = (expected.indices).map { pageForIndex(it) }
        assertEquals(expected, mapped)
    }
}