package com.substrack.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SubscriptionCostTest {

    private fun sub(
        amount: Double = 100.0,
        frequency: PaymentFrequency = PaymentFrequency.MONTHLY,
        contractType: ContractDurationType = ContractDurationType.MONTHS,
        contractValue: Int = 1
    ) = Subscription(
        name = "test",
        paymentAmount = amount,
        paymentFrequency = frequency,
        contractDurationType = contractType,
        contractDurationValue = contractValue,
        startDate = System.currentTimeMillis()
    )

    @Test
    fun indefiniteAnnualizedCostIsMonthlyTimesTwelve() {
        val sub = sub(amount = 100.0, contractType = ContractDurationType.INDEFINITE)
        assertEquals(100.0, sub.getRealMonthlyCost(), 0.001)
        assertEquals(1200.0, sub.getAnnualizedCost(), 0.001)
        assertEquals(1200.0, sub.getAnnualCost(), 0.001)
    }

    @Test
    fun indefiniteAnnualizedCostScalesFrequencyToMonthly() {
        // 1200/year = 100/month real cost -> 1200 per year
        val sub = sub(
            amount = 1200.0,
            frequency = PaymentFrequency.YEARLY,
            contractType = ContractDurationType.INDEFINITE
        )
        assertEquals(1200.0, sub.getAnnualizedCost(), 0.001)
    }

    @Test
    fun finiteContractAnnualizedCostScalesToTwelveMonths() {
        // 6-month contract at 100/month: total 600, annualized to 12 months = 1200
        val sub = sub(amount = 100.0, contractValue = 6)
        assertEquals(1200.0, sub.getAnnualizedCost(), 0.001)
    }
}