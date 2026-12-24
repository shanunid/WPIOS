package com.mbios.line.ui.home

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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.mbios.line.R
import com.mbios.line.core.ErrorCodes
import com.mbios.line.core.TargetVersion
import com.mbios.line.data.channel.ActiveChannel
import com.mbios.line.data.channel.ApplyState
import com.mbios.line.data.channel.SignatureStatus
import com.mbios.line.data.root.ModuleEnablement
import com.mbios.line.data.schema.FeatureCategory
import com.mbios.line.ui.components.ErrorDetailsCard
import com.mbios.line.ui.components.KeyValueRow
import com.mbios.line.ui.components.StatusBadge
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.state.ControllerViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    uiState: ControllerUiState,
    viewModel: ControllerViewModel,
    onOpenCategory: (FeatureCategory) -> Unit,
    onOpenLogs: (tag: String?, query: String?) -> Unit,
) {
    val masterCd = stringResource(R.string.feat_master_title)
    val canApply = uiState.versionReport.canActivate && uiState.applyState !is ApplyState.Waiting

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.home_title),
                style = MaterialTheme.typography.headlineMedium,
            )
        }

        // Master module switch card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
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
                            text = stringResource(R.string.feat_master_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = stringResource(R.string.feat_master_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Switch(
                        checked = uiState.draftConfig.masterEnabled == true,
                        onCheckedChange = { viewModel.toggleFeature("module.master_switch", it) },
                        modifier = Modifier.semantics { contentDescription = masterCd },
                    )
                }
            }
        }

        // Waiting spinner card
        if (uiState.applyState is ApplyState.Waiting) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        Column {
                            Text(
                                text = stringResource(R.string.apply_waiting_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = uiState.applyState.correlationId,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            )
                        }
                    }
                }
            }
        }

        // Restart required banner (names target app, Force stop button ONLY when root opted in)
        if (uiState.applyState is ApplyState.RestartRequired || !uiState.hotReloadSupported) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    ),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.restart_banner_title, TargetVersion.TARGET_APP_LABEL),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.restart_banner_body, TargetVersion.TARGET_PACKAGE),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (uiState.forceStopCompletedHint) {
                            Text(
                                text = stringResource(R.string.restart_reopen_hint),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else if (uiState.prefs.rootOptedIn) {
                            OutlinedButton(
                                onClick = { viewModel.forceStopTarget() },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            ) {
                                Text(stringResource(R.string.action_force_stop))
                            }
                        }
                    }
                }
            }
        }

        // Mandatory root warning card if permission was revoked after onboarding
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

        // Error cards with Details chip linking into LogViewer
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

        // Activation status card
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.home_activation_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        val activeLabel = when {
                            uiState.prefs.moduleDisabledInLsposed || uiState.moduleEnablement == ModuleEnablement.DISABLED ->
                                stringResource(R.string.state_disabled)
                            uiState.moduleEnablement == ModuleEnablement.ENABLED ->
                                stringResource(R.string.state_enabled)
                            else -> stringResource(R.string.state_unknown)
                        }
                        StatusBadge(
                            label = activeLabel,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    KeyValueRow(
                        label = stringResource(R.string.label_channel),
                        value = uiState.activeChannel.label,
                        monospace = true,
                    )
                    KeyValueRow(
                        label = stringResource(R.string.label_module_state),
                        value = uiState.moduleReportedState,
                        monospace = true,
                    )
                }
            }
        }

        // Target version card
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.home_version_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    KeyValueRow(
                        label = stringResource(R.string.label_target_package),
                        value = uiState.versionReport.packageName,
                        monospace = true,
                    )
                    KeyValueRow(
                        label = stringResource(R.string.label_expected_version),
                        value = uiState.versionReport.expectedVersion,
                        monospace = true,
                    )
                    KeyValueRow(
                        label = stringResource(R.string.label_detected_version),
                        value = uiState.versionReport.installedVersion
                            ?: stringResource(R.string.value_not_installed),
                        monospace = true,
                    )
                    KeyValueRow(
                        label = stringResource(R.string.label_reference_package),
                        value = "${TargetVersion.REFERENCE_PACKAGE} (${TargetVersion.REFERENCE_VERSION})",
                        monospace = true,
                    )
                }
            }
        }

        // Pending changes + Apply button
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.home_pending_title, uiState.pendingChanges.size),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (uiState.pendingChanges.isEmpty()) {
                        Text(
                            text = stringResource(R.string.home_pending_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        uiState.pendingChanges.take(6).forEach { change ->
                            Text(
                                text = change.toLogLine(),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            )
                        }
                    }
                    Button(
                        onClick = { viewModel.applyPendingConfig() },
                        enabled = canApply,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text(stringResource(R.string.action_apply_changes))
                    }
                }
            }
        }

        // Category quick links
        item {
            Text(
                text = stringResource(R.string.home_quick_links),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FeatureCategory.entries.forEach { category ->
                    AssistChip(
                        onClick = { onOpenCategory(category) },
                        label = { Text(stringResource(category.labelRes)) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
