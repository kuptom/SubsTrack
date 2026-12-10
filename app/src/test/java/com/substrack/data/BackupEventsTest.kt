package com.substrack.data

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for event-history backup support in [BackupManager.loadAndValidate]:
 *  - backward compatibility: old backups without an "events" field import cleanly
 *    (checksum verification still passes, no new warnings);
 *  - events round-trip through validation: valid events survive, unknown
 *    eventTypes are skipped with warnings, duplicate event ids are skipped
 *    with warnings, null subscriptionId is allowed.
 *
 * The checksum helpers mirror BackupManager's internal canonical-body scheme
 * (same approach as BackupManagerTest).
 */
class BackupEventsTest {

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

    private fun eventDtoJson(
        id: Long,
        subscriptionId: Long? = 1L,
        subscriptionName: String = "Netflix",
        eventType: String = "CREATED",
        timestamp: Long = 1700000000000L,
        details: String? = null
    ): JsonObject = JsonObject().apply {
        addProperty("id", id)
        if (subscriptionId != null) addProperty("subscriptionId", subscriptionId)
        else add("subscriptionId", com.google.gson.JsonNull.INSTANCE)
        addProperty("subscriptionName", subscriptionName)
        addProperty("eventType", eventType)
        addProperty("timestamp", timestamp)
        if (details != null) addProperty("details", details)
        else add("details", com.google.gson.JsonNull.INSTANCE)
    }

