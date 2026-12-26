package com.mbios.line.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.mbios.line.R
import com.mbios.line.automation.AvatarIntentHelper
import com.mbios.line.automation.AvatarIntentResult
import com.mbios.line.automation.E164Normalizer
import com.mbios.line.automation.E164Result
import com.mbios.line.automation.MediaLimitPolicy
import com.mbios.line.automation.SelfChatHelper
import com.mbios.line.automation.StatusSplitterPlan
import com.mbios.line.automation.StatusSplitterResult
import com.mbios.line.automation.experimental.DualAccountHelper
import com.mbios.line.automation.experimental.ForwardLimitAdvisor
import com.mbios.line.automation.experimental.ForwardRiskWarning
import com.mbios.line.automation.experimental.HeuristicSignalState
import com.mbios.line.automation.experimental.PassiveBlockSignals
import com.mbios.line.automation.experimental.SafetyPostureDashboard
import com.mbios.line.automation.experimental.SafetyPostureInput
import com.mbios.line.automation.experimental.UnlimitedForwardHelperConfig
import com.mbios.line.automation.experimental.WhoBlockedMeHeuristic
import com.mbios.line.automation.security.AppLockBypassGuard
import com.mbios.line.automation.security.HideChatSideChannelGuard
import com.mbios.line.automation.security.LockScope
import com.mbios.line.automation.security.VaultState
import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.HookStatus
import com.mbios.line.contract.TargetVersion
import com.mbios.line.data.platform.BidiUtils
import com.mbios.line.ui.components.BannerTone
import com.mbios.line.ui.components.GroupDivider
import com.mbios.line.ui.components.InsetGroup
import com.mbios.line.ui.components.KeyValueRow
import com.mbios.line.ui.components.NoticeBanner
import com.mbios.line.ui.components.SectionHeading
import com.mbios.line.ui.components.StatusPill
import com.mbios.line.ui.state.ConfigCommitCoordinator
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.state.ToolDestination
import com.mbios.line.ui.theme.LocalWpiosColors
import com.mbios.line.ui.theme.WpiosMetrics

@Composable
fun ToolsScreen(
    state: ControllerUiState,
    isExpandedWidth: Boolean,
    onSelectTool: (ToolDestination) -> Unit,
    onOpenHttpsUrl: (String) -> Unit,
    onAddScheduled: (phone: String, delayMinutes: String) -> Boolean,
    onCancelScheduled: (id: String) -> Unit,
    onAddAutoReply: (pattern: String, reply: String) -> Boolean,
    onRemoveAutoReply: (ruleId: String) -> Unit,
    onConfigureVaultPin: (LockScope, String, String, String) -> Unit,
    onVerifyVaultPin: (LockScope, String) -> Unit,
    onVerifyRecoveryAnswer: (LockScope, String) -> Unit,
    onEnrollBiometric: (LockScope) -> Unit,
    onUnlockBiometric: (LockScope) -> Unit,
    onLockVaultNow: () -> Unit,
    onResetVaultConfirmed: (LockScope) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isExpandedWidth) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .padding(WpiosMetrics.Space16),
            horizontalArrangement = Arrangement.spacedBy(WpiosMetrics.Space16),
        ) {
            Column(
                modifier = Modifier
                    .weight(0.85f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
            ) {
                ToolsHeaderAndMenu(
                    selected = state.selectedTool,
                    onSelectTool = onSelectTool,
                )
            }
            Column(
                modifier = Modifier
                    .weight(1.15f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
            ) {
                ToolDetailContent(
                    tool = state.selectedTool,
                    state = state,
                    onOpenHttpsUrl = onOpenHttpsUrl,
                    onAddScheduled = onAddScheduled,
                    onCancelScheduled = onCancelScheduled,
                    onAddAutoReply = onAddAutoReply,
                    onRemoveAutoReply = onRemoveAutoReply,
                    onConfigureVaultPin = onConfigureVaultPin,
                    onVerifyVaultPin = onVerifyVaultPin,
                    onVerifyRecoveryAnswer = onVerifyRecoveryAnswer,
                    onEnrollBiometric = onEnrollBiometric,
                    onUnlockBiometric = onUnlockBiometric,
                    onLockVaultNow = onLockVaultNow,
                    onResetVaultConfirmed = onResetVaultConfirmed,
                )
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(WpiosMetrics.Space16),
            verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12),
        ) {
            ToolsHeaderAndMenu(
                selected = state.selectedTool,
                onSelectTool = onSelectTool,
            )
            SectionHeading(title = stringResource(toolLabelRes(state.selectedTool)))
            ToolDetailContent(
                tool = state.selectedTool,
                state = state,
                onOpenHttpsUrl = onOpenHttpsUrl,
                onAddScheduled = onAddScheduled,
                onCancelScheduled = onCancelScheduled,
                onAddAutoReply = onAddAutoReply,
                onRemoveAutoReply = onRemoveAutoReply,
                onConfigureVaultPin = onConfigureVaultPin,
                onVerifyVaultPin = onVerifyVaultPin,
                onVerifyRecoveryAnswer = onVerifyRecoveryAnswer,
                onEnrollBiometric = onEnrollBiometric,
                onUnlockBiometric = onUnlockBiometric,
                onLockVaultNow = onLockVaultNow,
                onResetVaultConfirmed = onResetVaultConfirmed,
            )
        }
    }
}

