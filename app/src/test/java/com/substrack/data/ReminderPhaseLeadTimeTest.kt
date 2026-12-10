package com.substrack.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Unit tests for [ReminderPhase.phaseForLeadTime] — the reminderType-aware
 * phase mapping introduced with per-subscription reminder lead times.
 *
 * Semantics under test:
 *  - daysLeft < 0                       -> null (already expired)
 *  - leadDays <= 0 (CUSTOM unset)       -> legacy fixed thresholds (fromDaysLeft)
 *  - daysLeft >= leadDays               -> WARN_30
 *  - fraction = daysLeft / leadDays:
 *      >= 0.5 -> WARN_14, >= 0.25 -> URGENT, >= 1/6 -> CRITICAL, else FINAL
 */
class ReminderPhaseLeadTimeTest {

    // ── daysLeft >= leadDays → WARN_30 ──────────────────────────────

    @Test
    fun `daysLeft equal to leadDays is WARN_30 for every preset lead time`() {
        for (leadDays in listOf(7, 14, 30, 60)) {
            assertEquals("leadDays=$leadDays", ReminderPhase.WARN_30, ReminderPhase.phaseForLeadTime(leadDays, leadDays))
        }
    }

    @Test
    fun `daysLeft greater than leadDays is WARN_30`() {
        assertEquals(ReminderPhase.WARN_30, ReminderPhase.phaseForLeadTime(7, 30))
        assertEquals(ReminderPhase.WARN_30, ReminderPhase.phaseForLeadTime(60, 90))
    }

    // ── ONE_WEEK (leadDays = 7) ─────────────────────────────────────

    @Test
    fun `ONE_WEEK escalation fractions`() {
        // fraction >= 0.5 -> WARN_14
        assertEquals(ReminderPhase.WARN_14, ReminderPhase.phaseForLeadTime(7, 4))   // 4/7 ≈ 0.571
        // fraction >= 0.25 -> URGENT
        assertEquals(ReminderPhase.URGENT, ReminderPhase.phaseForLeadTime(7, 2))    // 2/7 ≈ 0.286
        // fraction < 1/6 -> FINAL
        assertEquals(ReminderPhase.FINAL, ReminderPhase.phaseForLeadTime(7, 1))     // 1/7 ≈ 0.143
        assertEquals(ReminderPhase.FINAL, ReminderPhase.phaseForLeadTime(7, 0))
    }

    // ── TWO_WEEKS (leadDays = 14) ───────────────────────────────────

    @Test
    fun `TWO_WEEKS escalation fractions`() {
        assertEquals(ReminderPhase.WARN_14, ReminderPhase.phaseForLeadTime(14, 7))  // 7/14 = 0.5 (boundary)
        assertEquals(ReminderPhase.URGENT, ReminderPhase.phaseForLeadTime(14, 6))   // 6/14 ≈ 0.429
        assertEquals(ReminderPhase.CRITICAL, ReminderPhase.phaseForLeadTime(14, 3)) // 3/14 ≈ 0.214 (>= 1/6)
        assertEquals(ReminderPhase.FINAL, ReminderPhase.phaseForLeadTime(14, 2))    // 2/14 ≈ 0.143
        assertEquals(ReminderPhase.FINAL, ReminderPhase.phaseForLeadTime(14, 0))
    }

    // ── THIRTY_DAYS (leadDays = 30) ─────────────────────────────────

    @Test
    fun `THIRTY_DAYS escalation fractions`() {
        assertEquals(ReminderPhase.WARN_14, ReminderPhase.phaseForLeadTime(30, 15)) // 15/30 = 0.5
        assertEquals(ReminderPhase.CRITICAL, ReminderPhase.phaseForLeadTime(30, 7)) // 7/30 ≈ 0.233 (< 0.25, >= 1/6)
        assertEquals(ReminderPhase.CRITICAL, ReminderPhase.phaseForLeadTime(30, 5)) // 5/30 ≈ 0.167 (>= 1/6 boundary)
        assertEquals(ReminderPhase.FINAL, ReminderPhase.phaseForLeadTime(30, 4))    // 4/30 ≈ 0.133
        assertEquals(ReminderPhase.FINAL, ReminderPhase.phaseForLeadTime(30, 0))
    }

    // ── SIXTY_DAYS (leadDays = 60) ──────────────────────────────────

    @Test
    fun `SIXTY_DAYS escalation fractions`() {
        assertEquals(ReminderPhase.WARN_14, ReminderPhase.phaseForLeadTime(60, 30)) // 30/60 = 0.5
        assertEquals(ReminderPhase.URGENT, ReminderPhase.phaseForLeadTime(60, 15))  // 15/60 = 0.25 (boundary)
        assertEquals(ReminderPhase.CRITICAL, ReminderPhase.phaseForLeadTime(60, 10)) // 10/60 ≈ 0.167 (>= 1/6)
        assertEquals(ReminderPhase.FINAL, ReminderPhase.phaseForLeadTime(60, 9))    // 9/60 = 0.15
        assertEquals(ReminderPhase.FINAL, ReminderPhase.phaseForLeadTime(60, 0))
    }

