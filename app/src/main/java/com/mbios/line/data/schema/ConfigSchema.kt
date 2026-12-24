package com.mbios.line.data.schema

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

@Serializable
data class ConfigSchema(
    @SerialName("schemaVersion") val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val masterEnabled: Boolean? = false,
    @SerialName("interface") val interfaceConfig: InterfaceConfig? = InterfaceConfig(),
    val privacy: PrivacyConfig? = PrivacyConfig(),
    val messaging: MessagingConfig? = MessagingConfig(),
    val account: AccountConfig? = AccountConfig(),
    val plumbing: PlumbingConfig? = PlumbingConfig(),
) {
    fun normalized(): ConfigSchema = copy(
        masterEnabled = masterEnabled ?: false,
        interfaceConfig = (interfaceConfig ?: InterfaceConfig()).normalized(),
        privacy = (privacy ?: PrivacyConfig()).normalized(),
        messaging = (messaging ?: MessagingConfig()).normalized(),
        account = (account ?: AccountConfig()).normalized(),
        plumbing = (plumbing ?: PlumbingConfig()).normalized(),
    )

    companion object {
        const val CURRENT_SCHEMA_VERSION = 3

        val jsonCodec: Json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            encodeDefaults = true
            prettyPrint = false
        }

        fun default(): ConfigSchema = ConfigSchema(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            masterEnabled = false,
            interfaceConfig = InterfaceConfig(),
            privacy = PrivacyConfig(),
            messaging = MessagingConfig(),
            account = AccountConfig(),
            plumbing = PlumbingConfig(),
        )

        fun encode(config: ConfigSchema): String = jsonCodec.encodeToString(config)

        fun decode(rawJson: String): ConfigSchema =
            jsonCodec.decodeFromString<ConfigSchema>(rawJson).normalized()

        fun migrate(old: JsonObject, fromVersion: Int): JsonObject =
            ConfigMigration.migrate(old, fromVersion)
    }
}

@Serializable
data class InterfaceConfig(
    val iosThemeEnabled: Boolean? = true,
    val iosThemePreset: String? = "ios_18_clean",
    val statusViewBlurEnabled: Boolean? = false,
    val statusViewBlurIntensity: Int? = 40,
    val conversationPreviewEnabled: Boolean? = false,
    val editedMessageStylingEnabled: Boolean? = false,
    val editedMessageStyleVariant: String? = "subtle",
    val themeCustomizationEnabled: Boolean? = false,
    val activeThemeName: String? = "ios_default",
    val customThemeFileName: String? = "",
    val darkThemeEnabled: Boolean? = false,
    val fontCustomizationEnabled: Boolean? = false,
    val fontFamily: String? = "sf_rounded",
    val bubbleCustomizationEnabled: Boolean? = false,
    val bubbleStyle: String? = "ios_classic",
    val headerCustomizationEnabled: Boolean? = false,
    val headerStyle: String? = "ios_large_title",
    val appIconCustomizationEnabled: Boolean? = false,
    val appIconStyle: String? = "ios_blue",
    val homeLayoutCustomizationEnabled: Boolean? = false,
    val homeLayoutStyle: String? = "bottom_tabs",
    val chatRoomLayoutCustomizationEnabled: Boolean? = false,
    val chatRoomLayoutStyle: String? = "ios_compact",
    val perContactNotificationEnabled: Boolean? = false,
    val perContactNotifications: List<ContactNotificationProfile>? = emptyList(),
    val stickerManagerEnabled: Boolean? = false,
    val stickerPacks: List<StickerPackConfig>? = defaultStickerPacks(),
    val profilePictureSource: String? = "default",
    val profilePictureEmoji: String? = "",
    val profilePictureStickerPack: String? = "",
    val profilePictureWebQuery: String? = "",
    val languageTag: String? = "system",
) {
    fun normalized(): InterfaceConfig = copy(
        iosThemeEnabled = iosThemeEnabled ?: true,
        iosThemePreset = iosThemePreset ?: "ios_18_clean",
        statusViewBlurEnabled = statusViewBlurEnabled ?: false,
        statusViewBlurIntensity = (statusViewBlurIntensity ?: 40).coerceIn(0, 100),
        conversationPreviewEnabled = conversationPreviewEnabled ?: false,
        editedMessageStylingEnabled = editedMessageStylingEnabled ?: false,
        editedMessageStyleVariant = editedMessageStyleVariant ?: "subtle",
        themeCustomizationEnabled = themeCustomizationEnabled ?: false,
        activeThemeName = activeThemeName ?: "ios_default",
        customThemeFileName = customThemeFileName ?: "",
        darkThemeEnabled = darkThemeEnabled ?: false,
        fontCustomizationEnabled = fontCustomizationEnabled ?: false,
        fontFamily = fontFamily ?: "sf_rounded",
        bubbleCustomizationEnabled = bubbleCustomizationEnabled ?: false,
        bubbleStyle = bubbleStyle ?: "ios_classic",
        headerCustomizationEnabled = headerCustomizationEnabled ?: false,
        headerStyle = headerStyle ?: "ios_large_title",
        appIconCustomizationEnabled = appIconCustomizationEnabled ?: false,
        appIconStyle = appIconStyle ?: "ios_blue",
        homeLayoutCustomizationEnabled = homeLayoutCustomizationEnabled ?: false,
        homeLayoutStyle = homeLayoutStyle ?: "bottom_tabs",
        chatRoomLayoutCustomizationEnabled = chatRoomLayoutCustomizationEnabled ?: false,
        chatRoomLayoutStyle = chatRoomLayoutStyle ?: "ios_compact",
        perContactNotificationEnabled = perContactNotificationEnabled ?: false,
        perContactNotifications = perContactNotifications ?: emptyList(),
        stickerManagerEnabled = stickerManagerEnabled ?: false,
        stickerPacks = stickerPacks ?: defaultStickerPacks(),
        profilePictureSource = profilePictureSource.takeIf { it in VALID_AVATAR_SOURCES } ?: "default",
        profilePictureEmoji = profilePictureEmoji ?: "",
        profilePictureStickerPack = profilePictureStickerPack ?: "",
        profilePictureWebQuery = profilePictureWebQuery ?: "",
        languageTag = languageTag ?: "system",
    )

    companion object {
        val VALID_AVATAR_SOURCES = setOf("default", "emoji", "sticker", "web")
        val VALID_EDITED_STYLES = setOf("subtle", "pill", "italic_badge")

        fun defaultStickerPacks(): List<StickerPackConfig> = listOf(
            StickerPackConfig(id = "ios_essentials", title = "iOS Essentials", enabled = true),
            StickerPackConfig(id = "reactions_minimal", title = "Minimal Reactions", enabled = false),
        )
    }
}

