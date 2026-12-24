package com.substrack.data

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Unit tests for [BackupCrypto] — pure-JVM PBKDF2-HMAC-SHA256 + AES-256-GCM
 * backup encryption. No Android APIs are exercised.
 *
 * Note: PBKDF2 with 210k iterations is deliberately slow (~0.2–1s per call),
 * so each test performs only the encrypt/decrypt calls it strictly needs.
 * Structurally invalid envelopes are crafted directly as JSON (validation
 * rejects them before any key derivation happens), avoiding needless PBKDF2 work.
 */
class BackupCryptoTest {

    private val realisticJson = """
        {"app":"substrack","schemaVersion":1,
         "subscriptions":[{"id":1,"name":"Předplatné — kavárna \"Kávičárna\" \u2014 p\u0159ízemí",
         "emoji": "🎬🔥",
         "amount":199.0,"currency":"CZK"}],
         "note":"line1\nline2\ttabbed \"quoted\" — čřďžň"}
    """.trimIndent()

    // ── Helpers ──────────────────────────────────────────────────────────

    /** Asserts that [block] throws [BackupCryptoException] with the expected reason. */
    private fun expectCryptoFailure(expected: BackupCrypto.FailureReason, block: () -> Unit) {
        try {
            block()
            fail("Expected BackupCryptoException(${expected})")
        } catch (e: BackupCrypto.BackupCryptoException) {
            assertEquals("Unexpected failure reason (msg: ${e.message})", expected, e.reason)
        }
    }

    /** Parses bytes into a JsonObject, mirroring how the envelope is consumed. */
    private fun parse(bytes: ByteArray): JsonObject =
        JsonParser.parseString(String(bytes, Charsets.UTF_8)).asJsonObject

    /** Flips one byte of the base64-decoded [field] of [env], keeping base64 valid. */
    private fun flipOneByte(env: JsonObject, field: String) {
        val raw = Base64.getDecoder().decode(env.get(field).asString)
        raw[raw.size / 2] = raw[raw.size / 2].toInt().xor(0x01).toByte()
        env.addProperty(field, Base64.getEncoder().encodeToString(raw))
    }

    // ── 1. Round-trip ────────────────────────────────────────────────────

    @Test
    fun encryptThenDecryptRoundTripsUnicodeJson() {
        val encrypted = BackupCrypto.encrypt(realisticJson, "heslo123")
        val decrypted = BackupCrypto.decrypt(encrypted, "heslo123")
        assertEquals(realisticJson, decrypted)
    }

    // ── 2. Random salt/IV ────────────────────────────────────────────────

    @Test
    fun sameInputEncryptsToDifferentBytesEachTime() {
        val a = BackupCrypto.encrypt(realisticJson, "same-password")
        val b = BackupCrypto.encrypt(realisticJson, "same-password")
        assertNotEquals("Salt/IV must differ per encryption", a.toList(), b.toList())
        // Both must still decrypt correctly.
        assertEquals(realisticJson, BackupCrypto.decrypt(a, "same-password"))
        assertEquals(realisticJson, BackupCrypto.decrypt(b, "same-password"))
    }

    // ── 3. Wrong password ────────────────────────────────────────────────

    @Test
    fun wrongPasswordFailsWithWrongPasswordOrCorrupt() {
        val encrypted = BackupCrypto.encrypt(realisticJson, "correct-password")
        expectCryptoFailure(BackupCrypto.FailureReason.WRONG_PASSWORD_OR_CORRUPT) {
            BackupCrypto.decrypt(encrypted, "wrong-password")
        }
    }

    // ── 4. Tampered ciphertext ───────────────────────────────────────────

    @Test
    fun tamperedCiphertextFailsAeadAuthentication() {
        val encrypted = BackupCrypto.encrypt(realisticJson, "pw")
        val env = parse(encrypted)
        flipOneByte(env, "ciphertext")
        expectCryptoFailure(BackupCrypto.FailureReason.WRONG_PASSWORD_OR_CORRUPT) {
            BackupCrypto.decrypt(env.toString().toByteArray(Charsets.UTF_8), "pw")
        }
    }

    // ── 5. Tampered salt/iv ──────────────────────────────────────────────

