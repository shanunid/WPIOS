package com.mbios.line.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.CheckCircle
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mbios.line.R
import com.mbios.line.core.ErrorCodes
import com.mbios.line.core.TargetVersion
import com.mbios.line.data.channel.ActiveChannel
import com.mbios.line.data.channel.ApplyState
import com.mbios.line.data.channel.SignatureStatus
import com.mbios.line.data.schema.FeatureCategory
import com.mbios.line.data.schema.PresetCatalog
import com.mbios.line.ui.components.DiffComparisonRow
import com.mbios.line.ui.components.ErrorDetailsCard
import com.mbios.line.ui.components.HookHealthMeter
import com.mbios.line.ui.components.IosHairlineDivider
import com.mbios.line.ui.components.IosIconBadge
import com.mbios.line.ui.components.IosInsetSection
import com.mbios.line.ui.components.IosStatusPill
import com.mbios.line.ui.components.IosSwitch
import com.mbios.line.ui.components.IphoneFrameMockup
import com.mbios.line.ui.components.KeyValueRow
import com.mbios.line.ui.components.PulsingDot
import com.mbios.line.ui.components.QuickPresetCard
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
    onOpenStudio: () -> Unit,
    onOpenLogs: (tag: String?, query: String?) -> Unit,
) {
    val colors = WpiosTokens.colors
    val tokens = WpiosTokens.components
    val masterCd = stringResource(R.string.feat_master_title)
    val canApply = uiState.versionReport.canActivate && uiState.applyState !is ApplyState.Waiting
    val xp = uiState.libxposedStatus

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = tokens.screenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(tokens.sectionGap),
    ) {
        // Expressive header with active feature counter & quick refresh
        item {
            Spacer(modifier = Modifier.height(WpiosPrimitives.SpaceSm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.displaySmall,
                            color = colors.inkPrimary,
                        )
                        Surface(
                            color = colors.accentContainer,
                            shape = CircleShape,
                        ) {
                            Text(
                                text = "API 102",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onAccentContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.home_active_summary, uiState.totalActiveFeatures),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkSecondary,
                    )
                }
                Surface(
                    color = colors.card,
                    shape = CircleShape,
                    border = BorderStroke(0.5.dp, colors.cardBorder),
                ) {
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
        }

        // Mesh-gradient Hero Command Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(colors.heroStart, colors.heroMid, colors.heroEnd),
                        ),
                    )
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
                            WpiosBrandMark(
                                size = 48.dp,
                                style = uiState.draftConfig.normalized().interfaceConfig?.appIconStyle ?: "ios_blue",
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.feat_master_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    PulsingDot(
                                        color = if (xp.bound) WpiosPrimitives.Green400 else WpiosPrimitives.Orange500,
                                        active = xp.bound,
                                        size = 7.dp,
                                    )
                                    Text(
                                        text = if (xp.bound) {
                                            "${xp.frameworkName.ifBlank { "libxposed" }} API ${xp.apiVersion}"
                                        } else {
                                            stringResource(R.string.home_xposed_inactive)
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.88f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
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
                            label = stringResource(R.string.stat_root),
                            value = if (uiState.prefs.rootOptedIn) stringResource(R.string.state_enabled) else stringResource(R.string.state_required),
                            ok = uiState.prefs.rootOptedIn,
                            modifier = Modifier.weight(1f),
                        )
                        HeroMiniStat(
                            label = stringResource(R.string.stat_scope),
                            value = when {
                                xp.bound && xp.isTargetInScope -> stringResource(R.string.state_enabled)
                                xp.bound -> stringResource(R.string.state_required)
                                else -> stringResource(R.string.state_inactive)
                            },
                            ok = xp.bound && xp.isTargetInScope,
                            modifier = Modifier.weight(1f),
                        )
                        HeroMiniStat(
                            label = stringResource(R.string.stat_target),
                            value = uiState.versionReport.installedVersion ?: stringResource(R.string.value_not_installed),
                            ok = uiState.versionReport.canActivate,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    // Contextual one-tap action bar right inside hero
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when {
                            xp.bound && !xp.isTargetInScope -> {
                                Surface(
                                    color = Color.White,
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CircleShape)
                                        .clickable { viewModel.requestTargetScope() },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Rounded.Extension, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(R.string.action_request_scope),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.accent,
                                        )
                                    }
                                }
                            }
                            xp.bound && xp.supportsHotReload && xp.isTargetRunning -> {
                                Surface(
                                    color = Color.White.copy(alpha = 0.2f),
                                    shape = CircleShape,
                                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CircleShape)
                                        .clickable(enabled = !uiState.hotReloadRunning) { viewModel.triggerHotReload() },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (uiState.hotReloadRunning) {
                                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = Color.White)
                                        } else {
                                            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(R.string.action_hot_reload),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = Color.White,
                                        )
                                    }
                                }
                            }
                            uiState.lsposedManagerInstalled -> {
                                Surface(
                                    color = Color.White.copy(alpha = 0.2f),
                                    shape = CircleShape,
                                    border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CircleShape)
                                        .clickable { viewModel.openLsposedManager() },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Rounded.Extension, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(R.string.action_open_lsposed),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        Surface(
                            color = Color.White.copy(alpha = 0.16f),
                            shape = CircleShape,
                            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.3f)),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onOpenStudio),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.nav_studio),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Live sync feedback card (positive green for Applied & AppliedRemoteSaved!)
        when (val st = uiState.applyState) {
            is ApplyState.Waiting -> {
                item {
                    Surface(
                        shape = RoundedCornerShape(tokens.cardRadius),
                        color = colors.card,
                        border = BorderStroke(0.5.dp, colors.cardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(tokens.cardPadding),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = colors.accent)
                            Column {
                                Text(stringResource(R.string.apply_waiting_title), style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                                Text(
                                    text = st.correlationId.take(18),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = colors.inkTertiary,
                                )
                            }
                        }
                    }
                }
            }
            is ApplyState.Applied -> {
                item {
                    Surface(
                        shape = RoundedCornerShape(tokens.cardRadius),
                        color = colors.successContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = colors.success)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.apply_success_live, st.durationMs),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.success,
                                )
                                if (!st.hookSummary.isNullOrBlank()) {
                                    Text(
                                        text = st.hookSummary,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = colors.inkPrimary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            is ApplyState.AppliedRemoteSaved -> {
                item {
                    Surface(
                        shape = RoundedCornerShape(tokens.cardRadius),
                        color = colors.successContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = colors.success)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.apply_success_synced),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.success,
                                )
                                Text(
                                    text = "${st.channelLabel} · ${st.detail}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = colors.inkPrimary,
                                )
                            }
                        }
                    }
                }
            }
            is ApplyState.RestartRequired -> {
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
            is ApplyState.Failed -> {
                item {
                    ErrorDetailsCard(
                        title = stringResource(R.string.err_apply_title),
                        message = st.detail ?: stringResource(R.string.err_apply_body),
                        errorCode = st.errorCode,
                        onDetailsClick = { onOpenLogs("APPLY", st.errorCode) },
                    )
                }
            }
            is ApplyState.Pending -> {
                item {
                    ErrorDetailsCard(
                        title = stringResource(R.string.err_pending_title),
                        message = stringResource(R.string.err_pending_body),
                        errorCode = ErrorCodes.CHANNEL_ACK_TIMEOUT,
                        onDetailsClick = { onOpenLogs("APPLY", ErrorCodes.CHANNEL_ACK_TIMEOUT) },
                    )
                }
            }
            ApplyState.Idle -> Unit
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

        // One-Tap Quick Profiles Carousel
        item {
            Text(
                text = stringResource(R.string.home_presets_title).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = colors.inkTertiary,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PresetCatalog.ALL.forEachIndexed { idx, preset ->
                    val gradient = when (idx) {
                        0 -> listOf(Color(0xFF1E293B), Color(0xFF334155))
                        1 -> listOf(Color(0xFF007AFF), Color(0xFF5856D6))
                        2 -> listOf(Color(0xFF09090B), Color(0xFF27272A))
                        else -> listOf(Color(0xFF047857), Color(0xFF0D9488))
                    }
                    QuickPresetCard(
                        badge = preset.badge,
                        title = stringResource(preset.titleRes),
                        subtitle = stringResource(preset.subtitleRes),
                        selected = uiState.activePresetId == preset.id,
                        gradient = gradient,
                        onClick = { viewModel.applyPreset(preset) },
                    )
                }
            }
        }

        // Live realistic iPhone preview mockup
        item {
            IphoneFrameMockup(
                config = uiState.draftConfig,
                incomingSample = stringResource(R.string.preview_msg_incoming),
                outgoingSample = stringResource(R.string.preview_msg_outgoing),
                editedLabel = stringResource(R.string.preview_edited_label),
                onlineLabel = stringResource(R.string.preview_online_label),
                hiddenLabel = stringResource(R.string.preview_hidden_label),
                typingPlaceholder = stringResource(R.string.preview_composer_hint),
            )
        }

        // Hook health telemetry summary (shown when reported)
        if (uiState.hookHealth.totalReported > 0) {
            item {
                IosInsetSection(header = stringResource(R.string.home_hook_health_title)) {
                    Column(modifier = Modifier.padding(tokens.cardPadding)) {
                        HookHealthMeter(
                            health = uiState.hookHealth,
                            activeLabel = stringResource(R.string.metric_active),
                            unsupportedLabel = stringResource(R.string.metric_unsupported),
                            errorsLabel = stringResource(R.string.metric_errors),
                            blockedLabel = stringResource(R.string.metric_blocked),
                        )
                    }
                }
            }
        }

        // Pending changes card with clean Before -> After rows
        if (uiState.pendingChanges.isNotEmpty()) {
            item {
                IosInsetSection(header = stringResource(R.string.home_pending_title, uiState.pendingChanges.size)) {
                    Column(
                        modifier = Modifier.padding(tokens.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        uiState.pendingChanges.take(5).forEach { change ->
                            DiffComparisonRow(change)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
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
        }

        // Category grid with active counters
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
                            val (enabled, total) = uiState.activeCountFor(cat)
                            CategoryTile(
                                category = cat,
                                countLabel = "$enabled / $total",
                                onClick = { onOpenCategory(cat) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // Environment & channel status summary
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
                        val isHealthy = uiState.activeChannel == ActiveChannel.LIBXPOSED_REMOTE_PREFS ||
                            uiState.activeChannel == ActiveChannel.PROVIDER
                        IosStatusPill(
                            label = uiState.activeChannel.label,
                            dotColor = if (isHealthy) colors.success else colors.warning,
                            containerColor = if (isHealthy) colors.successContainer else colors.warningContainer,
                            contentColor = if (isHealthy) colors.success else colors.warning,
                            pulse = uiState.activeChannel == ActiveChannel.LIBXPOSED_REMOTE_PREFS,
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
        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.18f)),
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
                Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f), maxLines = 1)
            }
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CategoryTile(
    category: FeatureCategory,
    countLabel: String,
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
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(0.5.dp, colors.cardBorder),
        modifier = modifier
            .defaultMinSize(minHeight = 76.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IosIconBadge(icon = icon, tint = tint)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(category.labelRes),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = countLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.inkTertiary,
                )
            }
        }
    }
}
