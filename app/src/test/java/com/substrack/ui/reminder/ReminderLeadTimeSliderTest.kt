package com.substrack.ui.reminder

import com.substrack.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * Unit tests for the PURE date mapping behind the shared finite-contract
 * lead-time slider ([ReminderFiniteLeadTimeSlider] delegates all arithmetic to
 * [computeReminderLeadTimeModel] / [leadTimeSliderPosition] /
 * [leadTimeDaysBefore]).
 *
 * Determinism: every fixture is built from a FIXED calendar date
 * (15 June 2024) passed explicitly as nowMillis — System.currentTimeMillis()
 * is never used for assertions, so the tests can never go stale (contrast with
 * the wall-clock-relative fixtures elsewhere in this suite).
 *
 * Covered:
 *  - future endDate (left anchor = today, totalDays = daysBetween);
 *  - endDate == today and endDate in the past => degenerate (slider hidden);
 *  - future startDate (left anchor = start-of-day of startDate);
 *  - startDate later on the SAME day as now (still anchors at today);
 *  - endDate before a future startDate (degenerate);
 *  - position <-> daysBefore clamping and round-trip invariants, including
 *    the "reminder date = leftAnchor + position; leadDays = daysBetween(
 *    reminderDate, end)" label invariant.
 */
class ReminderLeadTimeSliderTest {

