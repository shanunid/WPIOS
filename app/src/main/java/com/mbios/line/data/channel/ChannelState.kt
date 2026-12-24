package com.mbios.line.data.channel

import kotlinx.serialization.Serializable

enum class ActiveChannel(val label: String) {
    LIBXPOSED_REMOTE_PREFS("libxposed_remote_prefs"),
    PROVIDER("provider"),
    FALLBACK_FILE("fallback_file"),
    FALLBACK_ROOT("fallback_root"),
}

enum class SignatureStatus(val code: String) {
    UNIFIED_MODULE("unified_single_apk"),
    MATCH("matched"),
    MISMATCH("module_signature_mismatch"),
    MODULE_NOT_INSTALLED("module_not_installed"),
    UNREADABLE("signature_unreadable"),
}

sealed interface ApplyState {
    data object Idle : ApplyState
    data class Waiting(val correlationId: String, val changedCount: Int) : ApplyState
    data class Applied(
        val correlationId: String,
        val durationMs: Long,
        val hookSummary: String? = null,
    ) : ApplyState
    data class AppliedRemoteSaved(
        val correlationId: String,
        val durationMs: Long,
        val channelLabel: String,
        val detail: String,
    ) : ApplyState
    data class RestartRequired(val correlationId: String, val reason: String?) : ApplyState
    data class Pending(val correlationId: String) : ApplyState
    data class Failed(
        val errorCode: String,
        val correlationId: String? = null,
        val detail: String? = null,
    ) : ApplyState
}

@Serializable
data class PendingApplyMarker(
    val correlationId: String,
    val startedAtMillis: Long,
    val resumedOnce: Boolean = false,
)

data class ModuleAck(
    val state: String,
    val reason: String?,
    val correlationId: String,
)
