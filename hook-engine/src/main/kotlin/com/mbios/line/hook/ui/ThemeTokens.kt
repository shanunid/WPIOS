package com.mbios.line.hook.ui

import com.mbios.line.contract.ThemeManifest
import com.mbios.line.contract.ThemeManifestContract
import com.mbios.line.contract.ThemeManifestValidationResult
import com.mbios.line.contract.ThemeMode
import kotlin.math.pow

/**
 * Pure declarative theme token model (zero hardcoded hex inside UI adapters).
 */
data class ThemeTokens(
    val themeId: String,
    val isDark: Boolean,
    val background: Int,
    val surface: Int,
    val surfaceElevated: Int,
    val onSurface: Int,
    val onSurfaceMuted: Int,
    val accent: Int,
    val bubbleOutgoing: Int,
    val bubbleOutgoingText: Int,
    val bubbleIncoming: Int,
    val bubbleIncomingText: Int,
    val editedBadgeBg: Int,
    val editedBadgeText: Int,
    val divider: Int,
    val navBarBg: Int,
    val navBarActive: Int,
    val navBarInactive: Int,
)

data class UiLayoutConfig(
    val iosStyleEnabled: Boolean = false,
    val statusBlurEnabled: Boolean = true,
    val statusBlurRadiusPx: Float = 18f,
    val conversationPreviewEnabled: Boolean = false,
    val editedMessageStylingEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val selectedFontId: String = "system",
    val activeLauncherAlias: String = LauncherAliasGuard.DEFAULT_ALIAS,
    val compactTabBar: Boolean = false,
    val hideFloatingActionButton: Boolean = false,
    val reduceMotion: Boolean = false,
    val bubbleCornerRadiusDp: Int = 18,
    val bottomSafeMarginDp: Int = 0,
)

object ThemePalettePresets {
    // Original iOS-inspired accessible token palettes (no proprietary assets copied).
    val IOS_DARK_DEFAULT = ThemeTokens(
        themeId = "ios-dark-default",
        isDark = true,
        background = 0xFF000000.toInt(),
        surface = 0xFF1C1C1E.toInt(),
        surfaceElevated = 0xFF2C2C2E.toInt(),
        onSurface = 0xFFF2F2F7.toInt(),
        onSurfaceMuted = 0xFFAEAEB2.toInt(),
        accent = 0xFF0A84FF.toInt(),
        bubbleOutgoing = 0xFF0A4D3C.toInt(),
        bubbleOutgoingText = 0xFFF5FBF9.toInt(),
        bubbleIncoming = 0xFF262629.toInt(),
        bubbleIncomingText = 0xFFF2F2F7.toInt(),
        editedBadgeBg = 0xFF3A3A3C.toInt(),
        editedBadgeText = 0xFFE5E5EA.toInt(),
        divider = 0xFF38383A.toInt(),
        navBarBg = 0xFF121214.toInt(),
        navBarActive = 0xFF0A84FF.toInt(),
        navBarInactive = 0xFF98989D.toInt(),
    )

    val IOS_LIGHT_DEFAULT = ThemeTokens(
        themeId = "ios-light-default",
        isDark = false,
        background = 0xFFF2F2F7.toInt(),
        surface = 0xFFFFFFFF.toInt(),
        surfaceElevated = 0xFFFFFFFF.toInt(),
        onSurface = 0xFF111113.toInt(),
        onSurfaceMuted = 0xFF545458.toInt(),
        accent = 0xFF0066CC.toInt(),
        bubbleOutgoing = 0xFFD9FDD3.toInt(),
        bubbleOutgoingText = 0xFF111B21.toInt(),
        bubbleIncoming = 0xFFFFFFFF.toInt(),
        bubbleIncomingText = 0xFF111B21.toInt(),
        editedBadgeBg = 0xFFE5E5EA.toInt(),
        editedBadgeText = 0xFF1C1C1E.toInt(),
        divider = 0xFFC6C6C8.toInt(),
        navBarBg = 0xFFF9F9FB.toInt(),
        navBarActive = 0xFF0066CC.toInt(),
        navBarInactive = 0xFF636366.toInt(),
    )

    fun defaultFor(isDark: Boolean): ThemeTokens =
        if (isDark) IOS_DARK_DEFAULT else IOS_LIGHT_DEFAULT
}

