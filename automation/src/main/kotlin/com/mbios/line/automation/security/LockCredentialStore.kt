package com.mbios.line.automation.security

import com.mbios.line.automation.AutomationClock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

@Serializable
enum class LockScope {
    APP_LOCK,
    HIDE_CHAT,
}

@Serializable
enum class CredentialKind {
    PIN,
    PATTERN,
}

@Serializable
data class LockoutState(
    val failedAttempts: Int = 0,
    val lockedUntilEpochMs: Long = 0L,
    val lastFailureEpochMs: Long = 0L,
)

/**
 * Exponential lockout policy surviving restarts, with defensive backward clock-jump handling.
 */
object LockoutPolicy {
    const val FREE_ATTEMPTS_BEFORE_LOCKOUT: Int = 4
    const val BASE_LOCKOUT_MS: Long = 30_000L
    const val MAX_LOCKOUT_MS: Long = 3_600_000L

    fun remainingLockoutMs(state: LockoutState, nowEpochMs: Long): Long {
        if (state.lockedUntilEpochMs <= 0L) return 0L
        // Defensive: if device clock moved backward before last failure, keep full lockout window.
        if (nowEpochMs < state.lastFailureEpochMs) {
            return (state.lockedUntilEpochMs - state.lastFailureEpochMs).coerceAtLeast(BASE_LOCKOUT_MS)
        }
        return (state.lockedUntilEpochMs - nowEpochMs).coerceAtLeast(0L)
    }

    fun recordFailure(state: LockoutState, nowEpochMs: Long): LockoutState {
        val nextAttempts = (state.failedAttempts + 1).coerceAtMost(100)
        val penaltyCount = nextAttempts - FREE_ATTEMPTS_BEFORE_LOCKOUT
        val lockoutMs = if (penaltyCount <= 0) {
            0L
        } else {
            val shift = (penaltyCount - 1).coerceAtMost(10)
            (BASE_LOCKOUT_MS shl shift).coerceAtMost(MAX_LOCKOUT_MS)
        }
        return LockoutState(
            failedAttempts = nextAttempts,
            lockedUntilEpochMs = if (lockoutMs > 0L) nowEpochMs + lockoutMs else 0L,
            lastFailureEpochMs = nowEpochMs,
        )
    }

    fun reset(): LockoutState = LockoutState()
}

@Serializable
data class LockCredentialRecord(
    val schemaVersion: Int = 1,
    val scope: LockScope,
    val kind: CredentialKind,
    val credentialHash: String,
    val recoveryQuestion: String? = null,
    val recoveryAnswerHash: String? = null,
    val biometricEnabled: Boolean = false,
    val requireCredentialFallback: Boolean = false,
    val credentialLockout: LockoutState = LockoutState(),
    val recoveryLockout: LockoutState = LockoutState(),
    val hiddenChatDigests: Set<String> = emptySet(),
) {
    // Prevent accidental secret/hash exposure via Kotlin-generated data class toString().
    override fun toString(): String =
        "LockCredentialRecord(scope=$scope, kind=$kind, hasRecovery=${recoveryAnswerHash != null}, biometric=$biometricEnabled, fallbackRequired=$requireCredentialFallback, hiddenCount=${hiddenChatDigests.size})"
}

sealed interface CredentialSetupResult {
    data object Configured : CredentialSetupResult
    data class Rejected(val reason: String) : CredentialSetupResult
}

sealed interface UnlockResult {
    data object Unlocked : UnlockResult
    data class WrongCredential(val failedAttempts: Int, val lockoutMs: Long) : UnlockResult
    data class LockedOut(val remainingMs: Long) : UnlockResult
    data class BiometricKeyInvalidated(val message: String) : UnlockResult
    data class VaultCorrupted(val message: String) : UnlockResult
    data object NotConfigured : UnlockResult
}

sealed interface RecoveryResult {
    data object VerifiedResetRequired : RecoveryResult
    data class WrongAnswer(val failedAttempts: Int, val lockoutMs: Long) : RecoveryResult
    data class LockedOut(val remainingMs: Long) : RecoveryResult
    data class VaultCorrupted(val message: String) : RecoveryResult
    data object NotConfigured : RecoveryResult
}

enum class VaultState {
    NOT_CONFIGURED,
    CONFIGURED,
    CORRUPTED_LOCKED,
}

sealed interface ForgotBothOutcome {
    data class ConfirmationRequired(val warning: String) : ForgotBothOutcome
    data class VaultResetComplete(val warning: String) : ForgotBothOutcome
}

