package com.mbios.line.ui.theme

import android.provider.Settings
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = WpiosLightSemanticColors.accent,
    onPrimary = WpiosLightSemanticColors.onAccent,
    primaryContainer = WpiosLightSemanticColors.accentContainer,
    onPrimaryContainer = WpiosLightSemanticColors.onAccentContainer,
    secondary = WpiosLightSemanticColors.secondary,
    onSecondary = WpiosLightSemanticColors.onSecondary,
    secondaryContainer = WpiosLightSemanticColors.secondaryContainer,
    onSecondaryContainer = WpiosLightSemanticColors.onSecondaryContainer,
    background = WpiosLightSemanticColors.canvas,
    onBackground = WpiosLightSemanticColors.inkPrimary,
    surface = WpiosLightSemanticColors.card,
    onSurface = WpiosLightSemanticColors.inkPrimary,
    surfaceVariant = WpiosLightSemanticColors.cardMuted,
    onSurfaceVariant = WpiosLightSemanticColors.inkSecondary,
    outline = WpiosLightSemanticColors.divider,
    error = WpiosLightSemanticColors.danger,
)

private val DarkColors = darkColorScheme(
    primary = WpiosDarkSemanticColors.accent,
    onPrimary = WpiosDarkSemanticColors.onAccent,
    primaryContainer = WpiosDarkSemanticColors.accentContainer,
    onPrimaryContainer = WpiosDarkSemanticColors.onAccentContainer,
    secondary = WpiosDarkSemanticColors.secondary,
    onSecondary = WpiosDarkSemanticColors.onSecondary,
    secondaryContainer = WpiosDarkSemanticColors.secondaryContainer,
    onSecondaryContainer = WpiosDarkSemanticColors.onSecondaryContainer,
    background = WpiosDarkSemanticColors.canvas,
    onBackground = WpiosDarkSemanticColors.inkPrimary,
    surface = WpiosDarkSemanticColors.card,
    onSurface = WpiosDarkSemanticColors.inkPrimary,
    surfaceVariant = WpiosDarkSemanticColors.cardMuted,
    onSurfaceVariant = WpiosDarkSemanticColors.inkSecondary,
    outline = WpiosDarkSemanticColors.divider,
    error = WpiosDarkSemanticColors.danger,
)

private val WpiosShapes = Shapes(
    small = RoundedCornerShape(WpiosPrimitives.RadiusSm),
    medium = RoundedCornerShape(WpiosPrimitives.RadiusMd),
    large = RoundedCornerShape(WpiosPrimitives.RadiusLg),
    extraLarge = RoundedCornerShape(WpiosPrimitives.RadiusXl),
)

val LocalMotionEnabled = staticCompositionLocalOf { true }
val LocalSemanticColors = staticCompositionLocalOf { WpiosLightSemanticColors }
val LocalComponentTokens = staticCompositionLocalOf { WpiosComponentTokens() }

object WpiosTokens {
    val colors: WpiosSemanticColors
        @Composable @ReadOnlyComposable get() = LocalSemanticColors.current

    val components: WpiosComponentTokens
        @Composable @ReadOnlyComposable get() = LocalComponentTokens.current
}

@Composable
fun WpiosTheme(
    darkTheme: Boolean,
    reduceMotion: Boolean,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val motionEnabled = remember(reduceMotion) {
        val scale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
        !reduceMotion && scale > 0f
    }

    val semanticColors = if (darkTheme) WpiosDarkSemanticColors else WpiosLightSemanticColors
    val componentTokens = remember { WpiosComponentTokens() }

    CompositionLocalProvider(
        LocalMotionEnabled provides motionEnabled,
        LocalSemanticColors provides semanticColors,
        LocalComponentTokens provides componentTokens,
    ) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = WpiosTypography,
            shapes = WpiosShapes,
            content = content,
        )
    }
}
