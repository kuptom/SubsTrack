package com.substrack.data

import com.substrack.util.DateUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the third filter dimension — contract expiry state:
 *
 *  - [Subscription.matchesExpiryState] — day conventions:
 *      * EXPIRING_SOON = daysUntilContractExpiry() in 0..7 (the amber window);
 *        the expiry day itself (daysLeft == 0) is "ends today" => soon, NOT expired.
 *      * EXPIRED = daysUntilContractExpiry() < 0.
 *      * INDEFINITE contracts never match either state (daysUntilContractExpiry()
 *        returns -1 for them, which must NOT leak into the EXPIRED check).
 *  - [filterSubscriptions] — the three dimensions (status / currency / expiry)
 *    combine with AND; an empty set in any dimension means "no restriction".
 *  - Serialization: storedExpiryStates()/parseExpiryStateFilter() round-trip;
 *    unknown and blank entries are ignored.
 *  - [SubscriptionFilter.isActive] includes the expiry dimension.
 *
 * Test-construction convention (mirrors ReminderActiveGateTest): a DAYS-type
 * contract with startDate = start-of-day(today) and contractDurationValue = N
 * yields daysUntilContractExpiry() == N exactly. Negative day counts are built
 * by shifting startDate into the past with a fixed offset (DST-safe via
 * DateUtils.shiftDays) so the duration value stays non-negative.
 */
class SubscriptionExpiryFilterTest {

    private fun todayStart(): Long = DateUtils.startOfDay(System.currentTimeMillis())

    /**
     * Subscription whose contract expires exactly [daysLeft] days from today.
     * daysLeft == 0 means "expires today". Negative daysLeft means the contract
     * end date has already passed.
     */
    private fun subExpiringIn(
        daysLeft: Int,
        name: String = "sub-$daysLeft",
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
        currency: String = "CZK"
    ): Subscription {
        val today = todayStart()
        val sub = if (daysLeft >= 0) {
            Subscription(
                name = name,
                contractDurationType = ContractDurationType.DAYS,
                contractDurationValue = daysLeft,
                startDate = today,
                status = status,
                currency = currency
            )
        } else {
            // Shift the start into the past by a fixed offset so the duration
            // value stays >= 0; expiry lands exactly daysLeft days from today.
            val offset = 5
            Subscription(
                name = name,
                contractDurationType = ContractDurationType.DAYS,
                contractDurationValue = offset + daysLeft,
                startDate = DateUtils.shiftDays(today, -offset),
                status = status,
                currency = currency
            )
        }
        // Keep the fixtures honest: the helper must build what it claims.
        assertEquals(
            "fixture drift: expected daysUntilContractExpiry() == $daysLeft",
            daysLeft,
            sub.daysUntilContractExpiry()
        )
        return sub
    }

    private fun indefiniteSub(
        name: String = "indefinite",
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
        currency: String = "CZK"
    ) = Subscription(
        name = name,
        contractDurationType = ContractDurationType.INDEFINITE,
        contractDurationValue = 0,
        status = status,
        currency = currency
    )

    // ==================== 1. matchesExpiryState ====================

    @Test
    fun `expired contract matches EXPIRED only`() {
        val sub = subExpiringIn(daysLeft = -3)
        assertTrue(sub.matchesExpiryState(ExpiryState.EXPIRED))
        assertFalse(sub.matchesExpiryState(ExpiryState.EXPIRING_SOON))
    }

    @Test
    fun `contract expiring today is EXPIRING_SOON and NOT expired`() {
        val sub = subExpiringIn(daysLeft = 0)
        assertEquals(0, sub.daysUntilContractExpiry())
        assertTrue("expiry day itself = ends today => soon", sub.matchesExpiryState(ExpiryState.EXPIRING_SOON))
        assertFalse("expiry day itself must NOT count as expired", sub.matchesExpiryState(ExpiryState.EXPIRED))
    }

