package com.substrack.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SortOptionTest {

    private fun sub(
        name: String,
        amount: Double = 100.0,
        frequency: PaymentFrequency = PaymentFrequency.MONTHLY,
        contractType: ContractDurationType = ContractDurationType.MONTHS,
        contractValue: Int = 1,
        startDate: Long = System.currentTimeMillis()
    ) = Subscription(
        name = name,
        paymentAmount = amount,
        paymentFrequency = frequency,
        contractDurationType = contractType,
        contractDurationValue = contractValue,
        startDate = startDate
    )

    @Test
    fun nameAscendingIsCaseInsensitive() {
        val subs = listOf(sub("zebra"), sub("Apple"), sub("beta"))
        val result = sortSubscriptions(subs, SortOption(SortKey.NAME, SortDirection.ASCENDING))
        assertEquals(listOf("Apple", "beta", "zebra"), result.map { it.name })
    }

    @Test
    fun nameDescending() {
        val subs = listOf(sub("zebra"), sub("Apple"), sub("beta"))
        val result = sortSubscriptions(subs, SortOption(SortKey.NAME, SortDirection.DESCENDING))
        assertEquals(listOf("zebra", "beta", "Apple"), result.map { it.name })
    }

    @Test
    fun priceAscendingUsesMonthlyEquivalent() {
        val subs = listOf(
            sub("monthly", amount = 100.0, frequency = PaymentFrequency.MONTHLY),   // 100/mo
            sub("yearly", amount = 1200.0, frequency = PaymentFrequency.YEARLY),      // 100/mo
            sub("daily", amount = 5.0, frequency = PaymentFrequency.DAILY),           // 150/mo
            sub("weekly", amount = 30.0, frequency = PaymentFrequency.WEEKLY)        // 129.9/mo
        )
        val result = sortSubscriptions(subs, SortOption(SortKey.PRICE, SortDirection.ASCENDING))
        assertEquals(listOf("monthly", "yearly", "weekly", "daily"), result.map { it.name })
    }

    @Test
    fun indefiniteContractsAlwaysLastForExpiryDate() {
        val subs = listOf(
            sub("indefinite", contractType = ContractDurationType.INDEFINITE),
            sub("short", contractValue = 1),
            sub("long", contractValue = 6)
        )
        val asc = sortSubscriptions(subs, SortOption(SortKey.EXPIRY_DATE, SortDirection.ASCENDING))
        assertEquals(listOf("short", "long", "indefinite"), asc.map { it.name })
        val desc = sortSubscriptions(subs, SortOption(SortKey.EXPIRY_DATE, SortDirection.DESCENDING))
        assertEquals(listOf("long", "short", "indefinite"), desc.map { it.name })
    }

    @Test
    fun frequencyAscendingGoesDailyToYearly() {
        val subs = listOf(
            sub("yearly", frequency = PaymentFrequency.YEARLY),
            sub("daily", frequency = PaymentFrequency.DAILY),
            sub("monthly", frequency = PaymentFrequency.MONTHLY),
            sub("weekly", frequency = PaymentFrequency.WEEKLY)
        )
        val result = sortSubscriptions(subs, SortOption(SortKey.FREQUENCY, SortDirection.ASCENDING))
        assertEquals(listOf("daily", "weekly", "monthly", "yearly"), result.map { it.name })
    }

    @Test
    fun monthlyEquivalentConversionIsCorrect() {
        assertEquals(150.0, sub("d", amount = 5.0, frequency = PaymentFrequency.DAILY).getMonthlyCostEquivalent(), 0.001)
        assertEquals(129.9, sub("w", amount = 30.0, frequency = PaymentFrequency.WEEKLY).getMonthlyCostEquivalent(), 0.1)
        assertEquals(42.5, sub("y", amount = 510.0, frequency = PaymentFrequency.YEARLY).getMonthlyCostEquivalent(), 0.001)
    }
}
