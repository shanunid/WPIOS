package com.mbios.line.ui.features

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mbios.line.R
import com.mbios.line.core.LocaleHelper
import com.mbios.line.data.schema.AutoReplyProfile
import com.mbios.line.data.schema.ConfigSchema
import com.mbios.line.data.schema.ContactNotificationProfile
import com.mbios.line.data.schema.ContactPrivacyOverride
import com.mbios.line.data.schema.InterfaceConfig
import com.mbios.line.data.schema.PrivacyConfig
import com.mbios.line.data.schema.ScheduledMessageEntry
import com.mbios.line.data.schema.StickerPackConfig
import com.mbios.line.data.schema.SubOptionKind
import com.mbios.line.data.storage.LockScope
import com.mbios.line.ui.components.LockEnrollmentDialog
import com.mbios.line.ui.components.LockUnlockDialog
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.state.ControllerViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FeatureSubPanel(
    kind: SubOptionKind,
    uiState: ControllerUiState,
    viewModel: ControllerViewModel,
) {
    val cfg = uiState.draftConfig.normalized()
    val iface = cfg.interfaceConfig!!
    val priv = cfg.privacy!!
    val msg = cfg.messaging!!
    val acct = cfg.account!!

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (kind) {
            SubOptionKind.NONE -> Unit

            SubOptionKind.IOS_THEME_PREVIEW -> {
                Text(stringResource(R.string.sub_preview_active, iface.iosThemePreset.orEmpty()))
                OptionChips(
                    options = listOf("ios_18_clean", "ios_17_classic", "ios_compact"),
                    selected = iface.iosThemePreset.orEmpty(),
                    onSelect = { viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(iosThemePreset = it))) },
                )
            }

            SubOptionKind.STATUS_BLUR -> {
                val intensity = iface.statusViewBlurIntensity ?: 40
                Text(stringResource(R.string.sub_blur_intensity, intensity))
                Slider(
                    value = intensity.toFloat(),
                    onValueChange = {
                        viewModel.updateDraft(
                            cfg.copy(interfaceConfig = iface.copy(statusViewBlurIntensity = it.toInt()))
                        )
                    },
                    valueRange = 0f..100f,
                )
                OutlinedButton(
                    onClick = {
                        viewModel.updateDraft(
                            cfg.copy(interfaceConfig = iface.copy(statusViewBlurEnabled = false, statusViewBlurIntensity = 0))
                        )
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_disable)) }
            }

            SubOptionKind.EDITED_MESSAGE_STYLE -> {
                OptionChips(
                    options = InterfaceConfig.VALID_EDITED_STYLES.toList(),
                    selected = iface.editedMessageStyleVariant.orEmpty(),
                    onSelect = {
                        viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(editedMessageStyleVariant = it)))
                    },
                )
            }

            SubOptionKind.THEME_BROWSER -> {
                Text(stringResource(R.string.sub_active_theme, iface.activeThemeName.orEmpty()))
                OptionChips(
                    options = listOf("ios_default", "ios_oled_black", "ios_minimal_gray", "ios_emerald"),
                    selected = iface.activeThemeName.orEmpty(),
                    onSelect = {
                        viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(activeThemeName = it)))
                    },
                )
                val themePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) {
                        val name = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
                        viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(customThemeFileName = name, activeThemeName = "custom")))
                    }
                }
                OutlinedButton(
                    onClick = { themePicker.launch(arrayOf("application/json", "application/zip", "*/*")) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_import_theme)) }
            }

            SubOptionKind.FONT_CUSTOMIZER -> StylePresetPanel(
                label = stringResource(R.string.sub_preview_active, iface.fontFamily.orEmpty()),
                options = listOf("sf_rounded", "sf_pro", "inter", "system"),
                selected = iface.fontFamily.orEmpty(),
                onSelect = { viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(fontFamily = it))) },
                onReset = { viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(fontFamily = "sf_rounded", fontCustomizationEnabled = false))) },
            )

            SubOptionKind.BUBBLE_CUSTOMIZER -> StylePresetPanel(
                label = stringResource(R.string.sub_preview_active, iface.bubbleStyle.orEmpty()),
                options = listOf("ios_classic", "ios_tail_less", "pill_soft", "flat_modern"),
                selected = iface.bubbleStyle.orEmpty(),
                onSelect = { viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(bubbleStyle = it))) },
                onReset = { viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(bubbleStyle = "ios_classic", bubbleCustomizationEnabled = false))) },
            )

            SubOptionKind.HEADER_CUSTOMIZER -> StylePresetPanel(
                label = stringResource(R.string.sub_preview_active, iface.headerStyle.orEmpty()),
                options = listOf("ios_large_title", "ios_centered", "compact_bar"),
                selected = iface.headerStyle.orEmpty(),
                onSelect = { viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(headerStyle = it))) },
                onReset = { viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(headerStyle = "ios_large_title", headerCustomizationEnabled = false))) },
            )

            SubOptionKind.ICON_CUSTOMIZER -> StylePresetPanel(
                label = stringResource(R.string.sub_preview_active, iface.appIconStyle.orEmpty()),
                options = listOf("ios_blue", "ios_green", "dark_graphite", "minimal_white"),
                selected = iface.appIconStyle.orEmpty(),
                onSelect = { viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(appIconStyle = it))) },
                onReset = { viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(appIconStyle = "ios_blue", appIconCustomizationEnabled = false))) },
            )

            SubOptionKind.HOME_LAYOUT -> OptionChips(
                options = listOf("bottom_tabs", "floating_bar", "compact_rows"),
                selected = iface.homeLayoutStyle.orEmpty(),
                onSelect = { viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(homeLayoutStyle = it))) },
            )

            SubOptionKind.CHAT_LAYOUT -> OptionChips(
                options = listOf("ios_compact", "ios_spacious", "bubble_centered"),
                selected = iface.chatRoomLayoutStyle.orEmpty(),
                onSelect = { viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(chatRoomLayoutStyle = it))) },
            )

            SubOptionKind.CONTACT_NOTIFICATIONS -> {
                var name by remember { mutableStateOf("") }
                var tone by remember { mutableStateOf("ios_note") }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.sub_contact_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            val nextList = iface.perContactNotifications.orEmpty() +
                                ContactNotificationProfile(contactLabel = name.trim(), tone = tone)
                            viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(perContactNotifications = nextList)))
                            name = ""
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_add)) }
                iface.perContactNotifications.orEmpty().forEach { item ->
                    Text("${item.contactLabel}: ${item.tone}", style = MaterialTheme.typography.bodyMedium)
                }
            }

            SubOptionKind.STICKER_MANAGER -> {
                var newPack by remember { mutableStateOf("") }
                iface.stickerPacks.orEmpty().forEachIndexed { idx, pack ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(pack.title.orEmpty())
                        Switch(
                            checked = pack.enabled == true,
                            onCheckedChange = { checked ->
                                val list = iface.stickerPacks.orEmpty().toMutableList()
                                list[idx] = pack.copy(enabled = checked)
                                viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(stickerPacks = list)))
                            },
                        )
                    }
                }
                OutlinedTextField(
                    value = newPack,
                    onValueChange = { newPack = it },
                    label = { Text(stringResource(R.string.sub_sticker_pack_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    onClick = {
                        if (newPack.isNotBlank()) {
                            val list = iface.stickerPacks.orEmpty() +
                                StickerPackConfig(id = newPack.trim().lowercase().replace(' ', '_'), title = newPack.trim(), enabled = true)
                            viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(stickerPacks = list)))
                            newPack = ""
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_import_pack)) }
            }

            SubOptionKind.PROFILE_PIC_SOURCE -> {
                OptionChips(
                    options = InterfaceConfig.VALID_AVATAR_SOURCES.toList(),
                    selected = iface.profilePictureSource.orEmpty(),
                    onSelect = { viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(profilePictureSource = it))) },
                )
                when (iface.profilePictureSource) {
                    "emoji" -> OutlinedTextField(
                        value = iface.profilePictureEmoji.orEmpty(),
                        onValueChange = { viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(profilePictureEmoji = it))) },
                        label = { Text(stringResource(R.string.sub_avatar_emoji_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    "sticker" -> OutlinedTextField(
                        value = iface.profilePictureStickerPack.orEmpty(),
                        onValueChange = { viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(profilePictureStickerPack = it))) },
                        label = { Text(stringResource(R.string.sub_sticker_pack_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    "web" -> OutlinedTextField(
                        value = iface.profilePictureWebQuery.orEmpty(),
                        onValueChange = { viewModel.updateDraft(cfg.copy(interfaceConfig = iface.copy(profilePictureWebQuery = it))) },
                        label = { Text(stringResource(R.string.sub_avatar_web_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            SubOptionKind.LANGUAGE_SELECTOR -> {
                OptionChips(
                    options = LocaleHelper.SUPPORTED_TAGS,
                    selected = iface.languageTag.orEmpty(),
                    onSelect = { viewModel.setLanguage(it) },
                )
            }

            SubOptionKind.LAST_SEEN_ALLOWLIST -> ContactListEditor(
                items = priv.lastSeenAllowlist.orEmpty(),
                onUpdate = { viewModel.updateDraft(cfg.copy(privacy = priv.copy(lastSeenAllowlist = it))) },
            )

            SubOptionKind.TICK_APPLY_TO_BLUE_CONTACTS -> OptionChips(
                PrivacyConfig.VALID_APPLY_TO.toList(),
                priv.hideBlueTickContactsApplyTo.orEmpty(),
                { viewModel.updateDraft(cfg.copy(privacy = priv.copy(hideBlueTickContactsApplyTo = it))) },
            )
            SubOptionKind.TICK_APPLY_TO_BLUE_GROUPS -> OptionChips(
                PrivacyConfig.VALID_APPLY_TO.toList(),
                priv.hideBlueTickGroupsApplyTo.orEmpty(),
                { viewModel.updateDraft(cfg.copy(privacy = priv.copy(hideBlueTickGroupsApplyTo = it))) },
            )
            SubOptionKind.TICK_APPLY_TO_BLUE_BROADCASTS -> OptionChips(
                PrivacyConfig.VALID_APPLY_TO.toList(),
                priv.hideBlueTickBroadcastsApplyTo.orEmpty(),
                { viewModel.updateDraft(cfg.copy(privacy = priv.copy(hideBlueTickBroadcastsApplyTo = it))) },
            )
            SubOptionKind.TICK_APPLY_TO_SECOND_CONTACTS -> OptionChips(
                PrivacyConfig.VALID_APPLY_TO.toList(),
                priv.hideSecondTickContactsApplyTo.orEmpty(),
                { viewModel.updateDraft(cfg.copy(privacy = priv.copy(hideSecondTickContactsApplyTo = it))) },
            )
            SubOptionKind.TICK_APPLY_TO_SECOND_GROUPS -> OptionChips(
                PrivacyConfig.VALID_APPLY_TO.toList(),
                priv.hideSecondTickGroupsApplyTo.orEmpty(),
                { viewModel.updateDraft(cfg.copy(privacy = priv.copy(hideSecondTickGroupsApplyTo = it))) },
            )
            SubOptionKind.TICK_APPLY_TO_SECOND_BROADCASTS -> OptionChips(
                PrivacyConfig.VALID_APPLY_TO.toList(),
                priv.hideSecondTickBroadcastsApplyTo.orEmpty(),
                { viewModel.updateDraft(cfg.copy(privacy = priv.copy(hideSecondTickBroadcastsApplyTo = it))) },
            )

            SubOptionKind.CALL_PRIVACY -> {
                OptionChips(
                    options = PrivacyConfig.VALID_CALL_PRIVACY.toList(),
                    selected = priv.whoCanCallMe.orEmpty(),
                    onSelect = { viewModel.updateDraft(cfg.copy(privacy = priv.copy(whoCanCallMe = it))) },
                )
                ContactListEditor(
                    items = priv.callPrivacyOverrides.orEmpty(),
                    onUpdate = { viewModel.updateDraft(cfg.copy(privacy = priv.copy(callPrivacyOverrides = it))) },
                )
            }

            SubOptionKind.HIDE_CHAT_LOCK -> {
                var showEnroll by remember { mutableStateOf(false) }
                var showUnlock by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.sub_no_statusbar_notif))
                    Switch(
                        checked = priv.hideChatNoNotification == true,
                        onCheckedChange = { viewModel.updateDraft(cfg.copy(privacy = priv.copy(hideChatNoNotification = it))) },
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { showEnroll = true },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) { Text(stringResource(R.string.action_enroll_lock)) }
                    OutlinedButton(
                        onClick = { showUnlock = true },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) { Text(stringResource(R.string.action_test_unlock)) }
                }
                if (showEnroll) {
                    LockEnrollmentDialog(
                        title = stringResource(R.string.feat_hide_chat_title),
                        initialLockType = priv.hideChatLockType.orEmpty(),
                        onDismiss = { showEnroll = false },
                        onComplete = { type, cred, q, a ->
                            viewModel.enrollLockCredential(LockScope.HIDE_CHAT, type, cred, q, a)
                        },
                    )
                }
                if (showUnlock) {
                    LockUnlockDialog(
                        title = stringResource(R.string.feat_hide_chat_title),
                        failedAttempts = uiState.hideChatAttempts,
                        onVerify = { input, cb -> viewModel.verifyLockCredential(LockScope.HIDE_CHAT, input, cb) },
                        onDismiss = { showUnlock = false },
                    )
                }
            }

            SubOptionKind.APP_LOCK -> {
                var showEnroll by remember { mutableStateOf(false) }
                var showUnlock by remember { mutableStateOf(false) }
                val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                    if (uri != null) viewModel.saveLockWallpaper(uri)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { showEnroll = true },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) { Text(stringResource(R.string.action_enroll_lock)) }
                    OutlinedButton(
                        onClick = { showUnlock = true },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) { Text(stringResource(R.string.action_test_unlock)) }
                    OutlinedButton(
                        onClick = {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) { Text(stringResource(R.string.action_pick_wallpaper)) }
                }
                if (showEnroll) {
                    LockEnrollmentDialog(
                        title = stringResource(R.string.feat_app_lock_title),
                        initialLockType = priv.appLockType.orEmpty(),
                        onDismiss = { showEnroll = false },
                        onComplete = { type, cred, q, a ->
                            viewModel.enrollLockCredential(LockScope.APP_LOCK, type, cred, q, a)
                        },
                    )
                }
                if (showUnlock) {
                    LockUnlockDialog(
                        title = stringResource(R.string.feat_app_lock_title),
                        failedAttempts = uiState.appLockAttempts,
                        onVerify = { input, cb -> viewModel.verifyLockCredential(LockScope.APP_LOCK, input, cb) },
                        onDismiss = { showUnlock = false },
                    )
                }
            }

            SubOptionKind.HIDE_MEDIA_FILTER -> {
                val filter = priv.hideMediaFilter!!
                MediaFilterRow(stringResource(R.string.media_images), filter.images == true) {
                    viewModel.updateDraft(cfg.copy(privacy = priv.copy(hideMediaFilter = filter.copy(images = it))))
                }
                MediaFilterRow(stringResource(R.string.media_videos), filter.videos == true) {
                    viewModel.updateDraft(cfg.copy(privacy = priv.copy(hideMediaFilter = filter.copy(videos = it))))
                }
                MediaFilterRow(stringResource(R.string.media_gifs), filter.gifs == true) {
                    viewModel.updateDraft(cfg.copy(privacy = priv.copy(hideMediaFilter = filter.copy(gifs = it))))
                }
                MediaFilterRow(stringResource(R.string.media_audio), filter.audio == true) {
                    viewModel.updateDraft(cfg.copy(privacy = priv.copy(hideMediaFilter = filter.copy(audio = it))))
                }
                MediaFilterRow(stringResource(R.string.media_documents), filter.documents == true) {
                    viewModel.updateDraft(cfg.copy(privacy = priv.copy(hideMediaFilter = filter.copy(documents = it))))
                }
            }

            SubOptionKind.CONTACT_ONLINE_OVERRIDE -> {
                var label by remember { mutableStateOf("") }
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(stringResource(R.string.sub_contact_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        if (label.isNotBlank()) {
                            val list = priv.perContactOnlineOverrides.orEmpty() +
                                ContactPrivacyOverride(contactLabel = label.trim(), hideOnline = true, hideLastSeen = true)
                            viewModel.updateDraft(cfg.copy(privacy = priv.copy(perContactOnlineOverrides = list)))
                            label = ""
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_add)) }
                priv.perContactOnlineOverrides.orEmpty().forEach { item ->
                    Text("${item.contactLabel}: online=${item.hideOnline}, lastSeen=${item.hideLastSeen}")
                }
            }

            SubOptionKind.UNSAVED_NUMBER_LAUNCHER -> {
                var phone by remember { mutableStateOf("") }
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(stringResource(R.string.sub_phone_number_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { viewModel.launchUnsavedChat(phone) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_open_chat)) }
            }

            SubOptionKind.MESSAGE_SELF_LAUNCHER -> {
                OutlinedButton(
                    onClick = { viewModel.launchMessageToSelf() },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_message_self)) }
            }

            SubOptionKind.DELETE_AFTER_SEND_DELAY -> {
                OptionChips(
                    options = listOf("10", "30", "60", "300", "3600"),
                    selected = (msg.deleteAfterSendDelaySeconds ?: 60).toString(),
                    onSelect = {
                        viewModel.updateDraft(cfg.copy(messaging = msg.copy(deleteAfterSendDelaySeconds = it.toIntOrNull() ?: 60)))
                    },
                )
            }

            SubOptionKind.MESSAGE_SCHEDULER -> {
                var recipient by remember { mutableStateOf("") }
                var iso by remember { mutableStateOf("2026-12-25T09:00") }
                OutlinedTextField(
                    value = recipient,
                    onValueChange = { recipient = it },
                    label = { Text(stringResource(R.string.sub_contact_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = iso,
                    onValueChange = { iso = it },
                    label = { Text(stringResource(R.string.sub_schedule_time_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        if (recipient.isNotBlank()) {
                            val list = msg.scheduledMessages.orEmpty() + ScheduledMessageEntry(
                                id = "sch_${msg.scheduledMessages.orEmpty().size + 1}",
                                recipientLabel = recipient.trim(),
                                scheduledIso = iso.trim(),
                                enabled = true,
                            )
                            viewModel.updateDraft(cfg.copy(messaging = msg.copy(scheduledMessages = list)))
                            recipient = ""
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_add_schedule)) }
                msg.scheduledMessages.orEmpty().forEach { entry ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${entry.recipientLabel} @ ${entry.scheduledIso}")
                        OutlinedButton(
                            onClick = {
                                val next = msg.scheduledMessages.orEmpty().filterNot { it.id == entry.id }
                                viewModel.updateDraft(cfg.copy(messaging = msg.copy(scheduledMessages = next)))
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) { Text(stringResource(R.string.action_cancel)) }
                    }
                }
            }

            SubOptionKind.AUTO_REPLY_CONTACTS -> AutoReplyEditor(
                profile = msg.autoReplyContacts!!,
                onUpdate = { viewModel.updateDraft(cfg.copy(messaging = msg.copy(autoReplyContacts = it))) },
            )
            SubOptionKind.AUTO_REPLY_GROUPS -> AutoReplyEditor(
                profile = msg.autoReplyGroups!!,
                onUpdate = { viewModel.updateDraft(cfg.copy(messaging = msg.copy(autoReplyGroups = it))) },
            )
            SubOptionKind.AUTO_REPLY_UNKNOWN -> AutoReplyEditor(
                profile = msg.autoReplyUnknown!!,
                onUpdate = { viewModel.updateDraft(cfg.copy(messaging = msg.copy(autoReplyUnknown = it))) },
            )

            SubOptionKind.ADVANCED_MEDIA_SEND -> {
                Text(stringResource(R.string.sub_media_limits, msg.mediaMaxVideoMb ?: 50, msg.mediaMaxImagesCount ?: 90))
                MediaFilterRow(stringResource(R.string.sub_lossless_media), msg.mediaHighResLossless == true) {
                    viewModel.updateDraft(cfg.copy(messaging = msg.copy(mediaHighResLossless = it)))
                }
                Slider(
                    value = (msg.mediaMaxVideoMb ?: 50).toFloat(),
                    onValueChange = { viewModel.updateDraft(cfg.copy(messaging = msg.copy(mediaMaxVideoMb = it.toInt()))) },
                    valueRange = 10f..50f,
                )
                Slider(
                    value = (msg.mediaMaxImagesCount ?: 90).toFloat(),
                    onValueChange = { viewModel.updateDraft(cfg.copy(messaging = msg.copy(mediaMaxImagesCount = it.toInt()))) },
                    valueRange = 10f..90f,
                )
            }

            SubOptionKind.STATUS_ENHANCEMENT -> {
                Text(stringResource(R.string.sub_status_limits, msg.statusMaxChars ?: 250, msg.statusMaxDurationMinutes ?: 7))
            }

            SubOptionKind.DUAL_WHATSAPP -> {
                Text(
                    stringResource(
                        R.string.sub_dual_status,
                        if (acct.secondaryAccountPaired == true) stringResource(R.string.state_enabled) else stringResource(R.string.state_disabled),
                    )
                )
                OutlinedButton(
                    onClick = {
                        viewModel.updateDraft(
                            cfg.copy(account = acct.copy(secondaryAccountPaired = !(acct.secondaryAccountPaired ?: false)))
                        )
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_pair_secondary)) }
            }

            SubOptionKind.ANTI_BAN_POSTURE -> {
                Text(
                    stringResource(
                        R.string.sub_antiban_posture,
                        if (acct.antiBanEnabled == true) stringResource(R.string.state_enabled) else stringResource(R.string.state_disabled),
                    )
                )
            }

            SubOptionKind.WHO_BLOCKED_ME -> {
                Button(
                    onClick = { viewModel.runBlockedCheckStub() },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_run_check)) }
                if (uiState.blockedCheckResults.isNotEmpty()) {
                    Text(stringResource(R.string.sub_blocked_pending))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OptionChips(
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { option ->
            FilterChip(
                selected = selected == option,
                onClick = { onSelect(option) },
                label = { Text(option) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            )
        }
    }
}

@Composable
private fun StylePresetPanel(
    label: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    onReset: () -> Unit,
) {
    Text(label, style = MaterialTheme.typography.bodyMedium)
    OptionChips(options = options, selected = selected, onSelect = onSelect)
    OutlinedButton(
        onClick = onReset,
        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
    ) {
        Text(stringResource(R.string.action_reset_default))
    }
}

@Composable
private fun ContactListEditor(
    items: List<String>,
    onUpdate: (List<String>) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    OutlinedTextField(
        value = input,
        onValueChange = { input = it },
        label = { Text(stringResource(R.string.sub_contact_label)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedButton(
        onClick = {
            if (input.isNotBlank()) {
                onUpdate(items + input.trim())
                input = ""
            }
        },
        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
    ) {
        Text(stringResource(R.string.action_add))
    }
    items.forEach { entry ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(entry)
            OutlinedButton(
                onClick = { onUpdate(items - entry) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) { Text(stringResource(R.string.action_cancel)) }
        }
    }
}

@Composable
private fun MediaFilterRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun AutoReplyEditor(
    profile: AutoReplyProfile,
    onUpdate: (AutoReplyProfile) -> Unit,
) {
    OptionChips(
        options = listOf("all_incoming", "keyword_match", "away_only"),
        selected = profile.triggerRule.orEmpty(),
        onSelect = { onUpdate(profile.copy(triggerRule = it)) },
    )
    OutlinedTextField(
        value = profile.matchKeyword.orEmpty(),
        onValueChange = { onUpdate(profile.copy(matchKeyword = it)) },
        label = { Text(stringResource(R.string.sub_trigger_keyword)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedButton(
        onClick = { onUpdate(profile.copy(templateConfigured = true)) },
        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
    ) {
        Text(stringResource(R.string.action_mark_template_ready))
    }
}