    @Test
    fun `seven days left is the upper bound of EXPIRING_SOON`() {
        val sub = subExpiringIn(daysLeft = 7)
        assertEquals(7, sub.daysUntilContractExpiry())
        assertTrue(sub.matchesExpiryState(ExpiryState.EXPIRING_SOON))
        assertFalse(sub.matchesExpiryState(ExpiryState.EXPIRED))
    }

    @Test
    fun `eight days left matches neither state`() {
        val sub = subExpiringIn(daysLeft = 8)
        assertEquals(8, sub.daysUntilContractExpiry())
        assertFalse(sub.matchesExpiryState(ExpiryState.EXPIRING_SOON))
        assertFalse(sub.matchesExpiryState(ExpiryState.EXPIRED))
    }

    @Test
    fun `indefinite contract matches neither state despite negative daysLeft`() {
        // daysUntilContractExpiry() == -1 for INDEFINITE — the state check must
        // exclude the duration type explicitly, not rely on the day count.
        val sub = indefiniteSub()
        assertEquals(-1, sub.daysUntilContractExpiry())
        assertFalse(sub.matchesExpiryState(ExpiryState.EXPIRING_SOON))
        assertFalse(sub.matchesExpiryState(ExpiryState.EXPIRED))
    }

    @Test
    fun `expired contract far in the past still matches EXPIRED only`() {
        val sub = subExpiringIn(daysLeft = -30)
        assertTrue(sub.matchesExpiryState(ExpiryState.EXPIRED))
        assertFalse(sub.matchesExpiryState(ExpiryState.EXPIRING_SOON))
    }

    // ==================== 2. filterSubscriptions ====================

    private val mixed = listOf(
        subExpiringIn(daysLeft = 5, name = "soon-5"),
        subExpiringIn(daysLeft = 0, name = "soon-0"),
        subExpiringIn(daysLeft = 7, name = "soon-7"),
        subExpiringIn(daysLeft = 8, name = "later-8"),
        subExpiringIn(daysLeft = -2, name = "expired-2", status = SubscriptionStatus.SUSPENDED, currency = "EUR"),
        indefiniteSub(name = "never")
    )

    @Test
    fun `expiry filter alone keeps soon window 0 to 7 inclusive`() {
        val result = filterSubscriptions(
            mixed,
            SubscriptionFilter(expiryStates = setOf(ExpiryState.EXPIRING_SOON))
        )
        assertEquals(listOf("soon-5", "soon-0", "soon-7"), result.map { it.name })
    }

    @Test
    fun `expiry filter alone keeps only past expiry`() {
        val result = filterSubscriptions(
            mixed,
            SubscriptionFilter(expiryStates = setOf(ExpiryState.EXPIRED))
        )
        assertEquals(listOf("expired-2"), result.map { it.name })
    }

    @Test
    fun `both expiry states form a union excluding later and indefinite`() {
        val result = filterSubscriptions(
            mixed,
            SubscriptionFilter(
                expiryStates = setOf(ExpiryState.EXPIRING_SOON, ExpiryState.EXPIRED)
            )
        )
        assertEquals(listOf("soon-5", "soon-0", "soon-7", "expired-2"), result.map { it.name })
    }

    @Test
    fun `empty expiry set with other dimensions active means no expiry restriction`() {
        // Only status restricted; the 8-day and indefinite contracts must survive.
        val result = filterSubscriptions(
            mixed,
            SubscriptionFilter(statuses = setOf(SubscriptionStatus.ACTIVE))
        )
        assertEquals(listOf("soon-5", "soon-0", "soon-7", "later-8", "never"), result.map { it.name })
    }

