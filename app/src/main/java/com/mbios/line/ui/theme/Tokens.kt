package com.mbios.line.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Layer 1 — Primitive tokens (raw immutable values, never referenced directly by screens).
 */
object WpiosPrimitives {
    // Azure (iOS-inspired accent ramp)
    val Blue50 = Color(0xFFEAF4FC)
    val Blue100 = Color(0xFFD5E9FA)
    val Blue300 = Color(0xFF8CC8F8)
    val Blue600 = Color(0xFF0A5C99)
    val Blue800 = Color(0xFF0F4A75)
    val Blue950 = Color(0xFF042D4A)

    // Teal secondary ramp
    val Teal100 = Color(0xFFCDECEF)
    val Teal300 = Color(0xFF7CD4DA)
    val Teal600 = Color(0xFF0B6E73)
    val Teal800 = Color(0xFF0A5054)
    val Teal950 = Color(0xFF033639)

    // Slate neutral ramp
    val Neutral0 = Color(0xFFFFFFFF)
    val Neutral50 = Color(0xFFF4F6F9)
    val Neutral100 = Color(0xFFE7EDF4)
    val Neutral200 = Color(0xFFBCC8D6)
    val Neutral400 = Color(0xFF7C8EA3)
    val Neutral600 = Color(0xFF425163)
    val Neutral700 = Color(0xFF3A495C)
    val Neutral800 = Color(0xFF212B38)
    val Neutral900 = Color(0xFF161D26)
    val Neutral950 = Color(0xFF0E1319)
    val NeutralInkLight = Color(0xFF141B23)
    val NeutralInkDark = Color(0xFFEAF0F6)
    val NeutralMutedDark = Color(0xFFB1C0D1)

    // Semantic feedback ramps
    val Green700 = Color(0xFF156E39)
    val Green100 = Color(0xFFD9F3E2)
    val Green300 = Color(0xFF7EE2A0)
    val Green900 = Color(0xFF0E3E22)

    val Amber700 = Color(0xFF8A5000)
    val Amber100 = Color(0xFFFFECCC)
    val Amber300 = Color(0xFFFFC870)
    val Amber900 = Color(0xFF472C00)

    val Red700 = Color(0xFFB3261E)
    val Red100 = Color(0xFFFBE4E2)
    val Red300 = Color(0xFFFFB4AB)
    val Red900 = Color(0xFF5C1510)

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
    val RadiusLg: Dp = 16.dp
    val RadiusXl: Dp = 24.dp

    // Border & size primitives
    val StrokeHairline: Dp = 1.dp
    val MinTouchTarget: Dp = 48.dp
}

/**
 * Layer 2 — Semantic tokens (theme-aware purpose aliases for Light & Dark modes).
 */
@Immutable
data class WpiosSemanticColors(
    val canvas: Color,
    val card: Color,
    val cardMuted: Color,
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
    val divider: Color,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
)

val WpiosLightSemanticColors = WpiosSemanticColors(
    canvas = WpiosPrimitives.Neutral50,
    card = WpiosPrimitives.Neutral0,
    cardMuted = WpiosPrimitives.Neutral100,
    accent = WpiosPrimitives.Blue600,
    onAccent = WpiosPrimitives.Neutral0,
    accentContainer = WpiosPrimitives.Blue100,
    onAccentContainer = Color(0xFF052E4D),
    secondary = WpiosPrimitives.Teal600,
    onSecondary = WpiosPrimitives.Neutral0,
    secondaryContainer = WpiosPrimitives.Teal100,
    onSecondaryContainer = Color(0xFF043033),
    inkPrimary = WpiosPrimitives.NeutralInkLight,
    inkSecondary = WpiosPrimitives.Neutral600,
    divider = WpiosPrimitives.Neutral200,
    success = WpiosPrimitives.Green700,
    successContainer = WpiosPrimitives.Green100,
    warning = WpiosPrimitives.Amber700,
    warningContainer = WpiosPrimitives.Amber100,
    danger = WpiosPrimitives.Red700,
    dangerContainer = WpiosPrimitives.Red100,
)

val WpiosDarkSemanticColors = WpiosSemanticColors(
    canvas = WpiosPrimitives.Neutral950,
    card = WpiosPrimitives.Neutral900,
    cardMuted = WpiosPrimitives.Neutral800,
    accent = WpiosPrimitives.Blue300,
    onAccent = WpiosPrimitives.Blue950,
    accentContainer = WpiosPrimitives.Blue800,
    onAccentContainer = Color(0xFFE0F1FF),
    secondary = WpiosPrimitives.Teal300,
    onSecondary = WpiosPrimitives.Teal950,
    secondaryContainer = WpiosPrimitives.Teal800,
    onSecondaryContainer = Color(0xFFD5F6F8),
    inkPrimary = WpiosPrimitives.NeutralInkDark,
    inkSecondary = WpiosPrimitives.NeutralMutedDark,
    divider = WpiosPrimitives.Neutral700,
    success = WpiosPrimitives.Green300,
    successContainer = WpiosPrimitives.Green900,
    warning = WpiosPrimitives.Amber300,
    warningContainer = WpiosPrimitives.Amber900,
    danger = WpiosPrimitives.Red300,
    dangerContainer = WpiosPrimitives.Red900,
)

/**
 * Layer 3 — Component tokens (geometry and density rules shared across screens).
 */
@Immutable
data class WpiosComponentTokens(
    val screenHorizontalPadding: Dp = WpiosPrimitives.SpaceLg,
    val sectionGap: Dp = WpiosPrimitives.SpaceMd,
    val cardPadding: Dp = WpiosPrimitives.SpaceLg,
    val cardRadius: Dp = WpiosPrimitives.RadiusLg,
    val badgeRadius: Dp = WpiosPrimitives.RadiusSm,
    val badgePaddingHorizontal: Dp = WpiosPrimitives.SpaceSm,
    val badgePaddingVertical: Dp = WpiosPrimitives.SpaceXs,
    val minTouchTarget: Dp = WpiosPrimitives.MinTouchTarget,
    val iconInlineSize: Dp = 18.dp,
)
