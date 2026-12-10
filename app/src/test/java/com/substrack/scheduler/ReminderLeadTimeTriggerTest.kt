package com.substrack.scheduler

import com.substrack.data.ContractDurationType
import com.substrack.data.ReminderPhase
import com.substrack.data.ReminderType
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionStatus
import com.substrack.data.getContractExpirationDate
import com.substrack.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Unit tests for [ReminderScheduler.getPhaseTriggerMillis] with reminderType-aware
 * lead times. Follows the pure-JVM patterns of NotificationSystemTest
 * (DateUtils.shiftDays + normalized start-of-day expiry).
 *
 * offsetDays = phase.leadTimeOffsetDays(leadDays) when leadDays > 0 — the first day
 * each phase applies per ReminderPhase.phaseForLeadTime (ceil of the fraction
 * boundaries), otherwise the legacy fixed 30/14/7/3/0 thresholds.
 */
class ReminderLeadTimeTriggerTest {

    private val DAY_MS = 86_400_000L
    private val HOUR_MS = 3_600_000L

    /** SPECIFIC_DATE subscription ending [daysFromNow] days from now. */
    private fun subEndingIn(
        daysFromNow: Int,
        reminderType: ReminderType = ReminderType.SIXTY_DAYS,
        customReminderDays: Int? = null,
        remindersEnabled: Boolean = true
    ): Subscription {
        val endDate = System.currentTimeMillis() + daysFromNow * DAY_MS
        return Subscription(
            name = "LeadTimeTriggerTest",
            status = SubscriptionStatus.ACTIVE,
            remindersEnabled = remindersEnabled,
            reminderType = reminderType,
            customReminderDays = customReminderDays,
            contractDurationType = ContractDurationType.SPECIFIC_DATE,
            contractEndDate = endDate,
            startDate = endDate - 90L * DAY_MS
        )
    }

    private fun normalizedExpiry(endDate: Long): Long = DateUtils.startOfDay(endDate)

    // ── SIXTY_DAYS: offsets from phaseForLeadTime fraction boundaries ──

