package com.mbios.line.hook.privacy

import java.util.Locale

enum class CallAction {
    ALLOW,
    SILENT_DROP,
    REJECT,
}

data class CallGuardDecision(
    val action: CallAction,
    val reason: String,
    val missedCallLogDisclosure: String,
    val nativeVoipBoundaryNote: String,
)

/**
 * Policy engine for #16 Who Can Call Me? with deterministic precedence and explicit
 * missed-call / native-libs.so disclosure.
 */
object CallGuardPolicy {
    const val NATIVE_VOIP_NOTE: String =
        "WhatsApp VoIP signaling likely traverses native libs.so; unverified offer hook cannot guarantee interception."
    private const val DROP_DISCLOSURE =
        "Silent drop suppresses ringing locally; server may still deliver a missed-call log entry."
    private const val REJECT_DISCLOSURE =
        "Active reject sends a declined signal; caller hears busy/declined and a missed-call log is recorded."
    private const val ALLOW_DISCLOSURE = "Call permitted by policy."

    fun evaluateIncomingCall(
        config: PrivacyConfig,
        callerDigest: String,
        isSavedContact: Boolean,
        isEmergencyOrSystemCall: Boolean = false,
        isAlreadyConnectedCall: Boolean = false,
        isHiddenChatCaller: Boolean = false,
    ): CallGuardDecision {
        if (!config.masterEnabled || !config.whoCanCallMeEnabled) {
            return allow("Call guard disabled")
        }
        if (isEmergencyOrSystemCall) {
            return allow("Emergency/system call bypass")
        }
        if (isAlreadyConnectedCall) {
            return allow("Active call preserved")
        }
        val normalizedCaller = callerDigest.trim().lowercase(Locale.ROOT)
        val isAllowlisted = config.perContactDigestAllowlist.any {
            it.trim().equals(normalizedCaller, ignoreCase = true)
        }

        val blockedReason = when {
            isHiddenChatCaller && !isAllowlisted -> "Hidden-chat caller blocked while vault locked"
            config.callPolicyMode == CallPolicyMode.EVERYONE -> null
            config.callPolicyMode == CallPolicyMode.CONTACTS_ONLY && !isSavedContact ->
                "Caller not in saved contacts"
            config.callPolicyMode == CallPolicyMode.ALLOWLIST_ONLY && !isAllowlisted ->
                "Caller not in allowlist digests"
            config.callPolicyMode == CallPolicyMode.NOBODY -> "All incoming calls blocked by policy"
            else -> null
        }

        if (blockedReason == null) {
            return allow("Caller permitted by ${config.callPolicyMode}")
        }
        return if (config.callRejectInsteadOfDrop) {
            CallGuardDecision(
                action = CallAction.REJECT,
                reason = blockedReason,
                missedCallLogDisclosure = REJECT_DISCLOSURE,
                nativeVoipBoundaryNote = NATIVE_VOIP_NOTE,
            )
        } else {
            CallGuardDecision(
                action = CallAction.SILENT_DROP,
                reason = blockedReason,
                missedCallLogDisclosure = DROP_DISCLOSURE,
                nativeVoipBoundaryNote = NATIVE_VOIP_NOTE,
            )
        }
    }

    private fun allow(reason: String): CallGuardDecision = CallGuardDecision(
        action = CallAction.ALLOW,
        reason = reason,
        missedCallLogDisclosure = ALLOW_DISCLOSURE,
        nativeVoipBoundaryNote = NATIVE_VOIP_NOTE,
    )
}

enum class AeroplaneDecisionKind {
    ALLOW,
    ALLOW_LOCAL_IPC,
    BLOCK_JVM_REQUEST,
}

data class AeroplaneDecision(
    val kind: AeroplaneDecisionKind,
    val nativeCronetBypassPossible: Boolean,
    val pauseAutomationRecommended: Boolean,
    val disclosure: String,
)

/**
 * Policy engine for #17 App-scoped Aeroplane Mode (process-local hook only; NOT libsu iptables).
 */
object AeroplanePolicy {
    const val CRONET_NATIVE_CAVEAT: String =
        "Process-local JVM blocking does not intercept Cronet 18.0.1 or native libs.so sockets without verified native hooks."

