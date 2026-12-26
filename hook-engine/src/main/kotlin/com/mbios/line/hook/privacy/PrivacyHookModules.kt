package com.mbios.line.hook.privacy

import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.HookStatus
import com.mbios.line.contract.WpiosConfig
import com.mbios.line.hook.AnchorResolutionResult
import com.mbios.line.hook.HookFailureCategory
import com.mbios.line.hook.HookHealthReporter
import com.mbios.line.hook.HookInstallContext
import com.mbios.line.hook.HookInstallResult
import com.mbios.line.hook.HookModule

/**
 * Privacy & presence hook modules (#5-#17, #20).
 *
 * Every module enforces fail-safe anti-fabrication:
 * - Returns DisabledByConfig when master switch or feature flag is OFF.
 * - Resolves anchors strictly via AnchorResolver against docs/rea-evidence.md.
 * - Unverified obfuscated anchors return UnverifiedAnchor (never fake ACTIVE, never guessed names).
 * - Category is PRIVACY_SECURITY so missing/failed anchors trigger persistent controller alerts.
 */
class EvidenceGatedPrivacyHookModule(
    override val hookId: String,
    override val featureId: FeatureId,
    override val requiredAnchorIds: List<String>,
) : HookModule {
    override val category: HookFailureCategory = HookFailureCategory.PRIVACY_SECURITY

    override fun install(context: HookInstallContext): HookInstallResult {
        if (!context.config.isFeatureEnabled(featureId)) {
            return HookInstallResult.DisabledByConfig
        }
        for (anchorId in requiredAnchorIds) {
            when (val res = context.anchorResolver.resolve(anchorId, context.classLookup)) {
                is AnchorResolutionResult.Unverified ->
                    return HookInstallResult.UnverifiedAnchor(res.anchorId, res.evidenceRef)
                is AnchorResolutionResult.Missing ->
                    return HookInstallResult.AnchorMissing(res.anchorId, res.reason)
                is AnchorResolutionResult.Resolved -> {
                    // Verified outer Activity/class alone is never enough to hook an obfuscated
                    // inner method; concrete method interception arrives after jadx/rea verification.
                }
            }
        }
        return HookInstallResult.UnverifiedAnchor(
            anchorId = requiredAnchorIds.firstOrNull().orEmpty(),
            evidenceRef = "docs/rea-evidence.md#${featureId.number}-${featureId.key}",
        )
    }

    override fun teardown() = Unit
}

object PrivacyHookModules {
    val TRACKED_FEATURES: List<FeatureId> = listOf(
        FeatureId.HIDE_ONLINE,
        FeatureId.FREEZE_LAST_SEEN,
        FeatureId.HIDE_BLUE_TICK,
        FeatureId.HIDE_SECOND_TICK,
        FeatureId.BLUE_TICK_AFTER_REPLY,
        FeatureId.HIDE_TYPING_RECORDING,
        FeatureId.ANTI_REVOKE_MESSAGES,
        FeatureId.HIDE_VIEW_STATUS,
        FeatureId.ANTI_DELETE_STATUS,
        FeatureId.STATUS_SAVER,
        FeatureId.DISABLE_FORWARD_TAG,
        FeatureId.WHO_CAN_CALL_ME,
        FeatureId.AEROPLANE_MODE,
        FeatureId.HIDE_MEDIA_GALLERY,
    )

    fun createAll(): List<HookModule> = listOf(
        EvidenceGatedPrivacyHookModule(
            hookId = "privacy.hide_online",
            featureId = FeatureId.HIDE_ONLINE,
            requiredAnchorIds = listOf("privacy.presence_send"),
        ),
        EvidenceGatedPrivacyHookModule(
            hookId = "privacy.freeze_last_seen",
            featureId = FeatureId.FREEZE_LAST_SEEN,
            requiredAnchorIds = listOf("privacy.last_seen_send"),
        ),
        EvidenceGatedPrivacyHookModule(
            hookId = "privacy.hide_blue_tick",
            featureId = FeatureId.HIDE_BLUE_TICK,
            requiredAnchorIds = listOf("privacy.read_receipt_send"),
        ),
        EvidenceGatedPrivacyHookModule(
            hookId = "privacy.hide_second_tick",
            featureId = FeatureId.HIDE_SECOND_TICK,
            requiredAnchorIds = listOf("privacy.delivery_ack_dispatch"),
        ),
        EvidenceGatedPrivacyHookModule(
            hookId = "privacy.blue_tick_after_reply",
            featureId = FeatureId.BLUE_TICK_AFTER_REPLY,
            requiredAnchorIds = listOf("privacy.outgoing_send_reply_tracker", "privacy.read_receipt_send"),
        ),
        EvidenceGatedPrivacyHookModule(
            hookId = "privacy.hide_typing_recording",
            featureId = FeatureId.HIDE_TYPING_RECORDING,
            requiredAnchorIds = listOf("privacy.typing_recording_send"),
        ),
        EvidenceGatedPrivacyHookModule(
            hookId = "privacy.anti_revoke_messages",
            featureId = FeatureId.ANTI_REVOKE_MESSAGES,
            requiredAnchorIds = listOf("privacy.message_revoke_handler"),
        ),
        EvidenceGatedPrivacyHookModule(
            hookId = "privacy.hide_view_status",
            featureId = FeatureId.HIDE_VIEW_STATUS,
            requiredAnchorIds = listOf("privacy.status_view_receipt"),
        ),
        EvidenceGatedPrivacyHookModule(
            hookId = "privacy.anti_delete_status",
            featureId = FeatureId.ANTI_DELETE_STATUS,
            requiredAnchorIds = listOf("privacy.status_delete_handler"),
        ),
        EvidenceGatedPrivacyHookModule(
            hookId = "privacy.status_saver",
            featureId = FeatureId.STATUS_SAVER,
            requiredAnchorIds = listOf("privacy.status_media_cache"),
        ),
        EvidenceGatedPrivacyHookModule(
            hookId = "privacy.disable_forward_tag",
            featureId = FeatureId.DISABLE_FORWARD_TAG,
            requiredAnchorIds = listOf("privacy.forward_tag_builder"),
        ),
        EvidenceGatedPrivacyHookModule(
            hookId = "privacy.who_can_call_me",
            featureId = FeatureId.WHO_CAN_CALL_ME,
            requiredAnchorIds = listOf("privacy.voip_activity", "privacy.voip_offer_interceptor"),
        ),
        EvidenceGatedPrivacyHookModule(
            hookId = "privacy.aeroplane_mode",
            featureId = FeatureId.AEROPLANE_MODE,
            requiredAnchorIds = listOf("privacy.aeroplane_transport"),
        ),
        EvidenceGatedPrivacyHookModule(
            hookId = "privacy.hide_media_gallery",
            featureId = FeatureId.HIDE_MEDIA_GALLERY,
            requiredAnchorIds = listOf("privacy.media_write_path"),
        ),
    )
}