@Serializable
data class ContactNotificationProfile(
    val contactLabel: String? = "",
    val tone: String? = "default",
    val vibration: String? = "default",
    val popupEnabled: Boolean? = false,
)

@Serializable
data class StickerPackConfig(
    val id: String? = "",
    val title: String? = "",
    val enabled: Boolean? = false,
)

@Serializable
data class PrivacyConfig(
    val hideOnline: Boolean? = false,
    val lastSeenFreezeEnabled: Boolean? = false,
    val lastSeenAllowlist: List<String>? = emptyList(),
    val hideBlueTickContacts: Boolean? = false,
    val hideBlueTickContactsApplyTo: String? = "all",
    val hideBlueTickGroups: Boolean? = false,
    val hideBlueTickGroupsApplyTo: String? = "all",
    val hideBlueTickBroadcasts: Boolean? = false,
    val hideBlueTickBroadcastsApplyTo: String? = "all",
    val hideSecondTickContacts: Boolean? = false,
    val hideSecondTickContactsApplyTo: String? = "all",
    val hideSecondTickGroups: Boolean? = false,
    val hideSecondTickGroupsApplyTo: String? = "all",
    val hideSecondTickBroadcasts: Boolean? = false,
    val hideSecondTickBroadcastsApplyTo: String? = "all",
    val showBlueTickAfterReply: Boolean? = false,
    val hideTypingTrigger: Boolean? = false,
    val antiDeleteMessages: Boolean? = false,
    val hideViewStatus: Boolean? = false,
    val antiDeleteStatus: Boolean? = false,
    val statusSaver: Boolean? = false,
    val disableForwardTag: Boolean? = false,
    val whoCanCallMe: String? = "everyone",
    val callPrivacyOverrides: List<String>? = emptyList(),
    val aeroplaneMode: Boolean? = false,
    val hideChatEnabled: Boolean? = false,
    val hideChatLockType: String? = "none",
    val hideChatNoNotification: Boolean? = false,
    val hideChatRecoveryConfigured: Boolean? = false,
    val appLockEnabled: Boolean? = false,
    val appLockType: String? = "none",
    val appLockRecoveryConfigured: Boolean? = false,
    val appLockCustomWallpaperSet: Boolean? = false,
    val hideMediaFromGallery: Boolean? = false,
    val hideMediaFilter: HideMediaFilter? = HideMediaFilter(),
    val perContactOnlineOverrideEnabled: Boolean? = false,
    val perContactOnlineOverrides: List<ContactPrivacyOverride>? = emptyList(),
) {
    fun normalized(): PrivacyConfig = copy(
        hideOnline = hideOnline ?: false,
        lastSeenFreezeEnabled = lastSeenFreezeEnabled ?: false,
        lastSeenAllowlist = lastSeenAllowlist ?: emptyList(),
        hideBlueTickContacts = hideBlueTickContacts ?: false,
        hideBlueTickContactsApplyTo = hideBlueTickContactsApplyTo ?: "all",
        hideBlueTickGroups = hideBlueTickGroups ?: false,
        hideBlueTickGroupsApplyTo = hideBlueTickGroupsApplyTo ?: "all",
        hideBlueTickBroadcasts = hideBlueTickBroadcasts ?: false,
        hideBlueTickBroadcastsApplyTo = hideBlueTickBroadcastsApplyTo ?: "all",
        hideSecondTickContacts = hideSecondTickContacts ?: false,
        hideSecondTickContactsApplyTo = hideSecondTickContactsApplyTo ?: "all",
        hideSecondTickGroups = hideSecondTickGroups ?: false,
        hideSecondTickGroupsApplyTo = hideSecondTickGroupsApplyTo ?: "all",
        hideSecondTickBroadcasts = hideSecondTickBroadcasts ?: false,
        hideSecondTickBroadcastsApplyTo = hideSecondTickBroadcastsApplyTo ?: "all",
        showBlueTickAfterReply = showBlueTickAfterReply ?: false,
        hideTypingTrigger = hideTypingTrigger ?: false,
        antiDeleteMessages = antiDeleteMessages ?: false,
        hideViewStatus = hideViewStatus ?: false,
        antiDeleteStatus = antiDeleteStatus ?: false,
        statusSaver = statusSaver ?: false,
        disableForwardTag = disableForwardTag ?: false,
        whoCanCallMe = whoCanCallMe.takeIf { it in VALID_CALL_PRIVACY } ?: "everyone",
        callPrivacyOverrides = callPrivacyOverrides ?: emptyList(),
        aeroplaneMode = aeroplaneMode ?: false,
        hideChatEnabled = hideChatEnabled ?: false,
        hideChatLockType = hideChatLockType.takeIf { it in VALID_LOCK_TYPES } ?: "none",
        hideChatNoNotification = hideChatNoNotification ?: false,
        hideChatRecoveryConfigured = hideChatRecoveryConfigured ?: false,
        appLockEnabled = appLockEnabled ?: false,
        appLockType = appLockType.takeIf { it in VALID_LOCK_TYPES } ?: "none",
        appLockRecoveryConfigured = appLockRecoveryConfigured ?: false,
        appLockCustomWallpaperSet = appLockCustomWallpaperSet ?: false,
        hideMediaFromGallery = hideMediaFromGallery ?: false,
        hideMediaFilter = (hideMediaFilter ?: HideMediaFilter()).normalized(),
        perContactOnlineOverrideEnabled = perContactOnlineOverrideEnabled ?: false,
        perContactOnlineOverrides = perContactOnlineOverrides ?: emptyList(),
    )

    companion object {
        val VALID_CALL_PRIVACY = setOf("everyone", "contacts", "nobody", "selected")
        val VALID_LOCK_TYPES = setOf("none", "pin", "pattern", "biometric")
        val VALID_APPLY_TO = setOf("all", "except_selected", "only_selected")
    }
}

