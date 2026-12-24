package com.mbios.line.data.schema

import androidx.annotation.StringRes
import com.mbios.line.R

data class QuickPreset(
    val id: String,
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int,
    val badge: String,
    val apply: (ConfigSchema) -> ConfigSchema,
)

/**
 * Curated one-tap configuration profiles making WPIOS feel immediately useful out of the box.
 */
object PresetCatalog {
    val ALL: List<QuickPreset> = listOf(
        QuickPreset(
            id = "ghost_privacy",
            titleRes = R.string.preset_ghost_title,
            subtitleRes = R.string.preset_ghost_sub,
            badge = "PRIV",
            apply = { base ->
                val norm = base.normalized()
                norm.copy(
                    masterEnabled = true,
                    privacy = norm.privacy!!.copy(
                        hideOnline = true,
                        lastSeenFreezeEnabled = true,
                        hideBlueTickContacts = true,
                        hideBlueTickGroups = true,
                        hideBlueTickBroadcasts = true,
                        showBlueTickAfterReply = true,
                        hideTypingTrigger = true,
                        hideViewStatus = true,
                        antiDeleteMessages = true,
                        antiDeleteStatus = true,
                        disableForwardTag = true,
                    ),
                )
            },
        ),
        QuickPreset(
            id = "ios_classic",
            titleRes = R.string.preset_ios_title,
            subtitleRes = R.string.preset_ios_sub,
            badge = "iOS",
            apply = { base ->
                val norm = base.normalized()
                norm.copy(
                    masterEnabled = true,
                    interfaceConfig = norm.interfaceConfig!!.copy(
                        iosThemeEnabled = true,
                        iosThemePreset = "ios_18_clean",
                        activeThemeName = "ios_default",
                        fontCustomizationEnabled = true,
                        fontFamily = "sf_rounded",
                        bubbleCustomizationEnabled = true,
                        bubbleStyle = "ios_classic",
                        headerCustomizationEnabled = true,
                        headerStyle = "ios_large_title",
                        conversationPreviewEnabled = true,
                        editedMessageStylingEnabled = true,
                        editedMessageStyleVariant = "pill",
                    ),
                )
            },
        ),
        QuickPreset(
            id = "oled_stealth",
            titleRes = R.string.preset_oled_title,
            subtitleRes = R.string.preset_oled_sub,
            badge = "OLED",
            apply = { base ->
                val norm = base.normalized()
                norm.copy(
                    masterEnabled = true,
                    interfaceConfig = norm.interfaceConfig!!.copy(
                        iosThemeEnabled = true,
                        darkThemeEnabled = true,
                        activeThemeName = "ios_oled_black",
                        bubbleCustomizationEnabled = true,
                        bubbleStyle = "pill_soft",
                        statusViewBlurEnabled = true,
                        statusViewBlurIntensity = 48,
                        editedMessageStylingEnabled = true,
                        editedMessageStyleVariant = "italic_badge",
                    ),
                    privacy = norm.privacy!!.copy(
                        hideViewStatus = true,
                        hideBlueTickContacts = true,
                    ),
                )
            },
        ),
        QuickPreset(
            id = "media_pro",
            titleRes = R.string.preset_media_title,
            subtitleRes = R.string.preset_media_sub,
            badge = "HD",
            apply = { base ->
                val norm = base.normalized()
                norm.copy(
                    masterEnabled = true,
                    messaging = norm.messaging!!.copy(
                        advancedMediaSendEnabled = true,
                        mediaHighResLossless = true,
                        mediaMaxVideoMb = 50,
                        mediaMaxImagesCount = 90,
                        statusEnhancementEnabled = true,
                        statusMaxChars = 250,
                        statusMaxDurationMinutes = 7,
                    ),
                    privacy = norm.privacy!!.copy(
                        statusSaver = true,
                    ),
                )
            },
        ),
    )
}