    @Test
    fun `all three dimensions combine with AND`() {
        // ACTIVE + EUR + EXPIRED => only the suspended-EUR sub fails on status,
        // so nothing matches unless an ACTIVE EUR sub is expired.
        val activeEurExpired = subExpiringIn(
            daysLeft = -1,
            name = "active-eur-expired",
            status = SubscriptionStatus.ACTIVE,
            currency = "EUR"
        )
        val suspendedEurExpired = subExpiringIn(
            daysLeft = -1,
            name = "suspended-eur-expired",
            status = SubscriptionStatus.SUSPENDED,
            currency = "EUR"
        )
        val activeCzkExpired = subExpiringIn(
            daysLeft = -1,
            name = "active-czk-expired",
            status = SubscriptionStatus.ACTIVE,
            currency = "CZK"
        )

        val result = filterSubscriptions(
            listOf(activeEurExpired, suspendedEurExpired, activeCzkExpired),
            SubscriptionFilter(
                statuses = setOf(SubscriptionStatus.ACTIVE),
                currencies = setOf("EUR"),
                expiryStates = setOf(ExpiryState.EXPIRED)
            )
        )
        assertEquals(listOf("active-eur-expired"), result.map { it.name })
    }

    @Test
    fun `fully empty filter returns everything including indefinite`() {
        val result = filterSubscriptions(mixed, SubscriptionFilter())
        assertEquals(mixed, result)
    }

    // ==================== 3. Serialization ====================

    @Test
    fun `storedExpiryStates round-trips both states`() {
        val filter = SubscriptionFilter(
            expiryStates = setOf(ExpiryState.EXPIRING_SOON, ExpiryState.EXPIRED)
        )
        val stored = filter.storedExpiryStates()
        assertEquals(2, stored.split(",").size)
        assertEquals(filter.expiryStates, parseExpiryStateFilter(stored))
    }

    @Test
    fun `single expiry state round-trips`() {
        val filter = SubscriptionFilter(expiryStates = setOf(ExpiryState.EXPIRED))
        assertEquals("EXPIRED", filter.storedExpiryStates())
        assertEquals(setOf(ExpiryState.EXPIRED), parseExpiryStateFilter("EXPIRED"))
    }

    @Test
    fun `empty expiry set serializes to blank and parses back to empty`() {
        val filter = SubscriptionFilter()
        assertEquals("", filter.storedExpiryStates())
        assertEquals(emptySet<ExpiryState>(), parseExpiryStateFilter(""))
        assertEquals(emptySet<ExpiryState>(), parseExpiryStateFilter("   "))
    }

    @Test
    fun `parseExpiryStateFilter ignores unknown and blank entries`() {
        // NOTE: enum-name parsing does NOT trim entries (same contract as
        // parseStatusFilter); only fully blank entries are dropped. Stored
        // values are always produced by joinToString(","), so whitespace
        // never occurs in practice.
        val parsed = parseExpiryStateFilter("EXPIRING_SOON,GARBAGE,,EXPIRED,")
        assertEquals(
            setOf(ExpiryState.EXPIRING_SOON, ExpiryState.EXPIRED),
            parsed
        )
        // Whitespace-padded names are NOT recognized — they are silently ignored.
        assertEquals(
            setOf(ExpiryState.EXPIRING_SOON),
            parseExpiryStateFilter("EXPIRING_SOON, EXPIRED ")
        )
    }

    @Test
    fun `parseExpiryStateFilter with only unknown values yields empty set`() {
        assertEquals(emptySet<ExpiryState>(), parseExpiryStateFilter("NOPE,ALSO_NOT"))
    }

    // ==================== 4. isActive ====================

    @Test
    fun `isActive is true with expiry states only`() {
        assertTrue(
            SubscriptionFilter(expiryStates = setOf(ExpiryState.EXPIRING_SOON)).isActive
        )
    }

    @Test
    fun `isActive is true when all three dimensions are set`() {
        assertTrue(
            SubscriptionFilter(
                statuses = setOf(SubscriptionStatus.ACTIVE),
                currencies = setOf("CZK"),
                expiryStates = setOf(ExpiryState.EXPIRED)
            ).isActive
        )
    }

    @Test
    fun `isActive remains false when all sets are empty`() {
        assertFalse(SubscriptionFilter().isActive)
    }
}