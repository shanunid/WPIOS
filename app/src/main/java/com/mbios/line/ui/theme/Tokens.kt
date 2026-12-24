package com.mbios.line.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Layer 1 — Primitive tokens (iOS 18 & OLED control-center color, spacing, and shape ramp).
 */
object WpiosPrimitives {
    // iOS System Blue ramp
    val Blue50 = Color(0xFFEAF3FF)
    val Blue100 = Color(0xFFD6E9FF)
    val Blue400 = Color(0xFF409CFF)
    val Blue500 = Color(0xFF0A84FF)
    val Blue600 = Color(0xFF007AFF)
    val Blue700 = Color(0xFF0055CC)
    val Blue900 = Color(0xFF0B2E59)

    // iOS System Indigo / Purple
    val Indigo500 = Color(0xFF5E5CE6)
    val Indigo600 = Color(0xFF5856D6)
    val Purple500 = Color(0xFFBF5AF2)
    val Purple600 = Color(0xFFAF52DE)

    // iOS System Teal / Green / Emerald / Orange / Red
    val Teal500 = Color(0xFF40C8E0)
    val Teal600 = Color(0xFF00A3BF)
    val Green100 = Color(0xFFD8F7E2)
    val Green400 = Color(0xFF30D158)
    val Green600 = Color(0xFF248A3D)
    val Green900 = Color(0xFF0E3A1C)
    val Emerald500 = Color(0xFF10B981)
    val Emerald700 = Color(0xFF047857)
    val Emerald900 = Color(0xFF062C22)

    val Orange500 = Color(0xFFFF9F0A)
    val Orange600 = Color(0xFFD97706)
    val Amber100 = Color(0xFFFFF0D4)
    val Amber900 = Color(0xFF4A2E00)

    val Red100 = Color(0xFFFFE5E3)
    val Red400 = Color(0xFFFF453A)
    val Red600 = Color(0xFFD70015)
    val Red900 = Color(0xFF4C110E)

    // Light Grouped Neutral Surfaces
    val LightCanvas = Color(0xFFF2F2F7)
    val LightCard = Color(0xFFFFFFFF)
    val LightCardMuted = Color(0xFFE5E5EA)
    val LightHairline = Color(0xFFC6C6C8)
    val LightSpecular = Color(0x88FFFFFF)
    val LightBorder = Color(0x1A000000)
    val LightInk = Color(0xFF000000)
    val LightInkSecondary = Color(0xFF595960)
    val LightInkTertiary = Color(0xFF8E8E93)

    // OLED Dark Neutral Surfaces
    val DarkCanvas = Color(0xFF000000)
    val DarkCard = Color(0xFF161618)
    val DarkCardElevated = Color(0xFF242428)
    val DarkHairline = Color(0xFF38383A)
    val DarkSpecular = Color(0x28FFFFFF)
    val DarkBorder = Color(0x22FFFFFF)
    val DarkInk = Color(0xFFFFFFFF)
    val DarkInkSecondary = Color(0xFFAEAEB2)
    val DarkInkTertiary = Color(0xFF8E8E93)

    // Chat bubble primitives
    val WaOutgoingLight = Color(0xFFD9FDD3)
    val WaOutgoingDark = Color(0xFF005C4B)
    val IosOutgoingBlue = Color(0xFF007AFF)
    val White = Color(0xFFFFFFFF)

    // Spacing scale
    val SpaceXs: Dp = 4.dp
    val SpaceSm: Dp = 8.dp
    val SpaceMd: Dp = 12.dp
    val SpaceLg: Dp = 16.dp
    val SpaceXl: Dp = 20.dp
    val SpaceXxl: Dp = 24.dp
    val SpaceXxxl: Dp = 32.dp

    // Radius scale
    val RadiusSm: Dp = 8.dp
    val RadiusMd: Dp = 12.dp
    val RadiusLg: Dp = 20.dp
    val RadiusXl: Dp = 26.dp
    val RadiusPill: Dp = 999.dp

