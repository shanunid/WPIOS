package com.mbios.line.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import com.mbios.line.R
import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.HookStatus
import com.mbios.line.data.platform.BidiUtils
import com.mbios.line.ui.components.BannerTone
import com.mbios.line.ui.components.GroupDivider
import com.mbios.line.ui.components.InsetGroup
import com.mbios.line.ui.components.KeyValueRow
import com.mbios.line.ui.components.NoticeBanner
import com.mbios.line.ui.components.PendingSpinner
import com.mbios.line.ui.components.StatusPill
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.state.FeatureFilter
import com.mbios.line.ui.strings.StringLookups
import com.mbios.line.ui.theme.LocalWpiosColors
import com.mbios.line.ui.theme.WpiosMetrics

@Composable
fun FeaturesScreen(
    state: ControllerUiState,
    isExpandedWidth: Boolean,
    onSearchChange: (String) -> Unit,
    onFilterChange: (FeatureFilter) -> Unit,
    onSelectFeature: (FeatureId?) -> Unit,
    onToggleFeature: (FeatureId, Boolean, Boolean?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalWpiosColors.current
    val filtered = state.filteredFeatures()
    var pendingForwardConfirm by remember { mutableStateOf(false) }

    val handleToggle: (FeatureId, Boolean) -> Unit = { id, targetEnabled ->
        if (id == FeatureId.UNLIMITED_CHATS_FORWARD && targetEnabled && !state.committedConfig.forwardLimitAckAccepted) {
            pendingForwardConfirm = true
        } else {
            onToggleFeature(id, targetEnabled, null)
        }
    }

    if (isExpandedWidth) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .padding(WpiosMetrics.Space16),
            horizontalArrangement = Arrangement.spacedBy(WpiosMetrics.Space16),
        ) {
            Column(
                modifier = Modifier
                    .weight(1.1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
            ) {
                FeaturesListHeader(
                    count = filtered.size,
                    searchQuery = state.featureSearchQuery,
                    filter = state.featureFilter,
                    onSearchChange = onSearchChange,
                    onFilterChange = onFilterChange,
                )
                FeaturesListContent(
                    features = filtered,
                    state = state,
                    onSelectFeature = onSelectFeature,
                    onToggleFeature = handleToggle,
                    modifier = Modifier.weight(1f),
                )
            }
            Column(
                modifier = Modifier
                    .weight(0.9f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
            ) {
                val selected = state.selectedFeature
                if (selected != null) {
                    FeatureDetailPane(
                        feature = selected,
                        state = state,
                        onToggle = { handleToggle(selected, it) },
                    )
                } else {
                    Text(
                        text = stringResource(R.string.features_detail_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceMuted,
                        modifier = Modifier.padding(WpiosMetrics.Space16),
                    )
                }
            }
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = WpiosMetrics.Space16, vertical = WpiosMetrics.Space12),
            verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
        ) {
            FeaturesListHeader(
                count = filtered.size,
                searchQuery = state.featureSearchQuery,
                filter = state.featureFilter,
                onSearchChange = onSearchChange,
                onFilterChange = onFilterChange,
            )
            FeaturesListContent(
                features = filtered,
                state = state,
                onSelectFeature = onSelectFeature,
                onToggleFeature = handleToggle,
                modifier = Modifier.weight(1f),
            )
        }

        state.selectedFeature?.let { feature ->
            AlertDialog(
                onDismissRequest = { onSelectFeature(null) },
                title = {
                    Text(text = "${BidiUtils.isolateLtr("#${feature.number}")} ${stringResource(StringLookups.featureTitle(feature))}")
                },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        FeatureDetailPane(
                            feature = feature,
                            state = state,
                            onToggle = { handleToggle(feature, it) },
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = { onSelectFeature(null) },
                        modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
                    ) {
                        Text(text = stringResource(R.string.action_close))
                    }
                },
            )
        }
    }

    if (pendingForwardConfirm) {
        AlertDialog(
            onDismissRequest = { pendingForwardConfirm = false },
            title = { Text(text = stringResource(R.string.features_forward_ack_title)) },
            text = { Text(text = stringResource(R.string.features_forward_ack_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingForwardConfirm = false
                        onToggleFeature(FeatureId.UNLIMITED_CHATS_FORWARD, true, true)
                    },
                    modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
                ) {
                    Text(text = stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingForwardConfirm = false },
                    modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
                ) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun FeaturesListHeader(
    count: Int,
    searchQuery: String,
    filter: FeatureFilter,
    onSearchChange: (String) -> Unit,
    onFilterChange: (FeatureFilter) -> Unit,
) {
    val colors = LocalWpiosColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.features_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.onSurface,
        )
        Text(
            text = pluralStringResource(R.plurals.feature_count, count, count),
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurfaceMuted,
        )
    }
    OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchChange,
        placeholder = { Text(text = stringResource(R.string.features_search_hint)) },
        leadingIcon = {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = stringResource(R.string.cd_search),
            )
        },
        trailingIcon = {
            if (searchQuery.isNotEmpty()) {
                IconButton(
                    onClick = { onSearchChange("") },
                    modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_error),
                        contentDescription = stringResource(R.string.cd_clear_search),
                    )
                }
            }
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
    ) {
        FeatureFilter.entries.forEach { item ->
            val label = when (item) {
                FeatureFilter.ALL -> stringResource(R.string.features_filter_all)
                FeatureFilter.P0 -> BidiUtils.isolateLtr("P0")
                FeatureFilter.P1 -> BidiUtils.isolateLtr("P1")
                FeatureFilter.P2 -> BidiUtils.isolateLtr("P2")
                FeatureFilter.P3 -> BidiUtils.isolateLtr("P3")
                FeatureFilter.ENABLED -> stringResource(R.string.features_filter_enabled)
                FeatureFilter.UNVERIFIED -> stringResource(R.string.features_filter_unverified)
            }
            FilterChip(
                selected = filter == item,
                onClick = { onFilterChange(item) },
                label = { Text(text = label) },
                modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
            )
        }
    }
}

