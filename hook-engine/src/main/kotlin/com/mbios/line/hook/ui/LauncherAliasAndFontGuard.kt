package com.mbios.line.hook.ui

import com.mbios.line.contract.SupportedLocale

data class AliasTogglePlan(
    val allowed: Boolean,
    val enableAliases: List<String>,
    val disableAliases: List<String>,
    val reason: String,
)

/**
 * Guard for #31 controller launcher activity-alias switching.
 * Hard invariant: ALWAYS keep at least 1 valid launcher alias enabled so the app never disappears
 * from the Android launcher.
 */
object LauncherAliasGuard {
    const val DEFAULT_ALIAS: String = "com.mbios.line.LauncherDefault"
    val KNOWN_ALIASES: Set<String> = setOf(
        DEFAULT_ALIAS,
        "com.mbios.line.LauncherDark",
        "com.mbios.line.LauncherMinimal",
        "com.mbios.line.LauncherClassic",
    )

    fun planSwitch(
        targetAlias: String,
        currentlyEnabledAliases: Set<String>,
        knownAliases: Set<String> = KNOWN_ALIASES,
    ): AliasTogglePlan {
        if (targetAlias !in knownAliases) {
            return AliasTogglePlan(
                allowed = false,
                enableAliases = emptyList(),
                disableAliases = emptyList(),
                reason = "Unknown launcher alias",
            )
        }
        val toDisable = currentlyEnabledAliases.filter { it != targetAlias && it in knownAliases }.sorted()
        val toEnable = if (targetAlias in currentlyEnabledAliases) emptyList() else listOf(targetAlias)
        // Post-condition check: strictly >= 1 known alias remains enabled.
        val resultingEnabled = (currentlyEnabledAliases - toDisable.toSet() + toEnable.toSet())
            .intersect(knownAliases)
        if (resultingEnabled.isEmpty()) {
            return AliasTogglePlan(
                allowed = false,
                enableAliases = emptyList(),
                disableAliases = emptyList(),
                reason = "Invariant violation: at least one launcher alias must remain enabled",
            )
        }
        return AliasTogglePlan(
            allowed = true,
            enableAliases = toEnable,
            disableAliases = toDisable,
            reason = "Switch validated (enabled aliases remaining: ${resultingEnabled.size})",
        )
    }

    /** Repairs a broken empty-alias state by re-enabling [DEFAULT_ALIAS] (or first known alias). */
    fun ensureAtLeastOneEnabled(
        currentlyEnabledAliases: Set<String>,
        knownAliases: Set<String> = KNOWN_ALIASES,
    ): AliasTogglePlan {
        val activeKnown = currentlyEnabledAliases.intersect(knownAliases)
        if (activeKnown.isNotEmpty()) {
            return AliasTogglePlan(true, emptyList(), emptyList(), "Launcher alias state healthy")
        }
        val fallbackAlias = if (DEFAULT_ALIAS in knownAliases) {
            DEFAULT_ALIAS
        } else {
            knownAliases.sorted().firstOrNull()
        } ?: return AliasTogglePlan(
            allowed = false,
            enableAliases = emptyList(),
            disableAliases = emptyList(),
            reason = "No known launcher aliases available to recover",
        )
        return AliasTogglePlan(
            allowed = true,
            enableAliases = listOf(fallbackAlias),
            disableAliases = emptyList(),
            reason = "Recovered missing launcher alias by enabling $fallbackAlias",
        )
    }
}

fun interface GlyphCoverageProbe {
    fun hasGlyph(codePoint: Int): Boolean
}

data class FontFallbackDecision(
    val effectiveFontId: String,
    val usedSystemFallback: Boolean,
    val missingSampleCodePoints: List<Int>,
)

/**
 * Verifies custom font script coverage across all 5 supported locales (especially Devanagari
 * for Hindi and Arabic shaping/presentation ranges) so text never renders as tofu boxes.
 */
object FontGlyphGuard {
    const val SYSTEM_FONT_ID: String = "system"

    private val SAMPLE_CODE_POINTS: Map<SupportedLocale, List<Int>> = mapOf(
        SupportedLocale.ENGLISH to listOf('A'.code, 'z'.code, '0'.code),
        SupportedLocale.INDONESIAN to listOf('A'.code, 'z'.code, '0'.code),
        SupportedLocale.SPANISH to listOf('A'.code, 0x00F1 /* ñ */, 0x00E1 /* á */, 0x00BF /* ¿ */),
        SupportedLocale.HINDI to listOf(0x0905 /* अ */, 0x0915 /* क */, 0x0928 /* न */, 0x093E /* ा */),
        SupportedLocale.ARABIC to listOf(0x0627 /* ا */, 0x0628 /* ب */, 0x0645 /* م */, 0x0660 /* ٠ */),
    )

    fun evaluate(
        requestedFontId: String,
        locale: SupportedLocale,
        probe: GlyphCoverageProbe,
    ): FontFallbackDecision {
        if (requestedFontId.isBlank() || requestedFontId == SYSTEM_FONT_ID) {
            return FontFallbackDecision(SYSTEM_FONT_ID, usedSystemFallback = false, missingSampleCodePoints = emptyList())
        }
        val samples = SAMPLE_CODE_POINTS[locale].orEmpty()
        val missing = samples.filterNot { probe.hasGlyph(it) }
        return if (missing.isNotEmpty()) {
            FontFallbackDecision(
                effectiveFontId = SYSTEM_FONT_ID,
                usedSystemFallback = true,
                missingSampleCodePoints = missing,
            )
        } else {
            FontFallbackDecision(
                effectiveFontId = requestedFontId,
                usedSystemFallback = false,
                missingSampleCodePoints = emptyList(),
            )
        }
    }
}
