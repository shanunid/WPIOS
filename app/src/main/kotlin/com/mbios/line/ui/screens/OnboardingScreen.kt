package com.mbios.line.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mbios.line.R
import com.mbios.line.contract.TargetVersion
import com.mbios.line.data.platform.BidiUtils
import com.mbios.line.debug.DebugOnboardingBypass
import com.mbios.line.ui.components.BannerTone
import com.mbios.line.ui.components.GroupDivider
import com.mbios.line.ui.components.InsetGroup
import com.mbios.line.ui.components.KeyValueRow
import com.mbios.line.ui.components.NoticeBanner
import com.mbios.line.ui.components.PendingSpinner
import com.mbios.line.ui.components.StatusPill
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.strings.StringLookups
import com.mbios.line.ui.theme.LocalWpiosColors
import com.mbios.line.ui.theme.WpiosMetrics

@Composable
fun OnboardingScreen(
    state: ControllerUiState,
    onRefresh: () -> Unit,
    onTestAck: () -> Unit,
    onComplete: (requestDebugBypass: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalWpiosColors.current
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(WpiosMetrics.Space16),
        verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12),
    ) {
        Text(
            text = stringResource(R.string.onboarding_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.onSurface,
        )
        Text(
            text = stringResource(R.string.onboarding_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceMuted,
        )

        if (state.xposedStatus.debugCoexistenceWarning) {
            NoticeBanner(
                title = stringResource(R.string.coexistence_warning_title),
                body = stringResource(R.string.coexistence_warning_body),
                tone = BannerTone.DANGER,
                iconRes = R.drawable.ic_warning,
            )
        }

        if (state.lastAckFailure != null) {
            NoticeBanner(
                title = BidiUtils.isolateLtr(state.lastAckFailure.code.name),
                body = stringResource(StringLookups.errorMessage(state.lastAckFailure.code)),
                tone = BannerTone.DANGER,
                iconRes = R.drawable.ic_error,
            )
        }

        InsetGroup {
            GateRow(
                title = stringResource(R.string.onboarding_step_target),
                desc = stringResource(
                    R.string.onboarding_step_target_desc,
                    BidiUtils.isolateLtr(TargetVersion.PACKAGE_NAME),
                    BidiUtils.isolateLtr(TargetVersion.VERSION_NAME),
                ),
                passed = state.gates.targetPassed,
            )
            GroupDivider()
            GateRow(
                title = stringResource(R.string.onboarding_step_root),
                desc = stringResource(R.string.onboarding_step_root_desc),
                passed = state.gates.rootPassed,
            )
            GroupDivider()
            GateRow(
                title = stringResource(R.string.onboarding_step_xposed),
                desc = stringResource(
                    R.string.onboarding_step_xposed_desc,
                    BidiUtils.isolateLtr(TargetVersion.PACKAGE_NAME),
                ),
                passed = state.gates.xposedPassed,
            )
            GroupDivider()
            GateRow(
                title = stringResource(R.string.onboarding_step_ack),
                desc = stringResource(R.string.onboarding_step_ack_desc),
                passed = state.gates.ackPassed,
                pending = state.masterPendingAck,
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
                Text(text = stringResource(R.string.action_retry))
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
            onClick = { onComplete(false) },
            enabled = state.gates.allProductionGatesPassed,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = WpiosMetrics.MinTouchTarget),
        ) {
            Text(text = stringResource(R.string.onboarding_enter_controller))
        }

        // Compiled out as dead constant (isAvailable = false) in release source set.
        if (DebugOnboardingBypass.isAvailable) {
            Spacer(modifier = Modifier.height(WpiosMetrics.Space8))
            NoticeBanner(
                title = stringResource(R.string.onboarding_debug_stub_label),
                body = stringResource(R.string.onboarding_debug_stub_warning),
                tone = BannerTone.WARNING,
                iconRes = R.drawable.ic_warning,
                action = {
                    OutlinedButton(
                        onClick = { onComplete(true) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = WpiosMetrics.MinTouchTarget),
                    ) {
                        Text(text = stringResource(R.string.onboarding_debug_stub_label))
                    }
                },
            )
        }
    }
}

@Composable
private fun GateRow(
    title: String,
    desc: String,
    passed: Boolean,
    pending: Boolean = false,
) {
    val colors = LocalWpiosColors.current
    KeyValueRow(
        label = title,
        value = desc,
        badge = {
            if (pending) {
                PendingSpinner(contentDescription = stringResource(R.string.cd_toggle_pending))
            } else {
                StatusPill(
                    label = stringResource(
                        if (passed) R.string.onboarding_gate_pass else R.string.onboarding_gate_blocked,
                    ),
                    containerColor = if (passed) colors.positiveContainer else colors.dangerContainer,
                    contentColor = if (passed) colors.positive else colors.danger,
                )
            }
        },
    )
}
