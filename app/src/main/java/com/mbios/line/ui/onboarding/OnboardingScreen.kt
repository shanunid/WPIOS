package com.mbios.line.ui.onboarding

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.PhoneIphone
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mbios.line.R
import com.mbios.line.core.ErrorCodes
import com.mbios.line.core.TargetVersion
import com.mbios.line.ui.components.IosHairlineDivider
import com.mbios.line.ui.components.IosIconBadge
import com.mbios.line.ui.components.IosInsetSection
import com.mbios.line.ui.components.IosStatusPill
import com.mbios.line.ui.components.IosSwitch
import com.mbios.line.ui.components.KeyValueRow
import com.mbios.line.ui.components.WpiosBrandMark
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
    val xp = uiState.libxposedStatus

    Scaffold(containerColor = colors.canvas) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = WpiosPrimitives.SpaceXl)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(WpiosPrimitives.SpaceLg),
        ) {
            Spacer(modifier = Modifier.height(WpiosPrimitives.SpaceMd))

            // Gradient hero emblem + animated step indicator
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(Brush.linearGradient(listOf(colors.heroStart, colors.heroMid, colors.heroEnd)))
                    .padding(vertical = 24.dp, horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(WpiosPrimitives.SpaceSm),
                ) {
                    WpiosBrandMark(size = 72.dp)
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.displaySmall,
                        color = Color.White,
                    )
                    Text(
                        text = stringResource(R.string.onboarding_step_indicator, uiState.onboardingStep + 1, 4),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        repeat(4) { idx ->
                            val active = idx == uiState.onboardingStep
                            val done = idx < uiState.onboardingStep
                            Box(
                                modifier = Modifier
                                    .height(6.dp)
                                    .width(if (active) 26.dp else 8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            active -> Color.White
                                            done -> WpiosPrimitives.Green400
                                            else -> Color.White.copy(alpha = 0.35f)
                                        },
                                    ),
                            )
                        }
                    }
                }
            }

            when (uiState.onboardingStep) {
                0 -> {
                    IosInsetSection(header = stringResource(R.string.onboarding_req_title)) {
                        Column(
                            modifier = Modifier.padding(tokens.cardPadding),
                            verticalArrangement = Arrangement.spacedBy(WpiosPrimitives.SpaceSm),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.onboarding_req_body,
                                    TargetVersion.TARGET_PACKAGE,
                                    TargetVersion.TARGET_VERSION,
                                    TargetVersion.REFERENCE_APP_LABEL,
                                    TargetVersion.REFERENCE_VERSION,
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.inkSecondary,
                            )
                        }
                        IosHairlineDivider()
                        OnboardingCheckRow(
                            icon = Icons.Rounded.AdminPanelSettings,
                            tint = WpiosPrimitives.Orange500,
                            title = stringResource(R.string.onboarding_root_title),
                            status = if (uiState.prefs.rootOptedIn) stringResource(R.string.state_enabled) else stringResource(R.string.state_required),
                            positive = uiState.prefs.rootOptedIn,
                        )
                        IosHairlineDivider()
                        OnboardingCheckRow(
                            icon = Icons.Rounded.Extension,
                            tint = WpiosPrimitives.Indigo500,
                            title = stringResource(R.string.label_xposed_status),
                            status = if (xp.bound) "API ${xp.apiVersion}" else stringResource(R.string.state_inactive),
                            positive = xp.bound,
                        )
                        IosHairlineDivider()
                        OnboardingCheckRow(
                            icon = Icons.Rounded.PhoneIphone,
                            tint = WpiosPrimitives.Blue500,
                            title = TargetVersion.TARGET_PACKAGE,
                            status = uiState.versionReport.installedVersion ?: stringResource(R.string.value_not_installed),
                            positive = uiState.versionReport.canActivate,
                        )
                    }

                    Button(
                        onClick = { viewModel.setOnboardingStep(1) },
                        shape = RoundedCornerShape(WpiosPrimitives.RadiusMd),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp),
                    ) {
                        Text(stringResource(R.string.action_next), style = MaterialTheme.typography.titleMedium)
                    }
                }

                1 -> {
                    // Mandatory Root Gate (NO Skip button)
                    IosInsetSection(header = stringResource(R.string.onboarding_root_title)) {
                        Column(
                            modifier = Modifier.padding(tokens.cardPadding),
                            verticalArrangement = Arrangement.spacedBy(WpiosPrimitives.SpaceMd),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IosIconBadge(Icons.Rounded.Security, WpiosPrimitives.Orange500)
                                IosStatusPill(
                                    label = stringResource(R.string.state_required),
                                    dotColor = colors.warning,
                                    containerColor = colors.warningContainer,
                                    contentColor = colors.warning,
                                )
                            }
                            Text(
                                text = stringResource(R.string.onboarding_root_body),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.inkPrimary,
                            )
                            if (uiState.rootCheckDenied) {
                                Surface(
                                    shape = RoundedCornerShape(WpiosPrimitives.RadiusMd),
                                    color = colors.dangerContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(WpiosPrimitives.SpaceMd),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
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
                        shape = RoundedCornerShape(WpiosPrimitives.RadiusMd),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp),
                    ) {
                        if (uiState.rootChecking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = colors.onAccent,
                            )
                        } else {
                            Text(
                                text = stringResource(
                                    if (uiState.rootCheckDenied) R.string.onboarding_root_retry
                                    else R.string.onboarding_root_grant,
                                ),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }
                }

                2 -> {
                    IosInsetSection(header = stringResource(R.string.onboarding_version_title)) {
                        Column(modifier = Modifier.padding(tokens.cardPadding)) {
                            KeyValueRow(
                                label = stringResource(R.string.label_target_package),
                                value = uiState.versionReport.packageName,
                                monospace = true,
                            )
                            IosHairlineDivider(startInset = 0.dp)
                            KeyValueRow(
                                label = stringResource(R.string.label_expected_version),
                                value = uiState.versionReport.expectedVersion,
                                monospace = true,
                            )
                            IosHairlineDivider(startInset = 0.dp)
                            KeyValueRow(
                                label = stringResource(R.string.label_detected_version),
                                value = uiState.versionReport.installedVersion ?: stringResource(R.string.value_not_installed),
                                monospace = true,
                            )
                            IosHairlineDivider(startInset = 0.dp)
                            KeyValueRow(
                                label = stringResource(R.string.label_reference_package),
                                value = "${TargetVersion.REFERENCE_PACKAGE} (${TargetVersion.REFERENCE_VERSION})",
                                monospace = true,
                            )
                        }
                    }

                    if (xp.bound && !xp.isTargetInScope) {
                        OutlinedButton(
                            onClick = { viewModel.requestTargetScope() },
                            shape = RoundedCornerShape(WpiosPrimitives.RadiusMd),
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp),
                        ) {
                            Text(stringResource(R.string.action_request_scope))
                        }
                    }

                    Button(
                        onClick = { viewModel.setOnboardingStep(3) },
                        shape = RoundedCornerShape(WpiosPrimitives.RadiusMd),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp),
                    ) {
                        Text(stringResource(R.string.action_next), style = MaterialTheme.typography.titleMedium)
                    }
                }

                else -> {
                    val masterCd = stringResource(R.string.feat_master_title)
                    IosInsetSection(header = stringResource(R.string.cat_module)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(tokens.cardPadding),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IosIconBadge(Icons.Rounded.CheckCircle, WpiosPrimitives.Green400)
                                Column {
                                    Text(
                                        text = stringResource(R.string.feat_master_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.inkPrimary,
                                    )
                                    Text(
                                        text = stringResource(R.string.feat_master_desc),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.inkSecondary,
                                    )
                                }
                            }
                            IosSwitch(
                                checked = uiState.draftConfig.masterEnabled == true,
                                onCheckedChange = { viewModel.toggleFeature("module.master_switch", it) },
                                contentDescriptionLabel = masterCd,
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.onboarding_ready_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkTertiary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Button(
                        onClick = {
                            viewModel.completeOnboarding()
                            onDone()
                        },
                        shape = RoundedCornerShape(WpiosPrimitives.RadiusMd),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp),
                    ) {
                        Text(stringResource(R.string.onboarding_finish), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }

            Spacer(modifier = Modifier.height(WpiosPrimitives.SpaceXl))
        }
    }
}

@Composable
private fun OnboardingCheckRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    title: String,
    status: String,
    positive: Boolean,
) {
    val colors = WpiosTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            IosIconBadge(icon, tint)
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
        }
        IosStatusPill(
            label = status,
            dotColor = if (positive) colors.success else colors.warning,
            containerColor = if (positive) colors.successContainer else colors.warningContainer,
            contentColor = if (positive) colors.success else colors.warning,
            pulse = positive,
        )
    }
}
