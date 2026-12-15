package com.substrack.viewmodel

import android.content.ContextWrapper
import android.content.res.Resources
import com.substrack.data.ContractDurationType
import com.substrack.data.ReminderConfig
import com.substrack.data.ReminderType
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionEvent
import com.substrack.data.SubscriptionEventDao
import com.substrack.data.SubscriptionEventType
import com.substrack.data.SubscriptionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Tests for the unified event history ("Historie událostí"): every lifecycle
 * action and reminder interaction must record exactly the right
 * [SubscriptionEventType] through the [SubscriptionEventDao], and no event
 * must be recorded for no-op guards or by the generic [SubscriptionViewModel.update].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SubscriptionEventRecordingTest {

    private val dayMs = 86_400_000L

    // ────────────────────────────────────────────────────────────
    // Stubs & fakes
    // ────────────────────────────────────────────────────────────

    /** Captures inserted events; ids are assigned incrementally for realism. */
    class StubSubscriptionEventDao : SubscriptionEventDao {
        val inserted: MutableList<SubscriptionEvent> = mutableListOf()
        private val _events = MutableStateFlow<List<SubscriptionEvent>>(emptyList())
        private var nextId = 1L

        override suspend fun insert(event: SubscriptionEvent) {
            synchronized(inserted) {
                inserted += event.copy(id = nextId++)
            }
            _events.value = inserted.toList()
        }

        override fun getAllEvents(): Flow<List<SubscriptionEvent>> = _events

        override fun getEventsBySubscription(subscriptionId: Long): Flow<List<SubscriptionEvent>> =
            _events.map { list -> list.filter { it.subscriptionId == subscriptionId } }

        override suspend fun deleteAll() {
            synchronized(inserted) { inserted.clear() }
            _events.value = emptyList()
        }

        // ── Backup-support methods (added with the event-history backup feature) ──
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
        ): Long = synchronized(inserted) {
            val event = SubscriptionEvent(
                id = id,
                subscriptionId = subscriptionId,
                subscriptionName = subscriptionName,
                eventType = SubscriptionEventType.valueOf(eventType),
                timestamp = timestamp,
                details = details
            )
            // INSERT OR REPLACE semantics: same id overwrites.
            val index = inserted.indexOfFirst { it.id == id }
            if (index >= 0) inserted[index] = event else inserted += event
            _events.value = inserted.toList()
            id
        }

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

    /**
     * Context/Resources fake so getString/getQuantityString work in JVM tests
     * (same pattern as SnoozeProlongateTest.FakeContext). Exact detail strings
     * are not asserted — only event type, subscription id and name snapshot.
     */
    class FakeContext : ContextWrapper(null) {
        override fun getResources(): Resources = FakeResources()
    }

    class FakeResources : Resources(null, null, null) {
        override fun getQuantityString(id: Int, quantity: Int, vararg formatArgs: Any?): String =
            "qty-$id/$quantity"

        override fun getText(id: Int): CharSequence = "str-$id"
    }

    // ────────────────────────────────────────────────────────────
    // Fixtures
    // ────────────────────────────────────────────────────────────

    /** Finite MONTHS contract starting 30 days ago (ACTIVE by default). */
    private fun sub(
        id: Long = 1L,
        status: SubscriptionStatus = SubscriptionStatus.ACTIVE,
        name: String = "Netflix"
    ) = Subscription(
        id = id,
        name = name,
        status = status,
        startDate = System.currentTimeMillis() - 30 * dayMs,
        contractDurationType = ContractDurationType.MONTHS,
        contractDurationValue = 2,
        reminderType = ReminderType.TWO_WEEKS
    )

    /** Contract ending 100 days from now — safely inside WARN_30, far from phase boundaries. */
    private fun subEndingIn100Days(id: Long = 1L, dismissedUntil: Long? = null) = Subscription(
        id = id,
        name = "snooze-test",
        status = SubscriptionStatus.ACTIVE,
        contractDurationType = ContractDurationType.SPECIFIC_DATE,
        contractEndDate = System.currentTimeMillis() + 100L * dayMs,
        startDate = System.currentTimeMillis(),
        dismissedUntil = dismissedUntil
    )

    /** Contract that ended 5 days ago — no reminder phase (daysUntilContractExpiry < 0). */
    private fun expiredSub(id: Long = 1L) = Subscription(
        id = id,
        name = "expired",
        status = SubscriptionStatus.ACTIVE,
        contractDurationType = ContractDurationType.SPECIFIC_DATE,
        contractEndDate = System.currentTimeMillis() - 5L * dayMs,
        startDate = System.currentTimeMillis() - 40L * dayMs
    )

    private fun indefiniteSub(id: Long = 1L) = Subscription(
        id = id,
        name = "indefinite",
        status = SubscriptionStatus.ACTIVE,
        contractDurationType = ContractDurationType.INDEFINITE,
        contractDurationValue = 1,
        startDate = System.currentTimeMillis()
    )

    private fun viewModelFor(
        dao: StubSubscriptionDao,
        eventDao: StubSubscriptionEventDao?
    ): SubscriptionViewModel = SubscriptionViewModel(dao, FakeContext(), eventDao)

    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    // ────────────────────────────────────────────────────────────
    // Lifecycle events
    // ────────────────────────────────────────────────────────────

    @Test
    fun `insert records a CREATED event with the subscription name`() = runBlocking {
        val dao = StubSubscriptionDao()
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.insert(sub(name = "Spotify"))

        assertEquals(1, events.inserted.size)
        val event = events.inserted.single()
        assertEquals(SubscriptionEventType.CREATED, event.eventType)
        assertEquals("Spotify", event.subscriptionName)
        // StubSubscriptionDao.insert returns a fixed 0 — the CREATED event carries that id.
        assertEquals(0L, event.subscriptionId)
    }

    @Test
    fun `editSubscription records an EDITED event`() = runBlocking {
        val original = sub(id = 5L, name = "HBO Max")
        val dao = StubSubscriptionDao(listOf(original))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.editSubscription(original.copy(name = "HBO Max edited"))

        assertEquals(1, events.inserted.size)
        val event = events.inserted.single()
        assertEquals(SubscriptionEventType.EDITED, event.eventType)
        assertEquals(5L, event.subscriptionId)
        assertEquals("HBO Max edited", event.subscriptionName)
    }

    @Test
    fun `generic update records no event`() = runBlocking {
        val original = sub(id = 5L)
        val dao = StubSubscriptionDao(listOf(original))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        // The generic update is used by undo paths and internal mutations — it must
        // not pollute the event history (only editSubscription records EDITED).
        vm.update(original.copy(name = "internal mutation"))

        assertTrue("generic update must not record events", events.inserted.isEmpty())
    }

    @Test
    fun `delete records a DELETED event with a name snapshot`() = runBlocking {
        val target = sub(id = 9L, name = "Deleted service")
        val dao = StubSubscriptionDao(listOf(target))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.delete(target)

        assertEquals(1, events.inserted.size)
        val event = events.inserted.single()
        assertEquals(SubscriptionEventType.DELETED, event.eventType)
        assertEquals(9L, event.subscriptionId)
        // The name snapshot keeps the event renderable after the row is gone (no FK).
        assertEquals("Deleted service", event.subscriptionName)
    }

    @Test
    fun `suspendSubscription records a SUSPENDED event`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(id = 1L, status = SubscriptionStatus.ACTIVE)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.suspendSubscription(1L)

        assertEquals(SubscriptionEventType.SUSPENDED, events.inserted.single().eventType)
        assertEquals(1L, events.inserted.single().subscriptionId)
    }

    @Test
    fun `resumeSubscription records a RESUMED event`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(id = 1L, status = SubscriptionStatus.SUSPENDED)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.resumeSubscription(1L)

        assertEquals(SubscriptionEventType.RESUMED, events.inserted.single().eventType)
        assertEquals(1L, events.inserted.single().subscriptionId)
    }

    @Test
    fun `terminateSubscription records a TERMINATED event`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(id = 1L, status = SubscriptionStatus.ACTIVE)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.terminateSubscription(1L)

        assertEquals(SubscriptionEventType.TERMINATED, events.inserted.single().eventType)
        assertEquals(1L, events.inserted.single().subscriptionId)
    }

    @Test
    fun `restoreSubscription records a RESTORED event`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(id = 1L, status = SubscriptionStatus.TERMINATED)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.restoreSubscription(1L)

        assertEquals(SubscriptionEventType.RESTORED, events.inserted.single().eventType)
        assertEquals(1L, events.inserted.single().subscriptionId)
    }

    // ────────────────────────────────────────────────────────────
    // Reminder events
    // ────────────────────────────────────────────────────────────

    @Test
    fun `snoozeUntil records a REMINDER_ACTION event`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(subEndingIn100Days(id = 1L)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        val result = vm.snoozeUntil(1L, System.currentTimeMillis() + dayMs)

        assertTrue("snooze must persist a future dismissal", result != null)
        assertEquals(SubscriptionEventType.REMINDER_ACTION, events.inserted.single().eventType)
        assertEquals(1L, events.inserted.single().subscriptionId)
        assertEquals("snooze-test", events.inserted.single().subscriptionName)
    }

    @Test
    fun `snoozeUntilTomorrow records a REMINDER_ACTION event`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(subEndingIn100Days(id = 1L)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        val result = vm.snoozeUntilTomorrow(1L)

        assertTrue("snooze must persist a future dismissal", result != null)
        assertEquals(SubscriptionEventType.REMINDER_ACTION, events.inserted.single().eventType)
        assertEquals(1L, events.inserted.single().subscriptionId)
    }

    @Test
    fun `cancelSnooze records a REMINDER_ACTION event`() = runBlocking {
        val active = System.currentTimeMillis() + dayMs
        val dao = StubSubscriptionDao(listOf(subEndingIn100Days(id = 1L, dismissedUntil = active)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.cancelSnooze(1L)

        assertEquals(SubscriptionEventType.REMINDER_ACTION, events.inserted.single().eventType)
        assertEquals(1L, events.inserted.single().subscriptionId)
    }

    @Test
    fun `prolongateSubscription records a REMINDER_ACTION event`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(id = 1L, status = SubscriptionStatus.ACTIVE)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        val ok = vm.prolongateSubscription(1L)

        assertTrue("prolongation must succeed for a finite ACTIVE contract", ok)
        assertEquals(SubscriptionEventType.REMINDER_ACTION, events.inserted.single().eventType)
        assertEquals(1L, events.inserted.single().subscriptionId)
    }

    @Test
    fun `markNotificationSent records a REMINDER_SENT event`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(id = 1L)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.markNotificationSent(1L)

        assertEquals(SubscriptionEventType.REMINDER_SENT, events.inserted.single().eventType)
        assertEquals(1L, events.inserted.single().subscriptionId)
    }

    @Test
    fun `updateReminderConfig records a REMINDER_CONFIG event`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(id = 1L)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.updateReminderConfig(1L, ReminderConfig(enabled = false))

        assertEquals(SubscriptionEventType.REMINDER_CONFIG, events.inserted.single().eventType)
        assertEquals(1L, events.inserted.single().subscriptionId)
    }

    @Test
    fun `updateReminderType records a REMINDER_CONFIG event`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(id = 1L)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.updateReminderType(1L, ReminderType.TWO_WEEKS)

        assertEquals(SubscriptionEventType.REMINDER_CONFIG, events.inserted.single().eventType)
        assertEquals(1L, events.inserted.single().subscriptionId)
    }

    // ────────────────────────────────────────────────────────────
    // Guards — no event on no-op paths
    // ────────────────────────────────────────────────────────────

    @Test
    fun `terminate of an already terminated subscription records no event`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(id = 1L, status = SubscriptionStatus.TERMINATED)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.terminateSubscription(1L)

        assertTrue("no-op terminate must not record an event", events.inserted.isEmpty())
    }

    @Test
    fun `restore of an active subscription records no event`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(id = 1L, status = SubscriptionStatus.ACTIVE)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.restoreSubscription(1L)

        assertTrue("no-op restore must not record an event", events.inserted.isEmpty())
    }

    @Test
    fun `suspend of a suspended subscription records no event`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(id = 1L, status = SubscriptionStatus.SUSPENDED)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.suspendSubscription(1L)

        assertTrue("no-op suspend must not record an event", events.inserted.isEmpty())
    }

    @Test
    fun `prolongate of an INDEFINITE contract records no event`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(indefiniteSub(id = 1L)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        val ok = vm.prolongateSubscription(1L)

        assertTrue("INDEFINITE contracts must not be prolongable", !ok)
        assertTrue("no-op prolongation must not record an event", events.inserted.isEmpty())
    }

    @Test
    fun `snooze of an expired subscription records no event`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(expiredSub(id = 1L)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        // The clamp lands on the (elapsed) expiry day — the dismissal is cleared and
        // no REMINDER_ACTION event is fabricated for a subscription without a phase.
        val result = vm.snoozeUntil(1L, System.currentTimeMillis() + dayMs)

        assertTrue("expired snooze must be a no-op", result == null)
        assertTrue("expired snooze must not record an event", events.inserted.isEmpty())
    }

    @Test
    fun `cancelSnooze without an active dismissal records no event`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(subEndingIn100Days(id = 1L, dismissedUntil = null)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.cancelSnooze(1L)

        assertTrue("cancel without an active dismissal must not record an event", events.inserted.isEmpty())
    }

    @Test
    fun `cancelSnooze with an expired dismissal records no event`() = runBlocking {
        val stale = System.currentTimeMillis() - dayMs
        val dao = StubSubscriptionDao(listOf(subEndingIn100Days(id = 1L, dismissedUntil = stale)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.cancelSnooze(1L)

        assertTrue("cancel of an expired dismissal must not record an event", events.inserted.isEmpty())
    }

    // ────────────────────────────────────────────────────────────
    // Null eventDao — recording is a no-op, actions still work
    // ────────────────────────────────────────────────────────────

    @Test
    fun `lifecycle actions work without an eventDao`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(id = 1L, status = SubscriptionStatus.ACTIVE)))
        val vm = viewModelFor(dao, null)

        // No eventDao supplied (unit-test construction) — every action must still
        // work and change state; recording is silently skipped.
        vm.suspendSubscription(1L)
        assertEquals(SubscriptionStatus.SUSPENDED, dao.getSubscriptionById(1L)?.status)

        vm.resumeSubscription(1L)
        assertEquals(SubscriptionStatus.ACTIVE, dao.getSubscriptionById(1L)?.status)

        vm.terminateSubscription(1L)
        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(1L)?.status)

        vm.insert(sub(id = 2L, name = "No history"))
        vm.delete(sub(id = 3L, name = "Gone"))
        // No crash is the assertion — there is no event sink to inspect.
    }

    // ────────────────────────────────────────────────────────────
    // Accumulation & flow exposure
    // ────────────────────────────────────────────────────────────

    @Test
    fun `events accumulate in order with non-decreasing timestamps`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(id = 1L, status = SubscriptionStatus.ACTIVE)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.suspendSubscription(1L)
        vm.resumeSubscription(1L)
        vm.terminateSubscription(1L)

        assertEquals(3, events.inserted.size)
        assertEquals(
            listOf(
                SubscriptionEventType.SUSPENDED,
                SubscriptionEventType.RESUMED,
                SubscriptionEventType.TERMINATED
            ),
            events.inserted.map { it.eventType }
        )
        assertTrue(
            "timestamps must be non-decreasing",
            events.inserted.zipWithNext().all { (a, b) -> b.timestamp >= a.timestamp }
        )
        assertEquals("stub assigns incremental ids", listOf(1L, 2L, 3L), events.inserted.map { it.id })
    }

    @Test
    fun `allEvents flow exposes recorded events`() = runBlocking {
        val dao = StubSubscriptionDao(listOf(sub(id = 1L, status = SubscriptionStatus.ACTIVE)))
        val events = StubSubscriptionEventDao()
        val vm = viewModelFor(dao, events)

        vm.terminateSubscription(1L)

        val snapshot = vm.allEvents.first()
        assertEquals(1, snapshot.size)
        assertEquals(SubscriptionEventType.TERMINATED, snapshot.single().eventType)
    }
}