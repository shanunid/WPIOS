package com.mbios.line.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.mbios.line.R
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.HookStatus
import com.mbios.line.contract.TargetVerificationResult
import com.mbios.line.contract.TargetVersion
import com.mbios.line.data.platform.BidiUtils
import com.mbios.line.data.root.RootCheckResult
import com.mbios.line.ui.components.BannerTone
import com.mbios.line.ui.components.GroupDivider
import com.mbios.line.ui.components.InsetGroup
import com.mbios.line.ui.components.KeyValueRow
import com.mbios.line.ui.components.NoticeBanner
import com.mbios.line.ui.components.PendingSpinner
import com.mbios.line.ui.components.SectionHeading
import com.mbios.line.ui.components.StatusPill
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.strings.StringLookups
import com.mbios.line.ui.theme.LocalWpiosColors
import com.mbios.line.ui.theme.WpiosMetrics

@Composable
fun HomeScreen(
    state: ControllerUiState,
    onRefresh: () -> Unit,
    onToggleMaster: (Boolean) -> Unit,
    onTestAck: () -> Unit,
    onForceStopConfirmed: (userId: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalWpiosColors.current
    var showForceStopDialog by remember { mutableStateOf(false) }
    var userIdInput by remember { mutableStateOf("0") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(WpiosMetrics.Space16),
        verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12),
    ) {
        Text(
            text = stringResource(R.string.home_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.onSurface,
        )

        if (state.safeModeActive) {
            NoticeBanner(
                title = stringResource(R.string.home_safe_mode_title),
                body = stringResource(R.string.home_safe_mode_body),
                tone = BannerTone.DANGER,
                iconRes = R.drawable.ic_warning,
            )
        }

        if (state.hasPrivacyAlert) {
            NoticeBanner(
                title = stringResource(R.string.home_privacy_alert_title),
                body = stringResource(R.string.home_privacy_alert_body),
                tone = BannerTone.WARNING,
                iconRes = R.drawable.ic_shield,
            )
        }

        if (state.xposedStatus.debugCoexistenceWarning) {
            NoticeBanner(
                title = stringResource(R.string.coexistence_warning_title),
                body = stringResource(R.string.coexistence_warning_body),
                tone = BannerTone.DANGER,
                iconRes = R.drawable.ic_warning,
            )
        }

        state.lastAckFailure?.let { failure ->
            NoticeBanner(
                title = BidiUtils.isolateLtr(failure.code.name),
                body = if (failure.code == ErrorCode.CHANNEL_ACK_TIMEOUT) {
                    stringResource(R.string.home_ack_timeout_banner)
                } else {
                    stringResource(StringLookups.errorMessage(failure.code))
                },
                tone = BannerTone.DANGER,
                iconRes = R.drawable.ic_error,
                action = {
                    OutlinedButton(
                        onClick = onTestAck,
                        enabled = !state.masterPendingAck,
                        modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
                    ) {
                        Text(text = stringResource(R.string.action_retry))
                    }
                },
            )
        }

        // Non-optimistic Master Switch (reverts on failure / CHANNEL_ACK_TIMEOUT)
        InsetGroup {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = WpiosMetrics.MinTouchTarget)
                    .padding(WpiosMetrics.Space16),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.home_master_switch),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.home_master_switch_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceMuted,
                    )
                }
                if (state.masterPendingAck) {
                    PendingSpinner(contentDescription = stringResource(R.string.cd_toggle_pending))
                } else {
                    Switch(
                        checked = state.committedConfig.masterEnabled,
                        onCheckedChange = onToggleMaster,
                    )
                }
            }
        }

        SectionHeading(title = stringResource(R.string.home_health_summary))
        InsetGroup {
            val targetOk = state.targetVerification is TargetVerificationResult.Verified
            KeyValueRow(
                label = stringResource(R.string.home_status_target),
                value = BidiUtils.isolateLtr("${TargetVersion.PACKAGE_NAME} ${TargetVersion.VERSION_NAME}"),
                badge = {
                    StatusPill(
                        label = stringResource(if (targetOk) R.string.state_verified else R.string.state_failed),
                        containerColor = if (targetOk) colors.positiveContainer else colors.dangerContainer,
                        contentColor = if (targetOk) colors.positive else colors.danger,
                    )
                },
            )
            GroupDivider()
            val rootOk = state.rootStatus is RootCheckResult.Granted
            KeyValueRow(
                label = stringResource(R.string.home_status_root),
                value = stringResource(if (rootOk) R.string.home_root_granted else R.string.home_root_denied),
                badge = {
                    StatusPill(
                        label = stringResource(if (rootOk) R.string.state_verified else R.string.state_missing),
                        containerColor = if (rootOk) colors.positiveContainer else colors.dangerContainer,
                        contentColor = if (rootOk) colors.positive else colors.danger,
                    )
                },
            )
            GroupDivider()
            val fwBound = state.xposedStatus.bound
            KeyValueRow(
                label = stringResource(R.string.home_status_framework),
                value = when {
                    fwBound -> stringResource(
                        R.string.home_framework_bound,
                        state.xposedStatus.frameworkName.ifBlank { "libxposed" },
                        state.xposedStatus.apiVersion,
                    )
                    state.rootFallbackLspDirFound -> stringResource(R.string.home_framework_fallback_hint)
                    else -> stringResource(R.string.home_framework_unbound)
                },
                badge = {
                    StatusPill(
                        label = stringResource(if (fwBound) R.string.state_verified else R.string.state_missing),
                        containerColor = if (fwBound) colors.positiveContainer else colors.warningContainer,
                        contentColor = if (fwBound) colors.positive else colors.warning,
                    )
                },
            )
            GroupDivider()
            val scopeOk = TargetVersion.PACKAGE_NAME in state.xposedStatus.scope
            KeyValueRow(
                label = stringResource(R.string.home_status_scope),
                value = stringResource(if (scopeOk) R.string.home_scope_ok else R.string.home_scope_missing),
            )
            GroupDivider()
            val ack = state.lastVerifiedAck
            KeyValueRow(
                label = stringResource(R.string.home_status_ack),
                value = if (ack != null) {
                    stringResource(
                        R.string.home_ack_verified_meta,
                        ack.revision,
                        BidiUtils.isolateLtr(ack.appliedHash.take(10)),
                        BidiUtils.isolateLtr(ack.processName),
                    )
                } else {
                    stringResource(R.string.home_ack_none)
                },
                badge = {
                    StatusPill(
                        label = stringResource(
                            when {
                                state.masterPendingAck -> R.string.state_pending_ack
                                ack != null -> R.string.state_verified
                                else -> R.string.state_unverified
                            },
                        ),
                        containerColor = when {
                            ack != null && !state.masterPendingAck -> colors.positiveContainer
                            else -> colors.infoContainer
                        },
                        contentColor = when {
                            ack != null && !state.masterPendingAck -> colors.positive
                            else -> colors.primary
                        },
                    )
                },
            )
            GroupDivider()
            val activeCount = state.hookHealthByFeature.values.count { it.status == HookStatus.ACTIVE }
            val unverifiedCount = 39 - activeCount
            KeyValueRow(
                label = stringResource(R.string.home_status_gate),
                value = stringResource(R.string.state_code_complete_pending_device),
                badge = {
                    StatusPill(
                        label = BidiUtils.isolateLtr("$activeCount/39 • $unverifiedCount"),
                        containerColor = colors.surfaceElevated,
                        contentColor = colors.onSurface,
                    )
                },
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
        ) {
            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = WpiosMetrics.MinTouchTarget),
            ) {
                Text(text = stringResource(R.string.action_verify_now))
            }
            OutlinedButton(
                onClick = onTestAck,
                enabled = !state.masterPendingAck,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = WpiosMetrics.MinTouchTarget),
            ) {
                Text(text = stringResource(R.string.action_test_ack))
            }
        }

        Button(
            onClick = { showForceStopDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = WpiosMetrics.MinTouchTarget),
        ) {
            Text(text = stringResource(R.string.action_force_stop_wa))
        }
    }

    if (showForceStopDialog) {
        val parsedUserId = userIdInput.toIntOrNull()?.coerceIn(0, 999) ?: 0
        AlertDialog(
            onDismissRequest = { showForceStopDialog = false },
            title = { Text(text = stringResource(R.string.home_force_stop_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8)) {
                    Text(text = stringResource(R.string.home_force_stop_body, parsedUserId))
                    OutlinedTextField(
                        value = userIdInput,
                        onValueChange = { if (it.length <= 3 && it.all(Char::isDigit)) userIdInput = it },
                        label = { Text(text = stringResource(R.string.home_force_stop_user_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showForceStopDialog = false
                        onForceStopConfirmed(parsedUserId)
                    },
                    modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
                ) {
                    Text(text = stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showForceStopDialog = false },
                    modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
                ) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