    val StrokeHairline: Dp = 0.5.dp
    val MinTouchTarget: Dp = 48.dp
}

/**
 * Layer 2 — Semantic tokens (theme & accent-aware aliases consumed across all screens).
 */
@Immutable
data class WpiosSemanticColors(
    val canvas: Color,
    val card: Color,
    val cardMuted: Color,
    val cardBorder: Color,
    val specular: Color,
    val accent: Color,
    val onAccent: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val divider: Color,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val heroStart: Color,
    val heroMid: Color,
    val heroEnd: Color,
    val switchActive: Color,
    val switchInactive: Color,
)

fun resolveSemanticColors(darkTheme: Boolean, accentTheme: String): WpiosSemanticColors {
    val isOled = accentTheme == "ios_oled_black"
    val isEmerald = accentTheme == "ios_emerald"
    val isMinimal = accentTheme == "ios_minimal_gray"

    return if (darkTheme || isOled) {
        val accent = when {
            isEmerald -> WpiosPrimitives.Emerald500
            isMinimal -> Color(0xFF8E9AAF)
            else -> WpiosPrimitives.Blue500
        }
        val heroStart = when {
            isEmerald -> Color(0xFF064E3B)
            isMinimal -> Color(0xFF232732)
            isOled -> Color(0xFF101828)
            else -> Color(0xFF0A4B9E)
        }
        val heroMid = when {
            isEmerald -> Color(0xFF047857)
            isMinimal -> Color(0xFF333949)
            isOled -> Color(0xFF1D2939)
            else -> Color(0xFF254EDB)
        }
        val heroEnd = when {
            isEmerald -> Color(0xFF0D9488)
            isMinimal -> Color(0xFF475569)
            isOled -> Color(0xFF39368F)
            else -> Color(0xFF5E5CE6)
        }
        WpiosSemanticColors(
            canvas = if (isOled) Color(0xFF000000) else WpiosPrimitives.DarkCanvas,
            card = if (isOled) Color(0xFF0F0F12) else WpiosPrimitives.DarkCard,
            cardMuted = WpiosPrimitives.DarkCardElevated,
            cardBorder = WpiosPrimitives.DarkBorder,
            specular = WpiosPrimitives.DarkSpecular,
            accent = accent,
            onAccent = WpiosPrimitives.White,
            accentContainer = when {
                isEmerald -> WpiosPrimitives.Emerald900
                isMinimal -> Color(0xFF272D38)
                else -> WpiosPrimitives.Blue900
            },
            onAccentContainer = when {
                isEmerald -> Color(0xFF6EE7B7)
                isMinimal -> Color(0xFFD0D7E2)
                else -> WpiosPrimitives.Blue400
            },
            secondary = WpiosPrimitives.Indigo500,
            onSecondary = WpiosPrimitives.White,
            secondaryContainer = Color(0xFF23224A),
            onSecondaryContainer = Color(0xFFB3B2FF),
            inkPrimary = WpiosPrimitives.DarkInk,
            inkSecondary = WpiosPrimitives.DarkInkSecondary,
            inkTertiary = WpiosPrimitives.DarkInkTertiary,
            divider = WpiosPrimitives.DarkHairline,
            success = WpiosPrimitives.Green400,
            successContainer = WpiosPrimitives.Green900,
            warning = WpiosPrimitives.Orange500,
            warningContainer = WpiosPrimitives.Amber900,
            danger = WpiosPrimitives.Red400,
            dangerContainer = WpiosPrimitives.Red900,
            heroStart = heroStart,
            heroMid = heroMid,
            heroEnd = heroEnd,
            switchActive = if (isEmerald) WpiosPrimitives.Emerald500 else WpiosPrimitives.Green400,
            switchInactive = Color(0xFF3A3A3C),
        )
    } else {
        val accent = when {
            isEmerald -> WpiosPrimitives.Emerald700
            isMinimal -> Color(0xFF3A4150)
            else -> WpiosPrimitives.Blue600
        }
        val heroStart = when {
            isEmerald -> Color(0xFF047857)
            isMinimal -> Color(0xFF2E3440)
            else -> Color(0xFF0062E3)
        }
        val heroMid = when {
            isEmerald -> Color(0xFF0D9488)
            isMinimal -> Color(0xFF434C5E)
            else -> Color(0xFF3B5BDB)
        }
        val heroEnd = when {
            isEmerald -> Color(0xFF059669)
            isMinimal -> Color(0xFF5E6C84)
            else -> Color(0xFF6741D9)
        }
        WpiosSemanticColors(
            canvas = if (isMinimal) Color(0xFFECEEF2) else WpiosPrimitives.LightCanvas,
            card = WpiosPrimitives.LightCard,
            cardMuted = WpiosPrimitives.LightCardMuted,
            cardBorder = WpiosPrimitives.LightBorder,
            specular = WpiosPrimitives.LightSpecular,
            accent = accent,
            onAccent = WpiosPrimitives.White,
            accentContainer = when {
                isEmerald -> Color(0xFFD1FAE5)
                isMinimal -> Color(0xFFE1E5EC)
                else -> WpiosPrimitives.Blue50
            },
            onAccentContainer = when {
                isEmerald -> Color(0xFF065F46)
                isMinimal -> Color(0xFF2E3440)
                else -> WpiosPrimitives.Blue700
            },
            secondary = WpiosPrimitives.Indigo600,
            onSecondary = WpiosPrimitives.White,
            secondaryContainer = Color(0xFFEEEEFF),
            onSecondaryContainer = WpiosPrimitives.Indigo600,
            inkPrimary = WpiosPrimitives.LightInk,
            inkSecondary = WpiosPrimitives.LightInkSecondary,
            inkTertiary = WpiosPrimitives.LightInkTertiary,
            divider = WpiosPrimitives.LightHairline,
            success = WpiosPrimitives.Green600,
            successContainer = WpiosPrimitives.Green100,
            warning = WpiosPrimitives.Orange600,
            warningContainer = WpiosPrimitives.Amber100,
            danger = WpiosPrimitives.Red600,
            dangerContainer = WpiosPrimitives.Red100,
            heroStart = heroStart,
            heroMid = heroMid,
            heroEnd = heroEnd,
            switchActive = if (isEmerald) WpiosPrimitives.Emerald500 else WpiosPrimitives.Green400,
            switchInactive = Color(0xFFD1D1D6),
        )
    }
}

val WpiosLightSemanticColors = resolveSemanticColors(darkTheme = false, accentTheme = "ios_default")
val WpiosDarkSemanticColors = resolveSemanticColors(darkTheme = true, accentTheme = "ios_default")

/**
 * Layer 3 — Component tokens (geometry and density rules shared across screens).
 */
@Immutable
data class WpiosComponentTokens(
    val screenHorizontalPadding: Dp = WpiosPrimitives.SpaceLg,
    val sectionGap: Dp = WpiosPrimitives.SpaceLg,
    val cardPadding: Dp = WpiosPrimitives.SpaceLg,
    val cardRadius: Dp = WpiosPrimitives.RadiusLg,
    val badgeRadius: Dp = WpiosPrimitives.RadiusPill,
    val badgePaddingHorizontal: Dp = 10.dp,
    val badgePaddingVertical: Dp = WpiosPrimitives.SpaceXs,
    val iconBadgeSize: Dp = 32.dp,
    val iconBadgeRadius: Dp = 9.dp,
    val minTouchTarget: Dp = WpiosPrimitives.MinTouchTarget,
    val iconInlineSize: Dp = 18.dp,
    val bottomBarClearance: Dp = 152.dp,
)
