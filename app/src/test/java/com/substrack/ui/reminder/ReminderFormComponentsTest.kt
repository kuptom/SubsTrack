package com.substrack.ui.reminder

import com.substrack.data.ReminderIntervalUnit
import com.substrack.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar

/**
 * Unit tests for the shared reminder-form logic in ReminderFormComponents:
 *
 *  - [ReminderFormState.intervalRange] per-unit validation bounds
 *    (DAYS 1–365, WEEKS 1–52, MONTHS 1–60, YEARS 1–10);
 *  - [ReminderFormState.clampedInterval] magnitude clamping;
 *  - [computeReminderPreviewMillis]: periodic vs. finite preview, hour-of-day
 *    application, and the edge cases where the preview must be hidden
 *    (endDate null / MAX_VALUE, invalid periodic interval).
 *
 * Pure-JVM tests — no Compose runtime involved (only the plain functions).
 */
class ReminderFormComponentsTest {

    private fun todayStart(): Long = DateUtils.startOfDay(System.currentTimeMillis())

    private fun dayFromToday(days: Int): Long = DateUtils.shiftDays(todayStart(), days)

    private fun atHour(dayMillis: Long, hour: Int): Long =
        Calendar.getInstance().apply {
            timeInMillis = DateUtils.startOfDay(dayMillis)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    // ==================== intervalRange validation ====================

    @Test
    fun `intervalRange per unit`() {
        assertEquals(1..365, ReminderFormState.intervalRange(ReminderIntervalUnit.DAYS))
        assertEquals(1..52, ReminderFormState.intervalRange(ReminderIntervalUnit.WEEKS))
        assertEquals(1..60, ReminderFormState.intervalRange(ReminderIntervalUnit.MONTHS))
        assertEquals(1..10, ReminderFormState.intervalRange(ReminderIntervalUnit.YEARS))
    }

    @Test
    fun `clampedInterval clamps into the unit range (non-positive coerces up to 1)`() {
        // NOTE on the actual contract: coerceIn(range) already lifts any
        // non-positive value to the range floor (1), so the trailing
        // takeIf { it > 0 } never fires — 0/-5 clamp to 1, they are NOT
        // rejected. (Only a null interval stays null.) Reported as a docs/
        // dead-code discrepancy in the task summary.
        assertEquals(1, ReminderFormState(intervalValue = 0, intervalUnit = ReminderIntervalUnit.MONTHS).clampedInterval())
        assertEquals(1, ReminderFormState(intervalValue = -5, intervalUnit = ReminderIntervalUnit.WEEKS).clampedInterval())
        // Above range => clamped down to the upper bound.
        assertEquals(365, ReminderFormState(intervalValue = 999, intervalUnit = ReminderIntervalUnit.DAYS).clampedInterval())
        assertEquals(52, ReminderFormState(intervalValue = 999, intervalUnit = ReminderIntervalUnit.WEEKS).clampedInterval())
        assertEquals(60, ReminderFormState(intervalValue = 999, intervalUnit = ReminderIntervalUnit.MONTHS).clampedInterval())
        assertEquals(10, ReminderFormState(intervalValue = 999, intervalUnit = ReminderIntervalUnit.YEARS).clampedInterval())
        // In range => unchanged.
        assertEquals(30, ReminderFormState(intervalValue = 30, intervalUnit = ReminderIntervalUnit.DAYS).clampedInterval())
        // Unset => null (the ONLY case that hides the preview).
        assertNull(ReminderFormState(intervalValue = null).clampedInterval())
    }

    // ==================== computeReminderPreviewMillis: periodic ====================

    @Test
    fun `periodic preview is anniversary minus lead at the selected hour`() {
        val startDate = dayFromToday(40)
        val state = ReminderFormState(daysBefore = 14, intervalValue = 3, intervalUnit = ReminderIntervalUnit.MONTHS, timeHour = 9)
        val preview = computeReminderPreviewMillis(startDate, null, isIndefinite = true, state = state)
        assertEquals(atHour(DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14), 9), preview)
    }