    @Test
    fun `SIXTY_DAYS WARN_30 trigger is expiry minus 60 days`() {
        val endDate = System.currentTimeMillis() + 100L * DAY_MS
        val sub = subEndingIn(100, ReminderType.SIXTY_DAYS)
        assertEquals(
            DateUtils.shiftDays(normalizedExpiry(endDate), -60),
            ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.WARN_30)
        )
    }

    @Test
    fun `SIXTY_DAYS escalation triggers are 30, 15, 10 and 0 days before expiry`() {
        val endDate = System.currentTimeMillis() + 100L * DAY_MS
        val sub = subEndingIn(100, ReminderType.SIXTY_DAYS)
        val expiry = normalizedExpiry(endDate)
        // WARN_14: ceil(60 * 0.5) = 30 — first day the WARN_14 fraction applies
        assertEquals(DateUtils.shiftDays(expiry, -30), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.WARN_14))
        // URGENT: ceil(60 * 0.25) = 15
        assertEquals(DateUtils.shiftDays(expiry, -15), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.URGENT))
        // CRITICAL: ceil(60 / 6) = 10
        assertEquals(DateUtils.shiftDays(expiry, -10), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.CRITICAL))
        // FINAL: 0 → start-of-day of the expiry day
        assertEquals(expiry, ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.FINAL))
    }

    // ── THIRTY_DAYS: offsets equal the legacy thresholds ────────────

    @Test
    fun `THIRTY_DAYS triggers are 30, 15, 8, 5 and 0 days before expiry`() {
        val endDate = System.currentTimeMillis() + 100L * DAY_MS
        val sub = subEndingIn(100, ReminderType.THIRTY_DAYS)
        val expiry = normalizedExpiry(endDate)
        assertEquals(DateUtils.shiftDays(expiry, -30), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.WARN_30))
        // WARN_14: ceil(30 * 0.5) = 15
        assertEquals(DateUtils.shiftDays(expiry, -15), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.WARN_14))
        // URGENT: ceil(30 * 0.25) = ceil(7.5) = 8
        assertEquals(DateUtils.shiftDays(expiry, -8), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.URGENT))
        // CRITICAL: ceil(30 / 6) = 5
        assertEquals(DateUtils.shiftDays(expiry, -5), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.CRITICAL))
        assertEquals(expiry, ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.FINAL))
    }

    // ── ONE_WEEK scales down ────────────────────────────────────────

    @Test
    fun `ONE_WEEK triggers are 7, 4, 2, 2 and 0 days before expiry`() {
        val endDate = System.currentTimeMillis() + 100L * DAY_MS
        val sub = subEndingIn(100, ReminderType.ONE_WEEK)
        val expiry = normalizedExpiry(endDate)
        // WARN_30: leadDays = 7
        assertEquals(DateUtils.shiftDays(expiry, -7), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.WARN_30))
        // WARN_14: ceil(7 * 0.5) = ceil(3.5) = 4
        assertEquals(DateUtils.shiftDays(expiry, -4), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.WARN_14))
        // URGENT: ceil(7 * 0.25) = ceil(1.75) = 2
        assertEquals(DateUtils.shiftDays(expiry, -2), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.URGENT))
        // CRITICAL: ceil(7 / 6) = 2 — the CRITICAL window [7/6, 7/4) contains no
        // integer day, so CRITICAL is unreachable from phaseForLeadTime at
        // leadDays=7 and the trigger coincides with the URGENT day.
        assertEquals(DateUtils.shiftDays(expiry, -2), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.CRITICAL))
        assertEquals(expiry, ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.FINAL))
    }

    // ── CUSTOM with explicit days ───────────────────────────────────

    @Test
    fun `CUSTOM with customReminderDays scales the offsets`() {
        val endDate = System.currentTimeMillis() + 100L * DAY_MS
        val sub = subEndingIn(100, ReminderType.CUSTOM, customReminderDays = 45)
        val expiry = normalizedExpiry(endDate)
        // WARN_30: leadDays = 45
        assertEquals(DateUtils.shiftDays(expiry, -45), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.WARN_30))
        // WARN_14: ceil(45 * 0.5) = ceil(22.5) = 23
        assertEquals(DateUtils.shiftDays(expiry, -23), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.WARN_14))
        // URGENT: ceil(45 * 0.25) = ceil(11.25) = 12
        assertEquals(DateUtils.shiftDays(expiry, -12), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.URGENT))
        // CRITICAL: ceil(45 / 6) = ceil(7.5) = 8
        assertEquals(DateUtils.shiftDays(expiry, -8), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.CRITICAL))
        assertEquals(expiry, ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.FINAL))
    }

    // ── legacy fallback: CUSTOM without customReminderDays ──────────

    @Test
    fun `CUSTOM without customReminderDays falls back to legacy fixed thresholds`() {
        val endDate = System.currentTimeMillis() + 100L * DAY_MS
        val sub = subEndingIn(100, ReminderType.CUSTOM, customReminderDays = null)
        val expiry = normalizedExpiry(endDate)
        assertEquals(DateUtils.shiftDays(expiry, -30), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.WARN_30))
        assertEquals(DateUtils.shiftDays(expiry, -14), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.WARN_14))
        assertEquals(DateUtils.shiftDays(expiry, -7), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.URGENT))
        assertEquals(DateUtils.shiftDays(expiry, -3), ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.CRITICAL))
        assertEquals(expiry, ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.FINAL))
    }

    // ── past-trigger guard ──────────────────────────────────────────

    @Test
    fun `returns null when the computed trigger is in the past`() {
        // Contract ended an hour ago — every phase's trigger is in the past.
        val sub = subEndingIn(0).copy(
            contractEndDate = System.currentTimeMillis() - HOUR_MS
        )
        for (phase in ReminderPhase.values()) {
            assertNull("phase $phase should return null for past trigger", ReminderScheduler.getPhaseTriggerMillis(sub, phase))
        }
    }

    @Test
    fun `SIXTY_DAYS triggers in the past are null when expiry is 30 days away`() {
        // Expiry in 30 days: WARN_30 (−60d) is in the past → null. WARN_14
        // (−30d) lands on start-of-day today, which has already passed → null.
        // URGENT (−15d) and CRITICAL (−10d) are still in the future.
        val sub = subEndingIn(30, ReminderType.SIXTY_DAYS)
        assertNull(ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.WARN_30))
        assertNull(ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.WARN_14))
        assertEquals(
            DateUtils.shiftDays(normalizedExpiry(sub.getContractExpirationDate()), -15),
            ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.URGENT)
        )
        assertEquals(
            DateUtils.shiftDays(normalizedExpiry(sub.getContractExpirationDate()), -10),
            ReminderScheduler.getPhaseTriggerMillis(sub, ReminderPhase.CRITICAL)
        )
    }

    // ── INDEFINITE / disabled → null ────────────────────────────────

    @Test
    fun `INDEFINITE contract returns null for every phase`() {
        val sub = subEndingIn(50, ReminderType.SIXTY_DAYS).copy(
            contractDurationType = ContractDurationType.INDEFINITE,
            contractEndDate = null
        )
        for (phase in ReminderPhase.values()) {
            assertNull("INDEFINITE should return null for $phase", ReminderScheduler.getPhaseTriggerMillis(sub, phase))
        }
    }

    @Test
    fun `disabled reminders return null for every phase`() {
        val sub = subEndingIn(100, ReminderType.SIXTY_DAYS, remindersEnabled = false)
        for (phase in ReminderPhase.values()) {
            assertNull("disabled reminders should return null for $phase", ReminderScheduler.getPhaseTriggerMillis(sub, phase))
        }
    }
}