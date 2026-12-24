package com.mbios.line.ui.features

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mbios.line.R
import com.mbios.line.data.schema.FeatureCatalog
import com.mbios.line.data.schema.FeatureCategory
import com.mbios.line.data.schema.FeatureDefinition
import com.mbios.line.data.schema.SubOptionKind
import com.mbios.line.ui.components.StatusBadge
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.state.ControllerViewModel

@Composable
fun FeaturesScreen(
    uiState: ControllerUiState,
    viewModel: ControllerViewModel,
) {
    val query = uiState.featureSearchQuery.trim().lowercase()
    val filtered = remember(uiState.selectedFeatureCategory, query) {
        val base = if (query.isEmpty()) {
            FeatureCatalog.byCategory(uiState.selectedFeatureCategory)
        } else {
            FeatureCatalog.ALL
        }
        base
    }
    var tooltipFeature by remember { mutableStateOf<FeatureDefinition?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = uiState.featureSearchQuery,
            onValueChange = viewModel::setFeatureSearch,
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            placeholder = { Text(stringResource(R.string.features_search_hint)) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        )

        if (query.isEmpty()) {
            ScrollableTabRow(
                selectedTabIndex = FeatureCategory.entries.indexOf(uiState.selectedFeatureCategory),
                edgePadding = 12.dp,
            ) {
                FeatureCategory.entries.forEach { category ->
                    Tab(
                        selected = category == uiState.selectedFeatureCategory,
                        onClick = { viewModel.selectCategory(category) },
                        text = { Text(stringResource(category.labelRes)) },
                    )
                }
            }
        }

        val matchingItems = filtered.filter { def ->
            if (query.isEmpty()) {
                true
            } else {
                def.id.lowercase().contains(query) ||
                    stringResource(def.titleRes).lowercase().contains(query) ||
                    stringResource(def.descriptionRes).lowercase().contains(query)
            }
        }

        val grouped = matchingItems.groupBy { it.subgroupRes }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            grouped.forEach { (subgroupRes, items) ->
                item(key = "header_$subgroupRes") {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(subgroupRes),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                items(items, key = { it.id }) { def ->
                    FeatureCard(
                        def = def,
                        uiState = uiState,
                        viewModel = viewModel,
                        onShowTooltip = { tooltipFeature = def },
                    )
                }
            }
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    tooltipFeature?.let { feature ->
        AlertDialog(
            onDismissRequest = { tooltipFeature = null },
            title = { Text(stringResource(feature.titleRes)) },
            text = { Text(stringResource(feature.tooltipRes)) },
            confirmButton = {
                TextButton(
                    onClick = { tooltipFeature = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.action_ok))
                }
            },
        )
    }
}

@Composable
private fun FeatureCard(
    def: FeatureDefinition,
    uiState: ControllerUiState,
    viewModel: ControllerViewModel,
    onShowTooltip: () -> Unit,
) {
    val title = stringResource(def.titleRes)
    val enabled = def.isEnabled(uiState.draftConfig)
    val appliedEnabled = def.isEnabled(uiState.appliedConfig)
    var expanded by remember(def.id) { mutableStateOf(false) }

    val badgeLabel = when {
        !uiState.versionReport.canActivate -> stringResource(R.string.state_unsupported)
        enabled != appliedEnabled && def.requiresRestart -> stringResource(R.string.state_pending_restart)
        enabled != appliedEnabled -> stringResource(R.string.state_pending_apply)
        else -> stringResource(R.string.state_applied)
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = stringResource(def.descriptionRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onShowTooltip,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = stringResource(R.string.cd_feature_tooltip, title),
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = { checked ->
                        if (def.id == "interface.dark_light_switch") {
                            viewModel.setDarkMode(checked)
                        } else {
                            viewModel.toggleFeature(def.id, checked)
                        }
                    },
                    modifier = Modifier.semantics { contentDescription = title },
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusBadge(
                    label = badgeLabel,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (def.subOptionKind != SubOptionKind.NONE) {
                    IconButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = stringResource(R.string.cd_expand_options, title),
                        )
                    }
                }
            }
            if (expanded && def.subOptionKind != SubOptionKind.NONE) {
                FeatureSubPanel(kind = def.subOptionKind, uiState = uiState, viewModel = viewModel)
            }
        }
    }
}
