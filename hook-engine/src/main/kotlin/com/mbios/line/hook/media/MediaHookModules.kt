package com.mbios.line.hook.media

import com.mbios.line.contract.FeatureId
import com.mbios.line.hook.AnchorResolutionResult
import com.mbios.line.hook.HookFailureCategory
import com.mbios.line.hook.HookInstallContext
import com.mbios.line.hook.HookInstallResult
import com.mbios.line.hook.HookModule

/**
 * Evidence-gated hook modules for messaging/media features (#23, #36, #37).
 * Unverified anchors remain explicitly UNVERIFIED_ANCHOR (zero fabricated WA symbols).
 */
class EvidenceGatedMediaHookModule(
    override val hookId: String,
    override val featureId: FeatureId,
    override val category: HookFailureCategory,
    override val requiredAnchorIds: List<String>,
) : HookModule {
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
                is AnchorResolutionResult.Resolved -> Unit
            }
        }
        return HookInstallResult.UnverifiedAnchor(
            anchorId = requiredAnchorIds.firstOrNull().orEmpty(),
            evidenceRef = "docs/rea-evidence.md#${featureId.number}-${featureId.key}",
        )
    }

    override fun teardown() = Unit
}

object MediaHookModules {
    fun createAll(): List<HookModule> = listOf(
        EvidenceGatedMediaHookModule(
            hookId = "media.delete_after_send",
            featureId = FeatureId.DELETE_AFTER_SEND,
            category = HookFailureCategory.PRIVACY_SECURITY,
            requiredAnchorIds = listOf("media.delete_after_send_dispatch"),
        ),
        EvidenceGatedMediaHookModule(
            hookId = "media.advanced_media_send",
            featureId = FeatureId.ADVANCED_MEDIA_SEND,
            category = HookFailureCategory.COSMETIC,
            requiredAnchorIds = listOf("media.upload_limit_check"),
        ),
        EvidenceGatedMediaHookModule(
            hookId = "media.status_enhancement",
            featureId = FeatureId.STATUS_ENHANCEMENT,
            category = HookFailureCategory.COSMETIC,
            requiredAnchorIds = listOf("media.status_duration_limit"),
        ),
    )
}