@Composable
private fun FeaturesListContent(
    features: List<FeatureId>,
    state: ControllerUiState,
    onSelectFeature: (FeatureId) -> Unit,
    onToggleFeature: (FeatureId, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalWpiosColors.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
    ) {
        if (!state.committedConfig.masterEnabled) {
            NoticeBanner(
                title = stringResource(R.string.home_master_switch),
                body = stringResource(R.string.features_master_required),
                tone = BannerTone.INFO,
                iconRes = R.drawable.ic_info,
            )
        }
        if (features.isEmpty()) {
            Text(
                text = stringResource(R.string.state_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceMuted,
                modifier = Modifier.padding(WpiosMetrics.Space16),
            )
            return@Column
        }
        InsetGroup(modifier = Modifier.weight(1f, fill = false)) {
            LazyColumn {
            itemsIndexed(features, key = { _, item -> item.key }) { index, feature ->
                if (index > 0) GroupDivider()
                val healthStatus = state.hookHealthByFeature[feature.key]?.status
                val isPending = feature.key in state.pendingFeatureKeys
                val isEnabled = state.committedConfig.featureStates[feature.key] == true
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = WpiosMetrics.MinTouchTarget)
                        .clickable(role = Role.Button) { onSelectFeature(feature) }
                        .padding(horizontal = WpiosMetrics.Space16, vertical = WpiosMetrics.Space12),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(StringLookups.featureTitle(feature)),
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = colors.onSurface,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StatusPill(
                                label = BidiUtils.isolateLtr("#${feature.number} ${feature.priority.name}"),
                                containerColor = colors.surfaceElevated,
                                contentColor = colors.onSurface,
                            )
                            StatusPill(
                                label = stringResource(StringLookups.hookStatus(healthStatus)),
                                containerColor = when (healthStatus) {
                                    HookStatus.ACTIVE -> colors.positiveContainer
                                    HookStatus.DEGRADED, HookStatus.FAILED, HookStatus.SAFE_MODE_DISABLED -> colors.dangerContainer
                                    else -> colors.infoContainer
                                },
                                contentColor = when (healthStatus) {
                                    HookStatus.ACTIVE -> colors.positive
                                    HookStatus.DEGRADED, HookStatus.FAILED, HookStatus.SAFE_MODE_DISABLED -> colors.danger
                                    else -> colors.primary
                                },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(WpiosMetrics.Space8))
                    if (isPending) {
                        PendingSpinner(contentDescription = stringResource(R.string.cd_toggle_pending))
                    } else {
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { checked -> onToggleFeature(feature, checked) },
                        )
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun FeatureDetailPane(
    feature: FeatureId,
    state: ControllerUiState,
    onToggle: (Boolean) -> Unit,
) {
    val colors = LocalWpiosColors.current
    val health = state.hookHealthByFeature[feature.key]
    val isPending = feature.key in state.pendingFeatureKeys
    val isEnabled = state.committedConfig.featureStates[feature.key] == true

    Column(verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12)) {
        Text(
            text = stringResource(StringLookups.featureDesc(feature)),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
        )
        if (feature.highRiskDefaultOff) {
            StatusPill(
                label = stringResource(R.string.features_detail_risk_badge),
                containerColor = colors.warningContainer,
                contentColor = colors.warning,
            )
        }
        InsetGroup {
            KeyValueRow(
                label = stringResource(R.string.features_detail_priority),
                value = BidiUtils.isolateLtr(feature.priority.name),
            )
            GroupDivider()
            KeyValueRow(
                label = stringResource(R.string.features_detail_owner),
                value = BidiUtils.isolateLtr(feature.ownerModule),
            )
            GroupDivider()
            KeyValueRow(
                label = stringResource(R.string.features_detail_feasibility),
                value = stringResource(StringLookups.feasibility(feature.feasibility)),
            )
            GroupDivider()
            KeyValueRow(
                label = stringResource(R.string.features_detail_policy),
                value = stringResource(StringLookups.failurePolicy(feature.failurePolicy)),
            )
            GroupDivider()
            KeyValueRow(
                label = stringResource(R.string.features_detail_hook_state),
                value = stringResource(StringLookups.hookStatus(health?.status)),
            )
            GroupDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = WpiosMetrics.MinTouchTarget)
                    .padding(horizontal = WpiosMetrics.Space16, vertical = WpiosMetrics.Space8),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(if (isEnabled) R.string.state_enabled else R.string.state_disabled),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurface,
                )
                if (isPending) {
                    PendingSpinner(contentDescription = stringResource(R.string.cd_toggle_pending))
                } else {
                    Switch(checked = isEnabled, onCheckedChange = onToggle)
                }
            }
        }
    }
}