/**
 * Controller-UID-only encrypted vault store for App Lock (#19) and Hide Chat (#18).
 *
 * Security invariants:
 * - Zero plaintext PINs, patterns, recovery answers, or plaintext JIDs persisted or logged.
 * - Envelope encrypted with Android Keystore AES-GCM key bound to com.mbios.line's UID.
 * - Never writes secrets into RemotePreferences.
 * - Biometric enrollment invalidation forces credential fallback (fail-closed).
 */
class LockCredentialStore(
    private val cipher: VaultCipher,
    private val storage: VaultStorage,
    private val kdfParams: KdfParams = KdfParams(),
    private val clock: AutomationClock = AutomationClock.SYSTEM,
) {
    private val json = Json {
        ignoreUnknownKeys = false
        encodeDefaults = true
        explicitNulls = false
    }

    @Synchronized
    fun vaultState(scope: LockScope): VaultState {
        val encrypted = storage.readBytes(slotName(scope)) ?: return VaultState.NOT_CONFIGURED
        return if (decryptAndValidate(scope, encrypted) != null) {
            VaultState.CONFIGURED
        } else {
            VaultState.CORRUPTED_LOCKED
        }
    }

    /**
     * Returns true if a vault slot exists — including when corrupted/unreadable — so callers
     * fail closed instead of silently unlocking after Keystore loss or ciphertext tampering.
     */
    @Synchronized
    fun isConfigured(scope: LockScope): Boolean = vaultState(scope) != VaultState.NOT_CONFIGURED

    @Synchronized
    fun configurePin(
        scope: LockScope,
        pinChars: CharArray,
        recoveryQuestion: String? = null,
        recoveryAnswer: String? = null,
        enableBiometric: Boolean = false,
    ): CredentialSetupResult {
        val normalized = SecretNormalizer.normalizePin(pinChars)
            ?: return CredentialSetupResult.Rejected("PIN must be 4-12 ASCII digits")
        return try {
            configureNormalized(scope, CredentialKind.PIN, normalized, recoveryQuestion, recoveryAnswer, enableBiometric)
        } finally {
            normalized.fill('\u0000')
        }
    }

    @Synchronized
    fun configurePattern(
        scope: LockScope,
        nodes: List<Int>,
        recoveryQuestion: String? = null,
        recoveryAnswer: String? = null,
        enableBiometric: Boolean = false,
    ): CredentialSetupResult {
        val normalized = SecretNormalizer.normalizePattern(nodes)
            ?: return CredentialSetupResult.Rejected("Pattern must contain 4-9 unique nodes (0..8)")
        return try {
            configureNormalized(scope, CredentialKind.PATTERN, normalized, recoveryQuestion, recoveryAnswer, enableBiometric)
        } finally {
            normalized.fill('\u0000')
        }
    }

    @Synchronized
    fun verifyPin(scope: LockScope, pinChars: CharArray): UnlockResult {
        val encrypted = storage.readBytes(slotName(scope)) ?: return UnlockResult.NotConfigured
        val record = decryptAndValidate(scope, encrypted)
            ?: return UnlockResult.VaultCorrupted(CORRUPTED_VAULT_MESSAGE)
        if (record.kind != CredentialKind.PIN) {
            return recordFailureAndReturn(record)
        }
        val now = clock.nowEpochMs()
        val remaining = LockoutPolicy.remainingLockoutMs(record.credentialLockout, now)
        if (remaining > 0L) return UnlockResult.LockedOut(remaining)

        val normalized = SecretNormalizer.normalizePin(pinChars) ?: return recordFailureAndReturn(record)
        return try {
            if (SlowKdfHasher.verify(normalized, record.credentialHash)) {
                saveRecord(
                    record.copy(
                        credentialLockout = LockoutPolicy.reset(),
                        requireCredentialFallback = false,
                    ),
                )
                UnlockResult.Unlocked
            } else {
                recordFailureAndReturn(record)
            }
        } finally {
            normalized.fill('\u0000')
        }
    }

    @Synchronized
    fun verifyPattern(scope: LockScope, nodes: List<Int>): UnlockResult {
        val encrypted = storage.readBytes(slotName(scope)) ?: return UnlockResult.NotConfigured
        val record = decryptAndValidate(scope, encrypted)
            ?: return UnlockResult.VaultCorrupted(CORRUPTED_VAULT_MESSAGE)
        if (record.kind != CredentialKind.PATTERN) {
            return recordFailureAndReturn(record)
        }
        val now = clock.nowEpochMs()
        val remaining = LockoutPolicy.remainingLockoutMs(record.credentialLockout, now)
        if (remaining > 0L) return UnlockResult.LockedOut(remaining)

        val normalized = SecretNormalizer.normalizePattern(nodes) ?: return recordFailureAndReturn(record)
        return try {
            if (SlowKdfHasher.verify(normalized, record.credentialHash)) {
                saveRecord(
                    record.copy(
                        credentialLockout = LockoutPolicy.reset(),
                        requireCredentialFallback = false,
                    ),
                )
                UnlockResult.Unlocked
            } else {
                recordFailureAndReturn(record)
            }
        } finally {
            normalized.fill('\u0000')
        }
    }

    @Synchronized
    fun onBiometricEnrollmentInvalidated(scope: LockScope): UnlockResult.BiometricKeyInvalidated {
        cipher.deleteKey(biometricKeyAlias(scope))
        loadRecord(scope)?.let { existing ->
            saveRecord(
                existing.copy(
                    biometricEnabled = false,
                    requireCredentialFallback = true,
                ),
            )
        }
        return UnlockResult.BiometricKeyInvalidated(
            "Biometric enrollment changed; verify PIN or pattern to re-enable biometric unlock.",
        )
    }

    @Synchronized
    fun verifyRecoveryAnswer(scope: LockScope, rawAnswer: String): RecoveryResult {
        val encrypted = storage.readBytes(slotName(scope)) ?: return RecoveryResult.NotConfigured
        val record = decryptAndValidate(scope, encrypted)
            ?: return RecoveryResult.VaultCorrupted(CORRUPTED_VAULT_MESSAGE)
        val recoveryHash = record.recoveryAnswerHash ?: return RecoveryResult.NotConfigured
        val now = clock.nowEpochMs()
        val remaining = LockoutPolicy.remainingLockoutMs(record.recoveryLockout, now)
        if (remaining > 0L) return RecoveryResult.LockedOut(remaining)

        val normalized = SecretNormalizer.normalizeRecoveryAnswer(rawAnswer)
            ?: return recordRecoveryFailure(record, now)
        return try {
            if (SlowKdfHasher.verify(normalized, recoveryHash)) {
                saveRecord(
                    record.copy(
                        credentialLockout = LockoutPolicy.reset(),
                        recoveryLockout = LockoutPolicy.reset(),
                        requireCredentialFallback = true,
                    ),
                )
                RecoveryResult.VerifiedResetRequired
            } else {
                recordRecoveryFailure(record, now)
            }
        } finally {
            normalized.fill('\u0000')
        }
    }

    /**
     * Forgot-both recovery path: wipes ONLY WPIOS local vault credentials, biometric keys, and
     * hidden-chat digest metadata — never modifies or deletes WhatsApp chats/messages.
     */
    @Synchronized
    fun resetVaultWhenForgotBoth(scope: LockScope, confirmedWipe: Boolean): ForgotBothOutcome {
        if (!confirmedWipe) {
            return ForgotBothOutcome.ConfirmationRequired(
                "Resetting forgets WPIOS lock credentials and hidden-chat index only; WhatsApp chats are untouched.",
            )
        }
        storage.delete(slotName(scope))
        cipher.deleteKey(vaultKeyAlias(scope))
        cipher.deleteKey(biometricKeyAlias(scope))
        return ForgotBothOutcome.VaultResetComplete(
            "WPIOS vault reset complete; WhatsApp data was not modified. Configure a new lock credential.",
        )
    }

    @Synchronized
    fun setHiddenChatDigests(digests: Set<String>): Boolean {
        val existing = loadRecord(LockScope.HIDE_CHAT) ?: return false
        val normalized = digests.map { it.trim().lowercase(Locale.ROOT) }
        if (normalized.any { !SHA256_REGEX.matches(it) }) return false
        return saveRecord(existing.copy(hiddenChatDigests = normalized.toSortedSet()))
    }

    @Synchronized
    fun getHiddenChatDigests(): Set<String> =
        loadRecord(LockScope.HIDE_CHAT)?.hiddenChatDigests.orEmpty()

    @Synchronized
    fun setBiometricEnabled(scope: LockScope, enabled: Boolean): Boolean {
        val existing = loadRecord(scope) ?: return false
        if (!enabled) {
            cipher.deleteKey(biometricKeyAlias(scope))
        }
        return saveRecord(
            existing.copy(
                biometricEnabled = enabled,
                requireCredentialFallback = if (enabled) false else existing.requireCredentialFallback,
            ),
        )
    }

    @Synchronized
    fun getStatusSummary(scope: LockScope): LockCredentialRecord? = loadRecord(scope)

    private fun configureNormalized(
        scope: LockScope,
        kind: CredentialKind,
        normalizedSecret: CharArray,
        recoveryQuestion: String?,
        recoveryAnswer: String?,
        enableBiometric: Boolean,
    ): CredentialSetupResult {
        val cleanQuestion = recoveryQuestion?.trim()?.takeIf { it.isNotEmpty() }
        var recoveryHash: String? = null
        if (cleanQuestion != null || !recoveryAnswer.isNullOrBlank()) {
            if (cleanQuestion == null || cleanQuestion.length > 120 || cleanQuestion.any(Char::isISOControl)) {
                return CredentialSetupResult.Rejected("Recovery question must be 1-120 printable chars")
            }
            val normalizedAnswer = recoveryAnswer?.let(SecretNormalizer::normalizeRecoveryAnswer)
                ?: return CredentialSetupResult.Rejected("Recovery answer must be 3-128 chars")
            recoveryHash = try {
                SlowKdfHasher.hash(normalizedAnswer, kdfParams)
            } finally {
                normalizedAnswer.fill('\u0000')
            }
        }
        val credHash = SlowKdfHasher.hash(normalizedSecret, kdfParams)
        val existingDigests = loadRecord(scope)?.hiddenChatDigests.orEmpty()
        val record = LockCredentialRecord(
            scope = scope,
            kind = kind,
            credentialHash = credHash,
            recoveryQuestion = cleanQuestion,
            recoveryAnswerHash = recoveryHash,
            biometricEnabled = enableBiometric,
            requireCredentialFallback = false,
            credentialLockout = LockoutPolicy.reset(),
            recoveryLockout = LockoutPolicy.reset(),
            hiddenChatDigests = existingDigests,
        )
        if (!enableBiometric) {
            cipher.deleteKey(biometricKeyAlias(scope))
        }
        return if (saveRecord(record)) {
            CredentialSetupResult.Configured
        } else {
            CredentialSetupResult.Rejected("Failed to persist encrypted vault record")
        }
    }

    private fun recordFailureAndReturn(record: LockCredentialRecord): UnlockResult {
        val now = clock.nowEpochMs()
        val next = LockoutPolicy.recordFailure(record.credentialLockout, now)
        saveRecord(record.copy(credentialLockout = next))
        val lockoutMs = LockoutPolicy.remainingLockoutMs(next, now)
        return UnlockResult.WrongCredential(failedAttempts = next.failedAttempts, lockoutMs = lockoutMs)
    }

    private fun recordRecoveryFailure(record: LockCredentialRecord, now: Long): RecoveryResult {
        val next = LockoutPolicy.recordFailure(record.recoveryLockout, now)
        saveRecord(record.copy(recoveryLockout = next))
        val lockoutMs = LockoutPolicy.remainingLockoutMs(next, now)
        return RecoveryResult.WrongAnswer(failedAttempts = next.failedAttempts, lockoutMs = lockoutMs)
    }

    private fun saveRecord(record: LockCredentialRecord): Boolean {
        val plaintext = json.encodeToString(LockCredentialRecord.serializer(), record).encodeToByteArray()
        return try {
            val encrypted = cipher.encrypt(vaultKeyAlias(record.scope), plaintext, requireBiometricBound = false)
                ?: return false
            storage.writeBytes(slotName(record.scope), encrypted)
        } finally {
            plaintext.fill(0)
        }
    }

    private fun loadRecord(scope: LockScope): LockCredentialRecord? {
        val encrypted = storage.readBytes(slotName(scope)) ?: return null
        return decryptAndValidate(scope, encrypted)
    }

    private fun decryptAndValidate(scope: LockScope, encrypted: ByteArray): LockCredentialRecord? =
        when (val dec = cipher.decrypt(vaultKeyAlias(scope), encrypted, requireBiometricBound = false)) {
            is DecryptResult.Plaintext -> try {
                val record = runCatching {
                    json.decodeFromString(LockCredentialRecord.serializer(), dec.bytes.decodeToString())
                }.getOrNull() ?: return null
                if (record.schemaVersion != 1 ||
                    record.scope != scope ||
                    record.credentialLockout.failedAttempts < 0 ||
                    record.recoveryLockout.failedAttempts < 0 ||
                    record.hiddenChatDigests.any { !SHA256_REGEX.matches(it) }
                ) {
                    null
                } else {
                    record
                }
            } finally {
                dec.bytes.fill(0)
            }
            DecryptResult.KeyInvalidated, DecryptResult.Failed -> null
        }

    companion object {
        private const val CORRUPTED_VAULT_MESSAGE =
            "Vault record cannot be decrypted or failed integrity checks; confirm vault reset to reconfigure."
        private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")
        private fun slotName(scope: LockScope): String = "vault_${scope.name.lowercase(Locale.ROOT)}.bin"
        fun vaultKeyAlias(scope: LockScope): String = "wpios_vault_${scope.name.lowercase(Locale.ROOT)}_v1"
        fun biometricKeyAlias(scope: LockScope): String = "wpios_bio_${scope.name.lowercase(Locale.ROOT)}_v1"
    }
}
