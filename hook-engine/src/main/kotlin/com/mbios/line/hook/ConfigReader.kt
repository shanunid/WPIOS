package com.mbios.line.hook

import android.content.SharedPreferences
import com.mbios.line.contract.ConfigSnapshotContract
import com.mbios.line.contract.ConfigSnapshotEnvelope
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.SnapshotVerificationResult
import com.mbios.line.contract.WpiosConfig

sealed interface ConfigReadOutcome {
    data class Accepted(val envelope: ConfigSnapshotEnvelope) : ConfigReadOutcome
    data class Fallback(val config: WpiosConfig, val errorCode: ErrorCode, val reason: String) : ConfigReadOutcome
}

/**
 * Atomic single-key reader over RemotePreferences (read-only inside com.whatsapp).
 *
 * Keeps the last verified config if a subsequent read is corrupt or regresses in revision;
 * on cold-start corruption fails safe with masterEnabled=false.
 */
class ConfigReader {
    private var lastAccepted: ConfigSnapshotEnvelope? = null
    private var lastAcceptedRevisionFloor: Long? = null

    @Synchronized
    fun readFromRaw(rawJson: String?): ConfigReadOutcome {
        if (rawJson.isNullOrBlank()) {
            return ConfigReadOutcome.Fallback(
                config = lastAccepted?.config ?: WpiosConfig.default(),
                errorCode = ErrorCode.SNAPSHOT_PARSE_ERROR,
                reason = "Missing config_snapshot_json",
            )
        }
        val floor = lastAccepted?.revision ?: lastAcceptedRevisionFloor
        return when (val result = ConfigSnapshotContract.decodeAndVerify(rawJson, floor)) {
            is SnapshotVerificationResult.Valid -> {
                val prev = lastAccepted
                if (prev != null &&
                    result.envelope.revision == prev.revision &&
                    (result.envelope.nonce != prev.nonce || result.envelope.payloadHash != prev.payloadHash)
                ) {
                    return ConfigReadOutcome.Fallback(
                        config = prev.config,
                        errorCode = ErrorCode.SNAPSHOT_REVISION_REGRESSION,
                        reason = "Conflicting payload for revision ${result.envelope.revision}",
                    )
                }
                lastAccepted = result.envelope
                lastAcceptedRevisionFloor = result.envelope.revision
                ConfigReadOutcome.Accepted(result.envelope)
            }

            is SnapshotVerificationResult.Invalid -> {
                ConfigReadOutcome.Fallback(
                    config = lastAccepted?.config ?: WpiosConfig.default(),
                    errorCode = result.code,
                    reason = result.reason,
                )
            }
        }
    }

    @Synchronized
    fun readFromPreferences(prefs: SharedPreferences?): ConfigReadOutcome {
        if (prefs == null) {
            return ConfigReadOutcome.Fallback(
                config = lastAccepted?.config ?: WpiosConfig.default(),
                errorCode = ErrorCode.IPC_REMOTE_PREFS_UNAVAILABLE,
                reason = "RemotePreferences unavailable",
            )
        }
        val raw = runCatching {
            prefs.getString(ConfigSnapshotContract.SNAPSHOT_PREFS_KEY, null)
        }.getOrElse {
            return ConfigReadOutcome.Fallback(
                config = lastAccepted?.config ?: WpiosConfig.default(),
                errorCode = ErrorCode.IPC_REMOTE_PREFS_UNAVAILABLE,
                reason = "Failed reading RemotePreferences",
            )
        }
        return readFromRaw(raw)
    }

    @Synchronized
    fun lastAcceptedEnvelope(): ConfigSnapshotEnvelope? = lastAccepted

    @Synchronized
    fun lastRevisionFloor(): Long? = lastAccepted?.revision ?: lastAcceptedRevisionFloor

    @Synchronized
    fun restoreNeutralRevision(revision: Long?) {
        if (revision == null || revision <= 0L) return
        val current = lastAcceptedRevisionFloor
        if (current == null || revision > current) {
            lastAcceptedRevisionFloor = revision
        }
    }
}