    // ── CUSTOM lead time ────────────────────────────────────────────

    @Test
    fun `CUSTOM lead time of 10 days escalates by fraction`() {
        assertEquals(ReminderPhase.WARN_30, ReminderPhase.phaseForLeadTime(10, 10))
        assertEquals(ReminderPhase.WARN_14, ReminderPhase.phaseForLeadTime(10, 5))  // 0.5
        assertEquals(ReminderPhase.CRITICAL, ReminderPhase.phaseForLeadTime(10, 2)) // 0.2 (< 0.25, >= 1/6)
        assertEquals(ReminderPhase.FINAL, ReminderPhase.phaseForLeadTime(10, 1))    // 0.1
        assertEquals(ReminderPhase.FINAL, ReminderPhase.phaseForLeadTime(10, 0))
    }

    // ── negative daysLeft → null ────────────────────────────────────

    @Test
    fun `negative daysLeft returns null regardless of leadDays`() {
        for (leadDays in listOf(-1, 0, 7, 14, 30, 60)) {
            assertNull("leadDays=$leadDays", ReminderPhase.phaseForLeadTime(leadDays, -1))
        }
    }

    // ── legacy fallback when leadDays <= 0 ──────────────────────────

    @Test
    fun `leadDays zero falls back to legacy fixed thresholds`() {
        assertEquals(ReminderPhase.WARN_30, ReminderPhase.phaseForLeadTime(0, 30))
        assertEquals(ReminderPhase.WARN_30, ReminderPhase.phaseForLeadTime(0, 45))
        assertEquals(ReminderPhase.WARN_14, ReminderPhase.phaseForLeadTime(0, 14))
        assertEquals(ReminderPhase.URGENT, ReminderPhase.phaseForLeadTime(0, 7))
        assertEquals(ReminderPhase.CRITICAL, ReminderPhase.phaseForLeadTime(0, 3))
        assertEquals(ReminderPhase.FINAL, ReminderPhase.phaseForLeadTime(0, 0))
    }

    @Test
    fun `negative leadDays falls back to legacy fixed thresholds`() {
        assertEquals(ReminderPhase.URGENT, ReminderPhase.phaseForLeadTime(-5, 10))
        assertEquals(ReminderPhase.FINAL, ReminderPhase.phaseForLeadTime(-5, 1))
    }

    @Test
    fun `legacy fallback matches fromDaysLeft for all day counts`() {
        for (daysLeft in 0..90) {
            assertEquals(
                "daysLeft=$daysLeft",
                ReminderPhase.fromDaysLeft(daysLeft),
                ReminderPhase.phaseForLeadTime(0, daysLeft)
            )
        }
    }

    // ── leadTimeOffsetDays invariant: alarm offsets must match phaseForLeadTime ──

    @Test
    fun `leadTimeOffsetDays matches the expected offsets per preset`() {
        // Order: WARN_30, WARN_14, URGENT, CRITICAL, FINAL
        assertEquals(listOf(7, 4, 2, 2, 0), ReminderPhase.values().map { it.leadTimeOffsetDays(7) })
        assertEquals(listOf(14, 7, 4, 3, 0), ReminderPhase.values().map { it.leadTimeOffsetDays(14) })
        assertEquals(listOf(30, 15, 8, 5, 0), ReminderPhase.values().map { it.leadTimeOffsetDays(30) })
        assertEquals(listOf(60, 30, 15, 10, 0), ReminderPhase.values().map { it.leadTimeOffsetDays(60) })
        assertEquals(listOf(45, 23, 12, 8, 0), ReminderPhase.values().map { it.leadTimeOffsetDays(45) })
    }

    @Test
    fun `leadTimeOffsetDays trigger day maps back to the same phase for all presets`() {
        // Invariant: the day an alarm fires (offset days before expiry) must be a
        // day where phaseForLeadTime maps to that same phase — otherwise the alarm
        // would fire after the worker already escalated past it. The only allowed
        // exception is a phase that is UNREACHABLE at the given lead time (no
        // integer daysLeft maps to it), e.g. CRITICAL for leadDays=7 where the
        // window [7/6, 7/4) contains no integer day.
        for (leadDays in listOf(7, 14, 30, 60, 45)) {
            for (phase in ReminderPhase.values()) {
                val offset = phase.leadTimeOffsetDays(leadDays)
                val phaseAtOffset = ReminderPhase.phaseForLeadTime(leadDays, offset)
                if (phaseAtOffset != phase) {
                    val reachable = (0 until leadDays).any {
                        ReminderPhase.phaseForLeadTime(leadDays, it) == phase
                    }
                    assertFalse(
                        "phase $phase is reachable at leadDays=$leadDays but its offset " +
                            "$offset maps to $phaseAtOffset",
                        reachable
                    )
                }
            }
        }
    }
}