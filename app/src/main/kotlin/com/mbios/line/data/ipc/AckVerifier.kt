package com.mbios.line.data.ipc

import com.mbios.line.contract.AckVerificationResult
import com.mbios.line.contract.ConfigAckPayload
import com.mbios.line.contract.ConfigSnapshotContract
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.ObservedTargetInfo
import com.mbios.line.contract.TargetVerificationResult
import com.mbios.line.contract.TargetVersion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AckSubmissionResult(
    val accepted: Boolean,
    val code: ErrorCode? = null,
    val reason: String = "",
    val ack: ConfigAckPayload? = null,
)

/**
 * Pure JVM-testable verifier for ConfigAckProvider callbacks.
 *
 * Defends against:
 * - Unauthorized callers (non-com.whatsapp UID or spoofed/wrong-epoch certificate).
 * - Nonce replay per (nonce, processName) while permitting multi-process WA ACKs.
 * - Stale/mismatched revision, nonce, or SHA-256 payload hash.
 */
class AckVerifier(
    private val maxReplayEntries: Int = DEFAULT_MAX_REPLAY_ENTRIES,
) {
    private val replayCache = LinkedHashSet<String>()

    @Volatile
    private var pending: PendingSnapshot? = null

    private val _lastVerifiedMainAck = MutableStateFlow<ConfigAckPayload?>(null)
    val lastVerifiedMainAck: StateFlow<ConfigAckPayload?> = _lastVerifiedMainAck.asStateFlow()

    private val _secondaryProcessAcks = MutableStateFlow<Map<String, ConfigAckPayload>>(emptyMap())
    val secondaryProcessAcks: StateFlow<Map<String, ConfigAckPayload>> = _secondaryProcessAcks.asStateFlow()

    @Synchronized
    fun registerPending(snapshot: PendingSnapshot) {
        pending = snapshot
    }

    @Synchronized
    fun clearPendingIfMatches(revision: Long, nonce: String) {
        val current = pending ?: return
        if (current.revision == revision && current.nonce == nonce) {
            pending = null
        }
    }

    @Synchronized
    fun verifySubmission(
        callerPackages: Array<String>?,
        observedCaller: ObservedTargetInfo?,
        rawAckJson: String?,
        nowEpochMs: Long,
    ): AckSubmissionResult {
        if (callerPackages == null || TargetVersion.PACKAGE_NAME !in callerPackages) {
            return AckSubmissionResult(
                accepted = false,
                code = ErrorCode.CHANNEL_ACK_INVALID_CALLER,
                reason = "Caller UID is not ${TargetVersion.PACKAGE_NAME}",
            )
        }
        if (observedCaller == null) {
            return AckSubmissionResult(
                accepted = false,
                code = ErrorCode.CERT_MISMATCH,
                reason = "Unable to inspect caller target info",
            )
        }
        val targetCheck = TargetVersion.verify(observedCaller)
        if (targetCheck is TargetVerificationResult.Rejected) {
            return AckSubmissionResult(
                accepted = false,
                code = targetCheck.code,
                reason = targetCheck.reason,
            )
        }
        if (rawAckJson.isNullOrBlank()) {
            return AckSubmissionResult(
                accepted = false,
                code = ErrorCode.SNAPSHOT_PARSE_ERROR,
                reason = "Missing ack_json payload",
            )
        }

        val activePending = pending
            ?: return AckSubmissionResult(
                accepted = false,
                code = ErrorCode.CHANNEL_ACK_TIMEOUT,
                reason = "No active pending snapshot awaiting ACK",
            )
        if (nowEpochMs > activePending.deadlineEpochMs) {
            pending = null
            return AckSubmissionResult(
                accepted = false,
                code = ErrorCode.CHANNEL_ACK_TIMEOUT,
                reason = "Pending snapshot window expired",
            )
        }

        val decoded = ConfigSnapshotContract.decodeAck(rawAckJson)
        if (decoded is AckVerificationResult.Invalid) {
            return AckSubmissionResult(
                accepted = false,
                code = decoded.code,
                reason = decoded.reason,
            )
        }
        val ack = (decoded as AckVerificationResult.Valid).ack

        val verified = ConfigSnapshotContract.verifyAck(
            ack = ack,
            expectedRevision = activePending.revision,
            expectedNonce = activePending.nonce,
            expectedHash = activePending.payloadHash,
        )
        if (verified is AckVerificationResult.Invalid) {
            return AckSubmissionResult(
                accepted = false,
                code = verified.code,
                reason = verified.reason,
            )
        }

        if (ack.targetVersionName != observedCaller.versionName ||
            ack.targetVersionCode != observedCaller.longVersionCode
        ) {
            return AckSubmissionResult(
                accepted = false,
                code = ErrorCode.VERSION_MISMATCH,
                reason = "ACK target version does not match verified caller package",
            )
        }

        if (ack.processName != TargetVersion.PACKAGE_NAME &&
            !SECONDARY_PROCESS_REGEX.matches(ack.processName)
        ) {
            return AckSubmissionResult(
                accepted = false,
                code = ErrorCode.CHANNEL_ACK_INVALID_CALLER,
                reason = "Unexpected processName for ${TargetVersion.PACKAGE_NAME}",
            )
        }

        val replayKey = "${ack.nonce}::${ack.processName}"
        if (replayKey in replayCache) {
            return AckSubmissionResult(
                accepted = false,
                code = ErrorCode.CHANNEL_ACK_REPLAY,
                reason = "Duplicate ACK nonce for process",
            )
        }
        if (replayCache.size >= maxReplayEntries) {
            val iterator = replayCache.iterator()
            if (iterator.hasNext()) {
                iterator.next()
                iterator.remove()
            }
        }
        replayCache.add(replayKey)

        if (ack.processName == TargetVersion.PACKAGE_NAME) {
            _lastVerifiedMainAck.value = ack
            pending = null
        } else {
            val updated = LinkedHashMap(_secondaryProcessAcks.value)
            updated[ack.processName] = ack
            while (updated.size > MAX_SECONDARY_PROCESS_ACKS) {
                val eldestKey = updated.keys.firstOrNull() ?: break
                updated.remove(eldestKey)
            }
            _secondaryProcessAcks.value = updated
        }
        return AckSubmissionResult(accepted = true, ack = ack)
    }

    companion object {
        const val DEFAULT_MAX_REPLAY_ENTRIES: Int = 64
        const val MAX_SECONDARY_PROCESS_ACKS: Int = 16
        private val SECONDARY_PROCESS_REGEX = Regex("^com\\.whatsapp:[A-Za-z0-9_]{1,64}$")
    }
}
