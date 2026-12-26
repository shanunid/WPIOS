package com.mbios.line.automation.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Versioned slow-KDF parameters for PIN, pattern, and recovery answer verification.
 *
 * Uses platform PBKDF2WithHmacSHA256 (Android API 26+, zero native dependency / 16 KB ELF risk).
 * Default 210,000 iterations balances brute-force resistance against API 30 mobile UX latency.
 */
data class KdfParams(
    val algorithm: String = ALGORITHM_PBKDF2_SHA256,
    val iterations: Int = DEFAULT_ITERATIONS,
    val saltBytes: Int = DEFAULT_SALT_BYTES,
    val keyLengthBits: Int = DEFAULT_KEY_BITS,
) {
    init {
        require(algorithm == ALGORITHM_PBKDF2_SHA256) { "Unsupported KDF algorithm" }
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "KDF iterations out of safe bounds" }
        require(saltBytes in MIN_SALT_BYTES..64) { "Salt length out of safe bounds" }
        require(keyLengthBits in 256..512 && keyLengthBits % 8 == 0) { "Key length out of safe bounds" }
    }

    companion object {
        const val ALGORITHM_PBKDF2_SHA256: String = "pbkdf2-hmac-sha256"
        const val DEFAULT_ITERATIONS: Int = 210_000
        const val MIN_ITERATIONS: Int = 100_000
        const val MAX_ITERATIONS: Int = 1_000_000
        const val DEFAULT_SALT_BYTES: Int = 32
        const val MIN_SALT_BYTES: Int = 16
        const val DEFAULT_KEY_BITS: Int = 256
    }
}

object SecretNormalizer {
    const val MIN_PIN_LENGTH: Int = 4
    const val MAX_PIN_LENGTH: Int = 12
    const val MIN_PATTERN_NODES: Int = 4
    const val MAX_PATTERN_NODES: Int = 9
    const val MIN_RECOVERY_ANSWER_CHARS: Int = 3
    const val MAX_RECOVERY_ANSWER_CHARS: Int = 128
    private val WHITESPACE_REGEX = Regex("\\s+")

    fun normalizePin(rawChars: CharArray): CharArray? {
        if (rawChars.size !in MIN_PIN_LENGTH..MAX_PIN_LENGTH) return null
        if (!rawChars.all { it in '0'..'9' }) return null
        return rawChars.copyOf()
    }

    /** Pattern nodes represent a 3x3 grid indexed 0..8, all unique, length 4..9. */
    fun normalizePattern(nodes: List<Int>): CharArray? {
        if (nodes.size !in MIN_PATTERN_NODES..MAX_PATTERN_NODES) return null
        if (nodes.any { it !in 0..8 }) return null
        if (nodes.toSet().size != nodes.size) return null
        return nodes.joinToString(separator = "-").toCharArray()
    }

    /** NFKC-normalizes, trims, collapses whitespace, and lowercases recovery answers. */
    fun normalizeRecoveryAnswer(raw: String): CharArray? {
        val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
        val cleaned = WHITESPACE_REGEX.replace(nfkc.trim(), " ").lowercase(Locale.ROOT)
        if (cleaned.length !in MIN_RECOVERY_ANSWER_CHARS..MAX_RECOVERY_ANSWER_CHARS) return null
        if (cleaned.any { it.isISOControl() }) return null
        return cleaned.toCharArray()
    }
}

/**
 * Salted PBKDF2-HMAC-SHA256 hasher with constant-time comparison and zero secret logging.
 * Encoded format: `pbkdf2-hmac-sha256$<iterations>$<saltB64>$<hashB64>`
 */
object SlowKdfHasher {
    private val rng = SecureRandom()

    fun hash(normalizedSecret: CharArray, params: KdfParams = KdfParams()): String {
        val salt = ByteArray(params.saltBytes)
        rng.nextBytes(salt)
        val derived = derive(normalizedSecret, salt, params.iterations, params.keyLengthBits)
        return try {
            val encoder = Base64.getUrlEncoder().withoutPadding()
            "${params.algorithm}\$${params.iterations}\$${encoder.encodeToString(salt)}\$${encoder.encodeToString(derived)}"
        } finally {
            derived.fill(0)
            salt.fill(0)
        }
    }

    fun verify(normalizedSecret: CharArray, encodedHash: String): Boolean {
        val parts = encodedHash.split('$')
        if (parts.size != 4) return false
        val algo = parts[0]
        if (algo != KdfParams.ALGORITHM_PBKDF2_SHA256) return false
        val iterations = parts[1].toIntOrNull() ?: return false
        if (iterations !in KdfParams.MIN_ITERATIONS..KdfParams.MAX_ITERATIONS) return false
        val decoder = Base64.getUrlDecoder()
        val salt = runCatching { decoder.decode(parts[2]) }.getOrNull() ?: return false
        val expected = runCatching { decoder.decode(parts[3]) }.getOrNull() ?: return false
        if (salt.size < KdfParams.MIN_SALT_BYTES || expected.size < 32) return false
        val actual = derive(normalizedSecret, salt, iterations, expected.size * 8)
        return try {
            MessageDigest.isEqual(expected, actual)
        } finally {
            actual.fill(0)
            expected.fill(0)
            salt.fill(0)
        }
    }

