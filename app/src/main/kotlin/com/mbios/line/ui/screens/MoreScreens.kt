package com.mbios.line.ui.screens

import android.content.ClipData
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.mbios.line.BuildConfig
import com.mbios.line.R
import com.mbios.line.contract.HookStatus
import com.mbios.line.data.log.DiagLogLevel
import com.mbios.line.data.platform.BidiUtils
import com.mbios.line.ui.components.BannerTone
import com.mbios.line.ui.components.GroupDivider
import com.mbios.line.ui.components.InsetGroup
import com.mbios.line.ui.components.KeyValueRow
import com.mbios.line.ui.components.NoticeBanner
import com.mbios.line.ui.components.SectionHeading
import com.mbios.line.ui.components.StatusPill
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.state.DiagFilter
import com.mbios.line.ui.state.MoreDestination
import com.mbios.line.ui.strings.StringLookups
import com.mbios.line.ui.theme.LocalWpiosColors
import com.mbios.line.ui.theme.WpiosMetrics
import kotlinx.coroutines.launch

@Composable
fun MoreScreen(
    state: ControllerUiState,
    isExpandedWidth: Boolean,
    onSelectDestination: (MoreDestination) -> Unit,
    onDiagFilterChange: (DiagFilter) -> Unit,
    onExportLogs: (Uri) -> Unit,
    onLogsCopied: () -> Unit,
    onClearLogs: () -> Unit,
    redactedLogsProvider: () -> String,
    onOpenHttpsUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isExpandedWidth) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .padding(WpiosMetrics.Space16),
            horizontalArrangement = Arrangement.spacedBy(WpiosMetrics.Space16),
        ) {
            Column(modifier = Modifier.weight(0.8f)) {
                MoreMenuContent(
                    selected = state.moreDestination,
                    onSelectDestination = onSelectDestination,
                )
            }
            Column(
                modifier = Modifier
                    .weight(1.2f)
                    .verticalScroll(rememberScrollState()),
            ) {
                when (state.moreDestination) {
                    MoreDestination.MENU, MoreDestination.DIAGNOSTICS -> DiagnosticsContent(
                        state = state,
                        onDiagFilterChange = onDiagFilterChange,
                        onExportLogs = onExportLogs,
                        onLogsCopied = onLogsCopied,
                        onClearLogs = onClearLogs,
                        redactedLogsProvider = redactedLogsProvider,
                    )
                    MoreDestination.ABOUT -> AboutContent(onOpenHttpsUrl = onOpenHttpsUrl)
                }
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(WpiosMetrics.Space16),
            verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12),
        ) {
            when (state.moreDestination) {
                MoreDestination.MENU -> MoreMenuContent(
                    selected = state.moreDestination,
                    onSelectDestination = onSelectDestination,
                )
                MoreDestination.DIAGNOSTICS -> {
                    TextButton(
                        onClick = { onSelectDestination(MoreDestination.MENU) },
                        modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
                    ) {
                        Text(text = stringResource(R.string.cd_back))
                    }
                    DiagnosticsContent(
                        state = state,
                        onDiagFilterChange = onDiagFilterChange,
                        onExportLogs = onExportLogs,
                        onLogsCopied = onLogsCopied,
                        onClearLogs = onClearLogs,
                        redactedLogsProvider = redactedLogsProvider,
                    )
                }
                MoreDestination.ABOUT -> {
                    TextButton(
                        onClick = { onSelectDestination(MoreDestination.MENU) },
                        modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
                    ) {
                        Text(text = stringResource(R.string.cd_back))
                    }
                    AboutContent(onOpenHttpsUrl = onOpenHttpsUrl)
                }
            }
        }
    }
}

@Composable
private fun MoreMenuContent(
    selected: MoreDestination,
    onSelectDestination: (MoreDestination) -> Unit,
) {
    val colors = LocalWpiosColors.current
    Column(verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12)) {
        Text(
            text = stringResource(R.string.nav_more),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.onSurface,
        )
        InsetGroup {
            MenuRow(
                label = stringResource(R.string.nav_diagnostics),
                selected = selected == MoreDestination.DIAGNOSTICS,
                onClick = { onSelectDestination(MoreDestination.DIAGNOSTICS) },
            )
            GroupDivider()
            MenuRow(
                label = stringResource(R.string.nav_about),
                selected = selected == MoreDestination.ABOUT,
                onClick = { onSelectDestination(MoreDestination.ABOUT) },
            )
        }
    }
}

@Composable
private fun MenuRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalWpiosColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = WpiosMetrics.MinTouchTarget)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = WpiosMetrics.Space16, vertical = WpiosMetrics.Space12),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (selected) colors.primary else colors.onSurface,
        )
        Icon(
            painter = painterResource(R.drawable.ic_chevron_end),
            contentDescription = stringResource(R.string.cd_open_detail),
            tint = if (selected) colors.primary else colors.onSurfaceMuted,
        )
    }
}

