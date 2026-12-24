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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.mbios.line.R
import com.mbios.line.ui.components.KeyValueRow
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.state.ControllerViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolsScreen(
    uiState: ControllerUiState,
    viewModel: ControllerViewModel,
    onOpenLogViewer: () -> Unit,
) {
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
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.tools_title),
                style = MaterialTheme.typography.headlineMedium,
            )
        }

        // Log & Diagnostics entry row with WARN+ERROR count badge
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 64.dp)
                    .clickable(onClick = onOpenLogViewer),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.tools_logs_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.tools_logs_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (uiState.warnErrorCount > 0) {
                        Badge { Text(uiState.warnErrorCount.toString()) }
                    }
                }
            }
        }

        // Backup & restore
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.tools_backup_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.exportBackupLocal() },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) { Text(stringResource(R.string.action_export_local)) }
                        OutlinedButton(
                            onClick = { exportLauncher.launch("wpios-config.json") },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) { Text(stringResource(R.string.action_export_file)) }
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("application/json")) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) { Text(stringResource(R.string.action_import_backup)) }
                    }
                    Text(
                        text = stringResource(R.string.tools_backup_count, uiState.localBackups.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Config diff viewer
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.tools_diff_title, uiState.pendingChanges.size),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (uiState.pendingChanges.isEmpty()) {
                        Text(stringResource(R.string.home_pending_empty))
                    } else {
                        uiState.pendingChanges.forEach { change ->
                            Text(
                                text = change.toLogLine(),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            )
                        }
                    }
                }
            }
        }

        // Channel health & Root helper status
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.tools_channel_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    KeyValueRow(
                        label = stringResource(R.string.label_channel),
                        value = uiState.activeChannel.label,
                        monospace = true,
                    )
                    KeyValueRow(
                        label = stringResource(R.string.label_transition_reason),
                        value = uiState.channelReason,
                        monospace = true,
                    )
                    KeyValueRow(
                        label = stringResource(R.string.label_root_helper),
                        value = if (uiState.prefs.rootOptedIn) {
                            stringResource(R.string.state_enabled)
                        } else {
                            stringResource(R.string.state_disabled)
                        },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { viewModel.refreshDiagnostics() },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) { Text(stringResource(R.string.action_refresh)) }
                }
            }
        }

        // Advanced visible section (no hidden gestures/developer menus)
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.tools_advanced_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.openLsposedManager() },
                            enabled = uiState.lsposedManagerInstalled,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) { Text(stringResource(R.string.action_open_lsposed)) }
                        OutlinedButton(
                            onClick = { showResetConfirm = true },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) { Text(stringResource(R.string.action_reset_defaults)) }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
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
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showResetConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}
