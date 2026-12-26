package com.mbios.line.contract

import kotlinx.serialization.Serializable

@Serializable
enum class HookStatus {
    ACTIVE,
    MISSING,
    DEGRADED,
    FAILED,
    SAFE_MODE_DISABLED,
    UNVERIFIED_ANCHOR,
}

@Serializable
data class HookHealthEntry(
    val featureId: String,
    val hookId: String,
    val status: HookStatus,
    val failureCode: ErrorCode? = null,
    val detail: String = "",
    val failureCount: Int = 0,
    val lastUpdatedEpochMs: Long = 0L,
)

@Serializable
data class ConfigSnapshotEnvelope(
    val schemaVersion: Int = WpiosConfig.CURRENT_SCHEMA_VERSION,
    val revision: Long,
    val nonce: String,
    val issuedAtEpochMs: Long,
    val payloadHash: String,
    val config: WpiosConfig,
)

@Serializable
data class ConfigAckPayload(
    val schemaVersion: Int = WpiosConfig.CURRENT_SCHEMA_VERSION,
    val revision: Long,
    val nonce: String,
    val appliedHash: String,
    val processName: String,
    val targetVersionName: String,
    val targetVersionCode: Long,
    val safeModeActive: Boolean,
    val hookHealthSummary: List<HookHealthEntry> = emptyList(),
    val reportedAtEpochMs: Long,
)

sealed interface SnapshotEncodeResult {
    data class Success(val json: String, val envelope: ConfigSnapshotEnvelope) : SnapshotEncodeResult
    data class Failure(val code: ErrorCode, val reason: String) : SnapshotEncodeResult
}

sealed interface SnapshotVerificationResult {
    data class Valid(val envelope: ConfigSnapshotEnvelope) : SnapshotVerificationResult
    data class Invalid(val code: ErrorCode, val reason: String) : SnapshotVerificationResult
}

sealed interface AckVerificationResult {
    data class Valid(val ack: ConfigAckPayload) : AckVerificationResult
    data class Invalid(val code: ErrorCode, val reason: String) : AckVerificationResult
}

/**
 * Atomic single-key RemotePreferences snapshot format and UID/nonce-verified ACK contract.
 *
 * Eliminates torn key-by-key reads across processes and guarantees the controller never marks
 * toggles active without a matching revision, nonce, and SHA-256 payload hash ACK.
 */
object ConfigSnapshotContract {
    const val REMOTE_PREFS_GROUP: String = "wpios_config_v1"
    const val SNAPSHOT_PREFS_KEY: String = "config_snapshot_json"
    const val METHOD_REPORT_ACK: String = "report_ack"
    const val EXTRA_ACK_JSON: String = "ack_json"
    const val MAX_SNAPSHOT_BYTES: Int = 131_072
    const val MAX_ACK_BYTES: Int = 131_072
    const val MAX_PROCESS_NAME_LENGTH: Int = 128
    const val MAX_VERSION_NAME_LENGTH: Int = 64
    const val MIN_NONCE_LENGTH: Int = 16
    const val MAX_NONCE_LENGTH: Int = 128
    const val MAX_HEALTH_ENTRIES: Int = 64

    private val NONCE_REGEX = Regex("^[A-Za-z0-9_-]{16,128}$")
    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")

    fun computeConfigHash(config: WpiosConfig): String {
        val canonicalJson = ConfigMigration.strictJson.encodeToString(
            WpiosConfig.serializer(),
            config.canonicalized(),
        )
        return TargetVersion.sha256Hex(canonicalJson.encodeToByteArray())
    }

