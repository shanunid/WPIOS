package com.mbios.line.themecatalog

import com.mbios.line.contract.ThemeManifest
import com.mbios.line.contract.WpiosConfig

/**
 * Clean bundled offline iOS-inspired declarative themes.
 * Zero proprietary MBWhatsApp assets and zero remote catalog URLs.
 */
object BundledThemes {
    val IOS_DARK_DEFAULT: ThemeManifest = ThemeManifest(
        schemaVersion = 1,
        id = WpiosConfig.DEFAULT_THEME_ID,
        displayName = "iOS Dark Default",
        versionCode = 1,
        tokens = mapOf(
            "background" to "#FF000000",
            "surface" to "#FF1C1C1E",
            "surface_elevated" to "#FF2C2C2E",
            "on_surface" to "#FFF2F2F7",
            "on_surface_muted" to "#FFAEAEB2",
            "accent" to "#FF0A84FF",
            "bubble_outgoing" to "#FF0A4D3C",
            "bubble_outgoing_text" to "#FFF5FBF9",
            "bubble_incoming" to "#FF262629",
            "bubble_incoming_text" to "#FFF2F2F7",
            "edited_badge_bg" to "#FF3A3A3C",
            "edited_badge_text" to "#FFE5E5EA",
            "divider" to "#FF38383A",
            "nav_bar_bg" to "#FF121214",
            "nav_bar_active" to "#FF0A84FF",
            "nav_bar_inactive" to "#FF98989D",
        ),
        assets = emptyList(),
        remoteCatalogUrl = null,
    )

    val IOS_LIGHT_DEFAULT: ThemeManifest = ThemeManifest(
        schemaVersion = 1,
        id = "ios-light-default",
        displayName = "iOS Light Default",
        versionCode = 1,
        tokens = mapOf(
            "background" to "#FFF2F2F7",
            "surface" to "#FFFFFFFF",
            "surface_elevated" to "#FFFFFFFF",
            "on_surface" to "#FF111113",
            "on_surface_muted" to "#FF545458",
            "accent" to "#FF0066CC",
            "bubble_outgoing" to "#FFD9FDD3",
            "bubble_outgoing_text" to "#FF111B21",
            "bubble_incoming" to "#FFFFFFFF",
            "bubble_incoming_text" to "#FF111B21",
            "edited_badge_bg" to "#FFE5E5EA",
            "edited_badge_text" to "#FF1C1C1E",
            "divider" to "#FFC6C6C8",
            "nav_bar_bg" to "#FFF9F9FB",
            "nav_bar_active" to "#FF0066CC",
            "nav_bar_inactive" to "#FF636366",
        ),
        assets = emptyList(),
        remoteCatalogUrl = null,
    )

    val IOS_MIDNIGHT_SLATE: ThemeManifest = ThemeManifest(
        schemaVersion = 1,
        id = "ios-midnight-slate",
        displayName = "iOS Midnight Slate",
        versionCode = 1,
        tokens = mapOf(
            "background" to "#FF0B1120",
            "surface" to "#FF162032",
            "surface_elevated" to "#FF202E47",
            "on_surface" to "#FFF1F5F9",
            "on_surface_muted" to "#FFB4C2D6",
            "accent" to "#FF5BA8FF",
            "bubble_outgoing" to "#FF124E57",
            "bubble_outgoing_text" to "#FFF2FBFC",
            "bubble_incoming" to "#FF1E293B",
            "bubble_incoming_text" to "#FFF1F5F9",
            "edited_badge_bg" to "#FF334155",
            "edited_badge_text" to "#FFE2E8F0",
            "divider" to "#FF334155",
            "nav_bar_bg" to "#FF0E1626",
            "nav_bar_active" to "#FF5BA8FF",
            "nav_bar_inactive" to "#FF9FB0C7",
        ),
        assets = emptyList(),
        remoteCatalogUrl = null,
    )

    val ALL: List<ThemeManifest> = listOf(
        IOS_DARK_DEFAULT,
        IOS_LIGHT_DEFAULT,
        IOS_MIDNIGHT_SLATE,
    )

    fun byId(themeId: String): ThemeManifest? = ALL.firstOrNull { it.id == themeId }
}
