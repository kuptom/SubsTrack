package com.substrack.viewmodel

import android.content.ContextWrapper
import android.content.res.Resources
import com.substrack.data.ContractDurationType
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionDao
import com.substrack.data.SubscriptionEvent
import com.substrack.data.SubscriptionEventDao
import com.substrack.data.SubscriptionEventType
import com.substrack.data.SubscriptionStatus
import com.substrack.util.DateUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Calendar

/**
 * Unit tests for the new "prolong by 1 period, with adjustable end date" flow:
 * [SubscriptionViewModel.prolongateUntil] plus its interaction with
 * [DateUtils.endDateToContractParams].
 *
 * Coverage:
 *  - Guards: missing id / SUSPENDED / TERMINATED / INDEFINITE -> false, no DB
 *    write, no history event.
 *  - End-date normalization to local start-of-day.
 *  - Contract-parameter recomputation (MONTHS / DAYS / SPECIFIC_DATE).
 *  - Clearing of lastNotifiedDate and dismissedUntil.
 *  - History entry (REMINDER_ACTION event with the subscription name snapshot).
 *
 * No Robolectric — plain JVM tests with the established fakes:
 * [StubSubscriptionDao], a local [StubEventDao], and a [FakeContext] that
 * supplies Resources (getQuantityString) and in-memory SharedPreferences.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProlongateUntilTest {

    private val DAY_MS = 86_400_000L

    // ────────────────────────────────────────────────────────────
    // Fakes (same pattern as SnoozeProlongateTest / SubscriptionEventRecordingTest)
    // ────────────────────────────────────────────────────────────

    class FakeContext : ContextWrapper(null) {
        override fun getResources(): Resources = FakeResources()
        override fun getSharedPreferences(name: String, mode: Int): android.content.SharedPreferences =
            InMemorySharedPreferences()
    }

    class FakeResources : Resources(null, null, null) {
        override fun getQuantityString(id: Int, quantity: Int, vararg formatArgs: Any?): String =
            "qty-$id/$quantity" + formatArgs.joinToString(prefix = " ", separator = " ")

        override fun getText(id: Int): CharSequence = "str-$id"
    }

    /** Minimal event-history capture; only the methods the ViewModel path uses. */
    class StubEventDao : SubscriptionEventDao {
        val inserted: MutableList<SubscriptionEvent> = mutableListOf()
        private val _events = MutableStateFlow<List<SubscriptionEvent>>(emptyList())
        private var nextId = 1L

        override suspend fun insert(event: SubscriptionEvent) {
            synchronized(inserted) { inserted += event.copy(id = nextId++) }
            _events.value = inserted.toList()
        }

        override fun getAllEvents(): Flow<List<SubscriptionEvent>> = _events

        override fun getEventsBySubscription(subscriptionId: Long): Flow<List<SubscriptionEvent>> {
            val snapshot = _events.value
            val filtered = snapshot.filter { event -> event.subscriptionId == subscriptionId }
            return MutableStateFlow(filtered)
        }

        override suspend fun deleteAll() {
            synchronized(inserted) { inserted.clear() }
            _events.value = emptyList()
        }

        // Backup-support methods — unused here, harmless stubs.
        override suspend fun getAllEventsForBackup(): List<SubscriptionEvent> =
            synchronized(inserted) { inserted.toList() }

        override suspend fun getAllEventIds(): List<Long> =
            synchronized(inserted) { inserted.map { it.id } }

        override suspend fun deleteAllEventsForBackup(): Int = synchronized(inserted) {
            val n = inserted.size
            inserted.clear()
            _events.value = emptyList()
            n
        }

        override suspend fun insertEventRow(
            id: Long,
            subscriptionId: Long?,
            subscriptionName: String,
            eventType: String,
            timestamp: Long,
            details: String?
        ): Long = id

        override suspend fun replaceAllEventsAndImport(events: List<SubscriptionEvent>): Int =
            synchronized(inserted) {
                inserted.clear()
                inserted += events
                _events.value = inserted.toList()
                events.size
            }

        override suspend fun mergeEventsImport(events: List<SubscriptionEvent>): Int =
            synchronized(inserted) {
                val fresh = events.filter { e -> inserted.none { it.id == e.id } }
                inserted += fresh
                _events.value = inserted.toList()
                fresh.size
            }
    }

    private fun viewModelFor(dao: SubscriptionDao, eventDao: SubscriptionEventDao?): SubscriptionViewModel =
        SubscriptionViewModel(dao, FakeContext(), eventDao)

    /** Local start-of-day for a fixed calendar date. [month] is 1-based. */
    private fun localMidnight(year: Int, month: Int, day: Int): Long {
        return Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day)
        }.timeInMillis
    }

    /** Local start-of-day [daysFromToday] days after today. */
    private fun todayPlus(days: Int): Long =
        DateUtils.startOfDay(System.currentTimeMillis() + days * DAY_MS)

    /**
     * Local start-of-day [monthsFromToday] calendar months after today, keeping
     * the day-of-month when possible. Used instead of fixed calendar dates so
     * the tests stay valid regardless of when they run (prolongateUntil rejects
     * past dates).
     */
    private fun monthsFromToday(months: Int): Long =
        Calendar.getInstance().apply {
            timeInMillis = System.currentTimeMillis()
            add(Calendar.MONTH, months)
            // Pin to day 15 so the day-of-month is stable across month-length
            // clamping (Calendar.add(MONTH) would clamp e.g. Jan 31 -> Feb 28).
            set(Calendar.DAY_OF_MONTH, 15)
        }.let { DateUtils.startOfDay(it.timeInMillis) }

    private fun activeSub(
        id: Long = 1L,
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
        type: ContractDurationType = ContractDurationType.MONTHS,
        value: Int = 2,
        startDate: Long = System.currentTimeMillis(),
        contractEndDate: Long? = null,
        dismissedUntil: Long? = null,
        lastNotifiedDate: Long? = null
    ) = Subscription(
        id = id,
        name = "Netflix",
        status = status,
        startDate = startDate,
        contractDurationType = type,
        contractDurationValue = value,
        contractEndDate = contractEndDate,
        dismissedUntil = dismissedUntil,
        lastNotifiedDate = lastNotifiedDate
    )

    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    // ────────────────────────────────────────────────────────────
    // Guards — no-op paths return false and touch nothing
    // ────────────────────────────────────────────────────────────

    @Test
    fun `missing subscription id returns false and writes nothing`() = runBlocking {
        val dao = StubSubscriptionDao(emptyList())
        val events = StubEventDao()
        val vm = viewModelFor(dao, events)

        assertFalse(runBlocking { vm.prolongateUntil(999L, todayPlus(30)) })
        assertTrue("no DB write expected", dao.updated.isEmpty())
        assertTrue("no history event expected", events.inserted.isEmpty())
    }

    @Test
    fun `suspended subscription is a no-op`() = runBlocking {
        val sub = activeSub(id = 2L, status = SubscriptionStatus.SUSPENDED)
        val dao = StubSubscriptionDao(listOf(sub))
        val events = StubEventDao()
        val vm = viewModelFor(dao, events)

        assertFalse(runBlocking { vm.prolongateUntil(2L, todayPlus(30)) })
        assertTrue("no DB write expected", dao.updated.isEmpty())
        assertTrue("no history event expected", events.inserted.isEmpty())
    }

    @Test
    fun `terminated subscription is a no-op`() = runBlocking {
        val sub = activeSub(id = 3L, status = SubscriptionStatus.TERMINATED)
        val dao = StubSubscriptionDao(listOf(sub))
        val events = StubEventDao()
        val vm = viewModelFor(dao, events)

        assertFalse(runBlocking { vm.prolongateUntil(3L, todayPlus(30)) })
        assertTrue("no DB write expected", dao.updated.isEmpty())
        assertTrue("no history event expected", events.inserted.isEmpty())
    }

    @Test
    fun `indefinite contract is a no-op`() = runBlocking {
        val sub = activeSub(id = 4L, type = ContractDurationType.INDEFINITE, value = 1)
        val dao = StubSubscriptionDao(listOf(sub))
        val events = StubEventDao()
        val vm = viewModelFor(dao, events)

        assertFalse(runBlocking { vm.prolongateUntil(4L, todayPlus(30)) })
        assertTrue("no DB write expected", dao.updated.isEmpty())
        assertTrue("no history event expected", events.inserted.isEmpty())
    }

    // ────────────────────────────────────────────────────────────
    // Happy paths — parameter recomputation + marker clearing
    // ────────────────────────────────────────────────────────────

    @Test
    fun `aligned end date produces MONTHS type and clears notification markers`() = runBlocking {
        // Start 1 month ago (day 15), picked end 1 month ahead (day 15)
        // -> exactly 2 months, day-aligned. Relative dates keep the test
        // valid regardless of run date (prolongateUntil rejects past dates).
        val start = monthsFromToday(-1)
        val end = monthsFromToday(1)
        val sub = activeSub(
            id = 10L,
            type = ContractDurationType.SPECIFIC_DATE,
            value = 0,
            startDate = start,
            contractEndDate = monthsFromToday(6),
            dismissedUntil = todayPlus(5),
            lastNotifiedDate = System.currentTimeMillis()
        )
        val dao = StubSubscriptionDao(listOf(sub))
        val events = StubEventDao()
        val vm = viewModelFor(dao, events)

        assertTrue(runBlocking { vm.prolongateUntil(10L, end) })

        val stored = runBlocking { dao.getSubscriptionById(10L) }
        assertNotNull(stored)
        assertEquals(ContractDurationType.MONTHS, stored!!.contractDurationType)
        assertEquals(2, stored.contractDurationValue)
        assertEquals("contractEndDate must be the normalized picked end", end, stored.contractEndDate)
        assertNull("lastNotifiedDate must be cleared", stored.lastNotifiedDate)
        assertNull("dismissedUntil must be cleared", stored.dismissedUntil)
        assertEquals("Netflix", stored.name)
        assertEquals(SubscriptionStatus.ACTIVE, stored.status)
    }

    @Test
    fun `non aligned short span produces DAYS type`() = runBlocking {
        // 06.12.2026 -> 25.12.2026 = 19 days, day-of-month not aligned.
        val start = localMidnight(2026, 12, 6)
        val end = localMidnight(2026, 12, 25)
        val sub = activeSub(id = 11L, startDate = start)
        val dao = StubSubscriptionDao(listOf(sub))
        val vm = viewModelFor(dao, StubEventDao())

        assertTrue(runBlocking { vm.prolongateUntil(11L, end) })

        val stored = runBlocking { dao.getSubscriptionById(11L) }!!
        assertEquals(ContractDurationType.DAYS, stored.contractDurationType)
        assertEquals(19, stored.contractDurationValue)
        assertEquals(end, stored.contractEndDate)
    }

    @Test
    fun `non aligned long span produces SPECIFIC_DATE type`() = runBlocking {
        // 06.12.2026 -> 20.01.2027 = 45 days, not aligned -> SPECIFIC_DATE.
        val start = localMidnight(2026, 12, 6)
        val end = localMidnight(2027, 1, 20)
        val sub = activeSub(id = 12L, startDate = start)
        val dao = StubSubscriptionDao(listOf(sub))
        val vm = viewModelFor(dao, StubEventDao())

        assertTrue(runBlocking { vm.prolongateUntil(12L, end) })

        val stored = runBlocking { dao.getSubscriptionById(12L) }!!
        assertEquals(ContractDurationType.SPECIFIC_DATE, stored.contractDurationType)
        assertEquals(0, stored.contractDurationValue)
        assertEquals(end, stored.contractEndDate)
    }

    @Test
    fun `end date with time-of-day component is normalized to start of day`() = runBlocking {
        // A DatePicker value carrying 23:59 must still store local midnight.
        val endWithTime = monthsFromToday(1) + 23 * 3600_000L + 59 * 60_000L
        val sub = activeSub(id = 13L, startDate = monthsFromToday(-1))
        val dao = StubSubscriptionDao(listOf(sub))
        val vm = viewModelFor(dao, StubEventDao())

        assertTrue(runBlocking { vm.prolongateUntil(13L, endWithTime) })

        val stored = runBlocking { dao.getSubscriptionById(13L) }!!
        assertEquals(
            "stored end must be local midnight, not the raw timestamp",
            monthsFromToday(1),
            stored.contractEndDate
        )
    }

    @Test
    fun `end date equal to start date stores SPECIFIC_DATE zero`() = runBlocking {
        // DOCUMENTS CURRENT BEHAVIOR (BUG-2 in EndDateToContractParamsEdgeTest):
        // a zero-day span is not in the 1..29 DAYS window, so it becomes
        // SPECIFIC_DATE(0) ending "today". prolongateUntil does not validate
        // that the picked date is in the future (BUG-3 family).
        val today = todayPlus(0)
        val sub = activeSub(id = 14L, startDate = today)
        val dao = StubSubscriptionDao(listOf(sub))
        val vm = viewModelFor(dao, StubEventDao())

        assertTrue(runBlocking { vm.prolongateUntil(14L, today) })

        val stored = runBlocking { dao.getSubscriptionById(14L) }!!
        assertEquals(ContractDurationType.SPECIFIC_DATE, stored.contractDurationType)
        assertEquals(0, stored.contractDurationValue)
        assertEquals(today, stored.contractEndDate)
    }

    @Test
    fun `history event is recorded once with subscription name snapshot`() = runBlocking {
        val sub = activeSub(id = 15L, startDate = monthsFromToday(-1))
        val dao = StubSubscriptionDao(listOf(sub))
        val events = StubEventDao()
        val vm = viewModelFor(dao, events)

        assertTrue(runBlocking { vm.prolongateUntil(15L, monthsFromToday(1)) })

        assertEquals("exactly one history entry expected", 1, events.inserted.size)
        val event = events.inserted.single()
        assertEquals(SubscriptionEventType.REMINDER_ACTION, event.eventType)
        assertEquals("Netflix", event.subscriptionName)
        assertEquals(15L, event.subscriptionId)
    }

    // ────────────────────────────────────────────────────────────
    // Regression: prolongateSubscription (automatic path) unchanged
    // ────────────────────────────────────────────────────────────

    @Test
    fun `regression - prolongateSubscription still extends MONTHS contract and clears markers`() = runBlocking {
        val start = localMidnight(2026, 1, 6)
        val sub = activeSub(
            id = 16L,
            type = ContractDurationType.MONTHS,
            value = 2,
            startDate = start,
            dismissedUntil = todayPlus(5),
            lastNotifiedDate = System.currentTimeMillis()
        )
        val dao = StubSubscriptionDao(listOf(sub))
        val events = StubEventDao()
        val vm = viewModelFor(dao, events)

        assertTrue(runBlocking { vm.prolongateSubscription(16L) })

        val stored = runBlocking { dao.getSubscriptionById(16L) }!!
        assertEquals(
            "automatic prolongation must bump the MONTHS value by one full period",
            4,
            stored.contractDurationValue
        )
        assertEquals(ContractDurationType.MONTHS, stored.contractDurationType)
        assertNull(stored.lastNotifiedDate)
        assertNull(stored.dismissedUntil)
        assertEquals(1, events.inserted.size)
        assertEquals(SubscriptionEventType.REMINDER_ACTION, events.inserted.single().eventType)
    }

    @Test
    fun `regression - prolongateSubscription guards match prolongateUntil guards`() = runBlocking {
        // INDEFINITE and non-ACTIVE are no-ops for both entry points.
        val indefinite = activeSub(id = 17L, type = ContractDurationType.INDEFINITE)
        val suspended = activeSub(id = 18L, status = SubscriptionStatus.SUSPENDED)
        val dao = StubSubscriptionDao(listOf(indefinite, suspended))
        val vm = viewModelFor(dao, StubEventDao())

        assertFalse(runBlocking { vm.prolongateSubscription(17L) })
        assertFalse(runBlocking { vm.prolongateSubscription(18L) })
        assertTrue(dao.updated.isEmpty())
    }
}