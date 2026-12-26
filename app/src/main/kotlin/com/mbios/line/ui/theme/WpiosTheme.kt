package com.mbios.line.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.mbios.line.contract.ThemeMode

@Immutable
data class WpiosSemanticColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val onSurface: Color,
    val onSurfaceMuted: Color,
    val primary: Color,
    val onPrimary: Color,
    val positive: Color,
    val onPositive: Color,
    val positiveContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val danger: Color,
    val onDanger: Color,
    val dangerContainer: Color,
    val infoContainer: Color,
    val divider: Color,
    val borderControl: Color,
)

private fun WpiosPaletteSpec.toSemantic(): WpiosSemanticColors = WpiosSemanticColors(
    isDark = isDark,
    background = Color(backgroundArgb),
    surface = Color(surfaceArgb),
    surfaceElevated = Color(surfaceElevatedArgb),
    onSurface = Color(onSurfaceArgb),
    onSurfaceMuted = Color(onSurfaceMutedArgb),
    primary = Color(primaryArgb),
    onPrimary = Color(onPrimaryArgb),
    positive = Color(positiveArgb),
    onPositive = Color(onPositiveArgb),
    positiveContainer = Color(positiveContainerArgb),
    warning = Color(warningArgb),
    onWarning = Color(onWarningArgb),
    warningContainer = Color(warningContainerArgb),
    danger = Color(dangerArgb),
    onDanger = Color(onDangerArgb),
    dangerContainer = Color(dangerContainerArgb),
    infoContainer = Color(infoContainerArgb),
    divider = Color(dividerArgb),
    borderControl = Color(borderControlArgb),
)

val LocalWpiosColors = staticCompositionLocalOf { WpiosPalettes.Dark.toSemantic() }
val LocalReduceMotion = staticCompositionLocalOf { false }

private val WpiosTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Medium,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodySmall = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
)

@Composable
fun WpiosTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val semantic = (if (useDark) WpiosPalettes.Dark else WpiosPalettes.Light).toSemantic()
    val materialScheme = if (useDark) {
        darkColorScheme(
            primary = semantic.primary,
            onPrimary = semantic.onPrimary,
            secondaryContainer = semantic.infoContainer,
            onSecondaryContainer = semantic.primary,
            background = semantic.background,
            onBackground = semantic.onSurface,
            surface = semantic.surface,
            onSurface = semantic.onSurface,
            surfaceVariant = semantic.surfaceElevated,
            onSurfaceVariant = semantic.onSurfaceMuted,
            outline = semantic.borderControl,
            outlineVariant = semantic.divider,
            error = semantic.danger,
            onError = semantic.onDanger,
            errorContainer = semantic.dangerContainer,
            primaryContainer = semantic.infoContainer,
        )
    } else {
        lightColorScheme(
            primary = semantic.primary,
            onPrimary = semantic.onPrimary,
            secondaryContainer = semantic.infoContainer,
            onSecondaryContainer = semantic.primary,
            background = semantic.background,
            onBackground = semantic.onSurface,
            surface = semantic.surface,
            onSurface = semantic.onSurface,
            surfaceVariant = semantic.surfaceElevated,
            onSurfaceVariant = semantic.onSurfaceMuted,
            outline = semantic.borderControl,
            outlineVariant = semantic.divider,
            error = semantic.danger,
            onError = semantic.onDanger,
            errorContainer = semantic.dangerContainer,
            primaryContainer = semantic.infoContainer,
        )
    }

    CompositionLocalProvider(
        LocalWpiosColors provides semantic,
        LocalReduceMotion provides reduceMotion,
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = WpiosTypography,
            content = content,
        )
    }
}
