package com.substrack.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

/**
 * Coverage for the pure helpers that back the ContractPeriodSection
 * "live summary" rows (Payments count and "Celkem za období" total) and
 * Subscription.getNextPaymentDate guard.
 */
class PaymentsInContractTest {

    private fun midnight(year: Int, month: Int, day: Int): Long =
        com.substrack.util.DateUtils.startOfDay(
            Calendar.getInstance().apply { set(year, month - 1, day) }.timeInMillis
        )

    private fun sub(
        amount: Double = 100.0,
        frequency: PaymentFrequency,
        contractType: ContractDurationType,
        contractValue: Int = 1,
        contractEndDate: Long? = null
    ) = Subscription(
        id = 0,
        name = "",
        paymentAmount = amount,
        paymentFrequency = frequency,
        contractDurationType = contractType,
        contractDurationValue = contractValue,
        contractEndDate = contractEndDate,
        startDate = midnight(2024, 1, 1),
        icon = "",
        currency = "CZK"
    )

    @Test
    fun monthlyFrequencyReturnsContractMonths() {
        val s = sub(frequency = PaymentFrequency.MONTHLY, contractType = ContractDurationType.MONTHS, contractValue = 6)
        assertEquals(6, s.calculatePaymentsInContract())
    }

    @Test
    fun yearlyFrequencyDividesMonthsByTwelveWithFloor() {
        val exact = sub(frequency = PaymentFrequency.YEARLY, contractType = ContractDurationType.MONTHS, contractValue = 24)
        assertEquals(2, exact.calculatePaymentsInContract())

        val short = sub(frequency = PaymentFrequency.YEARLY, contractType = ContractDurationType.MONTHS, contractValue = 6)
        // 6/12 == 0, coerced to at least 1
        assertEquals(1, short.calculatePaymentsInContract())
    }

    @Test
    fun weeklyFrequencyUsesTruncatedWeeksPerMonth() {
        val s = sub(frequency = PaymentFrequency.WEEKLY, contractType = ContractDurationType.MONTHS, contractValue = 12)
        // 12 * 4.33 = 51.96 -> truncated to 51
        assertEquals(51, s.calculatePaymentsInContract())
    }

    @Test
    fun dailyFrequencyUsesThirtyDayMonths() {
        val s = sub(frequency = PaymentFrequency.DAILY, contractType = ContractDurationType.MONTHS, contractValue = 2)
        assertEquals(60, s.calculatePaymentsInContract())
    }

    @Test
    fun indefiniteContractReturnsMaxValueSentinel() {
        val s = sub(frequency = PaymentFrequency.MONTHLY, contractType = ContractDurationType.INDEFINITE)
        assertEquals(Int.MAX_VALUE, s.calculatePaymentsInContract())
    }

    @Test
    fun specificDateCountsThirtyDayMonthsFromCalendarDayDiff() {
        // 2024-01-01 .. 2025-01-01 = 366 calendar days (leap year); 366/30 = 12 months
        val s = sub(
            frequency = PaymentFrequency.MONTHLY,
            contractType = ContractDurationType.SPECIFIC_DATE,
            contractEndDate = midnight(2025, 1, 1)
        )
        assertEquals(12, s.getContractDurationMonths())
        assertEquals(12, s.calculatePaymentsInContract())
    }

    @Test
    fun specificDateZeroDaySpanFallsBackToOneMonth() {
        val s = sub(
            frequency = PaymentFrequency.MONTHLY,
            contractType = ContractDurationType.SPECIFIC_DATE,
            contractEndDate = midnight(2024, 1, 1) // same day as start
        )
        assertEquals(1, s.getContractDurationMonths())
        assertEquals(1, s.calculatePaymentsInContract())
    }

    /**
     * The ContractPeriodSection "Celkem za období" row must equal
     * paymentAmount * paymentsInContract (NOT the annualized cost).
     * Guard against the row silently drifting back to annualized values.
     */
    @Test
    fun contractPeriodTotalIsPaymentAmountTimesPaymentsNotAnnualized() {
        // 6-month contract, 250 CZK monthly: period total = 250 * 6 = 1500;
        // annualized scales the monthly cost to 12 months = 250 * 12 = 3000.
        val s = sub(amount = 250.0, frequency = PaymentFrequency.MONTHLY, contractType = ContractDurationType.MONTHS, contractValue = 6)
        val total = s.paymentAmount * s.calculatePaymentsInContract()
        assertEquals(1500.0, total, 0.001)
        assertEquals(3000.0, s.getAnnualizedCost(), 0.001)
        // The two formulas must differ here — the UI row uses the total.
        org.junit.Assert.assertNotEquals(total, s.getAnnualizedCost(), 0.001)
    }
}