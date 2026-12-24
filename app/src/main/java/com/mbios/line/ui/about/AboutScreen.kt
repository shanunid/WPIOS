package com.mbios.line.ui.about

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mbios.line.R
import com.mbios.line.core.BuildMetadata
import com.mbios.line.core.TargetVersion
import com.mbios.line.data.schema.ConfigSchema
import com.mbios.line.ui.components.IosHairlineDivider
import com.mbios.line.ui.components.IosIconBadge
import com.mbios.line.ui.components.IosInsetSection
import com.mbios.line.ui.components.IosStatusPill
import com.mbios.line.ui.components.KeyValueRow
import com.mbios.line.ui.components.WpiosBrandMark
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.theme.WpiosPrimitives
import com.mbios.line.ui.theme.WpiosTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutScreen(
    uiState: ControllerUiState,
    onOpenLogViewer: () -> Unit,
) {
    val colors = WpiosTokens.colors
    val tokens = WpiosTokens.components
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = tokens.screenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(tokens.sectionGap),
    ) {
        item {
            Spacer(modifier = Modifier.height(WpiosPrimitives.SpaceSm))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(Brush.linearGradient(listOf(colors.heroStart, colors.heroMid, colors.heroEnd)))
                    .padding(WpiosPrimitives.SpaceXxl),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WpiosBrandMark(
                        size = 76.dp,
                        style = uiState.draftConfig.normalized().interfaceConfig?.appIconStyle ?: "ios_blue",
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.displaySmall,
                        color = Color.White,
                    )
                    IosStatusPill(
                        label = "v${BuildMetadata.versionName} · libxposed 101/102",
                        dotColor = if (uiState.xposedSelfActive) WpiosPrimitives.Green400 else WpiosPrimitives.Orange500,
                        containerColor = Color.White.copy(alpha = 0.2f),
                        contentColor = Color.White,
                        pulse = uiState.xposedSelfActive,
                    )
                }
            }
        }

        // Security posture chips
        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("Offline · No INTERNET", "Zero Telemetry", "PBKDF2 Lock", "RemotePrefs IPC").forEach { tag ->
                    Surface(color = colors.card, shape = CircleShape) {
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.accent,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        item {
            IosInsetSection(header = stringResource(R.string.label_creator)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable { openExternalUrl(context, BuildMetadata.CREATOR_TELEGRAM_URL) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IosIconBadge(Icons.Rounded.Person, WpiosPrimitives.Blue500)
                    Text(
                        text = stringResource(R.string.about_open_creator, BuildMetadata.CREATOR_HANDLE),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.inkPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = colors.inkTertiary)
                }
                IosHairlineDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable { openExternalUrl(context, BuildMetadata.SUPPORT_GROUP_URL) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IosIconBadge(Icons.Rounded.Forum, WpiosPrimitives.Teal600)
                    Text(
                        text = stringResource(R.string.about_open_support),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.inkPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = colors.inkTertiary)
                }
                IosHairlineDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .clickable(onClick = onOpenLogViewer)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IosIconBadge(Icons.Rounded.BugReport, WpiosPrimitives.Red400)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.about_open_logs), style = MaterialTheme.typography.titleMedium, color = colors.inkPrimary)
                        Text(
                            text = stringResource(R.string.about_error_count, uiState.errorCount),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.inkSecondary,
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = colors.inkTertiary)
                }
            }
        }

        item {
            IosInsetSection(header = stringResource(R.string.home_version_title)) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    KeyValueRow(stringResource(R.string.label_app_name), stringResource(R.string.app_name))
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(stringResource(R.string.label_app_version), BuildMetadata.versionName, monospace = true)
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(
                        stringResource(R.string.label_xposed_status),
                        if (uiState.xposedSelfActive) "${uiState.libxposedStatus.frameworkName} API ${uiState.xposedApiVersion}"
                        else stringResource(R.string.state_inactive),
                        monospace = true,
                    )
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(stringResource(R.string.label_target_package), TargetVersion.TARGET_PACKAGE, monospace = true)
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(stringResource(R.string.label_expected_version), TargetVersion.TARGET_VERSION, monospace = true)
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(stringResource(R.string.label_reference_package), TargetVersion.REFERENCE_PACKAGE, monospace = true)
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(
                        stringResource(R.string.label_reference_version),
                        "${TargetVersion.REFERENCE_VERSION} (${uiState.referenceInstalledVersion ?: stringResource(R.string.value_optional)})",
                        monospace = true,
                    )
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(stringResource(R.string.label_channel), uiState.activeChannel.label, monospace = true)
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(stringResource(R.string.label_transition_reason), uiState.channelReason, monospace = true)
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(stringResource(R.string.label_module_package), context.packageName, monospace = true)
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(stringResource(R.string.label_schema_version), ConfigSchema.CURRENT_SCHEMA_VERSION.toString(), monospace = true)
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(stringResource(R.string.label_signature_state), uiState.signatureStatus.code, monospace = true)
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(stringResource(R.string.label_build_hash), BuildMetadata.buildHash, monospace = true)
                    IosHairlineDivider(startInset = 0.dp)
                    KeyValueRow(stringResource(R.string.label_log_status), stringResource(R.string.about_error_count, uiState.errorCount))
                }
            }
        }

        item {
            IosInsetSection(header = stringResource(R.string.label_license)) {
                Text(
                    text = stringResource(R.string.about_license_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary,
                    modifier = Modifier.padding(tokens.cardPadding),
                )
            }
            Spacer(modifier = Modifier.height(tokens.bottomBarClearance))
        }
    }
}

private fun openExternalUrl(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}