@Composable
private fun DiagnosticsContent(
    state: ControllerUiState,
    onDiagFilterChange: (DiagFilter) -> Unit,
    onExportLogs: (Uri) -> Unit,
    onLogsCopied: () -> Unit,
    onClearLogs: () -> Unit,
    redactedLogsProvider: () -> String,
) {
    val colors = LocalWpiosColors.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/x-ndjson"),
    ) { uri -> if (uri != null) onExportLogs(uri) }
    val filteredLogs = state.filteredLogs()

    Column(verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12)) {
        Text(
            text = stringResource(R.string.diag_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.onSurface,
        )
        Text(
            text = stringResource(R.string.diag_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceMuted,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
        ) {
            DiagFilter.entries.forEach { f ->
                val labelRes = when (f) {
                    DiagFilter.ALL -> R.string.diag_filter_all
                    DiagFilter.INFO -> R.string.diag_filter_info
                    DiagFilter.WARN -> R.string.diag_filter_warn
                    DiagFilter.ERROR -> R.string.diag_filter_error
                }
                FilterChip(
                    selected = state.diagFilter == f,
                    onClick = { onDiagFilterChange(f) },
                    label = { Text(stringResource(labelRes)) },
                    modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
        ) {
            Button(
                onClick = { exportLauncher.launch("wpios-redacted-log.jsonl") },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = WpiosMetrics.MinTouchTarget),
            ) {
                Text(stringResource(R.string.action_export))
            }
            OutlinedButton(
                onClick = {
                    val text = redactedLogsProvider()
                    scope.launch {
                        clipboard.setClipEntry(
                            ClipData.newPlainText("wpios-redacted-log", text).toClipEntry(),
                        )
                        onLogsCopied()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = WpiosMetrics.MinTouchTarget),
            ) {
                Text(stringResource(R.string.action_copy_redacted))
            }
        }
        TextButton(
            onClick = onClearLogs,
            modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
        ) {
            Text(stringResource(R.string.action_clear))
        }

        SectionHeading(title = stringResource(R.string.diag_hook_health))
        val healthList = state.hookHealthByFeature.values.toList()
        if (healthList.isEmpty()) {
            Text(
                text = stringResource(R.string.home_ack_none),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceMuted,
            )
        } else {
            InsetGroup {
                healthList.forEachIndexed { idx, entry ->
                    if (idx > 0) GroupDivider()
                    KeyValueRow(
                        label = BidiUtils.isolateLtr(entry.hookId),
                        value = entry.detail,
                        badge = {
                            StatusPill(
                                label = stringResource(StringLookups.hookStatus(entry.status)),
                                containerColor = when (entry.status) {
                                    HookStatus.ACTIVE -> colors.positiveContainer
                                    HookStatus.DEGRADED, HookStatus.FAILED, HookStatus.SAFE_MODE_DISABLED -> colors.dangerContainer
                                    else -> colors.infoContainer
                                },
                                contentColor = when (entry.status) {
                                    HookStatus.ACTIVE -> colors.positive
                                    HookStatus.DEGRADED, HookStatus.FAILED, HookStatus.SAFE_MODE_DISABLED -> colors.danger
                                    else -> colors.primary
                                },
                            )
                        },
                    )
                }
            }
        }

        SectionHeading(
            title = "${stringResource(R.string.diag_log_buffer)} (${pluralStringResource(R.plurals.log_entry_count, filteredLogs.size, filteredLogs.size)})",
        )
        if (filteredLogs.isEmpty()) {
            Text(
                text = stringResource(R.string.diag_empty_logs),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceMuted,
            )
        } else {
            InsetGroup {
                filteredLogs.take(50).forEachIndexed { idx, entry ->
                    if (idx > 0) GroupDivider()
                    KeyValueRow(
                        label = BidiUtils.isolateLtr("${entry.level.name} • ${entry.category}${entry.code?.let { " • $it" }.orEmpty()}"),
                        value = entry.message,
                        badge = {
                            StatusPill(
                                label = BidiUtils.isolateLtr(entry.level.name),
                                containerColor = when (entry.level) {
                                    DiagLogLevel.INFO -> colors.infoContainer
                                    DiagLogLevel.WARN -> colors.warningContainer
                                    DiagLogLevel.ERROR -> colors.dangerContainer
                                },
                                contentColor = when (entry.level) {
                                    DiagLogLevel.INFO -> colors.primary
                                    DiagLogLevel.WARN -> colors.warning
                                    DiagLogLevel.ERROR -> colors.danger
                                },
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutContent(onOpenHttpsUrl: (String) -> Unit) {
    val colors = LocalWpiosColors.current
    val creatorHandle = stringResource(R.string.brand_creator_handle)
    val creatorUrl = stringResource(R.string.brand_creator_url)
    val groupUrl = stringResource(R.string.brand_telegram_group)

    Column(verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12)) {
        Text(
            text = stringResource(R.string.about_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.onSurface,
        )
        Text(
            text = stringResource(R.string.about_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceMuted,
        )
        InsetGroup {
            KeyValueRow(
                label = stringResource(R.string.app_name),
                value = BidiUtils.isolateLtr(stringResource(R.string.brand_package_name)),
            )
            GroupDivider()
            KeyValueRow(
                label = stringResource(R.string.about_package),
                value = BidiUtils.isolateLtr("${BuildConfig.APPLICATION_ID} • ${BuildConfig.VERSION_NAME}"),
            )
            GroupDivider()
            KeyValueRow(
                label = stringResource(R.string.about_creator),
                value = BidiUtils.isolateLtr(creatorHandle),
                onClick = { onOpenHttpsUrl(creatorUrl) },
            )
            GroupDivider()
            KeyValueRow(
                label = stringResource(R.string.about_group),
                value = BidiUtils.isolateLtr(groupUrl),
                onClick = { onOpenHttpsUrl(groupUrl) },
            )
        }
        NoticeBanner(
            title = stringResource(R.string.about_tos_title),
            body = stringResource(R.string.about_tos_body),
            tone = BannerTone.WARNING,
            iconRes = R.drawable.ic_warning,
        )
        InsetGroup {
            KeyValueRow(
                label = stringResource(R.string.about_licenses_title),
                value = stringResource(R.string.about_licenses_body),
            )
            GroupDivider()
            KeyValueRow(
                label = stringResource(R.string.brand_package_name),
                value = stringResource(R.string.about_affiliation_note),
            )
            GroupDivider()
            KeyValueRow(
                label = stringResource(R.string.studio_language_section),
                value = stringResource(R.string.about_locale_note),
            )
        }
    }
}
