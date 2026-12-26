package com.mbios.line.hook.ui

import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.SupportedLocale
import com.mbios.line.contract.ThemeManifest
import com.mbios.line.contract.WpiosConfig
import com.mbios.line.hook.AnchorResolutionResult
import com.mbios.line.hook.HookFailureCategory
import com.mbios.line.hook.HookInstallContext
import com.mbios.line.hook.HookInstallResult
import com.mbios.line.hook.HookModule

/**
 * Output contract (handoff 5 -> 7, 11) carrying validated UI surface state.
 * Invalid tokens always fall back cleanly to default iOS Light/Dark palettes.
 */
data class UiSurfaceAdapter(
    val tokens: ThemeTokens,
    val usedThemeFallback: Boolean,
    val layoutConfig: UiLayoutConfig,
    val blurDecision: StatusBlurDecision,
    val editedMessageStyle: EditedMessageStyle,
    val locale: SupportedLocale,
    val isRtl: Boolean,
)

object UiSurfaceAdapterFactory {
    fun build(
        config: WpiosConfig,
        manifest: ThemeManifest?,
        systemInDarkMode: Boolean,
        apiLevel: Int,
        isHardwareBitmap: Boolean = false,
        isSecureOrHdrSurface: Boolean = false,
    ): UiSurfaceAdapter {
        val applied = ThemeTokenApplier.applyManifest(
            manifest = manifest,
            mode = config.themeMode,
            systemInDarkMode = systemInDarkMode,
        )
        val layoutConfig = UiLayoutConfig(
            iosStyleEnabled = config.isFeatureEnabled(FeatureId.IOS_UI_STYLE),
            statusBlurEnabled = config.isFeatureEnabled(FeatureId.STATUS_BLUR),
            conversationPreviewEnabled = config.isFeatureEnabled(FeatureId.CONVERSATION_PREVIEW),
            editedMessageStylingEnabled = config.isFeatureEnabled(FeatureId.EDITED_MESSAGE_STYLING),
            themeMode = config.themeMode,
        )
        val blurDecision = StatusBlurPolicy.decide(
            enabled = layoutConfig.statusBlurEnabled,
            apiLevel = apiLevel,
            requestedRadiusPx = layoutConfig.statusBlurRadiusPx,
            isHardwareBitmap = isHardwareBitmap,
            isSecureOrHdrSurface = isSecureOrHdrSurface,
        )
        val editedStyle = EditedMessageStylePolicy.resolve(applied.tokens)
        return UiSurfaceAdapter(
            tokens = applied.tokens,
            usedThemeFallback = applied.usedFallback,
            layoutConfig = layoutConfig,
            blurDecision = blurDecision,
            editedMessageStyle = editedStyle,
            locale = config.locale,
            isRtl = LocaleHelper.isRtl(config.locale),
        )
    }
}

/**
 * Cosmetic/UI hook modules (#1-#4, #30-#32).
 * Category is COSMETIC: missing or unverified inner anchors disable ONLY that hook safely
 * while keeping stock WhatsApp UI intact and emitting zero toast spam.
 */
class EvidenceGatedUiHookModule(
    override val hookId: String,
    override val featureId: FeatureId,
    override val requiredAnchorIds: List<String>,
) : HookModule {
    override val category: HookFailureCategory = HookFailureCategory.COSMETIC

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

object UiHookModules {
    fun createAll(): List<HookModule> = listOf(
        EvidenceGatedUiHookModule(
            hookId = "ui.ios_style",
            featureId = FeatureId.IOS_UI_STYLE,
            requiredAnchorIds = listOf("ui.home_activity", "ui.conversation_activity", "ui.home_nav_controls"),
        ),
        EvidenceGatedUiHookModule(
            hookId = "ui.status_blur",
            featureId = FeatureId.STATUS_BLUR,
            requiredAnchorIds = listOf("ui.status_playback_activity", "ui.status_blur_surface"),
        ),
        EvidenceGatedUiHookModule(
            hookId = "ui.conversation_preview",
            featureId = FeatureId.CONVERSATION_PREVIEW,
            requiredAnchorIds = listOf("ui.home_activity", "ui.conversation_preview_row"),
        ),
        EvidenceGatedUiHookModule(
            hookId = "ui.edited_message_styling",
            featureId = FeatureId.EDITED_MESSAGE_STYLING,
            requiredAnchorIds = listOf("ui.edited_row_badge"),
        ),
        EvidenceGatedUiHookModule(
            hookId = "ui.appearance_mode",
            featureId = FeatureId.APPEARANCE_MODE,
            requiredAnchorIds = listOf("ui.theme_token_surface"),
        ),
        EvidenceGatedUiHookModule(
            hookId = "ui.custom_style_and_icons",
            featureId = FeatureId.CUSTOM_STYLE_AND_ICONS,
            requiredAnchorIds = listOf("ui.chat_style_typography"),
        ),
        EvidenceGatedUiHookModule(
            hookId = "ui.home_chat_layout",
            featureId = FeatureId.HOME_CHAT_LAYOUT,
            requiredAnchorIds = listOf("ui.home_activity", "ui.home_nav_controls"),
        ),
    )
}
