package com.substrack

import com.substrack.data.ContractDurationType
import com.substrack.data.Subscription
import com.substrack.data.getContractExpirationDate
import com.substrack.data.prolongedByContractPeriod
import com.substrack.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * Unit tests for [Subscription.prolongedByContractPeriod] — the "prolong by
 * one full contract period" extension used by the automatic PROLONGATE
 * notification action and by the suggested end date of the prolong dialog.
 *
 * Pure data-layer tests — no ViewModel, no Robolectric. All date math in the
 * assertions goes through [DateUtils] (startOfDay / shiftDays /
 * contractParamsToEndDate), never raw millisecond arithmetic.
 */
class SubscriptionTest {

    /** Local start-of-day for a fixed calendar date. [month] is 1-based. */
    private fun localMidnight(year: Int, month: Int, day: Int): Long {
        return Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day)
        }.timeInMillis
    }

    private fun base(
        type: ContractDurationType,
        value: Int,
        startDate: Long,
        contractEndDate: Long? = null
    ) = Subscription(
        id = 1L,
        name = "period-test",
        startDate = startDate,
        contractDurationType = type,
        contractDurationValue = value,
        contractEndDate = contractEndDate
    )

    // ────────────────────────────────────────────────────────────
    // MONTHS / YEARS / DAYS — the value doubles, end date follows
    // ────────────────────────────────────────────────────────────

    @Test
    fun `MONTHS contract is extended by its full length in months`() {
        val start = localMidnight(2026, 3, 10)
        val sub = base(ContractDurationType.MONTHS, 12, start)

        val prolonged = sub.prolongedByContractPeriod()

        assertEquals(24, prolonged.contractDurationValue)
        assertEquals(
            "end date must be start + 24 months",
            DateUtils.contractParamsToEndDate(start, ContractDurationType.MONTHS, 24, null),
            prolonged.getContractExpirationDate()
        )
    }

    @Test
    fun `MONTHS 12 contract gains exactly twelve months`() {
        val start = localMidnight(2026, 1, 15)
        val sub = base(ContractDurationType.MONTHS, 12, start)

        val prolonged = sub.prolongedByContractPeriod()

        assertEquals(24, prolonged.contractDurationValue)
        // Original 12 months + the added 12-month period = start + 24 months.
        val expected = Calendar.getInstance().apply {
            timeInMillis = start
            add(Calendar.MONTH, 24)
        }.timeInMillis
        assertEquals(expected, prolonged.getContractExpirationDate())
    }

    @Test
    fun `YEARS contract is extended by its full length in years`() {
        val start = localMidnight(2026, 6, 1)
        val sub = base(ContractDurationType.YEARS, 2, start)

        val prolonged = sub.prolongedByContractPeriod()

        assertEquals(4, prolonged.contractDurationValue)
        // Original 2 years + the added 2-year period = start + 4 years.
        val expected = Calendar.getInstance().apply {
            timeInMillis = start
            add(Calendar.YEAR, 4)
        }.timeInMillis
        assertEquals(expected, prolonged.getContractExpirationDate())
    }

    @Test
    fun `DAYS contract is extended by its full length in days`() {
        val start = localMidnight(2026, 1, 1)
        val sub = base(ContractDurationType.DAYS, 365, start)

        val prolonged = sub.prolongedByContractPeriod()

        assertEquals(730, prolonged.contractDurationValue)
        assertEquals(
            "end date must be start + 730 days",
            DateUtils.shiftDays(start, 730),
            prolonged.getContractExpirationDate()
        )
    }

    // ────────────────────────────────────────────────────────────
    // SPECIFIC_DATE — end shifted by the contract's length in days
    // ────────────────────────────────────────────────────────────

    @Test
    fun `SPECIFIC_DATE end date is shifted by the contract length in days`() {
        val start = localMidnight(2026, 1, 6)
        val end = localMidnight(2026, 2, 20) // 45-day contract
        val sub = base(ContractDurationType.SPECIFIC_DATE, 0, start, end)

        val prolonged = sub.prolongedByContractPeriod()

        assertEquals(ContractDurationType.SPECIFIC_DATE, prolonged.contractDurationType)
        assertEquals(0, prolonged.contractDurationValue)
        assertEquals(
            "new end must be old end + 45 days",
            DateUtils.shiftDays(end, 45),
            prolonged.getContractExpirationDate()
        )
    }

    @Test
    fun `SPECIFIC_DATE with non-positive period length is a no-op`() {
        // Zero/negative span (end <= start): periodDays <= 0 must not move the end.
        val start = localMidnight(2020, 2, 1)
        val end = localMidnight(2020, 1, 1) // ends before it starts
        val sub = base(ContractDurationType.SPECIFIC_DATE, 0, start, end)

        val prolonged = sub.prolongedByContractPeriod()

        assertEquals(end, prolonged.getContractExpirationDate())
    }

    // ────────────────────────────────────────────────────────────
    // INDEFINITE — no-op
    // ────────────────────────────────────────────────────────────

    @Test
    fun `INDEFINITE contract is returned unchanged`() {
        val sub = base(ContractDurationType.INDEFINITE, 1, localMidnight(2026, 1, 1))

        val prolonged = sub.prolongedByContractPeriod()

        assertSame("INDEFINITE must be a no-op", sub, prolonged)
    }

    // ────────────────────────────────────────────────────────────
    // Marker clearing + start-of-day normalization
    // ────────────────────────────────────────────────────────────

    @Test
    fun `prolongation clears lastNotifiedDate and dismissedUntil`() {
        val start = localMidnight(2026, 1, 1)
        val sub = base(ContractDurationType.MONTHS, 1, start).copy(
            lastNotifiedDate = System.currentTimeMillis(),
            dismissedUntil = System.currentTimeMillis() + 86_400_000L
        )

        val prolonged = sub.prolongedByContractPeriod()

        assertNull("lastNotifiedDate must be cleared", prolonged.lastNotifiedDate)
        assertNull("dismissedUntil must be cleared", prolonged.dismissedUntil)
    }

    @Test
    fun `result end date is start-of-day normalized and round-trips`() {
        // startDate carrying a time-of-day component must not leak into the
        // computed end date — it has to round-trip through
        // DateUtils.contractParamsToEndDate.
        val startWithTime = localMidnight(2026, 5, 10) + 23 * 3_600_000L + 59 * 60_000L
        val sub = base(ContractDurationType.MONTHS, 6, startWithTime)

        val prolonged = sub.prolongedByContractPeriod()

        val end = prolonged.getContractExpirationDate()
        assertEquals("end must equal start-of-day + 12 months", DateUtils.startOfDay(end), end)
        assertEquals(
            "end must round-trip through contractParamsToEndDate",
            end,
            DateUtils.contractParamsToEndDate(
                prolonged.startDate,
                prolonged.contractDurationType,
                prolonged.contractDurationValue,
                prolonged.contractEndDate
            )
        )
        assertTrue("end must be strictly in the future relative to start", end > startWithTime)
    }
}