@Serializable
data class HideMediaFilter(
    val images: Boolean? = true,
    val videos: Boolean? = true,
    val gifs: Boolean? = true,
    val audio: Boolean? = false,
    val documents: Boolean? = false,
) {
    fun normalized(): HideMediaFilter = copy(
        images = images ?: true,
        videos = videos ?: true,
        gifs = gifs ?: true,
        audio = audio ?: false,
        documents = documents ?: false,
    )
}

@Serializable
data class ContactPrivacyOverride(
    val contactLabel: String? = "",
    val hideOnline: Boolean? = false,
    val hideLastSeen: Boolean? = false,
)

@Serializable
data class MessagingConfig(
    val unsavedNumberEnabled: Boolean? = true,
    val messageToSelfEnabled: Boolean? = true,
    val deleteAfterSendEnabled: Boolean? = false,
    val deleteAfterSendDelaySeconds: Int? = 60,
    val schedulerEnabled: Boolean? = false,
    val scheduledMessages: List<ScheduledMessageEntry>? = emptyList(),
    val autoReplyContacts: AutoReplyProfile? = AutoReplyProfile(),
    val autoReplyGroups: AutoReplyProfile? = AutoReplyProfile(),
    val autoReplyUnknown: AutoReplyProfile? = AutoReplyProfile(),
    val advancedMediaSendEnabled: Boolean? = false,
    val mediaHighResLossless: Boolean? = true,
    val mediaMaxVideoMb: Int? = 50,
    val mediaMaxImagesCount: Int? = 90,
    val statusEnhancementEnabled: Boolean? = false,
    val statusMaxChars: Int? = 250,
    val statusMaxDurationMinutes: Int? = 7,
) {
    fun normalized(): MessagingConfig = copy(
        unsavedNumberEnabled = unsavedNumberEnabled ?: true,
        messageToSelfEnabled = messageToSelfEnabled ?: true,
        deleteAfterSendEnabled = deleteAfterSendEnabled ?: false,
        deleteAfterSendDelaySeconds = (deleteAfterSendDelaySeconds ?: 60).coerceIn(5, 86_400),
        schedulerEnabled = schedulerEnabled ?: false,
        scheduledMessages = scheduledMessages ?: emptyList(),
        autoReplyContacts = (autoReplyContacts ?: AutoReplyProfile()).normalized(),
        autoReplyGroups = (autoReplyGroups ?: AutoReplyProfile()).normalized(),
        autoReplyUnknown = (autoReplyUnknown ?: AutoReplyProfile()).normalized(),
        advancedMediaSendEnabled = advancedMediaSendEnabled ?: false,
        mediaHighResLossless = mediaHighResLossless ?: true,
        mediaMaxVideoMb = (mediaMaxVideoMb ?: 50).coerceIn(10, 50),
        mediaMaxImagesCount = (mediaMaxImagesCount ?: 90).coerceIn(10, 90),
        statusEnhancementEnabled = statusEnhancementEnabled ?: false,
        statusMaxChars = (statusMaxChars ?: 250).coerceIn(139, 250),
        statusMaxDurationMinutes = (statusMaxDurationMinutes ?: 7).coerceIn(1, 7),
    )
}

