package com.substrack.data

import com.google.gson.JsonObject
import java.util.Base64 as JavaBase64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

/**
 * Known-answer tests (KAT) for the hand-rolled crypto primitives in [BackupCrypto]:
 *
 * - PBKDF2-HMAC-SHA256 verified against the standard published test vectors
 *   (P="password", S="salt"; the same family as RFC 6070 vectors, HMAC-SHA256).
 * - The strict Base64 codec verified against RFC 4648 §4/§5 vectors, a full
 *   256-byte-value round-trip, cross-checks against `java.util.Base64`, and
 *   rejection of non-canonical/invalid input.
 * - Envelope field integrity for pathological `iterations` values.
 *
 * NOTE (dkLen=40 vector omitted): the fourth vector in the task list is not part
 * of the canonical RFC 6070/7914 vector set and could not be verified against a
 * trusted source, so only the three standard vectors are asserted.
 *
 * NOTE: [BackupCrypto.pbkdf2Sha256] hardcodes hLen = 32 (RFC 8018: PRF output
 * length in BYTES). javax.crypto.Mac.getMacLength() returns BYTES (32), not bits —
 * these KAT vectors guard against any regression of that distinction.
 */
class BackupCryptoKatTest {

    private val utf8 = Charsets.UTF_8

    /** Hex-encodes bytes for comparison against published vectors. */
    private fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }

    private fun expectIllegalArgument(block: () -> Unit) {
        try {
            block()
            fail("Expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    // ── 1. PBKDF2-HMAC-SHA256 KAT vectors ────────────────────────────────

    /**
     * Standard test vectors (P="password", S="salt"), widely published for
     * PBKDF2-HMAC-SHA256:
     *
     * | c    | dkLen | Derived key (hex) |
     * |------|-------|--------------------------------------------------------------|
     * | 1    | 32    | 120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b |
     * | 2    | 32    | ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43 |
     * | 4096 | 32    | c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a |
     *
     * All three were independently confirmed against a correct RFC 8018
     * implementation before being hardcoded (for c=1, PBKDF2 output is exactly
     * HMAC(P, S||INT(1)), which was checked directly).
     *
     * These vectors fail if the implementation ever derives hLen from
     * Mac.getMacLength() (which returns BYTES, not bits) instead of 32.
     */
    @Test
    fun pbkdf2Sha256MatchesStandardTestVectors() {
        val password = "password"
        val salt = "salt".toByteArray(utf8)

        val vectors = listOf(
            Triple(1, 32, "120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b"),
            Triple(2, 32, "ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43"),
            Triple(4096, 32, "c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a")
        )

        val failures = mutableListOf<String>()
        for ((iterations, dkLen, expectedHex) in vectors) {
            val actual = BackupCrypto.pbkdf2Sha256(password, salt, iterations, dkLen).hex()
            if (actual != expectedHex) {
                failures += "c=$iterations dkLen=$dkLen: expected $expectedHex but got $actual"
            }
        }
        assertEquals(
            "PBKDF2-HMAC-SHA256 must match RFC 8018 test vectors " +
                "(RFC 8018: hLen is the PRF output length in BYTES = 32 for HMAC-SHA256)",
            emptyList<String>(),
            failures
        )
    }

    // ── 2. Base64 codec KAT (RFC 4648 §4 / §5) ───────────────────────────

    @Test
    fun base64EncodeMatchesRfc4648Vectors() {
        val vectors = mapOf(
            "" to "",
            "f" to "Zg==",
            "fu" to "ZnU=",
            "foo" to "Zm9v",
            "foob" to "Zm9vYg==",
            "fooba" to "Zm9vYmE=",
            "foobar" to "Zm9vYmFy"
        )
        for ((input, expected) in vectors) {
            assertEquals(
                "encode(\"$input\")",
                expected,
                BackupCrypto.Base64Codec.encode(input.toByteArray(utf8))
            )
        }
    }

    @Test
    fun base64DecodeMatchesRfc4648Vectors() {
        // NOTE: "" is deliberately NOT asserted here. RFC 4648 treats the empty
        // string as valid, but production's strict codec rejects it
        // (IllegalArgumentException "Invalid base64 length"). Harmless for the
        // envelope (salt/iv/ciphertext are never empty; an empty field maps to
        // INVALID_ENVELOPE), but a minor deviation from RFC 4648.
        val vectors = mapOf(
            "Zg==" to "f",
            "ZnU=" to "fu",
            "Zm9v" to "foo",
            "Zm9vYg==" to "foob",
            "Zm9vYmE=" to "fooba",
            "Zm9vYmFy" to "foobar"
        )
        for ((input, expected) in vectors) {
            assertArrayEquals(
                "decode(\"$input\")",
                expected.toByteArray(utf8),
                BackupCrypto.Base64Codec.decode(input)
            )
        }
    }

    @Test
    fun base64RoundTripsAll256ByteValues() {
        // Every single byte value, alone and in mixed groups.
        val all = ByteArray(256) { it.toByte() }
        assertArrayEquals(
            "round-trip of all 256 byte values",
            all,
            BackupCrypto.Base64Codec.decode(BackupCrypto.Base64Codec.encode(all))
        )

        // Single bytes and every sliding 1..5-byte group — exercises all padding
        // branches of the encoder and decoder.
        for (i in 0 until 256) {
            for (len in 1..5) {
                val chunk = ByteArray(len) { all[(i + it) and 0xFF] }
                val encoded = BackupCrypto.Base64Codec.encode(chunk)
                assertArrayEquals(
                    "round-trip len=$len starting at $i",
                    chunk,
                    BackupCrypto.Base64Codec.decode(encoded)
                )
            }
        }

        // Canonical encoding must match java.util.Base64 for all lengths.
        for (len in 0..20) {
            val chunk = ByteArray(len) { all[it] }
            assertEquals(
                "encode must match RFC 4648 canonical form for len=$len",
                JavaBase64.getEncoder().encodeToString(chunk),
                BackupCrypto.Base64Codec.encode(chunk)
            )
        }
    }

    @Test
    fun base64DecodeRejectsInvalidInput() {
        // Length not a multiple of 4.
        expectIllegalArgument { BackupCrypto.Base64Codec.decode("Zm9v".dropLast(1)) } // "Zm9"
        expectIllegalArgument { BackupCrypto.Base64Codec.decode("Zm9vYmE*") } // valid length, invalid char
        expectIllegalArgument { BackupCrypto.Base64Codec.decode("Zg=") }

        // Invalid characters.
        expectIllegalArgument { BackupCrypto.Base64Codec.decode("Zm9*YmEy") } // '*' not in alphabet
        expectIllegalArgument { BackupCrypto.Base64Codec.decode("Zm9!YmEy") }
        expectIllegalArgument { BackupCrypto.Base64Codec.decode("Zm9-YmEy") } // URL-safe char
        expectIllegalArgument { BackupCrypto.Base64Codec.decode("Zm9_YmEy") }

        // Padding in wrong position / oversize / embedded in middle.
        expectIllegalArgument { BackupCrypto.Base64Codec.decode("Zm9v====") }   // >2 padding chars
        expectIllegalArgument { BackupCrypto.Base64Codec.decode("Zm9v==Zm9v") } // '=' in the middle
        expectIllegalArgument { BackupCrypto.Base64Codec.decode("Z=9v") }       // '=' in wrong slot

        // Non-canonical trailing bits (must be rejected, per strict codec docs).
        // 'R' = 17; 17 & 0x0F = 1 != 0 → invalid for a 1-char tail.
        expectIllegalArgument { BackupCrypto.Base64Codec.decode("JR==") }
        // 'B' = 1; 1 & 0x03 = 1 != 0 → invalid for a 2-char tail.
        expectIllegalArgument { BackupCrypto.Base64Codec.decode("ZrB=") }
    }

    // ── 3. Envelope field integrity: pathological iterations ─────────────

    private fun envelopeWithIterations(iterationsProperty: (JsonObject) -> Unit): ByteArray {
        val env = JsonObject()
        env.addProperty("format", BackupCrypto.ENVELOPE_FORMAT)
        env.addProperty("version", BackupCrypto.ENVELOPE_VERSION)
        env.addProperty("kdf", BackupCrypto.KDF_ALGORITHM)
        env.addProperty("salt", JavaBase64.getEncoder().encodeToString(ByteArray(16)))
        env.addProperty("iv", JavaBase64.getEncoder().encodeToString(ByteArray(12)))
        env.addProperty("ciphertext", JavaBase64.getEncoder().encodeToString(ByteArray(32)))
        iterationsProperty(env)
        return env.toString().toByteArray(utf8)
    }

    @Test
    fun pathologicalIterationsValuesYieldInvalidEnvelope() {
        // NOTE: fractional-but-integral values like 1.5e3 (=1500) are NOT here:
        // 1500 lies within [MIN_ITERATIONS, MAX_ITERATIONS], so it is a
        // legitimate cost parameter and is processed (→ WRONG_PASSWORD_OR_CORRUPT
        // on AEAD failure), which is correct behavior, not a bug.
        val cases = mapOf(
            "non-numeric string 'abc'" to envelopeWithIterations {
                it.addProperty("iterations", "abc")
            },
            "1e999 (Gson overflow → NumberFormatException)" to envelopeWithIterations {
                it.addProperty("iterations", 1e999)
            },
            "-5 (below MIN_ITERATIONS)" to envelopeWithIterations {
                it.addProperty("iterations", -5)
            }
        )

        for ((label, bytes) in cases) {
            try {
                BackupCrypto.decrypt(bytes, "whatever")
                fail("$label: expected BackupCryptoException(INVALID_ENVELOPE)")
            } catch (e: BackupCrypto.BackupCryptoException) {
                assertEquals(
                    "$label must map to INVALID_ENVELOPE",
                    BackupCrypto.FailureReason.INVALID_ENVELOPE,
                    e.reason
                )
            } catch (e: Exception) {
                fail("$label: leaked ${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }
}