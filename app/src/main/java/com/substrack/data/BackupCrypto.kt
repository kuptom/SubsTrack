package com.substrack.data

import androidx.annotation.VisibleForTesting
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure-JVM backup encryption core: PBKDF2-HMAC-SHA256 key derivation + AES-256-GCM
 * authenticated encryption, wrapped in a self-describing JSON envelope.
 *
 * The envelope produced by [encrypt] looks like:
 * ```json
 * {"format":"substrack-encrypted","version":1,"kdf":"PBKDF2-HMAC-SHA256",
 *  "iterations":210000,"salt":"<base64>","iv":"<base64>","ciphertext":"<base64>"}
 * ```
 * where `ciphertext` is the AES-GCM ciphertext including the appended 16-byte
 * authentication tag (Java's GCM mode appends the tag to `doFinal` output).
 *
 * Security properties:
 * - The password is never stored anywhere; it is only used in-memory to derive
 *   a per-file key via PBKDF2. Intermediate byte buffers are zeroed on a
 *   best-effort basis (a Kotlin `String` password cannot be cleared, so full
 *   hygiene is impossible).
 * - A random 16-byte salt (per file) and 12-byte IV (per encryption) are used,
 *   so the same plaintext encrypts to different bytes every time.
 * - GCM is an AEAD mode: a wrong password, or any tampering with the envelope,
 *   causes authentication failure — the caller cannot distinguish "wrong
 *   password" from "corrupted data" (both map to
 *   [FailureReason.WRONG_PASSWORD_OR_CORRUPT]).
 *
 * API-level note: neither `java.util.Base64` (API 26) nor
 * `SecretKeyFactory("PBKDF2WithHmacSHA256")` (API 26) is used — both would
 * crash on API < 26 devices and bypass the `catch (Exception)` error mapping.
 * Instead, this file implements a minimal strict Base64 codec and PBKDF2 on
 * top of `javax.crypto.Mac` (HmacSHA256, API 1), keeping minSdk 24 with no
 * extra dependencies.
 *
 * No Android framework APIs are used, so this object is fully unit-testable on
 * the JVM.
 */
object BackupCrypto {

    /** Value of the envelope `"format"` field; identifies this encryption scheme. */
    const val ENVELOPE_FORMAT = "substrack-encrypted"

    /** Value of the envelope `"version"` field; bumped only on incompatible changes. */
    const val ENVELOPE_VERSION = 1

    /** Key derivation function recorded in the envelope. */
    const val KDF_ALGORITHM = "PBKDF2-HMAC-SHA256"

    /** JCE transformation string used for encryption. */
    const val CIPHER_ALGORITHM = "AES/GCM/NoPadding"

    /** PBKDF2 iteration count recorded in the envelope and used for key derivation. */
    const val ITERATIONS = 210_000

    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    /** Derived-key length in bytes (AES-256). */
    private const val KEY_BYTES = 32

    /** Upper/lower bounds accepted for envelope `"iterations"` to prevent DoS via tampered envelopes. */
    private const val MIN_ITERATIONS = 1000
    private const val MAX_ITERATIONS = 2_000_000

    private val UTF8: java.nio.charset.Charset = Charsets.UTF_8

    /** Reasons encryption/decryption can fail; callers map these to localized messages. */
    enum class FailureReason {
        /** AEAD authentication failed: wrong password or tampered/corrupted envelope. */
        WRONG_PASSWORD_OR_CORRUPT,

        /** Input is not a valid encrypted envelope (missing fields, bad base64, wrong format/kdf/version). */
        INVALID_ENVELOPE
    }

    /** Exception thrown by [decrypt] with a machine-readable [reason]. */
    class BackupCryptoException(
        val reason: FailureReason,
        message: String
    ) : Exception(message)

    private val secureRandom = SecureRandom()

    /**
     * Encrypts [json] with [password] and returns the full envelope as UTF-8 JSON bytes
     * (see class KDoc for the envelope layout).
     *
     * A random salt and IV are generated per call, so repeated encryptions of the same
     * input yield different bytes. The password is used only transiently to derive the key.
     *
     * @throws IllegalArgumentException if [password] is empty (callers validate first).
     * @throws Exception on JCE/crypto failure (missing provider, etc.). Structural
     *         envelope errors are not possible here — this method only produces envelopes.
     */
    fun encrypt(json: String, password: String): ByteArray {
        require(password.isNotEmpty()) { "Password must not be empty" }

        val salt = ByteArray(SALT_BYTES).also(secureRandom::nextBytes)
        val iv = ByteArray(IV_BYTES).also(secureRandom::nextBytes)

        val cipher = Cipher.getInstance(CIPHER_ALGORITHM)
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt), GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(json.toByteArray(UTF8))

