package com.mbios.line

import com.mbios.line.ui.theme.WpiosPaletteSpec
import com.mbios.line.ui.theme.WpiosPalettes
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class ColorContrastTest {
    @Test
    fun darkPaletteMeetsWcagContrastFloors() {
        assertPaletteContrast(WpiosPalettes.Dark, "Dark")
    }

    @Test
    fun lightPaletteMeetsWcagContrastFloors() {
        assertPaletteContrast(WpiosPalettes.Light, "Light")
    }

    private fun assertPaletteContrast(p: WpiosPaletteSpec, name: String) {
        val textPairs = listOf(
            "onSurface/background" to (p.onSurfaceArgb to p.backgroundArgb),
            "onSurface/surface" to (p.onSurfaceArgb to p.surfaceArgb),
            "onSurface/surfaceElevated" to (p.onSurfaceArgb to p.surfaceElevatedArgb),
            "onSurfaceMuted/surface" to (p.onSurfaceMutedArgb to p.surfaceArgb),
            "onSurfaceMuted/surfaceElevated" to (p.onSurfaceMutedArgb to p.surfaceElevatedArgb),
            "onSurfaceMuted/background" to (p.onSurfaceMutedArgb to p.backgroundArgb),
            "primary/surface" to (p.primaryArgb to p.surfaceArgb),
            "onPrimary/primary" to (p.onPrimaryArgb to p.primaryArgb),
            "positive/surface" to (p.positiveArgb to p.surfaceArgb),
            "positive/positiveContainer" to (p.positiveArgb to p.positiveContainerArgb),
            "onPositive/positive" to (p.onPositiveArgb to p.positiveArgb),
            "warning/surface" to (p.warningArgb to p.surfaceArgb),
            "warning/warningContainer" to (p.warningArgb to p.warningContainerArgb),
            "onWarning/warning" to (p.onWarningArgb to p.warningArgb),
            "danger/surface" to (p.dangerArgb to p.surfaceArgb),
            "danger/dangerContainer" to (p.dangerArgb to p.dangerContainerArgb),
            "onDanger/danger" to (p.onDangerArgb to p.dangerArgb),
            "onSurface/infoContainer" to (p.onSurfaceArgb to p.infoContainerArgb),
            "onSurface/warningContainer" to (p.onSurfaceArgb to p.warningContainerArgb),
            "onSurface/dangerContainer" to (p.onSurfaceArgb to p.dangerContainerArgb),
            "onSurface/positiveContainer" to (p.onSurfaceArgb to p.positiveContainerArgb),
        )
        for ((label, pair) in textPairs) {
            val ratio = contrastRatio(pair.first, pair.second)
            assertTrue("$name $label contrast $ratio < 4.5", ratio >= 4.5)
        }
        val borderRatio = contrastRatio(p.borderControlArgb, p.surfaceArgb)
        assertTrue("$name borderControl/surface contrast $borderRatio < 3.0", borderRatio >= 3.0)
    }

    private fun contrastRatio(argb1: Long, argb2: Long): Double {
        val l1 = relativeLuminance(argb1)
        val l2 = relativeLuminance(argb2)
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(argb: Long): Double {
        val r = channel(((argb shr 16) and 0xFFL).toInt())
        val g = channel(((argb shr 8) and 0xFFL).toInt())
        val b = channel((argb and 0xFFL).toInt())
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun channel(value: Int): Double {
        val s = value / 255.0
        return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }
}
