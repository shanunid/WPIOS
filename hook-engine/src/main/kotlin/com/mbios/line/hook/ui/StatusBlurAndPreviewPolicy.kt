package com.mbios.line.hook.ui

enum class StatusBlurStrategy {
    DISABLED,
    RENDER_EFFECT_BLUR,
    TRANSLUCENT_SCRIM_FALLBACK,
    SOFTWARE_COPY_OR_SCRIM,
    SCRIM_ONLY_NO_SNAPSHOT,
}

data class StatusBlurDecision(
    val strategy: StatusBlurStrategy,
    val radiusPx: Float,
    val scrimAlpha: Float,
    val requiresSoftwareCopy: Boolean,
    val note: String,
)

/**
 * Policy for #2 Status blur:
 * - API 31+ uses GPU RenderEffect blur (safe with HARDWARE bitmaps when attached to View).
 * - API 30 falls back cleanly to a translucent scrim (no RenderEffect crash).
 * - FLAG_SECURE or HDR surfaces never snapshot content into a software blur bitmap.
 */
object StatusBlurPolicy {
    const val MIN_RADIUS_PX: Float = 1f
    const val MAX_RADIUS_PX: Float = 32f
    const val DEFAULT_SCRIM_ALPHA: Float = 0.62f

    fun decide(
        enabled: Boolean,
        apiLevel: Int,
        requestedRadiusPx: Float,
        isHardwareBitmap: Boolean,
        isSecureOrHdrSurface: Boolean,
        usesPixelBlurFallback: Boolean = false,
    ): StatusBlurDecision {
        if (!enabled) {
            return StatusBlurDecision(
                strategy = StatusBlurStrategy.DISABLED,
                radiusPx = 0f,
                scrimAlpha = 0f,
                requiresSoftwareCopy = false,
                note = "Status blur disabled by user",
            )
        }
        val clampedRadius = if (requestedRadiusPx.isFinite()) {
            requestedRadiusPx.coerceIn(MIN_RADIUS_PX, MAX_RADIUS_PX)
        } else {
            MIN_RADIUS_PX
        }
        if (isSecureOrHdrSurface) {
            return StatusBlurDecision(
                strategy = StatusBlurStrategy.SCRIM_ONLY_NO_SNAPSHOT,
                radiusPx = 0f,
                scrimAlpha = 0.72f,
                requiresSoftwareCopy = false,
                note = "FLAG_SECURE/HDR surface uses scrim only to prevent snapshot leak or tone distortion",
            )
        }
        if (apiLevel < 31) {
            return StatusBlurDecision(
                strategy = StatusBlurStrategy.TRANSLUCENT_SCRIM_FALLBACK,
                radiusPx = 0f,
                scrimAlpha = DEFAULT_SCRIM_ALPHA,
                requiresSoftwareCopy = false,
                note = "API 30 lacks RenderEffect; using safe translucent scrim fallback",
            )
        }
        if (isHardwareBitmap && usesPixelBlurFallback) {
            return StatusBlurDecision(
                strategy = StatusBlurStrategy.SOFTWARE_COPY_OR_SCRIM,
                radiusPx = clampedRadius,
                scrimAlpha = DEFAULT_SCRIM_ALPHA,
                requiresSoftwareCopy = true,
                note = "HARDWARE bitmap must not be pixel-blurred directly; use RenderEffect or scrim",
            )
        }
        return StatusBlurDecision(
            strategy = StatusBlurStrategy.RENDER_EFFECT_BLUR,
            radiusPx = clampedRadius,
            scrimAlpha = 0.24f,
            requiresSoftwareCopy = false,
            note = "API 31+ RenderEffect blur",
        )
    }
}

sealed interface PreviewDecision {
    data class Allow(
        val suppressReadReceipt: Boolean,
        val suppressPresence: Boolean,
        val suppressTyping: Boolean,
        val maxPreviewChars: Int,
        val flagSecureRequired: Boolean,
    ) : PreviewDecision

    data class Deny(val reason: String) : PreviewDecision
}

/**
 * Policy for #3 Conversation Preview (long-press peek).
 * Zero bypass invariant: never peeks behind App Lock, Hide Chat, or safe mode, and never emits
 * read receipts, online presence, or typing indicators.
 */
object ConversationPreviewPolicy {
    const val MAX_PREVIEW_CHARS: Int = 280

    fun evaluate(
        enabled: Boolean,
        isSafeModeActive: Boolean,
        isAppLocked: Boolean,
        isChatHidden: Boolean,
        hasPreviewAnchorVerified: Boolean,
    ): PreviewDecision = when {
        !enabled -> PreviewDecision.Deny("Conversation preview disabled")
        isSafeModeActive -> PreviewDecision.Deny("Disabled in safe mode")
        isAppLocked -> PreviewDecision.Deny("Blocked while App Lock is engaged")
        isChatHidden -> PreviewDecision.Deny("Blocked for hidden chat (zero vault bypass)")
        !hasPreviewAnchorVerified -> PreviewDecision.Deny("Preview anchor unverified pending RE")
        else -> PreviewDecision.Allow(
            suppressReadReceipt = true,
            suppressPresence = true,
            suppressTyping = true,
            maxPreviewChars = MAX_PREVIEW_CHARS,
            flagSecureRequired = false,
        )
    }
}

enum class MessageBadgeKind {
    EDITED,
    REVOKED_PRESERVED,
}

data class EditedMessageStyle(
    val badgeKind: MessageBadgeKind,
    val backgroundColor: Int,
    val textColor: Int,
    val contrastRatio: Double,
    val italicLabel: Boolean,
    val cornerRadiusDp: Int,
    val labelStringKey: String,
)

/**
 * Policy for #4 Edited Message Styling ensuring WCAG >= 4.5:1 readability in both Dark & Light.
 */
object EditedMessageStylePolicy {
    fun resolve(
        tokens: ThemeTokens,
        badgeKind: MessageBadgeKind = MessageBadgeKind.EDITED,
    ): EditedMessageStyle {
        val fallback = ThemePalettePresets.defaultFor(tokens.isDark)
        val useCandidate = ContrastGuard.meetsBodyTextContrast(tokens.editedBadgeText, tokens.editedBadgeBg)
        val bg = if (useCandidate) tokens.editedBadgeBg else fallback.editedBadgeBg
        val fg = if (useCandidate) tokens.editedBadgeText else fallback.editedBadgeText
        return EditedMessageStyle(
            badgeKind = badgeKind,
            backgroundColor = bg,
            textColor = fg,
            contrastRatio = ContrastGuard.contrastRatio(fg, bg),
            italicLabel = badgeKind == MessageBadgeKind.EDITED,
            cornerRadiusDp = 6,
            labelStringKey = when (badgeKind) {
                MessageBadgeKind.EDITED -> "wpios_badge_edited"
                MessageBadgeKind.REVOKED_PRESERVED -> "wpios_badge_revoked_preserved"
            },
        )
    }
}
