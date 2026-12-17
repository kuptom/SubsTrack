package com.substrack.viewmodel

import com.substrack.data.ContractDurationType
import com.substrack.data.ReminderType
import com.substrack.data.Subscription
import com.substrack.data.SubscriptionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Guards for the multi-select bulk actions in MainActivity (bulkSuspend / bulkTerminate /
 * bulkResume / bulkRestore / bulkDelete). The UI loops over the selected subscriptions and
 * calls the ViewModel suspend functions unconditionally; correctness therefore rests entirely
 * on the per-subscription state guards in [SubscriptionViewModel]. These tests simulate the
 * bulk loop over a MIXED selection (ACTIVE + SUSPENDED + TERMINATED together) and assert
 * that wrong-state calls are strict no-ops — no update, no state change — while valid
 * transitions still happen exactly once. [SubscriptionLifecycleTest] covers single-subscription
 * semantics; this file covers the mixed-state bulk scenario specifically.
 *
 * Plain JVM tests: hand-written in-memory DAO ([StubSubscriptionDao]) and [StubContext].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BulkActionGuardsTest {

    private val dayMs = 86_400_000L

    private fun sub(id: Long, status: SubscriptionStatus) = Subscription(
        id = id,
        name = "Sub#$id",
        status = status,
        startDate = System.currentTimeMillis() - 30 * dayMs,
        contractDurationType = ContractDurationType.MONTHS,
        contractDurationValue = 2,
        reminderType = ReminderType.TWO_WEEKS
    )

    /** The canonical mixed selection used by every test below. */
    private fun mixedDao(): StubSubscriptionDao = StubSubscriptionDao(
        listOf(
            sub(1L, SubscriptionStatus.ACTIVE),
            sub(2L, SubscriptionStatus.SUSPENDED),
            sub(3L, SubscriptionStatus.TERMINATED)
        )
    )

    private fun viewModelFor(dao: StubSubscriptionDao): SubscriptionViewModel =
        SubscriptionViewModel(dao, StubContext())

    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    // ────────────────────────────────────────────────────────────
    // Bulk suspend — bulkSuspend() in MainActivity
    // ────────────────────────────────────────────────────────────

    @Test
    fun `bulk suspend over mixed selection transitions only ACTIVE entries`() = runBlocking {
        val dao = mixedDao()
        val vm = viewModelFor(dao)

        // Mirrors the bulk loop: unconditional per-subscription call.
        dao.current.forEach { vm.suspendSubscription(it.id) }

        assertEquals(SubscriptionStatus.SUSPENDED, dao.getSubscriptionById(1L)?.status)
        assertEquals(SubscriptionStatus.SUSPENDED, dao.getSubscriptionById(2L)?.status)
        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(3L)?.status)
        assertEquals(
            "only the ACTIVE subscription may be written to",
            listOf(1L),
            dao.updated.map { it.id }
        )
    }

    // ────────────────────────────────────────────────────────────
    // Bulk terminate — bulkTerminate() in MainActivity
    // ────────────────────────────────────────────────────────────

    @Test
    fun `bulk terminate over mixed selection transitions ACTIVE and SUSPENDED only`() = runBlocking {
        val dao = mixedDao()
        val vm = viewModelFor(dao)

        dao.current.forEach { vm.terminateSubscription(it.id) }

        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(1L)?.status)
        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(2L)?.status)
        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(3L)?.status)
        assertEquals(
            "TERMINATED entry must not be re-written (no-op guard)",
            listOf(1L, 2L),
            dao.updated.map { it.id }
        )
    }

    // ────────────────────────────────────────────────────────────
    // Bulk resume — bulkResume() in MainActivity
    // ────────────────────────────────────────────────────────────

    @Test
    fun `bulk resume over mixed selection transitions only SUSPENDED entries`() = runBlocking {
        val dao = mixedDao()
        val vm = viewModelFor(dao)

        dao.current.forEach { vm.resumeSubscription(it.id) }

        assertEquals(SubscriptionStatus.ACTIVE, dao.getSubscriptionById(1L)?.status)
        assertEquals(SubscriptionStatus.ACTIVE, dao.getSubscriptionById(2L)?.status)
        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(3L)?.status)
        assertEquals(
            "only the SUSPENDED subscription may be written to",
            listOf(2L),
            dao.updated.map { it.id }
        )
    }

    // ────────────────────────────────────────────────────────────
    // Bulk restore — bulkRestore() in MainActivity
    // ────────────────────────────────────────────────────────────

    @Test
    fun `bulk restore over mixed selection transitions only TERMINATED entries`() = runBlocking {
        val dao = mixedDao()
        val vm = viewModelFor(dao)

        dao.current.forEach { vm.restoreSubscription(it.id) }

        assertEquals(SubscriptionStatus.ACTIVE, dao.getSubscriptionById(1L)?.status)
        assertEquals(SubscriptionStatus.SUSPENDED, dao.getSubscriptionById(2L)?.status)
        assertEquals(SubscriptionStatus.ACTIVE, dao.getSubscriptionById(3L)?.status)
        assertEquals(
            "only the TERMINATED subscription may be written to",
            listOf(3L),
            dao.updated.map { it.id }
        )
    }

    // ────────────────────────────────────────────────────────────
    // Bulk delete — bulkDelete() in MainActivity
    // Hard delete is unconditional by design (confirmation dialog
    // guards the UI path), so every selected entry must be removed
    // exactly once regardless of status — with NO status update.
    // ────────────────────────────────────────────────────────────

    @Test
    fun `bulk delete removes every selected subscription regardless of status`() = runBlocking {
        val dao = mixedDao()
        val vm = viewModelFor(dao)

        dao.current.toList().forEach { vm.delete(it) }

        assertNull(dao.getSubscriptionById(1L))
        assertNull(dao.getSubscriptionById(2L))
        assertNull(dao.getSubscriptionById(3L))
        assertEquals(
            "each selected entry deleted exactly once",
            listOf(1L, 2L, 3L),
            dao.deleted.map { it.id }
        )
        assertTrue("delete must not issue any status update", dao.updated.isEmpty())
    }

    // ────────────────────────────────────────────────────────────
    // Repeated invocation is idempotent (double-tap / re-selection safety)
    // ────────────────────────────────────────────────────────────

    @Test
    fun `repeated bulk suspend and terminate are idempotent`() = runBlocking {
        val dao = mixedDao()
        val vm = viewModelFor(dao)

        // Two passes over the same selection (e.g. rapid double action).
        repeat(2) {
            dao.current.toList().forEach { vm.suspendSubscription(it.id) }
        }
        repeat(2) {
            dao.current.toList().forEach { vm.terminateSubscription(it.id) }
        }

        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(1L)?.status)
        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(2L)?.status)
        assertEquals(SubscriptionStatus.TERMINATED, dao.getSubscriptionById(3L)?.status)
        // Expected writes: suspend(id=1) + terminate(id=1) + terminate(id=2) = 3 total.
        // The TERMINATED entry (id=3) must never be written, and no subscription may be
        // written more than the number of distinct valid transitions it went through.
        assertEquals(
            "id=3 (TERMINATED) must never be written",
            emptyList<Long>(),
            dao.updated.filter { it.id == 3L }.map { it.id }
        )
        assertEquals(
            "exactly the valid transitions: suspend(1), terminate(1), terminate(2)",
            listOf(1L, 1L, 2L),
            dao.updated.map { it.id }
        )
    }
}