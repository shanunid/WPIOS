package com.mbios.line.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import com.mbios.line.ui.components.KeyValueRow
import com.mbios.line.ui.components.StatusBadge
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.state.ControllerViewModel
import com.mbios.line.ui.theme.WpiosPrimitives
import com.mbios.line.ui.theme.WpiosTokens

@Composable
fun OnboardingScreen(
    uiState: ControllerUiState,
    viewModel: ControllerViewModel,
    onDone: () -> Unit,
) {
    val colors = WpiosTokens.colors
    val tokens = WpiosTokens.components

    Scaffold(containerColor = colors.canvas) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(WpiosPrimitives.SpaceXl)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(tokens.cardPadding),
        ) {
            Text(
                text = stringResource(R.string.onboarding_title),
                style = MaterialTheme.typography.headlineMedium,
                color = colors.inkPrimary,
            )
            Text(
                text = stringResource(R.string.onboarding_step_indicator, uiState.onboardingStep + 1, 4),
                style = MaterialTheme.typography.labelLarge,
                color = colors.accent,
            )

            when (uiState.onboardingStep) {
                0 -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(tokens.cardRadius),
                        colors = CardDefaults.cardColors(containerColor = colors.card),
                    ) {
                        Column(
                            modifier = Modifier.padding(tokens.cardPadding),
                            verticalArrangement = Arrangement.spacedBy(WpiosPrimitives.SpaceSm),
                        ) {
                            Text(
                                text = stringResource(R.string.onboarding_req_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.inkPrimary,
                            )
                            Text(
                                text = stringResource(
                                    R.string.onboarding_req_body,
                                    TargetVersion.TARGET_PACKAGE,
                                    TargetVersion.TARGET_VERSION,
                                    TargetVersion.REFERENCE_APP_LABEL,
                                    TargetVersion.REFERENCE_VERSION,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.inkSecondary,
                            )
                        }
                    }
                    Button(
                        onClick = { viewModel.setOnboardingStep(1) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = tokens.minTouchTarget),
                    ) {
                        Text(stringResource(R.string.action_next))
                    }
                }

                1 -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(tokens.cardRadius),
                        colors = CardDefaults.cardColors(containerColor = colors.card),
                    ) {
                        Column(
                            modifier = Modifier.padding(tokens.cardPadding),
                            verticalArrangement = Arrangement.spacedBy(WpiosPrimitives.SpaceSm),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.onboarding_root_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.inkPrimary,
                                )
                                StatusBadge(
                                    label = stringResource(R.string.state_required),
                                    containerColor = colors.warningContainer,
                                    contentColor = colors.warning,
                                )
                            }
                            Text(
                                text = stringResource(R.string.onboarding_root_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.inkSecondary,
                            )
                            if (uiState.rootCheckDenied) {
                                Spacer(modifier = Modifier.height(WpiosPrimitives.SpaceXs))
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(WpiosPrimitives.RadiusMd),
                                    colors = CardDefaults.cardColors(containerColor = colors.dangerContainer),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(WpiosPrimitives.SpaceMd),
                                        verticalArrangement = Arrangement.spacedBy(WpiosPrimitives.SpaceXs),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.onboarding_root_denied_msg),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.danger,
                                        )
                                        Text(
                                            text = ErrorCodes.ONBOARDING_ROOT_DENIED,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            color = colors.danger,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Button(
                        onClick = { viewModel.requestRootOptIn() },
                        enabled = !uiState.rootChecking,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = tokens.minTouchTarget),
                    ) {
                        if (uiState.rootChecking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = colors.onAccent,
                            )
                        } else {
                            Text(
                                stringResource(
                                    if (uiState.rootCheckDenied) {
                                        R.string.onboarding_root_retry
                                    } else {
                                        R.string.onboarding_root_grant
                                    }
                                )
                            )
                        }
                    }
                }

                2 -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(tokens.cardRadius),
                        colors = CardDefaults.cardColors(containerColor = colors.card),
                    ) {
                        Column(modifier = Modifier.padding(tokens.cardPadding)) {
                            Text(
                                text = stringResource(R.string.onboarding_version_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.inkPrimary,
                            )
                            Spacer(modifier = Modifier.height(WpiosPrimitives.SpaceSm))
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
                    Button(
                        onClick = { viewModel.setOnboardingStep(3) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = tokens.minTouchTarget),
                    ) {
                        Text(stringResource(R.string.action_next))
                    }
                }

                else -> {
                    val masterCd = stringResource(R.string.feat_master_title)
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(tokens.cardRadius),
                        colors = CardDefaults.cardColors(containerColor = colors.accentContainer),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(tokens.cardPadding),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.feat_master_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.onAccentContainer,
                                )
                                Text(
                                    text = stringResource(R.string.feat_master_desc),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onAccentContainer,
                                )
                            }
                            Switch(
                                checked = uiState.draftConfig.masterEnabled == true,
                                onCheckedChange = { viewModel.toggleFeature("module.master_switch", it) },
                                modifier = Modifier.semantics { contentDescription = masterCd },
                            )
                        }
                    }
                    Button(
                        onClick = {
                            viewModel.completeOnboarding()
                            onDone()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = tokens.minTouchTarget),
                    ) {
                        Text(stringResource(R.string.onboarding_finish))
                    }
                }
            }
        }
    }
}
