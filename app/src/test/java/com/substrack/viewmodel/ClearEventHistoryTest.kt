package com.substrack.viewmodel

import com.substrack.data.SubscriptionEvent
import com.substrack.data.SubscriptionEventDao
import com.substrack.data.SubscriptionEventType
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Tests for SubscriptionViewModel.clearEventHistory() — the "Vymazat historii
 * událostí" action from EventHistoryScreen.
 *
 * Contract under test:
 *  - With a DAO: calling clearEventHistory() must invoke SubscriptionEventDao.deleteAll()
 *    and clear the event flow.
 *  - Without a DAO (eventDao == null): must be a safe no-op — no exception thrown.
 *  - DAO failures must be swallowed (runCatching), so the UI never crashes on clear.
 *
 * The stub DAO signals completion via CountDownLatch because clearEventHistory
 * dispatches through Dispatchers.IO, which StandardTestDispatcher does not control —
 * a plain assert right after the suspend call could race.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ClearEventHistoryTest {

    // ────────────────────────────────────────────────────────────
    // Stubs & fakes (same patterns as SubscriptionEventRecordingTest)
    // ────────────────────────────────────────────────────────────

    /** Event DAO stub that counts deleteAll() invocations and signals via latch. */
    class StubEventDao : SubscriptionEventDao {
        val inserted: MutableList<SubscriptionEvent> = mutableListOf()
        private val _events = MutableStateFlow<List<SubscriptionEvent>>(emptyList())
        private var nextId = 1L

        val deleteAllCount = AtomicInteger(0)
        private val deleteAllLatch = CountDownLatch(1)

        /** Optional behavior injected to test error swallowing. */
        var deleteAllBehavior: () -> Unit = {}

        override suspend fun insert(event: SubscriptionEvent) {
            synchronized(inserted) { inserted += event.copy(id = nextId++) }
            _events.value = inserted.toList()
        }

        override fun getAllEvents(): Flow<List<SubscriptionEvent>> = _events

        override fun getEventsBySubscription(subscriptionId: Long): Flow<List<SubscriptionEvent>> =
            _events.map { list -> list.filter { it.subscriptionId == subscriptionId } }

        override suspend fun deleteAll() {
            deleteAllCount.incrementAndGet()
            try {
                deleteAllBehavior()
            } finally {
                // Release the waiter even when behavior() throws (error-swallowing test).
                deleteAllLatch.countDown()
                synchronized(inserted) { inserted.clear() }
                _events.value = emptyList()
            }
        }

        fun awaitDeleteAll(): Boolean = deleteAllLatch.await(5, TimeUnit.SECONDS)

        // ── Backup-support methods (unused by clearEventHistory, implemented for interface completeness) ──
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

    private suspend fun seedEvent(dao: StubEventDao) {
        dao.insert(
            SubscriptionEvent(
                id = 0L, // re-assigned by insert()
                subscriptionId = 1L,
                subscriptionName = "Netflix",
                eventType = SubscriptionEventType.CREATED,
                timestamp = System.currentTimeMillis()
            )
        )
    }

    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    // ────────────────────────────────────────────────────────────
    // Tests
    // ────────────────────────────────────────────────────────────

    @Test
    fun `clearEventHistory invokes deleteAll on the event DAO and clears the flow`() = runBlocking {
        val eventDao = StubEventDao()
        val vm = SubscriptionViewModel(StubSubscriptionDao(), StubContext(), eventDao)
        seedEvent(eventDao)
        assertTrue(eventDao.getAllEvents().first().isNotEmpty())

        vm.clearEventHistory()

        assertTrue("deleteAll() was not called within 5s", eventDao.awaitDeleteAll())
        assertEquals(1, eventDao.deleteAllCount.get())
        assertTrue("DAO events not cleared", eventDao.inserted.isEmpty())
        assertEquals("DAO flow not cleared", emptyList<SubscriptionEvent>(), eventDao.getAllEvents().first())
    }

    @Test
    fun `clearEventHistory is a safe no-op when eventDao is null`() = runBlocking {
        val vm = SubscriptionViewModel(StubSubscriptionDao(), StubContext(), eventDao = null)

        // Must complete without throwing — no-op path. Repeated calls are safe too.
        vm.clearEventHistory()
        vm.clearEventHistory()
        vm.clearEventHistory()
    }

    @Test
    fun `clearEventHistory swallows DAO exceptions`() = runBlocking {
        val eventDao = StubEventDao()
        eventDao.deleteAllBehavior = { throw RuntimeException("db locked") }
        val vm = SubscriptionViewModel(StubSubscriptionDao(), StubContext(), eventDao)

        // runCatching in clearEventHistory must absorb the failure — no exception propagates
        // to the ViewModel caller (and hence not to the UI coroutine).
        vm.clearEventHistory()

        assertTrue("deleteAll() was not invoked within 5s", eventDao.awaitDeleteAll())
        assertEquals(1, eventDao.deleteAllCount.get())
    }
}