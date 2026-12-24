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
    accentTheme: String = "ios_default",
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

    val semanticColors = remember(darkTheme, accentTheme) {
        resolveSemanticColors(darkTheme = darkTheme, accentTheme = accentTheme)
    }
    val effectiveDark = darkTheme || accentTheme == "ios_oled_black"
    val materialScheme = remember(semanticColors, effectiveDark) {
        if (effectiveDark) {
            darkColorScheme(
                primary = semanticColors.accent,
                onPrimary = semanticColors.onAccent,
                primaryContainer = semanticColors.accentContainer,
                onPrimaryContainer = semanticColors.onAccentContainer,
                secondary = semanticColors.secondary,
                onSecondary = semanticColors.onSecondary,
                secondaryContainer = semanticColors.secondaryContainer,
                onSecondaryContainer = semanticColors.onSecondaryContainer,
                background = semanticColors.canvas,
                onBackground = semanticColors.inkPrimary,
                surface = semanticColors.card,
                onSurface = semanticColors.inkPrimary,
                surfaceVariant = semanticColors.cardMuted,
                onSurfaceVariant = semanticColors.inkSecondary,
                outline = semanticColors.divider,
                error = semanticColors.danger,
            )
        } else {
            lightColorScheme(
                primary = semanticColors.accent,
                onPrimary = semanticColors.onAccent,
                primaryContainer = semanticColors.accentContainer,
                onPrimaryContainer = semanticColors.onAccentContainer,
                secondary = semanticColors.secondary,
                onSecondary = semanticColors.onSecondary,
                secondaryContainer = semanticColors.secondaryContainer,
                onSecondaryContainer = semanticColors.onSecondaryContainer,
                background = semanticColors.canvas,
                onBackground = semanticColors.inkPrimary,
                surface = semanticColors.card,
                onSurface = semanticColors.inkPrimary,
                surfaceVariant = semanticColors.cardMuted,
                onSurfaceVariant = semanticColors.inkSecondary,
                outline = semanticColors.divider,
                error = semanticColors.danger,
            )
        }
    }
    val componentTokens = remember { WpiosComponentTokens() }

    CompositionLocalProvider(
        LocalMotionEnabled provides motionEnabled,
        LocalSemanticColors provides semanticColors,
        LocalComponentTokens provides componentTokens,
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = WpiosTypography,
            shapes = WpiosShapes,
            content = content,
        )
    }
}