    @Test
    fun tamperedSaltOrIvStillThrowsBackupCryptoException() {
        val encrypted = BackupCrypto.encrypt(realisticJson, "pw")

        // Tampered salt (valid base64, different key material).
        val saltEnv = parse(encrypted)
        flipOneByte(saltEnv, "salt")

        // Tampered iv (valid base64, different counter).
        val ivEnv = parse(encrypted)
        flipOneByte(ivEnv, "iv")

        for ((label, tampered) in listOf("salt" to saltEnv, "iv" to ivEnv)) {
            try {
                BackupCrypto.decrypt(tampered.toString().toByteArray(Charsets.UTF_8), "pw")
                fail("Expected BackupCryptoException for tampered $label")
            } catch (e: BackupCrypto.BackupCryptoException) {
                assertTrue(
                    "Tampered $label must yield a defined reason, got ${e.reason}",
                    e.reason == BackupCrypto.FailureReason.WRONG_PASSWORD_OR_CORRUPT ||
                        e.reason == BackupCrypto.FailureReason.INVALID_ENVELOPE
                )
            }
        }
    }

    // ── 6. Malformed envelopes ───────────────────────────────────────────

    /**
     * Builds a structurally valid envelope directly (no crypto work) so each
     * malformed variant can be crafted by removing/changing one field.
     */
    private fun baseEnvelope(): JsonObject = JsonObject().apply {
        addProperty("format", BackupCrypto.ENVELOPE_FORMAT)
        addProperty("version", BackupCrypto.ENVELOPE_VERSION)
        addProperty("kdf", BackupCrypto.KDF_ALGORITHM)
        addProperty("iterations", BackupCrypto.ITERATIONS)
        addProperty("salt", Base64.getEncoder().encodeToString(ByteArray(16) { 1 }))
        addProperty("iv", Base64.getEncoder().encodeToString(ByteArray(12) { 2 }))
        addProperty("ciphertext", Base64.getEncoder().encodeToString(ByteArray(32) { 3 }))
    }

    private fun malformed(edit: (JsonObject) -> Unit): ByteArray {
        val env = baseEnvelope()
        edit(env)
        return env.toString().toByteArray(Charsets.UTF_8)
    }

    private val invalidEnvelopeCases: Map<String, ByteArray> = mapOf(
        "missing format" to malformed { env -> env.remove("format") },
        "missing version" to malformed { env -> env.remove("version") },
        "missing kdf" to malformed { env -> env.remove("kdf") },
        "missing salt" to malformed { env -> env.remove("salt") },
        "missing iv" to malformed { env -> env.remove("iv") },
        "missing ciphertext" to malformed { env -> env.remove("ciphertext") },
        "wrong format string" to malformed { env -> env.addProperty("format", "other-format") },
        "wrong version" to malformed { env -> env.addProperty("version", 99) },
        "wrong kdf string" to malformed { env -> env.addProperty("kdf", "bcrypt") },
        "non-numeric iterations" to malformed { env ->
            env.remove("iterations"); env.addProperty("iterations", "lots")
        },
        "iterations too low (500)" to malformed { env -> env.addProperty("iterations", 500) },
        "iterations too high (20000000)" to malformed { env -> env.addProperty("iterations", 20_000_000) },
        "invalid base64 in salt" to malformed { env -> env.addProperty("salt", "not base64 @@@") },
        "invalid base64 in iv" to malformed { env -> env.addProperty("iv", "!!!!") },
        "plain text bytes" to "this is definitely not json".toByteArray(Charsets.UTF_8),
        "empty bytes" to ByteArray(0)
    )

    @Test
    fun malformedEnvelopesFailWithInvalidEnvelope() {
        val leaks = mutableListOf<String>()
        for ((label, bytes) in invalidEnvelopeCases) {
            try {
                BackupCrypto.decrypt(bytes, "whatever")
                leaks += "$label: no exception at all"
            } catch (e: BackupCrypto.BackupCryptoException) {
                if (e.reason != BackupCrypto.FailureReason.INVALID_ENVELOPE) {
                    leaks += "$label: wrong reason ${e.reason}"
                }
            } catch (e: Exception) {
                leaks += "$label: leaked ${e.javaClass.simpleName}"
            }
        }
        assertTrue(
            "decrypt() must map all structural errors to BackupCryptoException(INVALID_ENVELOPE), " +
                "but these cases violate the documented contract: $leaks",
            leaks.isEmpty()
        )
    }

    // ── 7. isEncryptedEnvelope ───────────────────────────────────────────