    private fun derive(secret: CharArray, salt: ByteArray, iterations: Int, keyBits: Int): ByteArray {
        val spec = PBEKeySpec(secret, salt, iterations, keyBits)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}

sealed interface DecryptResult {
    data class Plaintext(val bytes: ByteArray) : DecryptResult
    data object KeyInvalidated : DecryptResult
    data object Failed : DecryptResult
}

sealed interface BiometricCipherInitResult {
    data class Ready(val cipher: Cipher) : BiometricCipherInitResult
    data object KeyInvalidated : BiometricCipherInitResult
    data object Failed : BiometricCipherInitResult
}

/**
 * Encryption boundary strictly owned by com.mbios.line's UID.
 * :hook-engine inside com.whatsapp must NEVER touch AndroidKeyStore or these keys.
 */
interface VaultCipher {
    fun encrypt(alias: String, plaintext: ByteArray, requireBiometricBound: Boolean = false): ByteArray?
    fun decrypt(alias: String, ciphertextWithIv: ByteArray, requireBiometricBound: Boolean = false): DecryptResult
    fun deleteKey(alias: String)
}

class AndroidKeystoreVaultCipher : VaultCipher {
    private val keyStore: KeyStore by lazy {
        KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    }

    /**
     * Initializes a biometric-bound AES-GCM Cipher for `BiometricPrompt.CryptoObject`.
     * Direct `encrypt()`/`decrypt()` reject `requireBiometricBound = true` because `timeout = 0`
     * keys require live biometric authentication before `doFinal()`. Callers must invoke
     * `cipher.updateAAD(alias.encodeToByteArray())` inside `onAuthenticationSucceeded` before `doFinal()`.
     */
    fun prepareBiometricCipher(
        alias: String,
        encryptMode: Boolean,
        iv: ByteArray? = null,
    ): BiometricCipherInitResult {
        if (alias.isBlank()) return BiometricCipherInitResult.Failed
        if (!encryptMode && (iv == null || iv.size != GCM_IV_BYTES)) return BiometricCipherInitResult.Failed
        return try {
            val key = if (encryptMode) {
                getOrCreateKey(alias, requireBiometricBound = true)
            } else {
                (keyStore.getKey(alias, null) as? SecretKey) ?: return BiometricCipherInitResult.KeyInvalidated
            }
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            if (encryptMode) {
                cipher.init(Cipher.ENCRYPT_MODE, key)
            } else {
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            }
            BiometricCipherInitResult.Ready(cipher)
        } catch (_: KeyPermanentlyInvalidatedException) {
            BiometricCipherInitResult.KeyInvalidated
        } catch (_: Exception) {
            BiometricCipherInitResult.Failed
        }
    }

    override fun encrypt(alias: String, plaintext: ByteArray, requireBiometricBound: Boolean): ByteArray? {
        if (alias.isBlank() || requireBiometricBound) return null
        return runCatching {
            val key = getOrCreateKey(alias, requireBiometricBound = false)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD(alias.encodeToByteArray())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(plaintext)
            ByteArray(1 + iv.size + encrypted.size).also { out ->
                out[0] = iv.size.toByte()
                iv.copyInto(out, 1)
                encrypted.copyInto(out, 1 + iv.size)
            }
        }.getOrNull()
    }

    override fun decrypt(alias: String, ciphertextWithIv: ByteArray, requireBiometricBound: Boolean): DecryptResult {
        if (alias.isBlank() || requireBiometricBound) return DecryptResult.Failed
        if (ciphertextWithIv.size < 14) return DecryptResult.Failed
        val ivLen = ciphertextWithIv[0].toInt() and 0xFF
        if (ivLen != GCM_IV_BYTES || ciphertextWithIv.size <= 1 + ivLen + 16) return DecryptResult.Failed
        return try {
            val key = (keyStore.getKey(alias, null) as? SecretKey) ?: return DecryptResult.KeyInvalidated
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            val iv = ciphertextWithIv.copyOfRange(1, 1 + ivLen)
            val body = ciphertextWithIv.copyOfRange(1 + ivLen, ciphertextWithIv.size)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(alias.encodeToByteArray())
            DecryptResult.Plaintext(cipher.doFinal(body))
        } catch (_: KeyPermanentlyInvalidatedException) {
            DecryptResult.KeyInvalidated
        } catch (_: Exception) {
            DecryptResult.Failed
        }
    }

    override fun deleteKey(alias: String) {
        runCatching {
            if (keyStore.containsAlias(alias)) {
                keyStore.deleteEntry(alias)
            }
        }
    }

    private fun getOrCreateKey(alias: String, requireBiometricBound: Boolean): SecretKey {
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val builder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .setUnlockedDeviceRequired(true)
        if (requireBiometricBound) {
            builder.setUserAuthenticationRequired(true)
            builder.setInvalidatedByBiometricEnrollment(true)
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        }
        generator.init(builder.build())
        return generator.generateKey()
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
    }
}

/**
 * Software AES-GCM cipher strictly for unit tests (never use in production controller storage).
 */
class InMemoryTestVaultCipher : VaultCipher {
    private val rng = SecureRandom()
    private val keys = mutableMapOf<String, ByteArray>()
    private val invalidated = mutableSetOf<String>()