    fun encode(
        config: WpiosConfig,
        revision: Long,
        nonce: String,
        issuedAtEpochMs: Long,
    ): SnapshotEncodeResult {
        if (revision <= 0L) {
            return SnapshotEncodeResult.Failure(ErrorCode.VALIDATION_ERROR, "revision must be > 0")
        }
        if (!NONCE_REGEX.matches(nonce)) {
            return SnapshotEncodeResult.Failure(
                ErrorCode.VALIDATION_ERROR,
                "nonce must be 16..128 URL-safe alphanumeric characters",
            )
        }
        val canonical = config.canonicalized()
        val issues = canonical.validate()
        if (issues.isNotEmpty()) {
            return SnapshotEncodeResult.Failure(issues.first().code, issues.first().message)
        }
        val envelope = ConfigSnapshotEnvelope(
            schemaVersion = WpiosConfig.CURRENT_SCHEMA_VERSION,
            revision = revision,
            nonce = nonce,
            issuedAtEpochMs = issuedAtEpochMs,
            payloadHash = computeConfigHash(canonical),
            config = canonical,
        )
        val encoded = ConfigMigration.strictJson.encodeToString(
            ConfigSnapshotEnvelope.serializer(),
            envelope,
        )
        if (encoded.encodeToByteArray().size > MAX_SNAPSHOT_BYTES) {
            return SnapshotEncodeResult.Failure(
                ErrorCode.SNAPSHOT_OVERSIZED,
                "Encoded snapshot exceeds $MAX_SNAPSHOT_BYTES bytes",
            )
        }
        return SnapshotEncodeResult.Success(encoded, envelope)
    }

    fun decodeAndVerify(
        rawJson: String,
        lastAcceptedRevision: Long? = null,
    ): SnapshotVerificationResult {
        if (rawJson.encodeToByteArray().size > MAX_SNAPSHOT_BYTES) {
            return SnapshotVerificationResult.Invalid(
                ErrorCode.SNAPSHOT_OVERSIZED,
                "Snapshot exceeds $MAX_SNAPSHOT_BYTES bytes",
            )
        }
        val envelope = runCatching {
            ConfigMigration.strictJson.decodeFromString(ConfigSnapshotEnvelope.serializer(), rawJson)
        }.getOrElse {
            return SnapshotVerificationResult.Invalid(
                ErrorCode.SNAPSHOT_PARSE_ERROR,
                "Malformed snapshot envelope",
            )
        }
        if (envelope.schemaVersion != WpiosConfig.CURRENT_SCHEMA_VERSION) {
            return SnapshotVerificationResult.Invalid(
                ErrorCode.SNAPSHOT_SCHEMA_UNSUPPORTED,
                "Unsupported envelope schemaVersion=${envelope.schemaVersion}",
            )
        }
        if (envelope.revision <= 0L) {
            return SnapshotVerificationResult.Invalid(
                ErrorCode.SNAPSHOT_PARSE_ERROR,
                "Snapshot revision must be > 0",
            )
        }
        if (lastAcceptedRevision != null && envelope.revision < lastAcceptedRevision) {
            return SnapshotVerificationResult.Invalid(
                ErrorCode.SNAPSHOT_REVISION_REGRESSION,
                "Snapshot revision ${envelope.revision} < lastAccepted $lastAcceptedRevision",
            )
        }
        if (!NONCE_REGEX.matches(envelope.nonce)) {
            return SnapshotVerificationResult.Invalid(
                ErrorCode.SNAPSHOT_PARSE_ERROR,
                "Invalid snapshot nonce format",
            )
        }
        if (!SHA256_REGEX.matches(envelope.payloadHash)) {
            return SnapshotVerificationResult.Invalid(
                ErrorCode.SNAPSHOT_HASH_MISMATCH,
                "Invalid payloadHash format",
            )
        }
        val canonical = envelope.config.canonicalized()
        val issues = canonical.validate()
        if (issues.isNotEmpty()) {
            return SnapshotVerificationResult.Invalid(issues.first().code, issues.first().message)
        }
        val expectedHash = computeConfigHash(canonical)
        if (!TargetVersion.constantTimeEquals(expectedHash, envelope.payloadHash)) {
            return SnapshotVerificationResult.Invalid(
                ErrorCode.SNAPSHOT_HASH_MISMATCH,
                "Snapshot payloadHash mismatch",
            )
        }
        return SnapshotVerificationResult.Valid(envelope.copy(config = canonical))
    }