/**
 * Produces PrivacyHealthState (handoff contract 4 -> 8, 11) with explicit fail-safe actions
 * and realistic caveats for every privacy/presence feature.
 */
object PrivacyHealthSnapshotBuilder {
    private val FAIL_SAFE_ACTIONS: Map<FeatureId, Pair<String, String>> = mapOf(
        FeatureId.HIDE_ONLINE to Pair("Alert user; do not claim Active if presence hook missing", "Native XMPP/Noise path unverified"),
        FeatureId.FREEZE_LAST_SEEN to Pair("Alert user; keep toggle visibly unverified", LastSeenPolicy.RECIPROCAL_CAVEAT),
        FeatureId.HIDE_BLUE_TICK to Pair("Alert user; warn read receipts may still send", "sendReadReceipt method unverified"),
        FeatureId.HIDE_SECOND_TICK to Pair("Alert user; avoid stalling retries blindly", ReceiptPolicy.SECOND_TICK_RETRY_DISCLOSURE),
        FeatureId.BLUE_TICK_AFTER_REPLY to Pair("Alert user; keep tracker read-only until verified", "Depends on read + outgoing hooks"),
        FeatureId.HIDE_TYPING_RECORDING to Pair("Alert user; warn typing indicator may still send", "composing/recording method unverified"),
        FeatureId.ANTI_REVOKE_MESSAGES to Pair("Alert user; do not claim revokes preserved", "Edit vs revoke DB anchor unverified"),
        FeatureId.HIDE_VIEW_STATUS to Pair("Alert user; warn status views may appear", "Status receipt anchor unverified"),
        FeatureId.ANTI_DELETE_STATUS to Pair("Alert user; keep cache isolated from hidden chats", "Status revoke anchor unverified"),
        FeatureId.STATUS_SAVER to Pair("Skip export safely; emit explicit error", "SAF/MediaStore export path via controller"),
        FeatureId.DISABLE_FORWARD_TAG to Pair("Alert user; disclose server restamping", ReceiptPolicy.FORWARD_TAG_DISCLOSURE),
        FeatureId.WHO_CAN_CALL_ME to Pair("Alert user; do not claim calls blocked", CallGuardPolicy.NATIVE_VOIP_NOTE),
        FeatureId.AEROPLANE_MODE to Pair("Alert user; pause #24/#25 while enabled", AeroplanePolicy.CRONET_NATIVE_CAVEAT),
        FeatureId.HIDE_MEDIA_GALLERY to Pair("Abort unsafe path; preserve rollback list", GalleryHidePolicy.SCOPED_STORAGE_CAVEAT),
    )

    fun build(
        config: WpiosConfig,
        healthReporter: HookHealthReporter,
    ): PrivacyHealthState {
        val byFeature = healthReporter.snapshotEntries().associateBy { it.featureId }
        val items = PrivacyHookModules.TRACKED_FEATURES.map { featureId ->
            val entry = byFeature[featureId.key]
            val enabled = config.isFeatureEnabled(featureId)
            val status = entry?.status ?: HookStatus.UNVERIFIED_ANCHOR
            val (failSafe, caveat) = FAIL_SAFE_ACTIONS[featureId]
                ?: Pair("Alert user", "Pending RE verification")
            val alert = enabled && (
                status == HookStatus.DEGRADED ||
                    status == HookStatus.FAILED ||
                    status == HookStatus.UNVERIFIED_ANCHOR ||
                    status == HookStatus.MISSING
                )
            PrivacyFeatureHealth(
                featureId = featureId,
                status = status,
                failSafeAction = failSafe,
                caveat = caveat,
                needsControllerAlert = alert,
            )
        }
        return PrivacyHealthState(
            features = items,
            hasActiveLeakRisk = items.any(PrivacyFeatureHealth::needsControllerAlert),
        )
    }
}
