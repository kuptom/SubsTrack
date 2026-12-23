package com.substrack.util

import com.substrack.util.NotificationHelper.ReminderTemplate
import com.substrack.util.NotificationHelper.reminderTemplateFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Pins the daysLeft -> body-template decision table of
 * NotificationHelper.buildReminderMessage (extracted into the pure function
 * [NotificationHelper.reminderTemplateFor], same mapping, no behaviour change).
 *
 * Spec table:
 *  - daysLeft < 0   -> ENDED      (notification_message_ended)
 *  - daysLeft == 0  -> FINAL      (notification_message_final — "ends today")
 *  - daysLeft 1..6  -> SOON       (notification_message_soon plural)
 *  - daysLeft 7..13 -> WEEK_7     (notification_message_7 plural)
 *  - daysLeft 14..29-> FORTNIGHT_14 (notification_message_14 plural)
 *  - daysLeft >= 30 -> GENERAL    (notification_message_general plural)
 */
class NotificationReminderTemplateTest {

    /** Required daysLeft values from the task spec. */
    private val specDaysLeft = listOf(-1, 0, 1, 2, 3, 6, 7, 13, 14, 29, 30, 45)

    private val specExpected = mapOf(
        -1 to ReminderTemplate.ENDED,
        0 to ReminderTemplate.FINAL,
        1 to ReminderTemplate.SOON,
        2 to ReminderTemplate.SOON,
        3 to ReminderTemplate.SOON,
        6 to ReminderTemplate.SOON,
        7 to ReminderTemplate.WEEK_7,
        13 to ReminderTemplate.WEEK_7,
        14 to ReminderTemplate.FORTNIGHT_14,
        29 to ReminderTemplate.FORTNIGHT_14,
        30 to ReminderTemplate.GENERAL,
        45 to ReminderTemplate.GENERAL
    )

    @Test
    fun `spec daysLeft values map to the expected templates`() {
        for (daysLeft in specDaysLeft) {
            assertEquals(
                "daysLeft=$daysLeft",
                specExpected.getValue(daysLeft),
                reminderTemplateFor(daysLeft)
            )
        }
    }

    @Test
    fun `daysLeft 1 and 2 never map to FINAL`() {
        // Invariant 1: only daysLeft == 0 may say "ends today".
        for (daysLeft in listOf(1, 2, 3)) {
            assertNotEquals(
                "daysLeft=$daysLeft must not use the 'ends today' template",
                ReminderTemplate.FINAL,
                reminderTemplateFor(daysLeft)
            )
        }
    }

    @Test
    fun `daysLeft 0 is the ONLY value mapping to FINAL`() {
        // Invariant 2: FINAL is exclusive to daysLeft == 0.
        for (daysLeft in -500..500) {
            if (daysLeft == 0) {
                assertEquals(ReminderTemplate.FINAL, reminderTemplateFor(daysLeft))
            } else {
                assertNotEquals(
                    "daysLeft=$daysLeft must not use the 'ends today' template",
                    ReminderTemplate.FINAL,
                    reminderTemplateFor(daysLeft)
                )
            }
        }
    }

    @Test
    fun `full range matches an independent reference implementation`() {
        // Invariant 3: exhaustive pin of the decision table over a wide range,
        // checked against a freshly written reference of the spec (not a copy of
        // the production when-chain).
        for (daysLeft in -500..500) {
            val expected = when (daysLeft) {
                in Int.MIN_VALUE..-1 -> ReminderTemplate.ENDED
                0 -> ReminderTemplate.FINAL
                in 1..6 -> ReminderTemplate.SOON
                in 7..13 -> ReminderTemplate.WEEK_7
                in 14..29 -> ReminderTemplate.FORTNIGHT_14
                else -> ReminderTemplate.GENERAL
            }
            assertEquals("daysLeft=$daysLeft", expected, reminderTemplateFor(daysLeft))
        }
    }

    @Test
    fun `extreme values stay within their bucket`() {
        assertEquals(ReminderTemplate.ENDED, reminderTemplateFor(Int.MIN_VALUE))
        assertEquals(ReminderTemplate.ENDED, reminderTemplateFor(-100))
        assertEquals(ReminderTemplate.GENERAL, reminderTemplateFor(30))
        assertEquals(ReminderTemplate.GENERAL, reminderTemplateFor(Int.MAX_VALUE))
    }

    @Test
    fun `every template is reachable and distinct`() {
        val templates = ReminderTemplate.values().toList()
        // Each template must be produced by at least one of the spec daysLeft values,
        // and no two spec buckets may share a template.
        val produced = specDaysLeft.map { reminderTemplateFor(it) }.toSet()
        assertEquals(ReminderTemplate.values().size, produced.size)
        assertEquals(templates.toSet(), produced)
    }
}