/**
 * WCAG 2.1 relative luminance and contrast ratio calculator (pure JVM, no Android Color dependency).
 */
object ContrastGuard {
    const val MIN_BODY_TEXT_RATIO: Double = 4.5
    const val MIN_UI_COMPONENT_RATIO: Double = 3.0

    fun parseHexColor(raw: String): Int? {
        val s = raw.trim()
        if (!s.startsWith("#")) return null
        val hex = s.substring(1)
        if (!hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return when (hex.length) {
            6 -> hex.toLongOrNull(16)?.let { (0xFF000000L or it).toInt() }
            8 -> hex.toLongOrNull(16)?.toInt()
            else -> null
        }
    }

    /** Composites translucent [foreground] over [background] before measuring ratio. */
    fun compositeOver(foreground: Int, background: Int): Int {
        val fgA = ((foreground ushr 24) and 0xFF) / 255.0
        if (fgA >= 1.0) return foreground
        val bgA = ((background ushr 24) and 0xFF) / 255.0
        val outA = fgA + bgA * (1.0 - fgA)
        if (outA <= 0.0) return 0
        fun blend(shift: Int): Int {
            val fgC = (foreground ushr shift) and 0xFF
            val bgC = (background ushr shift) and 0xFF
            val outC = (fgC * fgA + bgC * bgA * (1.0 - fgA)) / outA
            return outC.toInt().coerceIn(0, 255)
        }
        return ((outA * 255.0).toInt().coerceIn(0, 255) shl 24) or
            (blend(16) shl 16) or
            (blend(8) shl 8) or
            blend(0)
    }

    fun relativeLuminance(argb: Int): Double {
        fun channel(shift: Int): Double {
            val sRgb = ((argb ushr shift) and 0xFF) / 255.0
            return if (sRgb <= 0.03928) sRgb / 12.92 else ((sRgb + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    fun contrastRatio(foreground: Int, background: Int): Double {
        val effectiveFg = compositeOver(foreground, background)
        val l1 = relativeLuminance(effectiveFg)
        val l2 = relativeLuminance(background)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun meetsBodyTextContrast(foreground: Int, background: Int): Boolean =
        contrastRatio(foreground, background) >= MIN_BODY_TEXT_RATIO

    fun meetsUiComponentContrast(foreground: Int, background: Int): Boolean =
        contrastRatio(foreground, background) >= MIN_UI_COMPONENT_RATIO
}

data class AppliedThemeResult(
    val tokens: ThemeTokens,
    val usedFallback: Boolean,
    val rejectedKeys: List<String>,
)

/**
 * Validates declarative theme overrides and falls back cleanly to iOS Dark/Light default
 * when any manifest is invalid or violates WCAG contrast floors.
 */
object ThemeTokenApplier {
    fun resolveMode(mode: ThemeMode, systemInDarkMode: Boolean): Boolean = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemInDarkMode
    }

    fun applyManifest(
        manifest: ThemeManifest?,
        mode: ThemeMode,
        systemInDarkMode: Boolean,
    ): AppliedThemeResult {
        val isDark = resolveMode(mode, systemInDarkMode)
        val base = ThemePalettePresets.defaultFor(isDark)
        if (manifest == null) {
            return AppliedThemeResult(base, usedFallback = false, rejectedKeys = emptyList())
        }
        val validation = ThemeManifestContract.validate(manifest)
        if (validation is ThemeManifestValidationResult.Invalid) {
            return AppliedThemeResult(
                tokens = base,
                usedFallback = true,
                rejectedKeys = listOf("manifest:${validation.code.name}"),
            )
        }
        val t = manifest.tokens
        val rejected = mutableListOf<String>()
        fun pick(key: String, fallback: Int): Int {
            val raw = t[key] ?: return fallback
            val parsed = ContrastGuard.parseHexColor(raw)
            if (parsed == null) {
                rejected += key
                return fallback
            }
            return parsed
        }
        val candidate = ThemeTokens(
            themeId = manifest.id,
            isDark = isDark,
            background = pick("background", base.background),
            surface = pick("surface", base.surface),
            surfaceElevated = pick("surface_elevated", base.surfaceElevated),
            onSurface = pick("on_surface", base.onSurface),
            onSurfaceMuted = pick("on_surface_muted", base.onSurfaceMuted),
            accent = pick("accent", base.accent),
            bubbleOutgoing = pick("bubble_outgoing", base.bubbleOutgoing),
            bubbleOutgoingText = pick("bubble_outgoing_text", base.bubbleOutgoingText),
            bubbleIncoming = pick("bubble_incoming", base.bubbleIncoming),
            bubbleIncomingText = pick("bubble_incoming_text", base.bubbleIncomingText),
            editedBadgeBg = pick("edited_badge_bg", base.editedBadgeBg),
            editedBadgeText = pick("edited_badge_text", base.editedBadgeText),
            divider = pick("divider", base.divider),
            navBarBg = pick("nav_bar_bg", base.navBarBg),
            navBarActive = pick("nav_bar_active", base.navBarActive),
            navBarInactive = pick("nav_bar_inactive", base.navBarInactive),
        )
        // Resolve translucent backgrounds against the opaque window canvas before contrast checks
        // so alpha-spoofed surfaces (e.g. #00FFFFFF) cannot pass WCAG checks spuriously.
        val opaqueCanvas = if (isDark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        val effBackground = ContrastGuard.compositeOver(candidate.background, opaqueCanvas)
        val effSurface = ContrastGuard.compositeOver(candidate.surface, effBackground)
        val effSurfaceElevated = ContrastGuard.compositeOver(candidate.surfaceElevated, effBackground)
        val effBubbleOutgoing = ContrastGuard.compositeOver(candidate.bubbleOutgoing, effBackground)
        val effBubbleIncoming = ContrastGuard.compositeOver(candidate.bubbleIncoming, effBackground)
        val effEditedBadgeBg = ContrastGuard.compositeOver(candidate.editedBadgeBg, effBubbleIncoming)
        val effNavBarBg = ContrastGuard.compositeOver(candidate.navBarBg, effBackground)

        // Enforce WCAG contrast floor across critical text/bubble/edited/navigation surfaces.
        val contrastFailures = mutableListOf<String>()
        if (!ContrastGuard.meetsBodyTextContrast(candidate.onSurface, effBackground)) {
            contrastFailures += "contrast:on_surface/background"
        }
        if (!ContrastGuard.meetsBodyTextContrast(candidate.onSurface, effSurface)) {
            contrastFailures += "contrast:on_surface/surface"
        }
        if (!ContrastGuard.meetsBodyTextContrast(candidate.onSurfaceMuted, effSurface)) {
            contrastFailures += "contrast:on_surface_muted/surface"
        }
        if (!ContrastGuard.meetsBodyTextContrast(candidate.onSurface, effSurfaceElevated)) {
            contrastFailures += "contrast:on_surface/surface_elevated"
        }
        if (!ContrastGuard.meetsBodyTextContrast(candidate.onSurfaceMuted, effSurfaceElevated)) {
            contrastFailures += "contrast:on_surface_muted/surface_elevated"
        }
        if (!ContrastGuard.meetsUiComponentContrast(candidate.accent, effSurface)) {
            contrastFailures += "contrast:accent/surface"
        }
        if (!ContrastGuard.meetsBodyTextContrast(candidate.bubbleOutgoingText, effBubbleOutgoing)) {
            contrastFailures += "contrast:bubble_outgoing"
        }
        if (!ContrastGuard.meetsBodyTextContrast(candidate.bubbleIncomingText, effBubbleIncoming)) {
            contrastFailures += "contrast:bubble_incoming"
        }
        if (!ContrastGuard.meetsBodyTextContrast(candidate.editedBadgeText, effEditedBadgeBg)) {
            contrastFailures += "contrast:edited_badge"
        }
        if (!ContrastGuard.meetsUiComponentContrast(candidate.navBarActive, effNavBarBg)) {
            contrastFailures += "contrast:nav_bar_active"
        }
        if (!ContrastGuard.meetsBodyTextContrast(candidate.navBarInactive, effNavBarBg)) {
            contrastFailures += "contrast:nav_bar_inactive"
        }
        return if (contrastFailures.isNotEmpty() || rejected.isNotEmpty()) {
            AppliedThemeResult(
                tokens = base,
                usedFallback = true,
                rejectedKeys = rejected + contrastFailures,
            )
        } else {
            AppliedThemeResult(
                tokens = candidate,
                usedFallback = false,
                rejectedKeys = emptyList(),
            )
        }
    }
}
