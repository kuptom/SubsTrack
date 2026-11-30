package com.substrack.data

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupManagerTest {

    private val gson = GsonBuilder().serializeNulls().create()

    // ── Checksum helpers (mirror BackupManager's internal algorithm) ────

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun canonicalize(element: JsonElement): String = when (element) {
        is JsonObject -> {
            val sortedKeys = element.keySet().sorted()
            sortedKeys.joinToString(prefix = "{", postfix = "}", separator = ",") { k ->
                "${gson.toJson(k)}:${canonicalize(element[k])}"
            }
        }
        is JsonArray -> element.joinToString(prefix = "[", postfix = "]") { canonicalize(it) }
        else -> gson.toJson(element)
    }

    private fun buildValidBackupJson(
        subscriptions: JsonArray,
        schemaVersion: Int = 1,
        app: String = "substrack",
        includeChecksum: Boolean = true
    ): String {
        val tree = JsonObject()
        tree.addProperty("schemaVersion", schemaVersion)
        tree.addProperty("app", app)
        tree.addProperty("appVersion", "1.0")
        tree.addProperty("createdAt", 1700000000000L)
        tree.add("counts", JsonObject().apply {
            addProperty("sub", subscriptions.size())
            addProperty("history", 0)
        })
        tree.add("preferences", JsonObject().apply {
            addProperty("theme", "SYSTEM")
            addProperty("language", "system")
            addProperty("currency", "CZK")
            add("sort", JsonObject().apply {
                addProperty("key", "EXPIRY_DATE")
                addProperty("direction", "ASCENDING")
            })
        })
        tree.add("subscriptions", subscriptions)
        tree.add("notificationHistory", JsonArray())

        // Round-trip through the serialized JSON (as BackupManager does) so the
        // checksum is computed over exactly the bytes that will be re-parsed.
        val raw = gson.fromJson(gson.toJson(tree), JsonObject::class.java)
        val body = JsonObject()
        for ((k, v) in raw.entrySet()) {
            if (k == "checksum" || k == "warnings") continue
            body.add(k, v)
        }
        if (includeChecksum) {
            raw.addProperty("checksum", sha256Hex(canonicalize(body)))
        }
        return gson.toJson(raw)
    }

    private fun subscriptionDtoJson(
        id: Long = 1,
        name: String = "Netflix",
        paymentAmount: Double = 199.0,
        paymentFrequency: String = "MONTHLY",
        contractDurationType: String = "MONTHS",
        reminderType: String = "TWO_WEEKS"
    ): JsonObject = JsonObject().apply {
        addProperty("id", id)
        addProperty("name", name)
        addProperty("paymentAmount", paymentAmount)
        addProperty("isActive", true)
        addProperty("startDate", 1700000000000L)
        addProperty("paymentFrequency", paymentFrequency)
        addProperty("contractDurationType", contractDurationType)
        addProperty("contractDurationValue", 1)
        add("contractEndDate", null)
        addProperty("icon", "movie")
        addProperty("currency", "CZK")
        add("dismissedUntil", null)
        add("lastNotifiedDate", null)
        addProperty("remindersEnabled", true)
        addProperty("reminderType", reminderType)
        add("customReminderDays", null)
    }

    // ── Tests ──────────────────────────────────────────────────────

    @Test
    fun validBackupSucceedsWithCleanWarnings() {
        val subs = JsonArray().apply { add(subscriptionDtoJson()) }
        val json = buildValidBackupJson(subs)

        val result = BackupManager.loadAndValidate(json)

        assertEquals(1, result.schemaVersion)
        assertEquals("substrack", result.app)
        assertEquals(1, result.subscriptions.size)
        assertEquals("Netflix", result.subscriptions[0].name)
        assertTrue("Expected no warnings, got: ${result.warnings}", result.warnings.isEmpty())
    }

    @Test
    fun validBackupWithMultipleSubscriptionsSucceeds() {
        val subs = JsonArray().apply {
            add(subscriptionDtoJson(id = 1, name = "Netflix"))
            add(subscriptionDtoJson(id = 2, name = "Spotify", paymentFrequency = "WEEKLY"))
        }
        val json = buildValidBackupJson(subs)

        val result = BackupManager.loadAndValidate(json)

        assertEquals(2, result.subscriptions.size)
        assertTrue(result.warnings.isEmpty())
    }

    @Test
    fun invalidJsonThrowsBackupFormatException() {
        try {
            BackupManager.loadAndValidate("this is not json at all")
            fail("Expected BackupFormatException")
        } catch (e: BackupFormatException) {
            assertTrue(e.message!!.isNotBlank())
        }
    }

    @Test
    fun emptyJsonThrowsBackupFormatException() {
        try {
            BackupManager.loadAndValidate("")
            fail("Expected BackupFormatException")
        } catch (e: BackupFormatException) {
            assertTrue(e.message!!.isNotBlank())
        }
    }

    @Test
    fun wrongAppThrowsBackupFormatException() {
        val subs = JsonArray().apply { add(subscriptionDtoJson()) }
        val json = buildValidBackupJson(subs, app = "not-substrack-app", includeChecksum = false)

        try {
            BackupManager.loadAndValidate(json)
            fail("Expected BackupFormatException")
        } catch (e: BackupFormatException) {
            assertTrue(e.message!!.contains("app", ignoreCase = true))
        }
    }

    @Test
    fun unknownSchemaVersionThrowsBackupFormatException() {
        val subs = JsonArray().apply { add(subscriptionDtoJson()) }
        val json = buildValidBackupJson(subs, schemaVersion = 2, includeChecksum = false)

        try {
            BackupManager.loadAndValidate(json)
            fail("Expected BackupFormatException")
        } catch (e: BackupFormatException) {
            assertTrue(e.message!!.contains("schema", ignoreCase = true))
        }
    }

    @Test
    fun unknownEnumValueInSubscriptionIsSkippedWithWarning() {
        // Document actual behavior: unknown paymentFrequency -> subscription skipped, warning recorded
        val subs = JsonArray().apply {
            add(subscriptionDtoJson(id = 1, name = "Good", paymentFrequency = "MONTHLY"))
            add(subscriptionDtoJson(id = 2, name = "Bad", paymentFrequency = "FORTNIGHTLY"))
        }
        val json = buildValidBackupJson(subs, includeChecksum = false)

        val result = BackupManager.loadAndValidate(json)

        assertEquals(1, result.subscriptions.size)
        assertEquals("Good", result.subscriptions[0].name)
        assertTrue("Expected a warning, got: ${result.warnings}", result.warnings.isNotEmpty())
        assertTrue(result.warnings.any { it.contains("FORTNIGHTLY") })
    }

    @Test
    fun missingChecksumSucceedsWithWarning() {
        val subs = JsonArray().apply { add(subscriptionDtoJson()) }
        val json = buildValidBackupJson(subs, includeChecksum = false)

        val result = BackupManager.loadAndValidate(json)

        assertEquals(1, result.subscriptions.size)
        assertTrue("Expected warnings, got empty", result.warnings.isNotEmpty())
        assertTrue(result.warnings.any { it.contains("checksum", ignoreCase = true) })
    }

    @Test
    fun wrongChecksumThrowsBackupFormatException() {
        val subs = JsonArray().apply { add(subscriptionDtoJson()) }
        val json = buildValidBackupJson(subs, includeChecksum = false)
        // Inject a bogus checksum after the fact
        val tree = gson.fromJson(json, JsonObject::class.java)
        tree.addProperty("checksum", "deadbeef".repeat(8))
        val tampered = gson.toJson(tree)

        try {
            BackupManager.loadAndValidate(tampered)
            fail("Expected BackupFormatException")
        } catch (e: BackupFormatException) {
            assertTrue(e.message!!.contains("checksum", ignoreCase = true))
        }
    }
}