    fun evaluateRequest(
        config: PrivacyConfig,
        isControllerIpc: Boolean,
        isLoopback: Boolean,
    ): AeroplaneDecision {
        if (!config.masterEnabled || !config.aeroplaneMode) {
            return AeroplaneDecision(
                kind = AeroplaneDecisionKind.ALLOW,
                nativeCronetBypassPossible = false,
                pauseAutomationRecommended = false,
                disclosure = "Aeroplane Mode disabled",
            )
        }
        if (isControllerIpc || isLoopback) {
            return AeroplaneDecision(
                kind = AeroplaneDecisionKind.ALLOW_LOCAL_IPC,
                nativeCronetBypassPossible = false,
                pauseAutomationRecommended = true,
                disclosure = "Local controller IPC preserved so ACK and safe-mode controls stay reachable.",
            )
        }
        return AeroplaneDecision(
            kind = AeroplaneDecisionKind.BLOCK_JVM_REQUEST,
            nativeCronetBypassPossible = true,
            pauseAutomationRecommended = true,
            disclosure = CRONET_NATIVE_CAVEAT,
        )
    }

    /** Used by #24 Scheduler and #25 Auto Reply to avoid retry storms while offline. */
    fun shouldPauseAutomation(config: PrivacyConfig): Boolean =
        config.masterEnabled && config.aeroplaneMode
}

enum class NomediaOperation {
    CREATE_NOMEDIA,
    REMOVE_NOMEDIA,
}

data class NomediaAction(
    val relativeDir: String,
    val markerRelativePath: String,
    val operation: NomediaOperation,
)

sealed interface GalleryHidePlanResult {
    data class Ready(
        val actions: List<NomediaAction>,
        val scopedStorageCaveat: String,
    ) : GalleryHidePlanResult

    data class Rejected(val reason: String) : GalleryHidePlanResult
}

/**
 * Reversible `.nomedia` plan builder for #20 Hide Media from Gallery (Scoped Storage aware).
 */
object GalleryHidePolicy {
    const val SCOPED_STORAGE_CAVEAT: String =
        "On Android 11-17 Scoped Storage, MediaStore re-indexing is asynchronous and existing Selected Photos grants persist."

    val ALLOWED_WA_MEDIA_RELATIVE_DIRS: Set<String> = setOf(
        "WhatsApp/Media/WhatsApp Images",
        "WhatsApp/Media/WhatsApp Video",
        "WhatsApp/Media/WhatsApp Animated Gifs",
        "WhatsApp/Media/WhatsApp Documents",
        "WhatsApp/Media/WhatsApp Audio",
        "WhatsApp/Media/WhatsApp Voice Notes",
        "WhatsApp/Media/WhatsApp Stickers",
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images",
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video",
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Animated Gifs",
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents",
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Audio",
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes",
        "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Stickers",
    )

    fun buildPlan(
        hide: Boolean,
        targetDirs: Set<String> = ALLOWED_WA_MEDIA_RELATIVE_DIRS,
    ): GalleryHidePlanResult {
        if (targetDirs.isEmpty()) {
            return GalleryHidePlanResult.Rejected("No target media directories supplied")
        }
        val actions = mutableListOf<NomediaAction>()
        for (raw in targetDirs.sorted()) {
            val normalized = raw.trim().replace('\\', '/')
            if (normalized.contains("..") || normalized.startsWith("/") || normalized.any(Char::isISOControl)) {
                return GalleryHidePlanResult.Rejected("Unsafe media directory path")
            }
            if (normalized !in ALLOWED_WA_MEDIA_RELATIVE_DIRS) {
                return GalleryHidePlanResult.Rejected("Directory outside allowlisted WhatsApp media paths")
            }
            actions += NomediaAction(
                relativeDir = normalized,
                markerRelativePath = "$normalized/.nomedia",
                operation = if (hide) NomediaOperation.CREATE_NOMEDIA else NomediaOperation.REMOVE_NOMEDIA,
            )
        }
        return GalleryHidePlanResult.Ready(
            actions = actions,
            scopedStorageCaveat = SCOPED_STORAGE_CAVEAT,
        )
    }

    fun buildRollbackPlan(appliedActions: List<NomediaAction>): List<NomediaAction> =
        appliedActions
            .filter { it.operation == NomediaOperation.CREATE_NOMEDIA }
            .map { it.copy(operation = NomediaOperation.REMOVE_NOMEDIA) }
}