private fun toolLabelRes(tool: ToolDestination): Int = when (tool) {
    ToolDestination.UNSAVED_NUMBER -> R.string.tool_unsaved
    ToolDestination.SELF_CHAT -> R.string.tool_self_chat
    ToolDestination.SCHEDULER -> R.string.tool_scheduler
    ToolDestination.AUTO_REPLY -> R.string.tool_auto_reply
    ToolDestination.STICKERS -> R.string.tool_stickers
    ToolDestination.AVATAR -> R.string.tool_avatar
    ToolDestination.MEDIA_STATUS -> R.string.tool_media_status
    ToolDestination.VAULT -> R.string.tool_vault
    ToolDestination.WHO_BLOCKED_ME -> R.string.tool_blocked
    ToolDestination.DUAL_WA -> R.string.tool_dual_wa
    ToolDestination.ANTI_BAN -> R.string.tool_antiban
    ToolDestination.FORWARD_ADVISOR -> R.string.tool_forward
}

@Composable
private fun ToolsHeaderAndMenu(
    selected: ToolDestination,
    onSelectTool: (ToolDestination) -> Unit,
) {
    val colors = LocalWpiosColors.current
    Column(verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12)) {
        Text(
            text = stringResource(R.string.tools_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.onSurface,
        )
        InsetGroup {
            ToolDestination.entries.forEachIndexed { idx, tool ->
                if (idx > 0) GroupDivider()
                val isSelected = tool == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = WpiosMetrics.MinTouchTarget)
                        .clickable(role = Role.Button) { onSelectTool(tool) }
                        .padding(horizontal = WpiosMetrics.Space16, vertical = WpiosMetrics.Space12),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(toolLabelRes(tool)),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isSelected) colors.primary else colors.onSurface,
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_end),
                        contentDescription = stringResource(R.string.cd_open_detail),
                        tint = if (isSelected) colors.primary else colors.onSurfaceMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolDetailContent(
    tool: ToolDestination,
    state: ControllerUiState,
    onOpenHttpsUrl: (String) -> Unit,
    onAddScheduled: (phone: String, delayMinutes: String) -> Boolean,
    onCancelScheduled: (id: String) -> Unit,
    onAddAutoReply: (pattern: String, reply: String) -> Boolean,
    onRemoveAutoReply: (ruleId: String) -> Unit,
    onConfigureVaultPin: (LockScope, String, String, String) -> Unit,
    onVerifyVaultPin: (LockScope, String) -> Unit,
    onVerifyRecoveryAnswer: (LockScope, String) -> Unit,
    onEnrollBiometric: (LockScope) -> Unit,
    onUnlockBiometric: (LockScope) -> Unit,
    onLockVaultNow: () -> Unit,
    onResetVaultConfirmed: (LockScope) -> Unit,
) {
    when (tool) {
        ToolDestination.UNSAVED_NUMBER -> DirectChatTool(
            isSelf = false,
            hasMultipleProfiles = state.detectedProfiles.size > 1,
            onOpenHttpsUrl = onOpenHttpsUrl,
        )
        ToolDestination.SELF_CHAT -> DirectChatTool(
            isSelf = true,
            hasMultipleProfiles = state.detectedProfiles.size > 1,
            onOpenHttpsUrl = onOpenHttpsUrl,
        )
        ToolDestination.SCHEDULER -> SchedulerTool(state, onAddScheduled, onCancelScheduled)
        ToolDestination.AUTO_REPLY -> AutoReplyTool(state, onAddAutoReply, onRemoveAutoReply)
        ToolDestination.STICKERS -> StickerManagerTool()
        ToolDestination.AVATAR -> AvatarSearchTool(onOpenHttpsUrl)
        ToolDestination.MEDIA_STATUS -> MediaAndStatusTool()
        ToolDestination.VAULT -> VaultTool(
            state = state,
            onConfigurePin = onConfigureVaultPin,
            onVerifyPin = onVerifyVaultPin,
            onVerifyRecoveryAnswer = onVerifyRecoveryAnswer,
            onEnrollBiometric = onEnrollBiometric,
            onUnlockBiometric = onUnlockBiometric,
            onLockNow = onLockVaultNow,
            onResetConfirmed = onResetVaultConfirmed,
        )
        ToolDestination.WHO_BLOCKED_ME -> WhoBlockedMeTool()
        ToolDestination.DUAL_WA -> DualWhatsAppTool(state)
        ToolDestination.ANTI_BAN -> AntiBanPostureTool(state)
        ToolDestination.FORWARD_ADVISOR -> ForwardAdvisorTool(state)
    }
}

@Composable
private fun DirectChatTool(
    isSelf: Boolean,
    hasMultipleProfiles: Boolean,
    onOpenHttpsUrl: (String) -> Unit,
) {
    var phone by remember { mutableStateOf("") }
    var countryCode by remember { mutableStateOf("62") }
    var draft by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var warningPremium by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12)) {
        if (hasMultipleProfiles) {
            NoticeBanner(
                title = stringResource(R.string.tool_dual_wa),
                body = stringResource(R.string.tool_work_profile_hint),
                tone = BannerTone.INFO,
                iconRes = R.drawable.ic_info,
            )
        }
        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it; errorMsg = null },
            label = { Text(stringResource(R.string.tool_phone_hint)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = countryCode,
            onValueChange = { if (it.length <= 4) countryCode = it },
            label = { Text(stringResource(R.string.tool_country_code_hint)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            label = { Text(stringResource(R.string.tool_draft_hint)) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (warningPremium) {
            NoticeBanner(
                title = stringResource(R.string.tool_unsaved),
                body = stringResource(R.string.tool_premium_warning),
                tone = BannerTone.WARNING,
                iconRes = R.drawable.ic_warning,
            )
        }
        errorMsg?.let { err ->
            NoticeBanner(
                title = stringResource(R.string.state_failed),
                body = stringResource(R.string.tool_invalid_input, err),
                tone = BannerTone.DANGER,
                iconRes = R.drawable.ic_error,
            )
        }
        Button(
            onClick = {
                val res = if (isSelf) {
                    SelfChatHelper.buildSelfChatUrl(phone, countryCode, draft.ifBlank { null })
                } else {
                    E164Normalizer.normalizeAndBuildUrl(phone, countryCode, draft.ifBlank { null })
                }
                when (res) {
                    is E164Result.Valid -> {
                        warningPremium = res.premiumOrTollFreeWarning
                        onOpenHttpsUrl(res.waMeUrl)
                    }
                    is E164Result.Invalid -> {
                        errorMsg = res.reason
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = WpiosMetrics.MinTouchTarget),
        ) {
            Text(stringResource(R.string.tool_open_wa_me))
        }
    }
}

@Composable
private fun SchedulerTool(
    state: ControllerUiState,
    onAddScheduled: (phone: String, delayMinutes: String) -> Boolean,
    onCancelScheduled: (id: String) -> Unit,
) {
    var phone by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("15") }
    Column(verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12)) {
        NoticeBanner(
            title = stringResource(R.string.tool_scheduler),
            body = stringResource(R.string.tool_scheduler_caveat),
            tone = BannerTone.INFO,
            iconRes = R.drawable.ic_info,
        )
        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it },
            label = { Text(stringResource(R.string.tool_scheduler_recipient_hint)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = minutes,
            onValueChange = { if (it.all(Char::isDigit)) minutes = it },
            label = { Text(stringResource(R.string.tool_scheduler_minutes_hint)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { if (onAddScheduled(phone, minutes)) phone = "" },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = WpiosMetrics.MinTouchTarget),
        ) {
            Text(stringResource(R.string.tool_scheduler_add))
        }
        Text(
            text = pluralStringResource(
                R.plurals.scheduled_count,
                state.scheduledMessages.size,
                state.scheduledMessages.size,
            ),
            style = MaterialTheme.typography.labelLarge,
            color = LocalWpiosColors.current.onSurfaceMuted,
        )
        if (state.scheduledMessages.isEmpty()) {
            Text(
                text = stringResource(R.string.tool_scheduler_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalWpiosColors.current.onSurfaceMuted,
            )
        } else {
            InsetGroup {
                state.scheduledMessages.forEachIndexed { idx, item ->
                    if (idx > 0) GroupDivider()
                    KeyValueRow(
                        label = BidiUtils.isolateLtr("${item.localWallTimeIso} • ${item.status.name}"),
                        value = BidiUtils.isolateLtr("${item.recipientDigest.take(12)} • ${item.strategy.name}"),
                        badge = {
                            TextButton(
                                onClick = { onCancelScheduled(item.id) },
                                modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
                            ) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AutoReplyTool(
    state: ControllerUiState,
    onAddRule: (String, String) -> Boolean,
    onRemoveRule: (String) -> Unit,
) {
    var pattern by remember { mutableStateOf("") }
    var reply by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12)) {
        NoticeBanner(
            title = stringResource(R.string.tool_auto_reply),
            body = stringResource(R.string.tool_autoreply_note),
            tone = BannerTone.INFO,
            iconRes = R.drawable.ic_info,
        )
        OutlinedTextField(
            value = pattern,
            onValueChange = { pattern = it },
            label = { Text(stringResource(R.string.tool_autoreply_pattern_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = reply,
            onValueChange = { reply = it },
            label = { Text(stringResource(R.string.tool_autoreply_reply_hint)) },
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = {
                if (onAddRule(pattern, reply)) {
                    pattern = ""
                    reply = ""
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = WpiosMetrics.MinTouchTarget),
        ) {
            Text(stringResource(R.string.tool_autoreply_add))
        }
        if (state.autoReplyRules.isEmpty()) {
            Text(
                text = stringResource(R.string.tool_autoreply_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalWpiosColors.current.onSurfaceMuted,
            )
        } else {
            InsetGroup {
                state.autoReplyRules.forEachIndexed { idx, rule ->
                    if (idx > 0) GroupDivider()
                    KeyValueRow(
                        label = rule.pattern,
                        value = rule.replyText,
                        badge = {
                            TextButton(
                                onClick = { onRemoveRule(rule.ruleId) },
                                modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
                            ) {
                                Text(stringResource(R.string.action_delete))
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun StickerManagerTool() {
    Column(verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12)) {
        NoticeBanner(
            title = stringResource(R.string.tool_stickers),
            body = stringResource(R.string.tool_sticker_spec),
            tone = BannerTone.INFO,
            iconRes = R.drawable.ic_info,
        )
        InsetGroup {
            KeyValueRow(
                label = stringResource(R.string.tool_stickers),
                value = stringResource(R.string.tool_sticker_providers),
            )
        }
    }
}

@Composable
private fun AvatarSearchTool(onOpenHttpsUrl: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12)) {
        NoticeBanner(
            title = stringResource(R.string.tool_avatar),
            body = stringResource(R.string.tool_avatar_privacy),
            tone = BannerTone.INFO,
            iconRes = R.drawable.ic_info,
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it; errorMsg = null },
            label = { Text(stringResource(R.string.tool_avatar_query_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        errorMsg?.let {
            NoticeBanner(
                title = stringResource(R.string.state_failed),
                body = stringResource(R.string.tool_invalid_input, it),
                tone = BannerTone.DANGER,
                iconRes = R.drawable.ic_error,
            )
        }
        Button(
            onClick = {
                when (val res = AvatarIntentHelper.buildWebSearchIntent(query)) {
                    is AvatarIntentResult.ExternalHttpsUrl -> onOpenHttpsUrl(res.url)
                    is AvatarIntentResult.Rejected -> errorMsg = res.reason
                    is AvatarIntentResult.LocalComposerSpec -> Unit
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = WpiosMetrics.MinTouchTarget),
        ) {
            Text(stringResource(R.string.tool_avatar_open_search))
        }
    }
}

@Composable
private fun MediaAndStatusTool() {
    var batchText by remember { mutableStateOf("90") }
    var videoMbText by remember { mutableStateOf("50") }
    var statusText by remember { mutableStateOf("") }
    var durationSecText by remember { mutableStateOf("180") }
    var autoSplit by remember { mutableStateOf(true) }
    var summary by remember { mutableStateOf<String?>(null) }
    val segmentsTemplate = stringResource(R.string.tool_status_segments_planned)

    Column(verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12)) {
        OutlinedTextField(
            value = batchText,
            onValueChange = { if (it.all(Char::isDigit)) batchText = it },
            label = { Text(stringResource(R.string.tool_media_batch_label)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = videoMbText,
            onValueChange = { if (it.all(Char::isDigit)) videoMbText = it },
            label = { Text(stringResource(R.string.tool_media_video_label)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = statusText,
            onValueChange = { statusText = it },
            label = { Text(stringResource(R.string.tool_status_text_hint)) },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = durationSecText,
            onValueChange = { if (it.all(Char::isDigit)) durationSecText = it },
            label = { Text(stringResource(R.string.tool_status_duration_hint)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.tool_status_autosplit),
                style = MaterialTheme.typography.bodyLarge,
                color = LocalWpiosColors.current.onSurface,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = autoSplit, onCheckedChange = { autoSplit = it })
        }
        Button(
            onClick = {
                val mediaRes = MediaLimitPolicy.assess(
                    requestedBatchCount = batchText.toIntOrNull() ?: 90,
                    requestedVideoMb = videoMbText.toIntOrNull() ?: 50,
                )
                val textRes = StatusSplitterPlan.checkTextStatus(statusText)
                val splitRes = StatusSplitterPlan.planVideo(
                    jobId = "preview-plan",
                    durationMs = (durationSecText.toLongOrNull() ?: 90L) * 1_000L,
                    sourceSizeBytes = 25L * 1024L * 1024L,
                    mimeCodec = "video/avc",
                    availableDiskBytes = 1024L * 1024L * 1024L,
                    availableHeapBytes = 128L * 1024L * 1024L,
                    autoSplitEnabled = autoSplit,
                )
                val splitText = when (splitRes) {
                    is StatusSplitterResult.DirectUpload -> splitRes.note
                    is StatusSplitterResult.SplitPlanned ->
                        String.format(segmentsTemplate, splitRes.segments.size, splitRes.disclosure)
                    is StatusSplitterResult.Rejected -> splitRes.reason
                }
                summary = "${mediaRes.disclosure}\n${textRes.disclosure}\n$splitText"
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = WpiosMetrics.MinTouchTarget),
        ) {
            Text(stringResource(R.string.tool_evaluate))
        }
        summary?.let {
            NoticeBanner(
                title = stringResource(R.string.tool_media_status),
                body = it,
                tone = BannerTone.INFO,
                iconRes = R.drawable.ic_info,
            )
        }
    }
}

@Composable
private fun VaultTool(
    state: ControllerUiState,
    onConfigurePin: (LockScope, String, String, String) -> Unit,
    onVerifyPin: (LockScope, String) -> Unit,
    onVerifyRecoveryAnswer: (LockScope, String) -> Unit,
    onEnrollBiometric: (LockScope) -> Unit,
    onUnlockBiometric: (LockScope) -> Unit,
    onLockNow: () -> Unit,
    onResetConfirmed: (LockScope) -> Unit,
) {
    var activeScope by remember { mutableStateOf(LockScope.APP_LOCK) }
    var pinInput by remember { mutableStateOf("") }
    var recoveryQ by remember { mutableStateOf("") }
    var recoveryA by remember { mutableStateOf("") }
    var recoveryVerifyInput by remember { mutableStateOf("") }
    var showResetConfirm by remember { mutableStateOf(false) }

    val vaultState = state.vaultStateFor(activeScope)
    val isLocked = state.isVaultLocked(activeScope)
    val recoveryVerified = activeScope in state.recoveryVerifiedScopes
    val savedRecoveryQuestion = state.recoveryQuestionFor(activeScope)
    val canModifyCredentials = ConfigCommitCoordinator.canModifyVaultCredentials(
        vaultState = vaultState,
        isLocked = isLocked,
        recoveryVerified = recoveryVerified,
    )
    val bioEnabled = if (activeScope == LockScope.APP_LOCK) state.biometricEnabledAppLock else state.biometricEnabledHideChat
    val bioFallback = if (activeScope == LockScope.APP_LOCK) state.biometricFallbackRequiredAppLock else state.biometricFallbackRequiredHideChat

    Column(verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12)) {
        NoticeBanner(
            title = stringResource(R.string.tool_vault),
            body = stringResource(R.string.tool_vault_keystore_note),
            tone = BannerTone.INFO,
            iconRes = R.drawable.ic_lock,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
        ) {
            FilterChip(
                selected = activeScope == LockScope.APP_LOCK,
                onClick = { activeScope = LockScope.APP_LOCK },
                label = { Text(stringResource(R.string.tool_vault_app_lock)) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = WpiosMetrics.MinTouchTarget),
            )
            FilterChip(
                selected = activeScope == LockScope.HIDE_CHAT,
                onClick = { activeScope = LockScope.HIDE_CHAT },
                label = { Text(stringResource(R.string.tool_vault_hide_chat)) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = WpiosMetrics.MinTouchTarget),
            )
        }
        InsetGroup {
            KeyValueRow(
                label = stringResource(
                    when (vaultState) {
                        VaultState.NOT_CONFIGURED -> R.string.state_not_configured
                        VaultState.CONFIGURED -> R.string.state_configured
                        VaultState.CORRUPTED_LOCKED -> R.string.state_corrupted_locked
                    },
                ),
                value = stringResource(if (isLocked) R.string.tool_vault_locked else R.string.tool_vault_unlocked),
            )
        }
        OutlinedTextField(
            value = pinInput,
            onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) pinInput = it },
            label = { Text(stringResource(R.string.tool_vault_pin_hint)) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = recoveryQ,
            onValueChange = { recoveryQ = it },
            label = { Text(stringResource(R.string.tool_vault_recovery_q_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = recoveryA,
            onValueChange = { recoveryA = it },
            label = { Text(stringResource(R.string.tool_vault_recovery_a_hint)) },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (!canModifyCredentials) {
            NoticeBanner(
                title = stringResource(R.string.tool_vault_locked),
                body = stringResource(R.string.tool_vault_auth_required),
                tone = BannerTone.WARNING,
                iconRes = R.drawable.ic_lock,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
        ) {
            Button(
                onClick = {
                    onConfigurePin(activeScope, pinInput, recoveryQ, recoveryA)
                    pinInput = ""
                    recoveryA = ""
                },
                enabled = canModifyCredentials,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = WpiosMetrics.MinTouchTarget),
            ) {
                Text(stringResource(R.string.tool_vault_set_pin))
            }
            OutlinedButton(
                onClick = {
                    onVerifyPin(activeScope, pinInput)
                    pinInput = ""
                },
                enabled = vaultState == VaultState.CONFIGURED,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = WpiosMetrics.MinTouchTarget),
            ) {
                Text(stringResource(R.string.tool_vault_verify_pin))
            }
        }
        if (vaultState == VaultState.CONFIGURED && !savedRecoveryQuestion.isNullOrBlank()) {
            SectionHeading(title = stringResource(R.string.tool_vault_recovery_section))
            InsetGroup {
                KeyValueRow(
                    label = stringResource(R.string.tool_vault_recovery_q_hint),
                    value = savedRecoveryQuestion,
                )
            }
            OutlinedTextField(
                value = recoveryVerifyInput,
                onValueChange = { recoveryVerifyInput = it },
                label = { Text(stringResource(R.string.tool_vault_recovery_a_hint)) },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(
                onClick = {
                    onVerifyRecoveryAnswer(activeScope, recoveryVerifyInput)
                    recoveryVerifyInput = ""
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = WpiosMetrics.MinTouchTarget),
            ) {
                Text(stringResource(R.string.tool_vault_verify_recovery))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
        ) {
            OutlinedButton(
                onClick = { onEnrollBiometric(activeScope) },
                enabled = vaultState == VaultState.CONFIGURED && !isLocked && !bioFallback,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = WpiosMetrics.MinTouchTarget),
            ) {
                Text(stringResource(R.string.action_enable_biometric))
            }
            OutlinedButton(
                onClick = { onUnlockBiometric(activeScope) },
                enabled = vaultState == VaultState.CONFIGURED && bioEnabled && !bioFallback,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = WpiosMetrics.MinTouchTarget),
            ) {
                Text(stringResource(R.string.action_use_biometric))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
        ) {
            OutlinedButton(
                onClick = onLockNow,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = WpiosMetrics.MinTouchTarget),
            ) {
                Text(stringResource(R.string.action_lock_now))
            }
            TextButton(
                onClick = { showResetConfirm = true },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = WpiosMetrics.MinTouchTarget),
            ) {
                Text(stringResource(R.string.action_reset_vault))
            }
        }

        SectionHeading(title = stringResource(R.string.tool_vault_side_channels))
        InsetGroup {
            HideChatSideChannelGuard.disclosures().forEachIndexed { idx, item ->
                if (idx > 0) GroupDivider()
                KeyValueRow(
                    label = BidiUtils.isolateLtr(item.channel.name),
                    value = item.disclosure,
                )
            }
        }

        SectionHeading(title = stringResource(R.string.tool_vault_bypass_checks))
        InsetGroup {
            AppLockBypassGuard.evaluateAll().forEachIndexed { idx, item ->
                if (idx > 0) GroupDivider()
                KeyValueRow(
                    label = BidiUtils.isolateLtr(item.vector.name),
                    value = item.controlSummary,
                )
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text(stringResource(R.string.tool_vault_reset_confirm_title)) },
            text = { Text(stringResource(R.string.tool_vault_reset_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        onResetConfirmed(activeScope)
                    },
                    modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showResetConfirm = false },
                    modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun WhoBlockedMeTool() {
    var consent by remember { mutableStateOf(false) }
    var photoMissing by remember { mutableStateOf(false) }
    var aboutMissing by remember { mutableStateOf(false) }
    var lastSeenHidden by remember { mutableStateOf(false) }
    var singleTick by remember { mutableStateOf(false) }
    var callFailed by remember { mutableStateOf(false) }
    var privacyRestricted by remember { mutableStateOf(false) }
    var poorNetwork by remember { mutableStateOf(false) }
    var resultText by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8)) {
        NoticeBanner(
            title = stringResource(R.string.tool_blocked_label),
            body = stringResource(R.string.tool_blocked_caveat),
            tone = BannerTone.WARNING,
            iconRes = R.drawable.ic_warning,
        )
        CheckboxRow(stringResource(R.string.tool_blocked_consent), consent) { consent = it }
        CheckboxRow(stringResource(R.string.tool_blocked_sig_photo), photoMissing) { photoMissing = it }
        CheckboxRow(stringResource(R.string.tool_blocked_sig_about), aboutMissing) { aboutMissing = it }
        CheckboxRow(stringResource(R.string.tool_blocked_sig_lastseen), lastSeenHidden) { lastSeenHidden = it }
        CheckboxRow(stringResource(R.string.tool_blocked_sig_tick), singleTick) { singleTick = it }
        CheckboxRow(stringResource(R.string.tool_blocked_sig_call), callFailed) { callFailed = it }
        CheckboxRow(stringResource(R.string.tool_blocked_fp_privacy), privacyRestricted) { privacyRestricted = it }
        CheckboxRow(stringResource(R.string.tool_blocked_fp_offline), poorNetwork) { poorNetwork = it }
        Button(
            onClick = {
                val report = WhoBlockedMeHeuristic.evaluate(
                    PassiveBlockSignals(
                        contactDigest = TargetVersion.sha256Hex("passive-review".encodeToByteArray()),
                        userConsentGiven = consent,
                        profilePhotoMissing = if (photoMissing) HeuristicSignalState.OBSERVED else HeuristicSignalState.UNKNOWN,
                        aboutMissing = if (aboutMissing) HeuristicSignalState.OBSERVED else HeuristicSignalState.UNKNOWN,
                        lastSeenHidden = if (lastSeenHidden) HeuristicSignalState.OBSERVED else HeuristicSignalState.UNKNOWN,
                        messagesStayedSingleTick = if (singleTick) HeuristicSignalState.OBSERVED else HeuristicSignalState.UNKNOWN,
                        callNeverConnected = if (callFailed) HeuristicSignalState.OBSERVED else HeuristicSignalState.UNKNOWN,
                        privacySettingsLikelyRestricted = privacyRestricted,
                        poorOrOfflineNetwork = poorNetwork,
                    ),
                )
                resultText = "${report.indicationLevel.name} (${report.observedSignalCount}/${report.knownSignalCount})\n${report.falsePositiveFactors.joinToString("\n")}"
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = WpiosMetrics.MinTouchTarget),
        ) {
            Text(stringResource(R.string.tool_blocked_evaluate))
        }
        resultText?.let {
            NoticeBanner(
                title = stringResource(R.string.tool_blocked_label),
                body = it,
                tone = BannerTone.INFO,
                iconRes = R.drawable.ic_info,
            )
        }
    }
}

@Composable
private fun CheckboxRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = WpiosMetrics.MinTouchTarget)
            .clickable(role = Role.Checkbox) { onChange(!checked) }
            .padding(vertical = WpiosMetrics.Space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = LocalWpiosColors.current.onSurface,
        )
    }
}

@Composable
private fun DualWhatsAppTool(state: ControllerUiState) {
    val status = remember(state.currentUserId, state.detectedProfiles) {
        DualAccountHelper.detectStatus(
            currentUserId = state.currentUserId,
            profiles = state.detectedProfiles,
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12)) {
        NoticeBanner(
            title = stringResource(R.string.tool_dual_wa),
            body = stringResource(R.string.tool_dual_note),
            tone = BannerTone.INFO,
            iconRes = R.drawable.ic_info,
        )
        InsetGroup {
            KeyValueRow(
                label = BidiUtils.isolateLtr("userId=${status.currentUserId}"),
                value = BidiUtils.isolateLtr("${status.mode.name} (${status.detectedProfileCount})"),
            )
            status.setupGuidanceSteps.forEachIndexed { idx, step ->
                GroupDivider()
                KeyValueRow(label = BidiUtils.isolateLtr("#${idx + 1}"), value = step)
            }
        }
    }
}

@Composable
private fun AntiBanPostureTool(state: ControllerUiState) {
    val exceptions = state.hookHealthByFeature.values.sumOf { it.failureCount }
    val degraded = state.hookHealthByFeature.values.count {
        it.status == HookStatus.DEGRADED || it.status == HookStatus.FAILED
    }
    val snapshot = SafetyPostureDashboard.evaluate(
        SafetyPostureInput(
            config = state.committedConfig,
            targetVerification = state.targetVerification,
            safeModeActive = state.safeModeActive,
            hookExceptionCount = exceptions,
            degradedPrivacyHookCount = degraded,
            rateLimitCapacity = 0,
            rateLimitDeniedCount = 0L,
            autoReplyLoopTrips = 0,
        ),
    )
    Column(verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12)) {
        NoticeBanner(
            title = stringResource(R.string.tool_antiban),
            body = stringResource(R.string.tool_antiban_note),
            tone = BannerTone.WARNING,
            iconRes = R.drawable.ic_shield,
        )
        InsetGroup {
            KeyValueRow(stringResource(R.string.tool_antiban_tier), BidiUtils.isolateLtr(snapshot.tier.name))
            GroupDivider()
            KeyValueRow(
                stringResource(R.string.tool_antiban_cert),
                BidiUtils.isolateLtr(snapshot.matchedCertPrefix ?: "-"),
            )
            GroupDivider()
            KeyValueRow(stringResource(R.string.tool_antiban_exceptions), snapshot.hookExceptionCount.toString())
            GroupDivider()
            KeyValueRow(stringResource(R.string.tool_antiban_degraded), snapshot.degradedPrivacyHookCount.toString())
            GroupDivider()
            KeyValueRow(stringResource(R.string.tool_antiban_ratelimit), snapshot.rateLimitDeniedCount.toString())
        }
    }
}

@Composable
private fun ForwardAdvisorTool(state: ControllerUiState) {
    var countText by remember { mutableStateOf("5") }
    var frequent by remember { mutableStateOf(false) }
    var resultText by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12)) {
        NoticeBanner(
            title = stringResource(R.string.tool_forward),
            body = stringResource(R.string.tool_forward_note),
            tone = BannerTone.WARNING,
            iconRes = R.drawable.ic_warning,
        )
        OutlinedTextField(
            value = countText,
            onValueChange = { if (it.all(Char::isDigit)) countText = it },
            label = { Text(stringResource(R.string.tool_forward_count_hint)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.tool_forward_frequent),
                style = MaterialTheme.typography.bodyLarge,
                color = LocalWpiosColors.current.onSurface,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = frequent, onCheckedChange = { frequent = it })
        }
        Button(
            onClick = {
                val res = ForwardLimitAdvisor.evaluateBatchForward(
                    requestedRecipients = countText.toIntOrNull() ?: 1,
                    isFrequentlyForwarded = frequent,
                    helperConfig = UnlimitedForwardHelperConfig(
                        enabled = state.committedConfig.isFeatureEnabled(FeatureId.UNLIMITED_CHATS_FORWARD),
                        riskAcknowledged = state.committedConfig.forwardLimitAckAccepted,
                    ),
                )
                resultText = when (res) {
                    is ForwardRiskWarning.WithinOfficialCap -> res.note
                    is ForwardRiskWarning.BlockedDefaultOff -> res.spamBanWarning
                    is ForwardRiskWarning.BlockedRequiresAck -> res.spamBanWarning
                    is ForwardRiskWarning.ExceedsCapAssistedBatch -> res.spamBanWarning
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = WpiosMetrics.MinTouchTarget),
        ) {
            Text(stringResource(R.string.tool_evaluate))
        }
        resultText?.let {
            NoticeBanner(
                title = stringResource(R.string.tool_forward),
                body = it,
                tone = BannerTone.INFO,
                iconRes = R.drawable.ic_info,
            )
        }
    }
}
