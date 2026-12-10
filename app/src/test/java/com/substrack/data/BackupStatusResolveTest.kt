package com.substrack.data

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the backup lifecycle-state resolution (Task 1a):
 *  - [BackupManager] `resolveStatus` (private — exercised via reflection, the same
 *    technique [SubscriptionDatabaseTest] uses for migration internals):
 *      * the new `status` field wins over the legacy `isActive` boolean,
 *      * isActive == false (no status) -> TERMINATED,
 *      * isActive == true / missing    -> ACTIVE.
 *  - Unknown `status` strings degrade gracefully: `sanitize` (via the public
 *    [BackupManager.loadAndValidate]) nulls the field and records a warning, so
 *    resolveStatus falls back to the legacy boolean — no crash, no skipped row.
 *  - Legacy backup JSON (isActive only, no status) parses and resolves correctly.
 */
class BackupStatusResolveTest {

    private val gson = Gson()

    /** Reflectively invoke BackupManager's private `SubscriptionBackupDto.resolveStatus()`. */
    private fun resolveStatus(dto: SubscriptionBackupDto): SubscriptionStatus {
        val instance = BackupManager::class.java.getDeclaredField("INSTANCE").get(null)
        val method = BackupManager::class.java.declaredMethods.firstOrNull { m ->
            m.name.startsWith("resolveStatus") &&
                m.parameterTypes.any { it == SubscriptionBackupDto::class.java }
        } ?: throw AssertionError("private resolveStatus(SubscriptionBackupDto) not found on BackupManager")
        method.isAccessible = true
        // Extension function: the receiver is the first parameter.
        val receiverParam = method.parameterTypes.first()
        val args = method.parameterTypes.map { p -> if (p == receiverParam) dto else null }.toTypedArray()
        return method.invoke(instance, *args) as SubscriptionStatus
    }

    private fun dto(status: String? = null, isActive: Boolean? = null) = SubscriptionBackupDto(
        id = 1,
        name = "Netflix",
        status = status,
        isActive = isActive
    )

    // ────────────────────────────────────────────────────────────
    // resolveStatus precedence
    // ────────────────────────────────────────────────────────────

    @Test
    fun `status field wins over isActive`() {
        assertEquals(SubscriptionStatus.SUSPENDED, resolveStatus(dto(status = "SUSPENDED", isActive = true)))
        assertEquals(SubscriptionStatus.TERMINATED, resolveStatus(dto(status = "TERMINATED", isActive = true)))
        assertEquals(SubscriptionStatus.ACTIVE, resolveStatus(dto(status = "ACTIVE", isActive = false)))
    }

    @Test
    fun `isActive false without status resolves to TERMINATED`() {
        assertEquals(SubscriptionStatus.TERMINATED, resolveStatus(dto(status = null, isActive = false)))
    }

    @Test
    fun `isActive true without status resolves to ACTIVE`() {
        assertEquals(SubscriptionStatus.ACTIVE, resolveStatus(dto(status = null, isActive = true)))
    }

    @Test
    fun `missing status and isActive both resolve to ACTIVE`() {
        assertEquals(SubscriptionStatus.ACTIVE, resolveStatus(dto(status = null, isActive = null)))
    }

    // ────────────────────────────────────────────────────────────
    // Unknown status — graceful degradation through loadAndValidate + resolveStatus
    // ────────────────────────────────────────────────────────────

    @Test
    fun `unknown status is nulled with a warning and falls back to legacy isActive`() {
        val file = BackupManager.loadAndValidate(backupJsonWithSubscription(status = "PAUSED", isActive = false))

        assertEquals(1, file.subscriptions.size)
        val sanitized = file.subscriptions.single()
        assertNull("unknown status must be nulled by sanitize", sanitized.status)
        assertTrue(
            "a warning about the unknown status is expected, got: ${file.warnings}",
            file.warnings.any { it.contains("PAUSED") }
        )
        // The fallback then applies the legacy boolean.
        assertEquals(SubscriptionStatus.TERMINATED, resolveStatus(sanitized))
    }

    @Test
    fun `unknown status without isActive falls back to ACTIVE without crashing`() {
        val file = BackupManager.loadAndValidate(backupJsonWithSubscription(status = "ARCHIVED", isActive = null))

        val sanitized = file.subscriptions.single()
        assertNull(sanitized.status)
        assertEquals(SubscriptionStatus.ACTIVE, resolveStatus(sanitized))
    }

    // ────────────────────────────────────────────────────────────
    // Legacy backup JSON (isActive only)
    // ────────────────────────────────────────────────────────────

    @Test
    fun `legacy backup with isActive true imports as ACTIVE`() {
        val file = BackupManager.loadAndValidate(backupJsonWithSubscription(status = null, isActive = true))

        val sanitized = file.subscriptions.single()
        assertNull("legacy JSON carries no status field", sanitized.status)
        assertEquals(SubscriptionStatus.ACTIVE, resolveStatus(sanitized))
    }

    @Test
    fun `legacy backup with isActive false imports as TERMINATED`() {
        val file = BackupManager.loadAndValidate(backupJsonWithSubscription(status = null, isActive = false))

        val sanitized = file.subscriptions.single()
        assertEquals(SubscriptionStatus.TERMINATED, resolveStatus(sanitized))
    }

    @Test
    fun `new backup with status field round-trips through loadAndValidate unchanged`() {
        val file = BackupManager.loadAndValidate(backupJsonWithSubscription(status = "SUSPENDED", isActive = null))

        val sanitized = file.subscriptions.single()
        assertEquals("SUSPENDED", sanitized.status)
        assertEquals(SubscriptionStatus.SUSPENDED, resolveStatus(sanitized))
        // The only warning allowed is the missing-checksum one (this JSON carries no checksum).
        assertTrue(
            "no status-related warnings expected, got: ${file.warnings}",
            file.warnings.all { it.contains("checksum", ignoreCase = true) }
        )
    }

    // ────────────────────────────────────────────────────────────
    // JSON builder (no checksum — loadAndValidate only warns about that)
    // ────────────────────────────────────────────────────────────

    private fun backupJsonWithSubscription(status: String?, isActive: Boolean?): String {
        val sub = JsonObject().apply {
            addProperty("id", 1)
            addProperty("name", "Netflix")
            addProperty("paymentAmount", 199.0)
            if (status != null) addProperty("status", status)
            if (isActive != null) addProperty("isActive", isActive)
            addProperty("startDate", 1700000000000L)
            addProperty("paymentFrequency", "MONTHLY")
            addProperty("contractDurationType", "MONTHS")
            addProperty("contractDurationValue", 1)
            add("contractEndDate", null)
            addProperty("icon", "movie")
            addProperty("currency", "CZK")
            add("dismissedUntil", null)
            add("lastNotifiedDate", null)
            addProperty("remindersEnabled", true)
            addProperty("reminderType", "TWO_WEEKS")
            add("customReminderDays", null)
        }
        val tree = JsonObject().apply {
            addProperty("schemaVersion", 1)
            addProperty("app", "substrack")
            add("subscriptions", JsonArray().apply { add(sub) })
            add("notificationHistory", JsonArray())
        }
        return gson.toJson(tree)
    }
}