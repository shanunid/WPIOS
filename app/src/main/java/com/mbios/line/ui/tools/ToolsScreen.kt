package com.mbios.line.ui.tools

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.mbios.line.R
import com.mbios.line.ui.components.DiffComparisonRow
import com.mbios.line.ui.components.HookHealthMeter
import com.mbios.line.ui.components.IosHairlineDivider
import com.mbios.line.ui.components.IosIconBadge
import com.mbios.line.ui.components.IosInsetSection
import com.mbios.line.ui.components.IosStatusPill
import com.mbios.line.ui.components.KeyValueRow
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.state.ControllerViewModel
import com.mbios.line.ui.theme.WpiosPrimitives
import com.mbios.line.ui.theme.WpiosTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolsScreen(
    uiState: ControllerUiState,
    viewModel: ControllerViewModel,
    onOpenLogViewer: () -> Unit,
) {
    val colors = WpiosTokens.colors
    val tokens = WpiosTokens.components
    var showResetConfirm by remember { mutableStateOf(false) }
    var phoneInput by remember { mutableStateOf("") }
    val xp = uiState.libxposedStatus

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> if (uri != null) viewModel.exportBackupToUri(uri) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) viewModel.importBackupFromUri(uri) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = tokens.screenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(tokens.sectionGap),
    ) {
        item {
            Spacer(modifier = Modifier.height(WpiosPrimitives.SpaceSm))
            Text(
                text = stringResource(R.string.tools_title),
                style = MaterialTheme.typography.displaySmall,
                color = colors.inkPrimary,
            )
        }

        // Live libxposed API 101/102 Service Telemetry Card
        item {
            IosInsetSection(header = stringResource(R.string.tools_libxposed_title)) {
                Column(
                    modifier = Modifier.padding(tokens.cardPadding),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            IosIconBadge(Icons.Rounded.Router, WpiosPrimitives.Green600)
                            Text(
                                text = xp.displayLabel,
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.inkPrimary,
                            )
                        }
                        IosStatusPill(
                            label = if (xp.bound) stringResource(R.string.state_enabled) else stringResource(R.string.state_inactive),
                            dotColor = if (xp.bound) colors.success else colors.warning,
                            containerColor = if (xp.bound) colors.successContainer else colors.warningContainer,
                            contentColor = if (xp.bound) colors.success else colors.warning,
                            pulse = xp.bound,
                        )
                    }
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(stringResource(R.string.label_channel), uiState.activeChannel.label, monospace = true)
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(stringResource(R.string.label_transition_reason), uiState.channelReason, monospace = true)
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(
                        stringResource(R.string.label_xposed_status),
                        if (xp.bound) "${xp.frameworkVersion} (API ${xp.apiVersion})" else stringResource(R.string.state_inactive),
                        monospace = true,
                    )
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(
                        stringResource(R.string.tools_remote_prefs),
                        if (xp.supportsRemotePrefs) stringResource(R.string.state_enabled) else stringResource(R.string.state_disabled),
                    )
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(
                        stringResource(R.string.tools_running_targets),
                        if (xp.runningTargets.isEmpty()) "0" else xp.runningTargets.joinToString { "PID ${it.pid}" },
                        monospace = true,
                    )
                    if (uiState.hookHealth.totalReported > 0) {
                        Spacer(modifier = Modifier.height(4.dp))
                        HookHealthMeter(
                            health = uiState.hookHealth,
                            activeLabel = stringResource(R.string.metric_active),
                            unsupportedLabel = stringResource(R.string.metric_unsupported),
                            errorsLabel = stringResource(R.string.metric_errors),
                            blockedLabel = stringResource(R.string.metric_blocked),
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.refreshDiagnostics() },
                            modifier = Modifier.defaultMinSize(minHeight = tokens.minTouchTarget),
                        ) { Text(stringResource(R.string.action_refresh)) }
                        if (xp.bound && !xp.isTargetInScope) {
                            Button(
                                onClick = { viewModel.requestTargetScope() },
                                modifier = Modifier.defaultMinSize(minHeight = tokens.minTouchTarget),
                            ) { Text(stringResource(R.string.action_request_scope)) }
                        }
                        if (xp.bound && xp.supportsHotReload && xp.isTargetRunning) {
                            Button(
                                onClick = { viewModel.triggerHotReload() },
                                enabled = !uiState.hotReloadRunning,
                                modifier = Modifier.defaultMinSize(minHeight = tokens.minTouchTarget),
                            ) {
                                if (uiState.hotReloadRunning) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                                } else {
                                    Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.padding(start = 4.dp))
                                    Text(stringResource(R.string.action_hot_reload))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Root-powered WhatsApp Quick Utilities
        item {
            IosInsetSection(header = stringResource(R.string.tools_quick_utils)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable(enabled = uiState.prefs.rootOptedIn) { viewModel.saveStatusesNow() }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IosIconBadge(Icons.Rounded.Download, WpiosPrimitives.Teal600)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.action_save_statuses), style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                        Text(
                            text = uiState.lastStatusSaveCount?.let { "$it files -> Pictures/WPIOS Status" }
                                ?: stringResource(R.string.tools_save_statuses_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.inkSecondary,
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = colors.inkTertiary)
                }
                IosHairlineDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable(enabled = uiState.prefs.rootOptedIn) { viewModel.applyHideMediaNow() }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IosIconBadge(Icons.Rounded.FolderOff, WpiosPrimitives.Purple600)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.action_apply_nomedia), style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                        Text(stringResource(R.string.tools_nomedia_desc), style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = colors.inkTertiary)
                }
            }
        }

        // Unsaved Number Direct Launcher
        item {
            IosInsetSection(header = stringResource(R.string.feat_unsaved_num_title)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = phoneInput,
                        onValueChange = { phoneInput = it },
                        label = { Text(stringResource(R.string.sub_phone_number_label)) },
                        singleLine = true,
                        shape = RoundedCornerShape(WpiosPrimitives.RadiusMd),
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = { viewModel.launchUnsavedChat(phoneInput) },
                        enabled = phoneInput.any { it.isDigit() },
                        shape = CircleShape,
                        modifier = Modifier.defaultMinSize(minHeight = 52.dp),
                    ) {
                        Icon(Icons.Rounded.Send, contentDescription = stringResource(R.string.action_open_chat), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // System Log Viewer Entry
        item {
            IosInsetSection(header = stringResource(R.string.tools_logs_title)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 64.dp)
                        .clickable(onClick = onOpenLogViewer)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IosIconBadge(Icons.Rounded.BugReport, WpiosPrimitives.Red400)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.tools_logs_title), style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                        Text(stringResource(R.string.tools_logs_desc), style = MaterialTheme.typography.bodyMedium, color = colors.inkSecondary)
                    }
                    if (uiState.warnErrorCount > 0) {
                        Surface(color = colors.danger, shape = CircleShape) {
                            Text(
                                text = uiState.warnErrorCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = colors.inkTertiary)
                }
            }
        }

        // Backup & Restore Studio
        item {
            IosInsetSection(header = stringResource(R.string.tools_backup_title)) {
                Column(
                    modifier = Modifier.padding(tokens.cardPadding),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        IosIconBadge(Icons.Rounded.Backup, WpiosPrimitives.Blue500)
                        Text(
                            text = stringResource(R.string.tools_backup_count, uiState.localBackups.size),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.inkPrimary,
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.exportBackupLocal() },
                            modifier = Modifier.defaultMinSize(minHeight = tokens.minTouchTarget),
                        ) { Text(stringResource(R.string.action_export_local)) }
                        OutlinedButton(
                            onClick = { exportLauncher.launch("wpios-config.json") },
                            modifier = Modifier.defaultMinSize(minHeight = tokens.minTouchTarget),
                        ) { Text(stringResource(R.string.action_export_file)) }
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("application/json")) },
                            modifier = Modifier.defaultMinSize(minHeight = tokens.minTouchTarget),
                        ) { Text(stringResource(R.string.action_import_backup)) }
                    }
                    uiState.localBackups.take(3).forEach { file ->
                        IosHairlineDivider(startInset = 0.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.restoreLocalBackup(file) }
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = file.name,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = colors.inkSecondary,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = stringResource(R.string.action_restore),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.accent,
                            )
                        }
                    }
                }
            }
        }

        // Pending Diff Inspector
        item {
            IosInsetSection(header = stringResource(R.string.tools_diff_title, uiState.pendingChanges.size)) {
                Column(
                    modifier = Modifier.padding(tokens.cardPadding),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        IosIconBadge(Icons.Rounded.CompareArrows, WpiosPrimitives.Teal600)
                        Text(
                            text = if (uiState.pendingChanges.isEmpty()) stringResource(R.string.home_pending_empty)
                            else stringResource(R.string.home_pending_title, uiState.pendingChanges.size),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.inkPrimary,
                        )
                    }
                    uiState.pendingChanges.forEach { change ->
                        DiffComparisonRow(change)
                    }
                }
            }
        }

        // Advanced Actions
        item {
            IosInsetSection(header = stringResource(R.string.tools_advanced_title)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable(enabled = uiState.lsposedManagerInstalled) { viewModel.openLsposedManager() }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IosIconBadge(Icons.Rounded.Extension, WpiosPrimitives.Indigo500)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.action_open_lsposed),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (uiState.lsposedManagerInstalled) colors.inkPrimary else colors.inkTertiary,
                        )
                        if (uiState.hookManagerPackage != null) {
                            Text(
                                text = uiState.hookManagerPackage,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = colors.inkTertiary,
                            )
                        }
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = colors.inkTertiary)
                }
                IosHairlineDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable { showResetConfirm = true }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IosIconBadge(Icons.Rounded.RestartAlt, WpiosPrimitives.Orange500)
                    Text(
                        text = stringResource(R.string.action_reset_defaults),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.danger,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(modifier = Modifier.height(tokens.bottomBarClearance))
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text(stringResource(R.string.action_reset_defaults)) },
            text = { Text(stringResource(R.string.tools_reset_confirm_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.resetToDefaults()
                        showResetConfirm = false
                    },
                    modifier = Modifier.defaultMinSize(minHeight = tokens.minTouchTarget),
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showResetConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = tokens.minTouchTarget),
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}
