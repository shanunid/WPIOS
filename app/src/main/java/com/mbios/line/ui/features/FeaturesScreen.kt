package com.mbios.line.ui.features

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mbios.line.R
import com.mbios.line.data.schema.FeatureCatalog
import com.mbios.line.data.schema.FeatureCategory
import com.mbios.line.data.schema.FeatureDefinition
import com.mbios.line.data.schema.SubOptionKind
import com.mbios.line.ui.components.IosHairlineDivider
import com.mbios.line.ui.components.IosIconBadge
import com.mbios.line.ui.components.IosInsetSection
import com.mbios.line.ui.components.IosStatusPill
import com.mbios.line.ui.components.IosSwitch
import com.mbios.line.ui.components.IphoneFrameMockup
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.state.ControllerViewModel
import com.mbios.line.ui.theme.LocalMotionEnabled
import com.mbios.line.ui.theme.WpiosPrimitives
import com.mbios.line.ui.theme.WpiosTokens

@Composable
fun FeaturesScreen(
    uiState: ControllerUiState,
    viewModel: ControllerViewModel,
) {
    val colors = WpiosTokens.colors
    val tokens = WpiosTokens.components
    val query = uiState.featureSearchQuery.trim().lowercase()
    val filtered = remember(uiState.selectedFeatureCategory, query) {
        if (query.isEmpty()) FeatureCatalog.byCategory(uiState.selectedFeatureCategory)
        else FeatureCatalog.ALL
    }
    var tooltipFeature by remember { mutableStateOf<FeatureDefinition?>(null) }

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
            .padding(horizontal = tokens.screenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(tokens.sectionGap),
    ) {
        item {
            Spacer(modifier = Modifier.height(WpiosPrimitives.SpaceSm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.nav_features),
                    style = MaterialTheme.typography.displaySmall,
                    color = colors.inkPrimary,
                )
                Surface(color = colors.accentContainer, shape = CircleShape) {
                    Text(
                        text = "${uiState.totalActiveFeatures} / ${FeatureCatalog.ALL.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onAccentContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(WpiosPrimitives.SpaceSm))
            OutlinedTextField(
                value = uiState.featureSearchQuery,
                onValueChange = viewModel::setFeatureSearch,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.inkTertiary) },
                placeholder = { Text(stringResource(R.string.features_search_hint), color = colors.inkTertiary) },
                singleLine = true,
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.card,
                    unfocusedContainerColor = colors.card,
                    focusedBorderColor = colors.accent,
                    unfocusedBorderColor = colors.cardBorder,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (query.isEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FeatureCategory.entries.forEach { category ->
                        val selected = category == uiState.selectedFeatureCategory
                        val (activeCount, totalCount) = uiState.activeCountFor(category)
                        Surface(
                            color = if (selected) colors.accent else colors.card,
                            contentColor = if (selected) colors.onAccent else colors.inkPrimary,
                            shape = CircleShape,
                            border = if (!selected) BorderStroke(0.5.dp, colors.cardBorder) else null,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 42.dp)
                                .clip(CircleShape)
                                .clickable { viewModel.selectCategory(category) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(category.labelRes),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                Surface(
                                    color = if (selected) Color.White.copy(alpha = 0.24f) else colors.cardMuted,
                                    shape = CircleShape,
                                ) {
                                    Text(
                                        text = "$activeCount/$totalCount",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) Color.White else colors.inkSecondary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (query.isEmpty() && uiState.selectedFeatureCategory == FeatureCategory.INTERFACE) {
            item {
                IphoneFrameMockup(
                    config = uiState.draftConfig,
                    incomingSample = stringResource(R.string.preview_msg_incoming),
                    outgoingSample = stringResource(R.string.preview_msg_outgoing),
                    editedLabel = stringResource(R.string.preview_edited_label),
                    onlineLabel = stringResource(R.string.preview_online_label),
                    hiddenLabel = stringResource(R.string.preview_hidden_label),
                    typingPlaceholder = stringResource(R.string.preview_composer_hint),
                )
            }
        }

        grouped.forEach { (subgroupRes, items) ->
            item(key = "group_$subgroupRes") {
                IosInsetSection(header = stringResource(subgroupRes)) {
                    items.forEachIndexed { idx, def ->
                        if (idx > 0) IosHairlineDivider()
                        FeatureInsetRow(
                            def = def,
                            uiState = uiState,
                            viewModel = viewModel,
                            onShowTooltip = { tooltipFeature = def },
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(tokens.bottomBarClearance)) }
    }

    tooltipFeature?.let { feature ->
        AlertDialog(
            onDismissRequest = { tooltipFeature = null },
            title = { Text(stringResource(feature.titleRes)) },
            text = { Text(stringResource(feature.tooltipRes)) },
            confirmButton = {
                TextButton(
                    onClick = { tooltipFeature = null },
                    modifier = Modifier.defaultMinSize(minHeight = tokens.minTouchTarget),
                ) {
                    Text(stringResource(R.string.action_ok))
                }
            },
        )
    }
}

@Composable
private fun FeatureInsetRow(
    def: FeatureDefinition,
    uiState: ControllerUiState,
    viewModel: ControllerViewModel,
    onShowTooltip: () -> Unit,
) {
    val colors = WpiosTokens.colors
    val title = stringResource(def.titleRes)
    val enabled = def.isEnabled(uiState.draftConfig)
    val appliedEnabled = def.isEnabled(uiState.appliedConfig)
    var expanded by remember(def.id) { mutableStateOf(false) }
    val motionEnabled = LocalMotionEnabled.current

    val (icon, tint) = iconForFeature(def)
    val (badgeLabel, dotColor, bgColor, txtColor) = when {
        !uiState.versionReport.canActivate -> Quad(
            stringResource(R.string.state_unsupported),
            colors.danger,
            colors.dangerContainer,
            colors.danger,
        )
        enabled != appliedEnabled && def.requiresRestart -> Quad(
            stringResource(R.string.state_pending_restart),
            colors.warning,
            colors.warningContainer,
            colors.warning,
        )
        enabled != appliedEnabled -> Quad(
            stringResource(R.string.state_pending_apply),
            colors.accent,
            colors.accentContainer,
            colors.onAccentContainer,
        )
        else -> Quad(
            stringResource(R.string.state_applied),
            colors.success,
            colors.successContainer,
            colors.success,
        )
    }

    val engineBadge = engineCapabilityLabel(def.id)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IosIconBadge(icon = icon, tint = tint)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.inkPrimary,
                )
                Text(
                    text = stringResource(def.descriptionRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary,
                )
            }
            IosSwitch(
                checked = enabled,
                onCheckedChange = { checked ->
                    if (def.id == "interface.dark_light_switch") {
                        viewModel.setDarkMode(checked)
                    } else {
                        viewModel.toggleFeature(def.id, checked)
                    }
                },
                contentDescriptionLabel = title,
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 44.dp, top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IosStatusPill(
                    label = badgeLabel,
                    dotColor = dotColor,
                    containerColor = bgColor,
                    contentColor = txtColor,
                )
                if (engineBadge != null) {
                    Surface(color = colors.cardMuted, shape = CircleShape) {
                        Text(
                            text = engineBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.inkSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onShowTooltip,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = stringResource(R.string.cd_feature_tooltip, title),
                        tint = colors.inkTertiary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                if (def.subOptionKind != SubOptionKind.NONE) {
                    IconButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = stringResource(R.string.cd_expand_options, title),
                            tint = colors.accent,
                        )
                    }
                }
            }
        }

        if (def.subOptionKind != SubOptionKind.NONE) {
            if (motionEnabled) {
                AnimatedVisibility(visible = expanded) {
                    Column(modifier = Modifier.padding(start = 44.dp, top = 6.dp)) {
                        FeatureSubPanel(kind = def.subOptionKind, uiState = uiState, viewModel = viewModel)
                    }
                }
            } else if (expanded) {
                Column(modifier = Modifier.padding(start = 44.dp, top = 6.dp)) {
                    FeatureSubPanel(kind = def.subOptionKind, uiState = uiState, viewModel = viewModel)
                }
            }
        }
    }
}

private data class Quad(val a: String, val b: Color, val c: Color, val d: Color)

private fun engineCapabilityLabel(featureId: String): String? = when (featureId) {
    "interface.ios_theme",
    "interface.status_view_blur",
    "interface.conversation_preview",
    "interface.edited_message_styling",
    "interface.custom_font",
    "privacy.hide_blue_tick_contacts",
    "privacy.hide_blue_tick_groups",
    "privacy.hide_blue_tick_broadcasts",
    "privacy.hide_second_tick_contacts",
    "privacy.hide_second_tick_groups",
    "privacy.hide_second_tick_broadcasts",
    "privacy.show_blue_tick_after_reply",
    "privacy.hide_view_status",
    "privacy.hide_typing_trigger",
    "privacy.hide_online",
    "privacy.last_seen_freeze",
    "privacy.anti_delete_messages",
    "privacy.anti_delete_status",
    "privacy.who_can_call_me",
    "privacy.aeroplane_mode",
    -> "HOOK"
    "privacy.hide_media_from_gallery",
    "privacy.status_saver",
    -> "ROOT"
    "privacy.disable_forward_tag",
    -> "MAP"
    else -> null
}

private fun iconForFeature(def: FeatureDefinition): Pair<ImageVector, Color> = when {
    def.id.contains("blur") -> Icons.Rounded.BlurOn to WpiosPrimitives.Teal600
    def.id.contains("dark") -> Icons.Rounded.DarkMode to WpiosPrimitives.Indigo600
    def.id.contains("language") -> Icons.Rounded.Language to WpiosPrimitives.Blue600
    def.id.contains("notification") -> Icons.Rounded.Notifications to WpiosPrimitives.Red400
    def.id.contains("lock") || def.id.contains("hide_chat") -> Icons.Rounded.Lock to WpiosPrimitives.Orange500
    def.id.contains("hide_") -> Icons.Rounded.VisibilityOff to WpiosPrimitives.Green600
    def.category == FeatureCategory.INTERFACE -> Icons.Rounded.Palette to WpiosPrimitives.Blue500
    def.category == FeatureCategory.PRIVACY -> Icons.Rounded.Security to WpiosPrimitives.Green600
    def.category == FeatureCategory.MESSAGING -> Icons.Rounded.ChatBubble to WpiosPrimitives.Orange500
    def.category == FeatureCategory.ACCOUNT -> Icons.Rounded.Shield to WpiosPrimitives.Red400
    else -> Icons.Rounded.Extension to WpiosPrimitives.Purple600
}