    fun simulateBiometricEnrollmentChange(alias: String) {
        invalidated += alias
    }

    override fun encrypt(alias: String, plaintext: ByteArray, requireBiometricBound: Boolean): ByteArray? {
        if (alias.isBlank() || alias in invalidated) return null
        val keyBytes = keys.getOrPut(alias) { ByteArray(32).also(rng::nextBytes) }
        val iv = ByteArray(12).also(rng::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(alias.encodeToByteArray())
        val body = cipher.doFinal(plaintext)
        return ByteArray(1 + iv.size + body.size).also { out ->
            out[0] = iv.size.toByte()
            iv.copyInto(out, 1)
            body.copyInto(out, 1 + iv.size)
        }
    }

    override fun decrypt(alias: String, ciphertextWithIv: ByteArray, requireBiometricBound: Boolean): DecryptResult {
        if (alias.isBlank()) return DecryptResult.Failed
        if (alias in invalidated) return DecryptResult.KeyInvalidated
        val keyBytes = keys[alias] ?: return DecryptResult.KeyInvalidated
        if (ciphertextWithIv.size <= 1 + 12 + 16) return DecryptResult.Failed
        return runCatching {
            val ivLen = ciphertextWithIv[0].toInt() and 0xFF
            if (ivLen != 12) return DecryptResult.Failed
            val iv = ciphertextWithIv.copyOfRange(1, 13)
            val body = ciphertextWithIv.copyOfRange(13, ciphertextWithIv.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(alias.encodeToByteArray())
            DecryptResult.Plaintext(cipher.doFinal(body))
        }.getOrElse { DecryptResult.Failed }
    }

    override fun deleteKey(alias: String) {
        keys.remove(alias)?.fill(0)
        invalidated.remove(alias)
    }
}

interface VaultStorage {
    fun writeBytes(slot: String, bytes: ByteArray): Boolean
    fun readBytes(slot: String): ByteArray?
    fun delete(slot: String): Boolean
}

class InMemoryVaultStorage : VaultStorage {
    private val map = linkedMapOf<String, ByteArray>()

    @Synchronized
    override fun writeBytes(slot: String, bytes: ByteArray): Boolean {
        map[slot] = bytes.copyOf()
        return true
    }

    @Synchronized
    override fun readBytes(slot: String): ByteArray? = map[slot]?.copyOf()

    @Synchronized
    override fun delete(slot: String): Boolean = map.remove(slot) != null
}

/**
 * Atomic file-backed storage confined to controller noBackupFilesDir (excluded from backups).
 */
class FileVaultStorage(private val vaultDir: File) : VaultStorage {
    init {
        if (!vaultDir.exists()) vaultDir.mkdirs()
    }

    @Synchronized
    override fun writeBytes(slot: String, bytes: ByteArray): Boolean = runCatching {
        if (bytes.size > MAX_VAULT_RECORD_BYTES) return false
        val target = resolveSlot(slot) ?: return false
        val tmp = File(target.parentFile, ".${target.name}.${System.nanoTime()}.tmp")
        try {
            tmp.writeBytes(bytes)
            try {
                Files.move(
                    tmp.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            true
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }.getOrDefault(false)

    @Synchronized
    override fun readBytes(slot: String): ByteArray? = runCatching {
        if (!SLOT_REGEX.matches(slot)) return null
        val root = vaultDir.canonicalFile
        val rawCandidate = File(root, slot)
        // Fail-closed sentinel: if an unexpected symlink or directory occupies the slot path,
        // return empty bytes so LockCredentialStore reports CORRUPTED_LOCKED rather than NOT_CONFIGURED.
        if (Files.isSymbolicLink(rawCandidate.toPath())) return ByteArray(0)
        val target = resolveSlot(slot) ?: return null
        if (!target.exists()) return null
        if (!target.isFile || target.length() > MAX_VAULT_RECORD_BYTES.toLong()) return ByteArray(0)
        target.readBytes()
    }.getOrNull()

    @Synchronized
    override fun delete(slot: String): Boolean = runCatching {
        val target = resolveSlot(slot) ?: return false
        if (!target.exists() || Files.isSymbolicLink(target.toPath())) return false
        target.delete()
    }.getOrDefault(false)

    private fun resolveSlot(slot: String): File? {
        if (!SLOT_REGEX.matches(slot)) return null
        val root = vaultDir.canonicalFile
        val candidate = File(root, slot)
        if (Files.isSymbolicLink(candidate.toPath())) return null
        val canonical = candidate.canonicalFile
        return if (canonical.parentFile == root && canonical.toPath().startsWith(root.toPath())) {
            canonical
        } else {
            null
        }
    }

    companion object {
        const val MAX_VAULT_RECORD_BYTES: Int = 64 * 1024
        private val SLOT_REGEX = Regex("^[a-z0-9][a-z0-9._-]{0,63}$")
    }
}