    @Test
    fun `periodic preview works for every unit`() {
        val startDate = dayFromToday(40)
        for (unit in ReminderIntervalUnit.entries) {
            val state = ReminderFormState(daysBefore = 7, intervalValue = 2, intervalUnit = unit, timeHour = 12)
            val preview = computeReminderPreviewMillis(startDate, null, isIndefinite = true, state = state)
            assertEquals("unit=$unit", atHour(DateUtils.shiftDays(DateUtils.startOfDay(startDate), -7), 12), preview)
        }
    }

    @Test
    fun `periodic preview is hidden only when interval is null (non-positive clamps to 1)`() {
        val startDate = dayFromToday(40)
        // null => no periodic model => preview hidden.
        assertNull(computeReminderPreviewMillis(startDate, null, true, ReminderFormState(intervalValue = null)))
        // 0 / negative clamp UP to the range floor (1) per clampedInterval's
        // actual contract, so the preview IS computed with a 1-period interval.
        val zeroPreview = computeReminderPreviewMillis(startDate, null, true, ReminderFormState(daysBefore = 14, intervalValue = 0, timeHour = 12))
        assertEquals(atHour(DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14), 12), zeroPreview)
        val negativePreview = computeReminderPreviewMillis(startDate, null, true, ReminderFormState(daysBefore = 14, intervalValue = -3, timeHour = 12))
        assertEquals(atHour(DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14), 12), negativePreview)
    }

    @Test
    fun `periodic preview clamps the interval magnitude into the unit range`() {
        // 999 MONTHS clamps to 60 — still a valid periodic preview.
        val startDate = dayFromToday(40)
        val state = ReminderFormState(daysBefore = 14, intervalValue = 999, intervalUnit = ReminderIntervalUnit.MONTHS, timeHour = 12)
        val preview = computeReminderPreviewMillis(startDate, null, true, state)
        assertEquals(atHour(DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14), 12), preview)
    }

    // ==================== computeReminderPreviewMillis: finite ====================

    @Test
    fun `finite preview is expiry minus lead at the selected hour`() {
        val endDate = dayFromToday(40)
        val state = ReminderFormState(daysBefore = 14, timeHour = 9)
        val preview = computeReminderPreviewMillis(dayFromToday(-90), endDate, isIndefinite = false, state = state)
        assertEquals(atHour(DateUtils.shiftDays(DateUtils.startOfDay(endDate), -14), 9), preview)
    }

    @Test
    fun `finite preview is hidden when endDate is null or MAX_VALUE`() {
        val state = ReminderFormState(daysBefore = 14, timeHour = 12)
        assertNull(computeReminderPreviewMillis(dayFromToday(-90), null, isIndefinite = false, state = state))
        assertNull(computeReminderPreviewMillis(dayFromToday(-90), Long.MAX_VALUE, isIndefinite = false, state = state))
    }

    @Test
    fun `finite preview allows zero lead and corrects negatives to it`() {
        // 0-day semantics (slider right edge): the preview lands ON the expiry
        // day itself. NEGATIVE lead times are corrected to 0, never persisted.
        // (Previously non-positive values were coerced UP to 1 — invalidated by
        // the 0-day slider change.)
        val endDate = dayFromToday(40)
        assertEquals(
            atHour(DateUtils.startOfDay(endDate), 12),
            computeReminderPreviewMillis(dayFromToday(-90), endDate, false, ReminderFormState(daysBefore = 0, timeHour = 12))
        )
        assertEquals(
            atHour(DateUtils.startOfDay(endDate), 12),
            computeReminderPreviewMillis(dayFromToday(-90), endDate, false, ReminderFormState(daysBefore = -5, timeHour = 12))
        )
    }

    @Test
    fun `clampForPersistence floors lead time at zero and keeps valid values`() {
        assertEquals(0, ReminderFormState(daysBefore = 0).clampForPersistence().daysBefore)
        assertEquals(0, ReminderFormState(daysBefore = -5).clampForPersistence().daysBefore)
        assertEquals(14, ReminderFormState(daysBefore = 14).clampForPersistence().daysBefore)
        // Hour coercion unchanged.
        assertEquals(23, ReminderFormState(timeHour = 25).clampForPersistence().timeHour)
        assertEquals(0, ReminderFormState(timeHour = -1).clampForPersistence().timeHour)
        // Minutes snap to the dial's {0, 30} slots.
        assertEquals(0, ReminderFormState(timeMinutes = -5).clampForPersistence().timeMinutes)
        assertEquals(0, ReminderFormState(timeMinutes = 0).clampForPersistence().timeMinutes)
        assertEquals(0, ReminderFormState(timeMinutes = 29).clampForPersistence().timeMinutes)
        assertEquals(30, ReminderFormState(timeMinutes = 30).clampForPersistence().timeMinutes)
        assertEquals(30, ReminderFormState(timeMinutes = 45).clampForPersistence().timeMinutes)
    }

    // ==================== 30-minute dial helpers ====================

    @Test
    fun `dialAngleToMinutesOfDay snaps to 30-minute slots`() {
        // 0° = 12 o'clock = midnight/noon slot (:00).
        assertEquals(0, dialAngleToMinutesOfDay(0.0))
        // 90° = 3 o'clock = 3:00 => 180 minutes.
        assertEquals(180, dialAngleToMinutesOfDay(90.0))
        // 180° = 6 o'clock => 360 minutes.
        assertEquals(360, dialAngleToMinutesOfDay(180.0))
        // 270° = 9 o'clock => 540 minutes.
        assertEquals(540, dialAngleToMinutesOfDay(270.0))
        // Half-hour slots: 15° per 30 minutes => 15° = 30 (:30), 105° = 210 (3:30).
        assertEquals(30, dialAngleToMinutesOfDay(15.0))
        assertEquals(210, dialAngleToMinutesOfDay(105.0))
        // Just past 360° wraps back to 0 (round(23.93) = 24 => slot 0).
        assertEquals(0, dialAngleToMinutesOfDay(359.0))
        // Negative angles normalize clockwise.
        assertEquals(540, dialAngleToMinutesOfDay(-90.0))
        // All 24 slots are multiples of 30 within 0..690.
        for (slot in 0 until 24) {
            val minutes = dialAngleToMinutesOfDay(slot * 15.0)
            assertEquals(slot * 30, minutes)
        }
    }

    @Test
    fun `time12Components and formatTime12 produce locale-independent 12h output`() {
        // Midnight => 12 AM; noon => 12 PM.
        assertEquals(12 to false, time12Components(0, 0))
        assertEquals(12 to true, time12Components(12, 30))
        // Afternoon hours.
        assertEquals(2 to true, time12Components(14, 30))
        assertEquals(9 to false, time12Components(9, 0))
        assertEquals(11 to false, time12Components(11, 30))
        assertEquals(1 to true, time12Components(13, 0))
        // Formatting with supplied labels.
        assertEquals("2:30 PM", formatTime12(14, 30, "AM", "PM"))
        assertEquals("12:00 AM", formatTime12(0, 0, "AM", "PM"))
        assertEquals("12:00 PM", formatTime12(12, 0, "AM", "PM"))
        assertEquals("9:00 AM", formatTime12(9, 0, "AM", "PM"))
    }

    @Test
    fun `finite preview applies the 30-minute component`() {
        val endDate = dayFromToday(40)
        val state = ReminderFormState(daysBefore = 14, timeHour = 14, timeMinutes = 30)
        val preview = computeReminderPreviewMillis(dayFromToday(-90), endDate, isIndefinite = false, state = state)
        val expected = Calendar.getInstance().apply {
            timeInMillis = DateUtils.startOfDay(DateUtils.shiftDays(DateUtils.startOfDay(endDate), -14))
            set(Calendar.HOUR_OF_DAY, 14)
            set(Calendar.MINUTE, 30)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals(expected, preview)
    }

    // ==================== hour handling ====================

    @Test
    fun `hour outside 0-23 is coerced`() {
        val startDate = dayFromToday(40)
        val day = DateUtils.shiftDays(DateUtils.startOfDay(startDate), -14)
        assertEquals(
            atHour(day, 23),
            computeReminderPreviewMillis(startDate, null, true, ReminderFormState(daysBefore = 14, intervalValue = 3, timeHour = 25))
        )
        assertEquals(
            atHour(day, 0),
            computeReminderPreviewMillis(startDate, null, true, ReminderFormState(daysBefore = 14, intervalValue = 3, timeHour = -1))
        )
    }
}