package com.mbios.line.hook.notif

import com.mbios.line.contract.FeatureId
import com.mbios.line.hook.AnchorResolutionResult
import com.mbios.line.hook.HookFailureCategory
import com.mbios.line.hook.HookInstallContext
import com.mbios.line.hook.HookInstallResult
import com.mbios.line.hook.HookModule

/**
 * Evidence-gated hook modules for local-vault & notification features (#18, #19, #33).
 *
 * Security invariant:
 * - Zero fabricated WhatsApp symbols; unverified inner anchors return UNVERIFIED_ANCHOR.
 * - #18 and #19 use PRIVACY_SECURITY so missing anchors raise persistent controller warnings
 *   instead of silently leaking hidden chats or bypassing App Lock.
 * - #33 uses COSMETIC so missing anchors fall back to WhatsApp's default notification channel.
 */
class EvidenceGatedVaultNotifHookModule(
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

object VaultAndNotifHookModules {
    val TRACKED_FEATURES: List<FeatureId> = listOf(
        FeatureId.HIDE_CHAT,
        FeatureId.APP_LOCK,
        FeatureId.CUSTOM_CONTACT_NOTIFICATIONS,
    )

    fun createAll(): List<HookModule> = listOf(
        EvidenceGatedVaultNotifHookModule(
            hookId = "vault.hide_chat",
            featureId = FeatureId.HIDE_CHAT,
            category = HookFailureCategory.PRIVACY_SECURITY,
            requiredAnchorIds = listOf("vault.locked_conversations_activity", "vault.hide_chat_list_filter"),
        ),
        EvidenceGatedVaultNotifHookModule(
            hookId = "vault.app_lock",
            featureId = FeatureId.APP_LOCK,
            category = HookFailureCategory.PRIVACY_SECURITY,
            requiredAnchorIds = listOf("vault.app_auth_settings_activity", "vault.app_lock_gate"),
        ),
        EvidenceGatedVaultNotifHookModule(
            hookId = "notif.custom_contact_notifications",
            featureId = FeatureId.CUSTOM_CONTACT_NOTIFICATIONS,
            category = HookFailureCategory.COSMETIC,
            requiredAnchorIds = listOf("notif.notification_builder"),
        ),
    )
}
