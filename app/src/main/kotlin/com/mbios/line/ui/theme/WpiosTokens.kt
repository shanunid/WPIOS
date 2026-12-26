package com.mbios.line.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.dp

/**
 * 3-layer design token system:
 * 1. Primitive palette hex constants (ARGB ints kept pure-JVM testable)
 * 2. Semantic WpiosPalette (Dark default + Light)
 * 3. Component rhythm/touch metrics (4/8dp scale, >= 48dp touch targets)
 */
object WpiosPrimitiveColors {
    const val Black = 0xFF000000L
    const val Charcoal900 = 0xFF1C1C1EL
    const val Charcoal800 = 0xFF2C2C2EL
    const val Charcoal700 = 0xFF38383AL
    const val Zinc500 = 0xFF767680L
    const val Zinc600 = 0xFF71717AL
    const val Zinc700 = 0xFF52525BL
    const val NeutralLightBg = 0xFFF2F2F7L
    const val NeutralLightElevated = 0xFFE9E9EEL
    const val NeutralLightDivider = 0xFFC6C6C8L
    const val White = 0xFFFFFFFFL
    const val OffWhite = 0xFFF2F2F7L
    const val MutedLightText = 0xFFB8B8C0L
    const val Ink900 = 0xFF111113L

    const val BlueDark = 0xFF52A6FFL
    const val BlueDarkInk = 0xFF081421L
    const val BlueLight = 0xFF005BB5L

    const val GreenDark = 0xFF4CD97BL
    const val GreenDarkInk = 0xFF072112L
    const val GreenLight = 0xFF0E6F38L

    const val AmberDark = 0xFFFFB84DL
    const val AmberDarkInk = 0xFF241400L
    const val AmberLight = 0xFF8A4B00L

    const val RedDark = 0xFFFF7066L
    const val RedDarkInk = 0xFF260503L
    const val RedLight = 0xFFB3261EL

    const val DarkSurfaceTintBlue = 0xFF12263FL
    const val DarkSurfaceTintAmber = 0xFF2E2210L
    const val DarkSurfaceTintRed = 0xFF331414L
    const val DarkSurfaceTintGreen = 0xFF102A1BL

    const val LightSurfaceTintBlue = 0xFFE6F0FAL
    const val LightSurfaceTintAmber = 0xFFFCF1E1L
    const val LightSurfaceTintRed = 0xFFFBE9E8L
    const val LightSurfaceTintGreen = 0xFFE6F4ECL
}

@Immutable
data class WpiosPaletteSpec(
    val isDark: Boolean,
    val backgroundArgb: Long,
    val surfaceArgb: Long,
    val surfaceElevatedArgb: Long,
    val onSurfaceArgb: Long,
    val onSurfaceMutedArgb: Long,
    val primaryArgb: Long,
    val onPrimaryArgb: Long,
    val positiveArgb: Long,
    val onPositiveArgb: Long,
    val positiveContainerArgb: Long,
    val warningArgb: Long,
    val onWarningArgb: Long,
    val warningContainerArgb: Long,
    val dangerArgb: Long,
    val onDangerArgb: Long,
    val dangerContainerArgb: Long,
    val infoContainerArgb: Long,
    val dividerArgb: Long,
    val borderControlArgb: Long,
)

object WpiosPalettes {
    val Dark = WpiosPaletteSpec(
        isDark = true,
        backgroundArgb = WpiosPrimitiveColors.Black,
        surfaceArgb = WpiosPrimitiveColors.Charcoal900,
        surfaceElevatedArgb = WpiosPrimitiveColors.Charcoal800,
        onSurfaceArgb = WpiosPrimitiveColors.OffWhite,
        onSurfaceMutedArgb = WpiosPrimitiveColors.MutedLightText,
        primaryArgb = WpiosPrimitiveColors.BlueDark,
        onPrimaryArgb = WpiosPrimitiveColors.BlueDarkInk,
        positiveArgb = WpiosPrimitiveColors.GreenDark,
        onPositiveArgb = WpiosPrimitiveColors.GreenDarkInk,
        positiveContainerArgb = WpiosPrimitiveColors.DarkSurfaceTintGreen,
        warningArgb = WpiosPrimitiveColors.AmberDark,
        onWarningArgb = WpiosPrimitiveColors.AmberDarkInk,
        warningContainerArgb = WpiosPrimitiveColors.DarkSurfaceTintAmber,
        dangerArgb = WpiosPrimitiveColors.RedDark,
        onDangerArgb = WpiosPrimitiveColors.RedDarkInk,
        dangerContainerArgb = WpiosPrimitiveColors.DarkSurfaceTintRed,
        infoContainerArgb = WpiosPrimitiveColors.DarkSurfaceTintBlue,
        dividerArgb = WpiosPrimitiveColors.Charcoal700,
        borderControlArgb = WpiosPrimitiveColors.Zinc500,
    )

    val Light = WpiosPaletteSpec(
        isDark = false,
        backgroundArgb = WpiosPrimitiveColors.NeutralLightBg,
        surfaceArgb = WpiosPrimitiveColors.White,
        surfaceElevatedArgb = WpiosPrimitiveColors.NeutralLightElevated,
        onSurfaceArgb = WpiosPrimitiveColors.Ink900,
        onSurfaceMutedArgb = WpiosPrimitiveColors.Zinc700,
        primaryArgb = WpiosPrimitiveColors.BlueLight,
        onPrimaryArgb = WpiosPrimitiveColors.White,
        positiveArgb = WpiosPrimitiveColors.GreenLight,
        onPositiveArgb = WpiosPrimitiveColors.White,
        positiveContainerArgb = WpiosPrimitiveColors.LightSurfaceTintGreen,
        warningArgb = WpiosPrimitiveColors.AmberLight,
        onWarningArgb = WpiosPrimitiveColors.White,
        warningContainerArgb = WpiosPrimitiveColors.LightSurfaceTintAmber,
        dangerArgb = WpiosPrimitiveColors.RedLight,
        onDangerArgb = WpiosPrimitiveColors.White,
        dangerContainerArgb = WpiosPrimitiveColors.LightSurfaceTintRed,
        infoContainerArgb = WpiosPrimitiveColors.LightSurfaceTintBlue,
        dividerArgb = WpiosPrimitiveColors.NeutralLightDivider,
        borderControlArgb = WpiosPrimitiveColors.Zinc600,
    )
}

object WpiosMetrics {
    val Space4 = 4.dp
    val Space8 = 8.dp
    val Space12 = 12.dp
    val Space16 = 16.dp
    val Space20 = 20.dp
    val Space24 = 24.dp
    val GroupRadius = 14.dp
    val PillRadius = 999.dp
    val MinTouchTarget = 48.dp
    val ExpandedBreakpoint = 600.dp
}
