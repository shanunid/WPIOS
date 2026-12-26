package com.mbios.line.hook.ui

import com.mbios.line.contract.SupportedLocale
import kotlin.math.abs

data class ScreenInsetsDp(
    val topStatusBarDp: Int,
    val bottomNavBarDp: Int,
    val bottomImeDp: Int,
    val leftCutoutDp: Int,
    val rightCutoutDp: Int,
)

data class ComputedUiLayout(
    val isExpandedWidth: Boolean,
    val useNavigationRail: Boolean,
    val contentPaddingTopDp: Int,
    val contentPaddingBottomDp: Int,
    val contentPaddingStartDp: Int,
    val contentPaddingEndDp: Int,
    val minNavTargetHeightDp: Int,
    val fullScreenDimOverlayAlpha: Float,
    val allowToastSpam: Boolean,
)

/**
 * Policy for #32 Home & chatroom layout (Android 17 edge-to-edge & sw >= 600dp adaptivity).
 */
object UiLayoutPolicy {
    const val EXPANDED_WIDTH_DP: Int = 600
    const val MIN_TOUCH_TARGET_DP: Int = 48

    fun compute(
        smallestWidthDp: Int,
        insets: ScreenInsetsDp,
        config: UiLayoutConfig,
        isRtl: Boolean,
    ): ComputedUiLayout {
        val expanded = smallestWidthDp >= EXPANDED_WIDTH_DP
        val top = insets.topStatusBarDp.coerceAtLeast(0)
        val bottom = maxOf(insets.bottomNavBarDp, insets.bottomImeDp).coerceAtLeast(0) +
            config.bottomSafeMarginDp.coerceIn(0, 64)
        val left = insets.leftCutoutDp.coerceAtLeast(0)
        val right = insets.rightCutoutDp.coerceAtLeast(0)
        return ComputedUiLayout(
            isExpandedWidth = expanded,
            useNavigationRail = expanded,
            contentPaddingTopDp = top,
            contentPaddingBottomDp = bottom,
            contentPaddingStartDp = if (isRtl) right else left,
            contentPaddingEndDp = if (isRtl) left else right,
            minNavTargetHeightDp = MIN_TOUCH_TARGET_DP,
            // Hard invariant: never install a full-screen dim overlay that blocks touches.
            fullScreenDimOverlayAlpha = 0f,
            allowToastSpam = false,
        )
    }
}

enum class PluralCategory {
    ZERO,
    ONE,
    TWO,
    FEW,
    MANY,
    OTHER,
}

/**
 * Helper for #39 Multilingual support (id/in, en, es, hi, ar RTL).
 */
object LocaleHelper {
    // Unicode Left-to-Right Isolate (LRI) and Pop Directional Isolate (PDI).
    private const val LRI: Char = '\u2066'
    private const val PDI: Char = '\u2069'

    /**
     * Maps BCP-47 locale tags to Android resource qualifiers.
     * Note: Indonesian uses legacy qualifier `values-in` on Android API 30-37 (matches WA 2.27.1.71).
     */
    fun androidResourceQualifier(locale: SupportedLocale): String = when (locale) {
        SupportedLocale.INDONESIAN -> "in"
        SupportedLocale.ENGLISH -> "en"
        SupportedLocale.SPANISH -> "es"
        SupportedLocale.HINDI -> "hi"
        SupportedLocale.ARABIC -> "ar"
    }

    fun fromTag(tag: String?): SupportedLocale {
        val primary = tag?.trim()
            ?.lowercase(java.util.Locale.ROOT)
            ?.substringBefore('-')
            ?.substringBefore('_')
            .orEmpty()
        return when (primary) {
            "id", "in" -> SupportedLocale.INDONESIAN
            "es" -> SupportedLocale.SPANISH
            "hi" -> SupportedLocale.HINDI
            "ar" -> SupportedLocale.ARABIC
            else -> SupportedLocale.ENGLISH
        }
    }

    fun isRtl(locale: SupportedLocale): Boolean = locale.isRtl

    /**
     * Wraps phone numbers, timestamps, and version strings in LRI/PDI marks when rendered
     * inside RTL locales so digits/plus signs never reorder backwards.
     */
    fun isolateLtr(value: String, locale: SupportedLocale): String {
        if (!locale.isRtl || value.isEmpty()) return value
        return "$LRI$value$PDI"
    }

    /**
     * CLDR plural category selection with complete 6-form Arabic coverage.
     */
    fun pluralCategory(locale: SupportedLocale, count: Int): PluralCategory {
        val n = if (count == Int.MIN_VALUE) 0L else abs(count.toLong())
        return when (locale) {
            SupportedLocale.ARABIC -> {
                val mod100 = (n % 100L).toInt()
                when {
                    n == 0L -> PluralCategory.ZERO
                    n == 1L -> PluralCategory.ONE
                    n == 2L -> PluralCategory.TWO
                    mod100 in 3..10 -> PluralCategory.FEW
                    mod100 in 11..99 -> PluralCategory.MANY
                    else -> PluralCategory.OTHER
                }
            }
            SupportedLocale.INDONESIAN -> PluralCategory.OTHER
            SupportedLocale.HINDI -> if (n == 0L || n == 1L) PluralCategory.ONE else PluralCategory.OTHER
            SupportedLocale.ENGLISH, SupportedLocale.SPANISH ->
                if (n == 1L) PluralCategory.ONE else PluralCategory.OTHER
        }
    }

    /** Validates exact key parity across all 5 locale key maps (used by tests & audits). */
    fun findMissingKeys(
        baselineKeys: Set<String>,
        localeMaps: Map<SupportedLocale, Set<String>>,
    ): Map<SupportedLocale, Set<String>> {
        val missing = linkedMapOf<SupportedLocale, Set<String>>()
        for (locale in SupportedLocale.entries) {
            val present = localeMaps[locale].orEmpty()
            val diff = baselineKeys - present
            if (diff.isNotEmpty()) {
                missing[locale] = diff
            }
        }
        return missing
    }
}