        val envelope = JsonObject().apply {
            addProperty("format", ENVELOPE_FORMAT)
            addProperty("version", ENVELOPE_VERSION)
            addProperty("kdf", KDF_ALGORITHM)
            addProperty("iterations", ITERATIONS)
            addProperty("salt", encodeBase64(salt))
            addProperty("iv", encodeBase64(iv))
            addProperty("ciphertext", encodeBase64(ciphertext))
        }
        return envelope.toString().toByteArray(UTF8)
    }

    /**
     * Decrypts an envelope produced by [encrypt] using [password] and returns the inner JSON string.
     *
     * Because GCM is an AEAD mode, authentication failure means either the password was wrong
     * or the data was tampered with — the two are indistinguishable and both map to
     * [FailureReason.WRONG_PASSWORD_OR_CORRUPT]. Structural problems (missing/invalid fields,
     * bad base64, wrong format/kdf/version, absurd iteration counts, garbage JSON numbers,
     * …) map to [FailureReason.INVALID_ENVELOPE].
     *
     * @throws BackupCryptoException with the appropriate [FailureReason] — and nothing else:
     *         Gson/JVM exceptions never leak out of this method.
     */
    fun decrypt(bytes: ByteArray, password: String): String {
        // Structural validation — every failure (including Gson internals such as
        // NumberFormatException on garbage numeric fields) maps to INVALID_ENVELOPE.
        val parts = try {
            val root = parseEnvelope(bytes)
            if (!root.isJsonObject) {
                throw BackupCryptoException(FailureReason.INVALID_ENVELOPE, "Envelope is not a JSON object")
            }
            val obj = root.asJsonObject

            val format = primitiveString(obj, "format")
            if (format != ENVELOPE_FORMAT) {
                throw BackupCryptoException(FailureReason.INVALID_ENVELOPE, "Unsupported envelope format: $format")
            }
            val version = primitiveInt(obj, "version")
            if (version != ENVELOPE_VERSION) {
                throw BackupCryptoException(FailureReason.INVALID_ENVELOPE, "Unsupported envelope version: $version")
            }
            val kdf = primitiveString(obj, "kdf")
            if (kdf != KDF_ALGORITHM) {
                throw BackupCryptoException(FailureReason.INVALID_ENVELOPE, "Unsupported KDF: $kdf")
            }

            val iterations = primitiveInt(obj, "iterations")
                ?: throw BackupCryptoException(FailureReason.INVALID_ENVELOPE, "Missing or non-numeric iterations")
            if (iterations < MIN_ITERATIONS || iterations > MAX_ITERATIONS) {
                throw BackupCryptoException(FailureReason.INVALID_ENVELOPE, "Iterations out of range: $iterations")
            }

            val salt = decodeBase64Field(obj, "salt")
            val iv = decodeBase64Field(obj, "iv")
            val ciphertext = decodeBase64Field(obj, "ciphertext")
            if (iv.size < IV_BYTES) {
                throw BackupCryptoException(FailureReason.INVALID_ENVELOPE, "IV too short")
            }
            EnvelopeParts(iterations, salt, iv, ciphertext)
        } catch (e: BackupCryptoException) {
            throw e
        } catch (e: Exception) {
            // Defensive belt-and-braces: no Gson/JVM exception ever escapes decrypt().
            throw BackupCryptoException(FailureReason.INVALID_ENVELOPE, "Malformed envelope: ${e.message}")
        }

        // Crypto phase — any failure is WRONG_PASSWORD_OR_CORRUPT (AEAD authentication failed).
        // Key derivation uses the envelope's recorded iteration count (validated above),
        // so future versions may legitimately change the cost parameter.
        val (iterations, salt, iv, ciphertext) = parts
        return try {
            val cipher = Cipher.getInstance(CIPHER_ALGORITHM)
            cipher.init(
                Cipher.DECRYPT_MODE,
                deriveKey(password, salt, iterations),
                GCMParameterSpec(GCM_TAG_BITS, iv)
            )
            String(cipher.doFinal(ciphertext), UTF8)
        } catch (e: Exception) {
            throw BackupCryptoException(FailureReason.WRONG_PASSWORD_OR_CORRUPT, "Decryption failed: ${e.message}")
        }
    }

    /**
     * Returns true iff [bytes] parse as a JSON object with `"format"` equal to [ENVELOPE_FORMAT]
     * and a numeric `"version"` field. Never throws: all errors (invalid UTF-8, malformed JSON,
     * missing fields, a leading UTF-8 BOM, etc.) are handled gracefully and yield false.
     */
    fun isEncryptedEnvelope(bytes: ByteArray): Boolean {
        return try {
            val root = parseEnvelope(bytes)
            root.isJsonObject &&
                primitiveString(root.asJsonObject, "format") == ENVELOPE_FORMAT &&
                primitiveInt(root.asJsonObject, "version") != null
        } catch (_: Exception) {
            false
        }
    }

    // --- internals ---

    /** Fields extracted from a structurally valid envelope during [decrypt]. */
    private data class EnvelopeParts(
        val iterations: Int,
        val salt: ByteArray,
        val iv: ByteArray,
        val ciphertext: ByteArray
    )

    /**
     * Parses [bytes] as UTF-8 JSON (tolerating a leading BOM).
     * Malformed input (not JSON at all, garbage bytes, …) throws
     * [BackupCryptoException] with [FailureReason.INVALID_ENVELOPE] — Gson
     * exceptions never leak to callers.
     */
    private fun parseEnvelope(bytes: ByteArray): com.google.gson.JsonElement {
        val text = String(bytes, UTF8).trimStart('\uFEFF')
        return try {
            JsonParser.parseString(text)
        } catch (e: Exception) {
            throw BackupCryptoException(
                FailureReason.INVALID_ENVELOPE,
                "Envelope is not valid JSON: ${e.message}"
            )
        }
    }

    /** Returns the string value of [field] iff it is a JSON primitive, else null. Never throws. */
    private fun primitiveString(obj: JsonObject, field: String): String? =
        (obj.get(field) as? JsonPrimitive)?.takeIf { !it.isJsonNull }?.asString

    /**
     * Returns the integer value of [field] iff it is a JSON number, else null. Never throws:
     * Gson can raise NumberFormatException/IllegalStateException on huge or malformed
     * numbers (e.g. `1e999`), which would otherwise leak out of [decrypt].
     */
    private fun primitiveInt(obj: JsonObject, field: String): Int? =
        (obj.get(field) as? JsonPrimitive)?.takeIf { it.isNumber }?.let { prim ->
            try {
                prim.asInt
            } catch (_: RuntimeException) {
                null
            }
        }

    /**
     * Derives a 256-bit AES key from [password] via PBKDF2-HMAC-SHA256 (RFC 8018).
     * The password is used in-memory only, never stored; intermediate buffers are
     * zeroed on a best-effort basis (a `String` password itself cannot be cleared).
     */
    private fun deriveKey(password: String, salt: ByteArray, iterations: Int = ITERATIONS): SecretKeySpec {
        val keyBytes = pbkdf2Sha256(password, salt, iterations, KEY_BYTES)
        return try {
            // SecretKeySpec clones the input array, so wiping ours afterwards is safe.
            SecretKeySpec(keyBytes, "AES")
        } finally {
            keyBytes.fill(0)
        }
    }

    /**
     * PBKDF2 key derivation function as specified in RFC 8018 (PKCS #5, section 5.2),
     * parameterized by HMAC-SHA256:
     *
     * ```
     * DK = T1 || T2 || ... || Tl        (l = ceil(dkLen / hLen))
     * Ti = U1 XOR U2 XOR ... XOR U_c    (c = iteration count)
     * U1 = PRF(Password, Salt || INT(i))   i = 1 (big-endian, 4 bytes)
     * U2 = PRF(Password, U1)
     * ...
     * Uc = PRF(Password, Uc-1)
     * ```
     *
     * with `PRF = HMAC-SHA256` and `hLen = 32`. Implemented on top of
     * `javax.crypto.Mac` because `SecretKeyFactory("PBKDF2WithHmacSHA256")` requires
     * API 26 while the app supports minSdk 24. For our dkLen = 32 the general block
     * loop above reduces to a single block (U_c XOR-ed into the output), but the
     * loop is implemented generally for correctness.
     */
    @VisibleForTesting
    internal fun pbkdf2Sha256(password: String, salt: ByteArray, iterations: Int, dkLen: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        val passwordBytes = password.toByteArray(UTF8)
        try {
            mac.init(SecretKeySpec(passwordBytes, "HmacSHA256"))
            // RFC 8018 hLen = PRF output length in BYTES = 32 for HMAC-SHA256.
            // NOTE: Mac.getMacLength() returns BYTES (32), NOT bits — do not divide by 8.
            val hLen = 32
            require(mac.macLength == hLen) { "Expected HmacSHA256 (macLength=32), got ${mac.macLength}" }
            val blockCount = (dkLen + hLen - 1) / hLen
            val out = ByteArray(blockCount * hLen)
            val block = ByteArray(hLen)
            val counterBytes = ByteArray(4)
            for (i in 1..blockCount) {
                counterBytes[0] = (i ushr 24).toByte()
                counterBytes[1] = (i ushr 16).toByte()
                counterBytes[2] = (i ushr 8).toByte()
                counterBytes[3] = i.toByte()
                var u = mac.doFinal(salt + counterBytes) // U1 = PRF(P, S || INT(i))
                for (j in block.indices) block[j] = u[j]
                repeat(iterations - 1) {
                    u = mac.doFinal(u)
                    for (j in block.indices) block[j] = (block[j].toInt() xor u[j].toInt()).toByte()
                }
                System.arraycopy(block, 0, out, (i - 1) * hLen, hLen)
            }
            // Truncate the last block to exactly dkLen bytes (RFC 8018 §5.2 step 3).
            return if (out.size == dkLen) out else out.copyOf(dkLen)
        } finally {
            passwordBytes.fill(0) // best-effort wipe of the password-derived buffer
        }
    }

    private fun encodeBase64(data: ByteArray): String = Base64Codec.encode(data)

    private fun decodeBase64Field(obj: JsonObject, field: String): ByteArray {
        val value = primitiveString(obj, field)
            ?: throw BackupCryptoException(FailureReason.INVALID_ENVELOPE, "Missing field: $field")
        return try {
            Base64Codec.decode(value)
        } catch (_: IllegalArgumentException) {
            throw BackupCryptoException(FailureReason.INVALID_ENVELOPE, "Invalid base64 for $field")
        }
    }

    /**
     * Minimal, strict Base64 codec (RFC 4648 §4: standard alphabet, `"="` padding).
     * Replaces `java.util.Base64` (API 26) with an API-1-compatible implementation.
     * [decode] throws [IllegalArgumentException] on invalid input so callers can map
     * it to [FailureReason.INVALID_ENVELOPE].
     */
    @VisibleForTesting
    internal object Base64Codec {

        private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

        fun encode(data: ByteArray): String {
            val sb = StringBuilder((data.size + 2) / 3 * 4)
            var i = 0
            while (i < data.size) {
                val b0 = data[i].toInt() and 0xFF
                val hasB1 = i + 1 < data.size
                val hasB2 = i + 2 < data.size
                val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
                val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0
                sb.append(ALPHABET[b0 ushr 2])
                sb.append(ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
                sb.append(if (hasB1) ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)] else '=')
                sb.append(if (hasB2) ALPHABET[b2 and 0x3F] else '=')
                i += 3
            }
            return sb.toString()
        }

        /**
         * Decodes [text]; throws [IllegalArgumentException] on any non-canonical input:
         * wrong length, invalid characters, misplaced/oversized padding, or non-zero
         * unused trailing bits.
         */
        fun decode(text: String): ByteArray {
            if (text.isEmpty() || text.length % 4 != 0) {
                throw IllegalArgumentException("Invalid base64 length")
            }
            // Padding must be trailing and at most 2 characters.
            val padStart = text.indexOf('=')
            if (padStart >= 0) {
                if (text.length - padStart > 2 || text.substring(padStart + 1).any { it != '=' }) {
                    throw IllegalArgumentException("Invalid base64 padding")
                }
            }
            val out = java.io.ByteArrayOutputStream(text.length / 4 * 3)
            var i = 0
            while (i < text.length) {
                val quad = IntArray(4)
                for (j in 0..3) {
                    val ch = text[i + j]
                    if (ch == '=') {
                        quad[j] = -1
                    } else {
                        val idx = ALPHABET.indexOf(ch)
                        if (idx < 0) throw IllegalArgumentException("Invalid base64 character")
                        quad[j] = idx
                    }
                }
                if (quad[0] < 0 || quad[1] < 0) {
                    throw IllegalArgumentException("Padding in wrong position")
                }
                val dataChars = when {
                    quad[3] >= 0 -> 4
                    quad[2] >= 0 -> 3
                    else -> 2
                }
                // Canonical form: unused low bits of the last character must be zero.
                if (dataChars == 2 && quad[1] and 0x0F != 0) {
                    throw IllegalArgumentException("Non-canonical base64")
                }
                if (dataChars == 3 && quad[2] and 0x03 != 0) {
                    throw IllegalArgumentException("Non-canonical base64")
                }
                val q2 = if (quad[2] < 0) 0 else quad[2]
                val q3 = if (quad[3] < 0) 0 else quad[3]
                val v = (quad[0] shl 18) or (quad[1] shl 12) or (q2 shl 6) or q3
                for (j in 0 until dataChars - 1) {
                    out.write((v ushr (16 - 8 * j)) and 0xFF)
                }
                i += 4
            }
            return out.toByteArray()
        }
    }
}