    /**
     * Builds a backup JSON. When [events] is non-null the "events" field is
     * included (and counts.events set); when null the field is omitted entirely
     * (old-format backup).
     */
    private fun buildBackupJson(
        subscriptions: JsonArray,
        events: JsonArray? = null,
        includeChecksum: Boolean = true
    ): String {
        val tree = JsonObject()
        tree.addProperty("schemaVersion", 1)
        tree.addProperty("app", "substrack")
        tree.addProperty("appVersion", "1.0")
        tree.addProperty("createdAt", 1700000000000L)
        tree.add("counts", JsonObject().apply {
            addProperty("sub", subscriptions.size())
            if (events != null) addProperty("events", events.size())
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
        if (events != null) tree.add("events", events)

        // Round-trip through serialized JSON so the checksum is computed over
        // exactly the bytes that will be re-parsed.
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

    // ── 1. Backward compatibility: old backups without "events" ─────────

    @Test
    fun oldBackupWithoutEventsFieldImportsCleanly() {
        val subs = JsonArray().apply { add(subscriptionDtoJson()) }
        val json = buildBackupJson(subs, events = null)

        val result = BackupManager.loadAndValidate(json)

        assertEquals(1, result.subscriptions.size)
        assertEquals("Netflix", result.subscriptions[0].name)
        assertTrue("Old backup should yield empty events, got ${result.events}", result.events.isEmpty())
        assertTrue("Expected no warnings, got: ${result.warnings}", result.warnings.isEmpty())
    }

    @Test
    fun oldBackupWithoutEventsPassesChecksumVerification() {
        // A valid checksum over a body WITHOUT the "events" field must still
        // verify (no checksum-mismatch exception).
        val subs = JsonArray().apply { add(subscriptionDtoJson()) }
        val json = buildBackupJson(subs, events = null, includeChecksum = true)

        val result = BackupManager.loadAndValidate(json) // must not throw

        assertEquals(1, result.subscriptions.size)
        assertTrue(result.events.isEmpty())
        assertTrue(result.warnings.isEmpty())
    }

    @Test
    fun oldBackupWithoutEventsStillSanitizesSubscriptions() {
        val subs = JsonArray().apply {
            add(subscriptionDtoJson(id = 1, name = "Good", paymentFrequency = "MONTHLY"))
            add(subscriptionDtoJson(id = 2, name = "Bad", paymentFrequency = "FORTNIGHTLY"))
        }
        val json = buildBackupJson(subs, events = null)

        val result = BackupManager.loadAndValidate(json)

        assertEquals(1, result.subscriptions.size)
        assertEquals("Good", result.subscriptions[0].name)
        assertTrue(result.warnings.any { it.contains("FORTNIGHTLY") })
        assertTrue(result.events.isEmpty())
    }

    // ── 2. Events round-trip through validation ─────────────────────────

    @Test
    fun validEventsRoundTripWithChecksum() {
        val subs = JsonArray().apply { add(subscriptionDtoJson()) }
        val events = JsonArray().apply {
            add(eventDtoJson(id = 10, subscriptionId = 1L, eventType = "CREATED"))
            add(eventDtoJson(id = 11, subscriptionId = null, subscriptionName = "", eventType = "EDITED", details = "renamed"))
        }
        val json = buildBackupJson(subs, events = events)

        val result = BackupManager.loadAndValidate(json)

        assertEquals(2, result.events.size)
        assertEquals(10L, result.events[0].id)
        assertEquals(1L, result.events[0].subscriptionId)
        assertEquals("CREATED", result.events[0].eventType)
        // null subscriptionId is allowed
        assertEquals(11L, result.events[1].id)
        assertEquals(null, result.events[1].subscriptionId)
        assertEquals("EDITED", result.events[1].eventType)
        assertEquals("renamed", result.events[1].details)
        assertTrue("Expected no warnings, got: ${result.warnings}", result.warnings.isEmpty())
    }

    @Test
    fun unknownEventTypeIsSkippedWithWarning() {
        val subs = JsonArray().apply { add(subscriptionDtoJson()) }
        val events = JsonArray().apply {
            add(eventDtoJson(id = 1, eventType = "CREATED"))
            add(eventDtoJson(id = 2, eventType = "TELEPORTED"))
        }
        val json = buildBackupJson(subs, events = events)

        val result = BackupManager.loadAndValidate(json)

        assertEquals(1, result.events.size)
        assertEquals(1L, result.events[0].id)
        assertTrue(result.warnings.any { it.contains("TELEPORTED") })
        assertTrue(result.warnings.any { it.contains("id 2") })
    }

    @Test
    fun duplicateEventIdIsSkippedWithWarning() {
        val subs = JsonArray().apply { add(subscriptionDtoJson()) }
        val events = JsonArray().apply {
            add(eventDtoJson(id = 5, eventType = "CREATED"))
            add(eventDtoJson(id = 5, eventType = "EDITED"))
            add(eventDtoJson(id = 6, eventType = "EDITED"))
        }
        val json = buildBackupJson(subs, events = events)

        val result = BackupManager.loadAndValidate(json)

        assertEquals(2, result.events.size)
        assertEquals(5L, result.events[0].id)
        assertEquals("CREATED", result.events[0].eventType) // first occurrence wins
        assertEquals(6L, result.events[1].id)
        assertTrue(result.warnings.any { it.contains("duplicate") })
        assertTrue(result.warnings.any { it.contains("id 5") })
    }

    @Test
    fun emptyEventsArrayImportsCleanly() {
        val subs = JsonArray().apply { add(subscriptionDtoJson()) }
        val json = buildBackupJson(subs, events = JsonArray())

        val result = BackupManager.loadAndValidate(json)

        assertTrue(result.events.isEmpty())
        assertTrue("Expected no warnings, got: ${result.warnings}", result.warnings.isEmpty())
    }

    @Test
    fun eventsWithValidChecksumVerifyAgainstTamperedBody() {
        // Sanity: the checksum scheme covers the events field — tampering with
        // an event after signing must produce a checksum mismatch.
        val subs = JsonArray().apply { add(subscriptionDtoJson()) }
        val events = JsonArray().apply { add(eventDtoJson(id = 1, eventType = "CREATED")) }
        val json = buildBackupJson(subs, events = events)
        val tree = gson.fromJson(json, JsonObject::class.java)
        tree.getAsJsonArray("events")[0].asJsonObject.addProperty("eventType", "EDITED")
        val tampered = gson.toJson(tree)

        try {
            BackupManager.loadAndValidate(tampered)
            org.junit.Assert.fail("Expected BackupFormatException for tampered events")
        } catch (e: BackupFormatException) {
            assertTrue(e.message!!.contains("checksum", ignoreCase = true))
        }
    }
}