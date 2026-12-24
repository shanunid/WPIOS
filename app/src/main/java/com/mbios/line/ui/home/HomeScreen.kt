package com.mbios.line.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.mbios.line.R
import com.mbios.line.core.ErrorCodes
import com.mbios.line.core.TargetVersion
import com.mbios.line.data.channel.ActiveChannel
import com.mbios.line.data.channel.ApplyState
import com.mbios.line.data.channel.SignatureStatus
import com.mbios.line.data.schema.FeatureCategory
import com.mbios.line.ui.components.ErrorDetailsCard
import com.mbios.line.ui.components.IosHairlineDivider
import com.mbios.line.ui.components.IosIconBadge
import com.mbios.line.ui.components.IosInsetSection
import com.mbios.line.ui.components.IosLiveChatPreview
import com.mbios.line.ui.components.IosStatusPill
import com.mbios.line.ui.components.IosSwitch
import com.mbios.line.ui.components.KeyValueRow
import com.mbios.line.ui.components.WpiosBrandMark
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.state.ControllerViewModel
import com.mbios.line.ui.theme.WpiosPrimitives
import com.mbios.line.ui.theme.WpiosTokens

@Composable
fun HomeScreen(
    uiState: ControllerUiState,
    viewModel: ControllerViewModel,
    onOpenCategory: (FeatureCategory) -> Unit,
    onOpenLogs: (tag: String?, query: String?) -> Unit,
) {
    val colors = WpiosTokens.colors
    val tokens = WpiosTokens.components
    val masterCd = stringResource(R.string.feat_master_title)
    val canApply = uiState.versionReport.canActivate && uiState.applyState !is ApplyState.Waiting

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = tokens.screenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(tokens.sectionGap),
    ) {
        item {
            Spacer(modifier = Modifier.height(WpiosPrimitives.SpaceSm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.displaySmall,
                        color = colors.inkPrimary,
                    )
                    Text(
                        text = stringResource(R.string.home_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkSecondary,
                    )
                }
                IconButton(
                    onClick = { viewModel.refreshDiagnostics() },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.action_refresh),
                        tint = colors.accent,
                    )
                }
            }
        }

        // Gradient Hero Master Switch Card with 3 live status tiles
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(colors.heroStart, colors.heroEnd)))
                    .padding(WpiosPrimitives.SpaceXl),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(WpiosPrimitives.SpaceMd)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            WpiosBrandMark(size = 44.dp)
                            Column {
                                Text(
                                    text = stringResource(R.string.feat_master_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                )
                                Text(
                                    text = if (uiState.xposedSelfActive) {
                                        "LSPosed / Vector API ${uiState.xposedApiVersion}"
                                    } else {
                                        stringResource(R.string.home_xposed_inactive)
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.85f),
                                )
                            }
                        }
                        IosSwitch(
                            checked = uiState.draftConfig.masterEnabled == true,
                            onCheckedChange = { viewModel.toggleFeature("module.master_switch", it) },
                            contentDescriptionLabel = masterCd,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HeroMiniStat(
                            label = "Root",
                            value = if (uiState.prefs.rootOptedIn) stringResource(R.string.state_enabled) else stringResource(R.string.state_required),
                            ok = uiState.prefs.rootOptedIn,
                            modifier = Modifier.weight(1f),
                        )
                        HeroMiniStat(
                            label = "Xposed",
                            value = if (uiState.xposedSelfActive) "API ${uiState.xposedApiVersion}" else stringResource(R.string.state_inactive),
                            ok = uiState.xposedSelfActive,
                            modifier = Modifier.weight(1f),
                        )
                        HeroMiniStat(
                            label = "Target",
                            value = uiState.versionReport.installedVersion ?: stringResource(R.string.value_not_installed),
                            ok = uiState.versionReport.canActivate,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (uiState.applyState is ApplyState.Waiting) {
            item {
                Surface(
                    shape = RoundedCornerShape(tokens.cardRadius),
                    color = colors.card,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(tokens.cardPadding),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = colors.accent)
                        Column {
                            Text(stringResource(R.string.apply_waiting_title), style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = uiState.applyState.correlationId,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = colors.inkTertiary,
                            )
                        }
                    }
                }
            }
        }

        if (uiState.applyState is ApplyState.RestartRequired || !uiState.hotReloadSupported) {
            item {
                Surface(
                    shape = RoundedCornerShape(tokens.cardRadius),
                    color = colors.warningContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(tokens.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.restart_banner_title, TargetVersion.TARGET_APP_LABEL),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.warning,
                        )
                        Text(
                            text = stringResource(R.string.restart_banner_body, TargetVersion.TARGET_PACKAGE),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.inkPrimary,
                        )
                        if (uiState.forceStopCompletedHint) {
                            Text(
                                text = stringResource(R.string.restart_reopen_hint),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.accent,
                            )
                        } else if (uiState.prefs.rootOptedIn) {
                            OutlinedButton(
                                onClick = { viewModel.forceStopTarget() },
                                modifier = Modifier.defaultMinSize(minHeight = tokens.minTouchTarget),
                            ) {
                                Text(stringResource(R.string.action_force_stop))
                            }
                        }
                    }
                }
            }
        }

        if (!uiState.prefs.rootOptedIn) {
            item {
                ErrorDetailsCard(
                    title = stringResource(R.string.onboarding_root_title),
                    message = stringResource(R.string.onboarding_root_denied_msg),
                    errorCode = ErrorCodes.ROOT_SHELL_UNAVAILABLE,
                    onDetailsClick = { onOpenLogs("ROOT", ErrorCodes.ROOT_SHELL_UNAVAILABLE) },
                )
            }
        }

        if (!uiState.versionReport.canActivate) {
            item {
                val code = uiState.versionReport.errorCode ?: ErrorCodes.VERSION_TARGET_MISMATCH
                ErrorDetailsCard(
                    title = stringResource(R.string.err_version_title),
                    message = stringResource(
                        R.string.err_version_body,
                        uiState.versionReport.installedVersion ?: stringResource(R.string.value_not_installed),
                        uiState.versionReport.expectedVersion,
                    ),
                    errorCode = code,
                    onDetailsClick = { onOpenLogs("VERSION", code) },
                )
            }
        }

        if (uiState.signatureStatus == SignatureStatus.MISMATCH) {
            item {
                ErrorDetailsCard(
                    title = stringResource(R.string.err_signature_title),
                    message = stringResource(R.string.err_signature_body),
                    errorCode = ErrorCodes.SIGNATURE_MODULE_MISMATCH,
                    onDetailsClick = { onOpenLogs("SIGNATURE", ErrorCodes.SIGNATURE_MODULE_MISMATCH) },
                )
            }
        }

        if (uiState.activeChannel != ActiveChannel.PROVIDER) {
            item {
                ErrorDetailsCard(
                    title = stringResource(R.string.err_channel_title),
                    message = stringResource(R.string.err_channel_body, uiState.activeChannel.label, uiState.channelReason),
                    errorCode = uiState.channelReason,
                    onDetailsClick = { onOpenLogs("CHANNEL", uiState.channelReason) },
                )
            }
        }

        if (uiState.applyState is ApplyState.Failed) {
            item {
                ErrorDetailsCard(
                    title = stringResource(R.string.err_apply_title),
                    message = uiState.applyState.detail ?: stringResource(R.string.err_apply_body),
                    errorCode = uiState.applyState.errorCode,
                    onDetailsClick = { onOpenLogs("APPLY", uiState.applyState.errorCode) },
                )
            }
        } else if (uiState.applyState is ApplyState.Pending) {
            item {
                ErrorDetailsCard(
                    title = stringResource(R.string.err_pending_title),
                    message = stringResource(R.string.err_pending_body),
                    errorCode = ErrorCodes.CHANNEL_ACK_TIMEOUT,
                    onDetailsClick = { onOpenLogs("APPLY", ErrorCodes.CHANNEL_ACK_TIMEOUT) },
                )
            }
        }

        item {
            IosLiveChatPreview(
                config = uiState.draftConfig,
                incomingSample = stringResource(R.string.preview_msg_incoming),
                outgoingSample = stringResource(R.string.preview_msg_outgoing),
                editedLabel = stringResource(R.string.preview_edited_label),
            )
        }

        item {
            IosInsetSection(header = stringResource(R.string.home_pending_title, uiState.pendingChanges.size)) {
                Column(
                    modifier = Modifier.padding(tokens.cardPadding),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (uiState.pendingChanges.isEmpty()) {
                        Text(
                            text = stringResource(R.string.home_pending_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.inkSecondary,
                        )
                    } else {
                        uiState.pendingChanges.take(5).forEach { change ->
                            Text(
                                text = change.toLogLine(),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = colors.inkPrimary,
                            )
                        }
                    }
                    Button(
                        onClick = { viewModel.applyPendingConfig() },
                        enabled = canApply,
                        shape = RoundedCornerShape(WpiosPrimitives.RadiusMd),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = tokens.minTouchTarget),
                    ) {
                        Text(stringResource(R.string.action_apply_changes), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }

        item {
            Text(
                text = stringResource(R.string.home_quick_links).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkTertiary,
                modifier = Modifier.padding(start = 16.dp, bottom = 6.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FeatureCategory.entries.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowItems.forEach { cat ->
                            CategoryTile(
                                category = cat,
                                onClick = { onOpenCategory(cat) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        item {
            IosInsetSection(header = stringResource(R.string.home_version_title)) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    KeyValueRow(stringResource(R.string.label_target_package), uiState.versionReport.packageName, monospace = true)
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(stringResource(R.string.label_expected_version), uiState.versionReport.expectedVersion, monospace = true)
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(
                        stringResource(R.string.label_detected_version),
                        uiState.versionReport.installedVersion ?: stringResource(R.string.value_not_installed),
                        monospace = true,
                    )
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(
                        stringResource(R.string.label_reference_package),
                        "${TargetVersion.REFERENCE_PACKAGE} (${TargetVersion.REFERENCE_VERSION})",
                        monospace = true,
                    )
                    IosHairlineDivider(startInset = 0.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.label_channel), style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
                        IosStatusPill(
                            label = uiState.activeChannel.label,
                            dotColor = if (uiState.activeChannel == ActiveChannel.PROVIDER) colors.success else colors.warning,
                            containerColor = if (uiState.activeChannel == ActiveChannel.PROVIDER) colors.successContainer else colors.warningContainer,
                            contentColor = if (uiState.activeChannel == ActiveChannel.PROVIDER) colors.success else colors.warning,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(tokens.bottomBarClearance))
        }
    }
}

@Composable
private fun HeroMiniStat(
    label: String,
    value: String,
    ok: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = Color.White.copy(alpha = 0.16f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (ok) WpiosPrimitives.Green400 else WpiosPrimitives.Orange500),
                )
                Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
            }
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CategoryTile(
    category: FeatureCategory,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WpiosTokens.colors
    val (icon: ImageVector, tint: Color) = when (category) {
        FeatureCategory.INTERFACE -> Icons.Rounded.Palette to WpiosPrimitives.Blue500
        FeatureCategory.PRIVACY -> Icons.Rounded.Security to WpiosPrimitives.Green600
        FeatureCategory.MESSAGING -> Icons.Rounded.ChatBubble to WpiosPrimitives.Orange500
        FeatureCategory.ACCOUNT -> Icons.Rounded.Shield to WpiosPrimitives.Red400
        FeatureCategory.MODULE -> Icons.Rounded.Extension to WpiosPrimitives.Indigo500
    }
    Surface(
        color = colors.card,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .defaultMinSize(minHeight = 68.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IosIconBadge(icon = icon, tint = tint)
            Text(
                text = stringResource(category.labelRes),
                style = MaterialTheme.typography.titleMedium,
                color = colors.inkPrimary,
                maxLines = 2,
            )
        }
    }
}