    /** Fixed "now": 15 June 2024, 10:30 local. */
    private val now: Long = Calendar.getInstance().apply {
        set(2024, Calendar.JUNE, 15, 10, 30, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun day(year: Int, month: Int, dayOfMonth: Int): Long =
        Calendar.getInstance().apply {
            set(year, month - 1, dayOfMonth, 0, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private val todayStart: Long get() = DateUtils.startOfDay(now)

    // ==================== computeReminderLeadTimeModel ====================

    @Test
    fun `future end date anchors the left edge at today`() {
        // Started months ago, ends 30 days after the fixed "now".
        val model = computeReminderLeadTimeModel(
            startDate = day(2024, 1, 1),
            endDate = day(2024, 7, 15),
            nowMillis = now
        )
        assertNotNull(model)
        assertEquals("left anchor must be start-of-day of now", todayStart, model!!.leftAnchor)
        assertEquals(30L, model.totalDays)
    }

    @Test
    fun `end date one day after today yields a single-step slider`() {
        val model = computeReminderLeadTimeModel(todayStart, day(2024, 6, 16), now)
        assertNotNull(model)
        assertEquals(1L, model!!.totalDays)
        assertEquals(todayStart, model.leftAnchor)
    }

    @Test
    fun `end date today is degenerate (slider hidden)`() {
        // Contract ends TODAY: nothing to schedule — endDate == left anchor.
        assertNull(computeReminderLeadTimeModel(day(2024, 1, 1), todayStart, now))
        // Also degenerate when "now" is later in the day than a midnight endDate.
        assertNull(
            computeReminderLeadTimeModel(
                day(2024, 1, 1),
                Calendar.getInstance().apply {
                    timeInMillis = todayStart
                    set(Calendar.HOUR_OF_DAY, 23)
                }.timeInMillis,
                now
            )
        )
    }

    @Test
    fun `end date in the past is degenerate (slider hidden)`() {
        assertNull(computeReminderLeadTimeModel(day(2024, 1, 1), day(2024, 6, 1), now))
        assertNull(computeReminderLeadTimeModel(day(2024, 6, 10), day(2024, 6, 14), now))
    }

    @Test
    fun `future start date anchors the left edge at the start`() {
        // Contract not started yet: left edge is the future start, not today.
        val start = day(2024, 8, 1)
        val end = day(2024, 8, 11)
        val model = computeReminderLeadTimeModel(start, end, now)
        assertNotNull(model)
        assertEquals("left anchor must be start-of-day of the future start", DateUtils.startOfDay(start), model!!.leftAnchor)
        assertEquals(10L, model.totalDays)
    }

    @Test
    fun `start later on the same day as now still anchors at today`() {
        // start = 15 June 2024 18:00 (after "now" at 10:30) — same calendar
        // day, so startOfDay(start) == startOfDay(now), which is NOT > today.
        val sameDayLater = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 18)
        }.timeInMillis
        val model = computeReminderLeadTimeModel(sameDayLater, day(2024, 6, 25), now)
        assertNotNull(model)
        assertEquals(todayStart, model!!.leftAnchor)
        assertEquals(10L, model.totalDays)
    }

    @Test
    fun `end before a future start is degenerate`() {
        // End lies before the (future) start => end < left anchor => hidden.
        assertNull(computeReminderLeadTimeModel(day(2024, 8, 1), day(2024, 7, 1), now))
    }

    @Test
    fun `sentinel and absurd dates are degenerate (ANR guard)`() {
        // DateUtils.daysBetween walks day-by-day toward the target date, so
        // sentinel/absurd inputs must be rejected BEFORE the loop can run
        // toward them (computeReminderLeadTimeModel horizon guard).
        assertNull("Long.MAX_VALUE (INDEFINITE sentinel)", computeReminderLeadTimeModel(day(2024, 1, 1), Long.MAX_VALUE, now))
        assertNull("Long.MIN_VALUE", computeReminderLeadTimeModel(day(2024, 1, 1), Long.MIN_VALUE, now))
        assertNull("absurd future start", computeReminderLeadTimeModel(Long.MAX_VALUE, day(2024, 7, 15), now))
        val beyond20Years = now + 21L * 365L * 24L * 60L * 60L * 1000L
        assertNull("end beyond the 20-year horizon", computeReminderLeadTimeModel(day(2024, 1, 1), beyond20Years, now))
        assertNull("start beyond the 20-year horizon", computeReminderLeadTimeModel(beyond20Years, day(2024, 7, 15), now))
        // Within the horizon the model is still computed normally.
        assertNotNull(
            "end ~9.5 years out is inside the horizon",
            computeReminderLeadTimeModel(day(2024, 1, 1), day(2034, 1, 1), now)
        )
    }

    @Test
    fun `mapping normalizes intra-day timestamps`() {
        // startOfDay normalization: 23:59 end still counts as that calendar day.
        val lateEnd = Calendar.getInstance().apply {
            timeInMillis = day(2024, 7, 15)
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
        }.timeInMillis
        val model = computeReminderLeadTimeModel(day(2024, 1, 1), lateEnd, now)
        assertEquals(30L, model!!.totalDays)
    }

    // ==================== leadTimeSliderPosition (daysBefore -> position) ====================

    @Test
    fun `position maps the right edge to zero lead and the left edge to full lead`() {
        val totalDays = 30L
        // Right edge (expiry day) => 0 days before.
        assertEquals(30, leadTimeSliderPosition(totalDays, 0))
        // Left edge => totalDays days before.
        assertEquals(0, leadTimeSliderPosition(totalDays, 30))
        assertEquals(15, leadTimeSliderPosition(totalDays, 15))
    }

    @Test
    fun `position clamps out-of-range daysBefore`() {
        val totalDays = 30L
        // Beyond the full span => clamped to the left edge (max lead).
        assertEquals(0, leadTimeSliderPosition(totalDays, 45))
        assertEquals(0, leadTimeSliderPosition(totalDays, Int.MAX_VALUE))
        // Negative lead => clamped to the right edge (0 days before).
        assertEquals(30, leadTimeSliderPosition(totalDays, -5))
        assertEquals(30, leadTimeSliderPosition(totalDays, Int.MIN_VALUE))
    }

    @Test
    fun `single-day slider only has two positions`() {
        val totalDays = 1L
        assertEquals(1, leadTimeSliderPosition(totalDays, 0))
        assertEquals(0, leadTimeSliderPosition(totalDays, 1))
        // daysBefore beyond the span clamps to the left edge (max lead).
        assertEquals(0, leadTimeSliderPosition(totalDays, 2))
        // Negative daysBefore clamps to 0 => RIGHT edge (expiry day).
        assertEquals(1, leadTimeSliderPosition(totalDays, -3))
    }

    // ==================== leadTimeDaysBefore (position -> daysBefore) ====================

    @Test
    fun `daysBefore maps the left edge to full lead and the right edge to zero`() {
        val totalDays = 30L
        assertEquals(30, leadTimeDaysBefore(totalDays, 0L))
        assertEquals(0, leadTimeDaysBefore(totalDays, 30L))
        assertEquals(15, leadTimeDaysBefore(totalDays, 15L))
    }

    @Test
    fun `daysBefore clamps positions outside the slider range`() {
        val totalDays = 30L
        // Position left of the slider => still the max lead, never negative.
        assertEquals(30, leadTimeDaysBefore(totalDays, -2L))
        assertEquals(30, leadTimeDaysBefore(totalDays, Long.MIN_VALUE))
        // Position right of the expiry edge => 0 days before, never negative.
        assertEquals(0, leadTimeDaysBefore(totalDays, 35L))
        assertEquals(0, leadTimeDaysBefore(totalDays, Long.MAX_VALUE))
    }

    // ==================== clampLeadTimeToWindow (composable invariant) ====================

    @Test
    fun `clamp saturates an over-long configured lead to the remaining window`() {
        // Spotify case: configured 7 days before expiry, contract ends in 3.
        // The effective lead must saturate at totalDays so the thumb, label
        // and preview can never point at a past date.
        val totalDays = 3L
        assertEquals(3, clampLeadTimeToWindow(totalDays, 7))
        assertEquals(3, clampLeadTimeToWindow(totalDays, Int.MAX_VALUE))
        assertEquals(3, clampLeadTimeToWindow(totalDays, totalDays.toInt()))
        // Within the window the value is unchanged.
        assertEquals(2, clampLeadTimeToWindow(totalDays, 2))
        assertEquals(0, clampLeadTimeToWindow(totalDays, 0))
        // Negatives stay 0 (remind ON the end date) — never negative.
        assertEquals(0, clampLeadTimeToWindow(totalDays, -5))
        assertEquals(0, clampLeadTimeToWindow(totalDays, Int.MIN_VALUE))
    }

    @Test
    fun `clamped lead still round-trips through the slider mapping`() {
        val totalDays = 30L
        // Saturated lead maps to the LEFT edge; the inverse of that position
        // is the full span, so a save without dragging persists the
        // window-clamped value (30 days before expiry), never a past date.
        assertEquals(0, leadTimeSliderPosition(totalDays, clampLeadTimeToWindow(totalDays, 45)))
        assertEquals(30, leadTimeDaysBefore(totalDays, leadTimeSliderPosition(totalDays, clampLeadTimeToWindow(totalDays, 45)).toLong()))
        // Lead 0 (remind ON the end date) maps to the RIGHT edge; the
        // inverse of that position is 0 days before expiry.
        assertEquals(30, leadTimeSliderPosition(totalDays, clampLeadTimeToWindow(totalDays, 0)))
        assertEquals(0, leadTimeDaysBefore(totalDays, leadTimeSliderPosition(totalDays, 0).toLong()))
    }

    @Test
    fun `position and daysBefore are inverse over the valid range`() {
        val totalDays = 30L
        for (d in 0..30) {
            val p = leadTimeSliderPosition(totalDays, d)
            assertEquals("round-trip daysBefore=$d", d, leadTimeDaysBefore(totalDays, p.toLong()))
        }
        for (p in 0..30) {
            val d = leadTimeDaysBefore(totalDays, p.toLong())
            assertEquals("round-trip position=$p", p, leadTimeSliderPosition(totalDays, d))
        }
    }

    @Test
    fun `label invariant - leadDays equals daysBetween of the computed reminder date`() {
        // The composable's label uses reminderDate = leftAnchor + position and
        // leadDays = daysBetween(reminderDate, startOfDay(endDate)); the pure
        // mapping must agree with it at every slider position.
        val start = day(2024, 1, 1)
        val end = day(2024, 7, 15)
        val model = computeReminderLeadTimeModel(start, end, now)!!
        assertEquals(30L, model.totalDays)
        for (p in 0..30) {
            val reminderDate = DateUtils.shiftDays(model.leftAnchor, p)
            val labelLead = DateUtils.daysBetween(reminderDate, DateUtils.startOfDay(end))
                .coerceAtLeast(0L).toInt()
            assertEquals(
                "position $p must agree between the label formula and leadTimeDaysBefore",
                labelLead,
                leadTimeDaysBefore(model.totalDays, p.toLong())
            )
        }
        // Right edge is the expiry day itself => 0 days before; left edge
        // (today) is the full span => 30 days before.
        assertEquals(0, leadTimeDaysBefore(model.totalDays, 30L))
        assertEquals(30, leadTimeDaysBefore(model.totalDays, 0L))
        assertTrue(
            "slider must expose at least two discrete positions when totalDays > 0",
            model.totalDays >= 1L
        )
    }
}