@Serializable
data class ScheduledMessageEntry(
    val id: String? = "",
    val recipientLabel: String? = "",
    val scheduledIso: String? = "",
    val enabled: Boolean? = true,
)

@Serializable
data class AutoReplyProfile(
    val enabled: Boolean? = false,
    val triggerRule: String? = "all_incoming",
    val matchKeyword: String? = "",
    val delaySeconds: Int? = 2,
    val templateConfigured: Boolean? = false,
) {
    fun normalized(): AutoReplyProfile = copy(
        enabled = enabled ?: false,
        triggerRule = triggerRule ?: "all_incoming",
        matchKeyword = matchKeyword ?: "",
        delaySeconds = (delaySeconds ?: 2).coerceIn(0, 60),
        templateConfigured = templateConfigured ?: false,
    )
}

@Serializable
data class AccountConfig(
    val dualWhatsappEnabled: Boolean? = false,
    val secondaryAccountPaired: Boolean? = false,
    val antiBanEnabled: Boolean? = true,
    val whoBlockedMeEnabled: Boolean? = false,
    val unlimitedChatsEnabled: Boolean? = false,
) {
    fun normalized(): AccountConfig = copy(
        dualWhatsappEnabled = dualWhatsappEnabled ?: false,
        secondaryAccountPaired = secondaryAccountPaired ?: false,
        antiBanEnabled = antiBanEnabled ?: true,
        whoBlockedMeEnabled = whoBlockedMeEnabled ?: false,
        unlimitedChatsEnabled = unlimitedChatsEnabled ?: false,
    )
}

@Serializable
data class PlumbingConfig(
    val autoApplyOnBoot: Boolean? = true,
    val preferHotReload: Boolean? = true,
    val reduceMotion: Boolean? = false,
    val autoForceStopOnApply: Boolean? = true,
) {
    fun normalized(): PlumbingConfig = copy(
        autoApplyOnBoot = autoApplyOnBoot ?: true,
        preferHotReload = preferHotReload ?: true,
        reduceMotion = reduceMotion ?: false,
        autoForceStopOnApply = autoForceStopOnApply ?: true,
    )
}
