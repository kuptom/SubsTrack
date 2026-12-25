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
        reminderType: String = "TWO_WEEKS",
        // New single-trigger reminder fields. Null = omit from the JSON,
        // simulating an old backup file without these fields.
        reminderDaysBefore: Int? = null,
        reminderTimeHour: Int? = null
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
        if (reminderDaysBefore != null) addProperty("reminderDaysBefore", reminderDaysBefore)
        if (reminderTimeHour != null) addProperty("reminderTimeHour", reminderTimeHour)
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

    // ── Single-trigger reminder fields (reminderDaysBefore / reminderTimeHour) ──

    @Test
    fun newReminderFieldsAreExportedToBackupDto() {
        val sub = Subscription(
            reminderDaysBefore = 60,
            reminderTimeHour = 9
        )

        // toBackupDto is a member extension of the BackupManager object.
        val dto = with(BackupManager) { sub.toBackupDto() }

        assertEquals(60, dto.reminderDaysBefore)
        assertEquals(9, dto.reminderTimeHour)
        // Legacy fields are still mirrored for forward compatibility.
        assertEquals("TWO_WEEKS", dto.reminderType)
    }

    @Test
    fun newReminderFieldsAreImportedFromBackupDto() {
        val dto = SubscriptionBackupDto(
            reminderType = "CUSTOM",
            customReminderDays = 7,
            reminderDaysBefore = 30,
            reminderTimeHour = 18
        )

        val entity = with(BackupManager) { dto.toEntity() }

        assertEquals(30, entity.reminderDaysBefore)
        assertEquals(18, entity.reminderTimeHour)
    }

    @Test
    fun oldBackupWithoutNewReminderFieldsDefaultsTo14And12() {
        // subscriptionDtoJson omits reminderDaysBefore/reminderTimeHour when null,
        // simulating a backup file written by an older app version.
        val subs = JsonArray().apply { add(subscriptionDtoJson()) }
        val json = buildValidBackupJson(subs)

        val result = BackupManager.loadAndValidate(json)

        val dto = result.subscriptions[0]
        assertEquals(14, dto.reminderDaysBefore)
        assertEquals(12, dto.reminderTimeHour)
        assertTrue("Expected no warnings, got: ${result.warnings}", result.warnings.isEmpty())
    }

    @Test
    fun newReminderFieldsRoundTripThroughParseAndEntityMapping() {
        val subs = JsonArray().apply {
            add(subscriptionDtoJson(reminderDaysBefore = 45, reminderTimeHour = 7))
        }
        val json = buildValidBackupJson(subs, includeChecksum = false)

        val result = BackupManager.loadAndValidate(json)
        val entity = with(BackupManager) { result.subscriptions[0].toEntity() }

        assertEquals(45, entity.reminderDaysBefore)
        assertEquals(7, entity.reminderTimeHour)
    }

    @Test
    fun outOfRangeReminderValuesAreClampedOnImport() {
        val dto = SubscriptionBackupDto(
            reminderDaysBefore = -5,
            reminderTimeHour = 99
        )

        val entity = with(BackupManager) { dto.toEntity() }

        assertEquals(0, entity.reminderDaysBefore)
        assertEquals(23, entity.reminderTimeHour)
    }

    @Test
    fun reminderTimeMinutesRoundTripAndOldBackupsDefaultToZero() {
        // :30 slot survives export → import.
        val dto30 = SubscriptionBackupDto(reminderTimeHour = 14, reminderTimeMinutes = 30)
        val entity30 = with(BackupManager) { dto30.toEntity() }
        assertEquals(30, entity30.reminderTimeMinutes)
        assertEquals(30, with(BackupManager) { entity30.toBackupDto() }.reminderTimeMinutes)

        // Any value >= 30 normalizes to the :30 slot; anything below means :00.
        assertEquals(30, with(BackupManager) { SubscriptionBackupDto(reminderTimeMinutes = 45).toEntity() }.reminderTimeMinutes)
        assertEquals(0, with(BackupManager) { SubscriptionBackupDto(reminderTimeMinutes = 29).toEntity() }.reminderTimeMinutes)

        // Old backups without the field default to 0 (Gson default) — the old
        // hour-only behavior.
        assertEquals(0, SubscriptionBackupDto().reminderTimeMinutes)
    }
}
