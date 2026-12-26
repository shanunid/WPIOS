package com.mbios.line.data.ipc

import com.mbios.line.contract.ConfigAckPayload
import com.mbios.line.contract.ErrorCode

data class XposedServiceStatus(
    val bound: Boolean = false,
    val frameworkName: String = "",
    val apiVersion: Int = 0,
    val supportsRemotePrefs: Boolean = false,
    val scope: List<String> = emptyList(),
    val debugCoexistenceWarning: Boolean = false,
)

data class PendingSnapshot(
    val revision: Long,
    val nonce: String,
    val payloadHash: String,
    val deadlineEpochMs: Long,
)

sealed interface PublishOutcome {
    data class VerifiedAck(val ack: ConfigAckPayload) : PublishOutcome
    data class Failed(val code: ErrorCode, val reason: String) : PublishOutcome
}

interface RemotePrefsGateway {
    val isBound: Boolean
    val supportsRemotePrefs: Boolean
    fun writeSnapshotJson(group: String, key: String, value: String): Boolean
}

interface RevisionStore {
    fun nextRevision(): Long
}
