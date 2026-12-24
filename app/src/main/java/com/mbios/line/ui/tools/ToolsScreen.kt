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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.mbios.line.ui.components.IosHairlineDivider
import com.mbios.line.ui.components.IosIconBadge
import com.mbios.line.ui.components.IosInsetSection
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

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) viewModel.exportBackupToUri(uri) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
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
                }
            }
        }

        item {
            IosInsetSection(header = stringResource(R.string.tools_diff_title, uiState.pendingChanges.size)) {
                Column(
                    modifier = Modifier.padding(tokens.cardPadding),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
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
                        Text(
                            text = change.toLogLine(),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = colors.inkSecondary,
                        )
                    }
                }
            }
        }

        item {
            IosInsetSection(header = stringResource(R.string.tools_channel_title)) {
                Column(modifier = Modifier.padding(tokens.cardPadding)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 8.dp),
                    ) {
                        IosIconBadge(Icons.Rounded.Router, WpiosPrimitives.Green600)
                        Text(stringResource(R.string.tools_channel_title), style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                    }
                    KeyValueRow(stringResource(R.string.label_channel), uiState.activeChannel.label, monospace = true)
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(stringResource(R.string.label_transition_reason), uiState.channelReason, monospace = true)
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(
                        stringResource(R.string.label_xposed_status),
                        if (uiState.xposedSelfActive) "API ${uiState.xposedApiVersion}" else stringResource(R.string.state_inactive),
                        monospace = true,
                    )
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(
                        stringResource(R.string.label_root_helper),
                        if (uiState.prefs.rootOptedIn) stringResource(R.string.state_enabled) else stringResource(R.string.state_disabled),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { viewModel.refreshDiagnostics() },
                        modifier = Modifier.defaultMinSize(minHeight = tokens.minTouchTarget),
                    ) { Text(stringResource(R.string.action_refresh)) }
                }
            }
        }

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
                    Text(
                        text = stringResource(R.string.action_open_lsposed),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (uiState.lsposedManagerInstalled) colors.inkPrimary else colors.inkTertiary,
                        modifier = Modifier.weight(1f),
                    )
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