    @Test
    fun isEncryptedEnvelopeDetectsEnvelopesCorrectly() {
        val encrypted = BackupCrypto.encrypt(realisticJson, "pw")

        // Produced envelope → true.
        assertTrue(BackupCrypto.isEncryptedEnvelope(encrypted))

        // With leading UTF-8 BOM → still true (parseEnvelope trims it).
        val withBom = ("\uFEFF" + String(encrypted, Charsets.UTF_8)).toByteArray(Charsets.UTF_8)
        assertTrue(BackupCrypto.isEncryptedEnvelope(withBom))

        // Typical plaintext backup payload → false.
        val plainBackup = """{"app":"substrack","schemaVersion":1,"checksum":"abc123"}"""
        assertFalse(BackupCrypto.isEncryptedEnvelope(plainBackup.toByteArray(Charsets.UTF_8)))

        // Garbage bytes → false, never throws.
        assertFalse(BackupCrypto.isEncryptedEnvelope(byteArrayOf(0, 1, 2, 3, -1, -2)))
        assertFalse(BackupCrypto.isEncryptedEnvelope("}{ not json".toByteArray(Charsets.UTF_8)))

        // Valid JSON with a numeric version but no format field → false.
        val noFormat = JsonObject().apply {
            addProperty("version", 1)
            addProperty("kdf", BackupCrypto.KDF_ALGORITHM)
        }
        assertFalse(BackupCrypto.isEncryptedEnvelope(noFormat.toString().toByteArray(Charsets.UTF_8)))
    }

    // ── 8. Empty password ────────────────────────────────────────────────

    @Test
    fun emptyPasswordThrowsIllegalArgumentException() {
        try {
            BackupCrypto.encrypt(realisticJson, "")
            fail("Expected IllegalArgumentException for empty password")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("password", ignoreCase = true))
        }
    }

    // ── 9. Envelope shape ────────────────────────────────────────────────

    @Test
    fun envelopeHasExactlyTheExpectedFields() {
        val env = parse(BackupCrypto.encrypt(realisticJson, "pw"))
        assertEquals(setOf("format", "version", "kdf", "iterations", "salt", "iv", "ciphertext"), env.keySet())
        assertEquals(BackupCrypto.ENVELOPE_FORMAT, env.get("format").asString)
        assertEquals(BackupCrypto.ENVELOPE_VERSION, env.get("version").asInt)
        assertEquals(BackupCrypto.KDF_ALGORITHM, env.get("kdf").asString)
        assertEquals(BackupCrypto.ITERATIONS, env.get("iterations").asInt)
    }

    // ── 10. Unicode password round-trip ──────────────────────────────────

    @Test
    fun unicodePasswordRoundTripsThroughValidUtf8() {
        val password = "šđžťňáíé😀"
        val encrypted = BackupCrypto.encrypt(realisticJson, password)
        val decrypted = BackupCrypto.decrypt(encrypted, password)
        assertEquals(realisticJson, decrypted)
        // Decrypted output must be valid UTF-8 (no replacement characters).
        val bytes = decrypted.toByteArray(Charsets.UTF_8)
        assertEquals(realisticJson, String(bytes, Charsets.UTF_8))
        assertFalse(String(bytes, Charsets.UTF_8).contains("\uFFFD"))
    }

    // ── 11. Full BackupManager on-disk payload is not an envelope ────────

    @Test
    fun fullBackupManagerPayloadIsNotAnEnvelope() {
        // Faithful shape of what BackupManager.export writes (BackupFile wire
        // format with counts, preferences and subscription entries).
        val backupManagerJson = """
            {"schemaVersion":1,"app":"substrack","appVersion":"2.1.0",
             "createdAt":1700000000000,
             "counts":{"sub":1,"events":0},
             "checksum":"0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
             "preferences":{"theme":"SYSTEM","language":"system","currency":"CZK",
                            "sort":{"key":"EXPIRY_DATE","direction":"ASCENDING"}},
             "subscriptions":[{"id":1,"name":"Netflix","currency":"CZK",
                               "paymentFrequency":"MONTHLY","icon":"","startDate":0}],
             "events":[],"warnings":[]}
        """.trimIndent()
        val bytes = backupManagerJson.toByteArray(Charsets.UTF_8)

        // Must not be mistaken for an encrypted envelope.
        assertFalse(BackupCrypto.isEncryptedEnvelope(bytes))

        // And decrypt must surface a clean INVALID_ENVELOPE (no Gson leak),
        // which is what BackupManager maps to backup_error_invalid_encvelope.
        expectCryptoFailure(BackupCrypto.FailureReason.INVALID_ENVELOPE) {
            BackupCrypto.decrypt(bytes, "whatever")
        }
    }
}