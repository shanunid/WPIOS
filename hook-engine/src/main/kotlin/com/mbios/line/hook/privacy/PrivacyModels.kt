package com.mbios.line.hook.privacy

import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.HookStatus
import com.mbios.line.contract.TargetVersion
import com.mbios.line.contract.WpiosConfig
import java.util.Locale

enum class ChatScope {
    DIRECT,
    GROUP,
    BROADCAST,
    STATUS,
}

enum class PresenceSignalKind {
    ONLINE,
    OFFLINE,
    COMPOSING_TEXT,
    RECORDING_AUDIO,
    LAST_SEEN,
}

enum class LastSeenMode {
    FREEZE_ALL,
    ALLOW_ONLY_ALLOWLISTED,
    FREEZE_ONLY_ALLOWLISTED,
}

enum class CallPolicyMode {
    EVERYONE,
    CONTACTS_ONLY,
    ALLOWLIST_ONLY,
    NOBODY,
}

enum class MessageEventKind {
    NEW,
    EDIT,
    REVOKE_EVERYONE,
    REVOKE_LOCAL,
    VIEW_ONCE,
}

enum class StatusExportState {
    NOT_EXPORTED,
    READY_FOR_SAF,
    EXPORTED,
    BLOCKED_HIDDEN_CHAT,
    REJECTED_POLICY,
}

/**
 * Privacy & presence configuration snapshot derived strictly inside :hook-engine.
 *
 * Security invariant: all contact identifiers MUST be lowercase 64-char SHA-256 hex digests;
 * plaintext JIDs and phone numbers are never stored in this model.
 */
data class PrivacyConfig(
    val masterEnabled: Boolean = false,
    val hideOnline: Boolean = false,
    val freezeLastSeen: Boolean = false,
    val lastSeenMode: LastSeenMode = LastSeenMode.FREEZE_ALL,
    val hideBlueTickScopes: Set<ChatScope> = emptySet(),
    val hideSecondTickScopes: Set<ChatScope> = emptySet(),
    val blueTickAfterReply: Boolean = false,
    val hideTypingAndRecording: Boolean = false,
    val antiRevokeMessages: Boolean = false,
    val antiRevokeKeepViewOnce: Boolean = false,
    val hideViewStatus: Boolean = false,
    val antiDeleteStatus: Boolean = false,
    val statusSaverEnabled: Boolean = false,
    val disableForwardTag: Boolean = false,
    val whoCanCallMeEnabled: Boolean = false,
    val callPolicyMode: CallPolicyMode = CallPolicyMode.EVERYONE,
    val callRejectInsteadOfDrop: Boolean = false,
    val aeroplaneMode: Boolean = false,
    val hideMediaFromGallery: Boolean = false,
    val perContactDigestAllowlist: Set<String> = emptySet(),
    val antiRevokeTtlDays: Int = 7,
    val antiRevokeMaxEntries: Int = 500,
    val antiRevokeMaxTotalBytes: Long = 32L * 1024L * 1024L,
    val statusArchiveTtlHours: Int = 48,
    val statusArchiveMaxEntries: Int = 200,
    val statusArchiveMaxTotalBytes: Long = 64L * 1024L * 1024L,
) {
    companion object {
        private val MESSAGE_SCOPES = setOf(ChatScope.DIRECT, ChatScope.GROUP, ChatScope.BROADCAST)

        fun fromWpiosConfig(config: WpiosConfig): PrivacyConfig {
            val normalizedAllowlist = config.perContactDigestAllowlist
                .map { it.trim().lowercase(Locale.ROOT) }
                .filter { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
                .toSet()
            return PrivacyConfig(
                masterEnabled = config.masterEnabled,
                hideOnline = config.isFeatureEnabled(FeatureId.HIDE_ONLINE),
                freezeLastSeen = config.isFeatureEnabled(FeatureId.FREEZE_LAST_SEEN),
                lastSeenMode = if (normalizedAllowlist.isEmpty()) {
                    LastSeenMode.FREEZE_ALL
                } else {
                    LastSeenMode.FREEZE_ONLY_ALLOWLISTED
                },
                hideBlueTickScopes = if (config.isFeatureEnabled(FeatureId.HIDE_BLUE_TICK)) {
                    MESSAGE_SCOPES
                } else {
                    emptySet()
                },
                hideSecondTickScopes = if (config.isFeatureEnabled(FeatureId.HIDE_SECOND_TICK)) {
                    MESSAGE_SCOPES
                } else {
                    emptySet()
                },
                blueTickAfterReply = config.isFeatureEnabled(FeatureId.BLUE_TICK_AFTER_REPLY),
                hideTypingAndRecording = config.isFeatureEnabled(FeatureId.HIDE_TYPING_RECORDING),
                antiRevokeMessages = config.isFeatureEnabled(FeatureId.ANTI_REVOKE_MESSAGES),
                antiRevokeKeepViewOnce = false,
                hideViewStatus = config.isFeatureEnabled(FeatureId.HIDE_VIEW_STATUS),
                antiDeleteStatus = config.isFeatureEnabled(FeatureId.ANTI_DELETE_STATUS),
                statusSaverEnabled = config.isFeatureEnabled(FeatureId.STATUS_SAVER),
                disableForwardTag = config.isFeatureEnabled(FeatureId.DISABLE_FORWARD_TAG),
                whoCanCallMeEnabled = config.isFeatureEnabled(FeatureId.WHO_CAN_CALL_ME),
                callPolicyMode = if (config.isFeatureEnabled(FeatureId.WHO_CAN_CALL_ME)) {
                    CallPolicyMode.CONTACTS_ONLY
                } else {
                    CallPolicyMode.EVERYONE
                },
                aeroplaneMode = config.isFeatureEnabled(FeatureId.AEROPLANE_MODE),
                hideMediaFromGallery = config.isFeatureEnabled(FeatureId.HIDE_MEDIA_GALLERY),
                perContactDigestAllowlist = normalizedAllowlist,
                antiRevokeTtlDays = config.antiRevokeTtlDays,
            )
        }

        fun digestJid(rawJid: String): String =
            TargetVersion.sha256Hex(rawJid.trim().lowercase(Locale.ROOT).encodeToByteArray())
    }
}

/**
 * Digest-only status archive metadata (handoff contract 4 -> 8, 11).
 * Never carries plaintext sender JIDs, display names, captions, or raw content URIs.
 */
data class StatusArchiveMetadata(
    val recordId: String,
    val authorDigest: String,
    val statusIdDigest: String,
    val mimeType: String,
    val capturedAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val sizeBytes: Long,
    val isHiddenChat: Boolean,
    val exportState: StatusExportState = StatusExportState.NOT_EXPORTED,
)

data class PrivacyFeatureHealth(
    val featureId: FeatureId,
    val status: HookStatus,
    val failSafeAction: String,
    val caveat: String,
    val needsControllerAlert: Boolean,
)

data class PrivacyHealthState(
    val features: List<PrivacyFeatureHealth>,
    val hasActiveLeakRisk: Boolean,
) {
    val count: Int get() = features.size
}