    fun encodeAck(ack: ConfigAckPayload): String {
        val redactedEntries = ack.hookHealthSummary.take(MAX_HEALTH_ENTRIES).map { entry ->
            entry.copy(detail = Redaction.redact(entry.detail))
        }
        return ConfigMigration.strictJson.encodeToString(
            ConfigAckPayload.serializer(),
            ack.copy(
                processName = Redaction.redact(ack.processName),
                hookHealthSummary = redactedEntries,
            ),
        )
    }

    fun decodeAck(rawJson: String): AckVerificationResult {
        if (rawJson.encodeToByteArray().size > MAX_ACK_BYTES) {
            return AckVerificationResult.Invalid(
                ErrorCode.SNAPSHOT_OVERSIZED,
                "ACK payload exceeds $MAX_ACK_BYTES bytes",
            )
        }
        val ack = runCatching {
            ConfigMigration.strictJson.decodeFromString(ConfigAckPayload.serializer(), rawJson)
        }.getOrElse {
            return AckVerificationResult.Invalid(
                ErrorCode.SNAPSHOT_PARSE_ERROR,
                "Malformed ACK payload",
            )
        }
        if (ack.schemaVersion != WpiosConfig.CURRENT_SCHEMA_VERSION) {
            return AckVerificationResult.Invalid(
                ErrorCode.SNAPSHOT_SCHEMA_UNSUPPORTED,
                "Unsupported ACK schemaVersion=${ack.schemaVersion}",
            )
        }
        if (ack.revision <= 0L || !NONCE_REGEX.matches(ack.nonce) || !SHA256_REGEX.matches(ack.appliedHash)) {
            return AckVerificationResult.Invalid(
                ErrorCode.SNAPSHOT_PARSE_ERROR,
                "Invalid ACK revision/nonce/hash format",
            )
        }
        if (ack.hookHealthSummary.size > MAX_HEALTH_ENTRIES) {
            return AckVerificationResult.Invalid(
                ErrorCode.SNAPSHOT_OVERSIZED,
                "ACK hookHealthSummary exceeds $MAX_HEALTH_ENTRIES entries",
            )
        }
        if (ack.processName.length > MAX_PROCESS_NAME_LENGTH || ack.targetVersionName.length > MAX_VERSION_NAME_LENGTH) {
            return AckVerificationResult.Invalid(
                ErrorCode.SNAPSHOT_PARSE_ERROR,
                "ACK processName or targetVersionName exceeds allowed length",
            )
        }
        val redactedAck = ack.copy(
            processName = Redaction.redact(ack.processName),
            targetVersionName = Redaction.redact(ack.targetVersionName),
            hookHealthSummary = ack.hookHealthSummary.map { entry ->
                entry.copy(detail = Redaction.redact(entry.detail))
            },
        )
        return AckVerificationResult.Valid(redactedAck)
    }

    fun verifyAck(
        ack: ConfigAckPayload,
        expectedRevision: Long,
        expectedNonce: String,
        expectedHash: String,
    ): AckVerificationResult {
        if (ack.schemaVersion != WpiosConfig.CURRENT_SCHEMA_VERSION) {
            return AckVerificationResult.Invalid(
                ErrorCode.SNAPSHOT_SCHEMA_UNSUPPORTED,
                "Unsupported ACK schemaVersion=${ack.schemaVersion}",
            )
        }
        if (ack.revision != expectedRevision) {
            return AckVerificationResult.Invalid(
                ErrorCode.CHANNEL_ACK_HASH_MISMATCH,
                "ACK revision ${ack.revision} != expected $expectedRevision",
            )
        }
        if (!TargetVersion.constantTimeEquals(expectedNonce, ack.nonce)) {
            return AckVerificationResult.Invalid(
                ErrorCode.CHANNEL_ACK_HASH_MISMATCH,
                "ACK nonce mismatch",
            )
        }
        if (!TargetVersion.constantTimeEquals(expectedHash, ack.appliedHash)) {
            return AckVerificationResult.Invalid(
                ErrorCode.CHANNEL_ACK_HASH_MISMATCH,
                "ACK appliedHash mismatch",
            )
        }
        return AckVerificationResult.Valid(ack)
    }
}
