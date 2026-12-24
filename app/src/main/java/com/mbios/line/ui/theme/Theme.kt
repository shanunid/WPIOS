package com.mbios.line.ui.theme

import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = WpiosBlueLight,
    onPrimary = WpiosOnBlueLight,
    primaryContainer = WpiosBlueContainerLight,
    onPrimaryContainer = WpiosOnBlueContainerLight,
    secondary = WpiosTealLight,
    onSecondary = WpiosOnTealLight,
    secondaryContainer = WpiosTealContainerLight,
    onSecondaryContainer = WpiosOnTealContainerLight,
    background = WpiosBgLight,
    onBackground = WpiosOnSurfaceLight,
    surface = WpiosSurfaceLight,
    onSurface = WpiosOnSurfaceLight,
    surfaceVariant = WpiosSurfaceVariantLight,
    onSurfaceVariant = WpiosOnSurfaceVariantLight,
    outline = WpiosOutlineLight,
    error = StatusErrorLight,
)

private val DarkColors = darkColorScheme(
    primary = WpiosBlueDark,
    onPrimary = WpiosOnBlueDark,
    primaryContainer = WpiosBlueContainerDark,
    onPrimaryContainer = WpiosOnBlueContainerDark,
    secondary = WpiosTealDark,
    onSecondary = WpiosOnTealDark,
    secondaryContainer = WpiosTealContainerDark,
    onSecondaryContainer = WpiosOnTealContainerDark,
    background = WpiosBgDark,
    onBackground = WpiosOnSurfaceDark,
    surface = WpiosSurfaceDark,
    onSurface = WpiosOnSurfaceDark,
    surfaceVariant = WpiosSurfaceVariantDark,
    onSurfaceVariant = WpiosOnSurfaceVariantDark,
    outline = WpiosOutlineDark,
    error = StatusErrorDark,
)

val LocalMotionEnabled = staticCompositionLocalOf { true }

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

    CompositionLocalProvider(LocalMotionEnabled provides motionEnabled) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkColors else LightColors,
            typography = WpiosTypography,
            content = content,
        )
    }
}
