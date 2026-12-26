package com.mbios.line.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mbios.line.R
import com.mbios.line.contract.SupportedLocale
import com.mbios.line.contract.ThemeMode
import com.mbios.line.data.platform.BidiUtils
import com.mbios.line.hook.ui.LauncherAliasGuard
import com.mbios.line.themecatalog.BundledThemes
import com.mbios.line.ui.components.BannerTone
import com.mbios.line.ui.components.GroupDivider
import com.mbios.line.ui.components.InsetGroup
import com.mbios.line.ui.components.KeyValueRow
import com.mbios.line.ui.components.NoticeBanner
import com.mbios.line.ui.components.SectionHeading
import com.mbios.line.ui.components.StatusPill
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.theme.LocalWpiosColors
import com.mbios.line.ui.theme.WpiosMetrics

@Composable
fun StudioScreen(
    state: ControllerUiState,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetReduceMotion: (Boolean) -> Unit,
    onSelectLocale: (SupportedLocale) -> Unit,
    onSwitchAlias: (String) -> Unit,
    onSelectTheme: (String) -> Unit,
    onImportJson: (Uri) -> Unit,
    onImportZip: (Uri) -> Unit,
    onExportZip: (Uri) -> Unit,
    onDeleteTheme: (String) -> Unit,
    onPickWallpaper: (Uri) -> Unit,
    onClearWallpaper: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalWpiosColors.current

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) onImportJson(uri) }

    val importZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) onImportZip(uri) }

    val exportZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri -> if (uri != null) onExportZip(uri) }

    val wallpaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) onPickWallpaper(uri) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(WpiosMetrics.Space16),
        verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space12),
    ) {
        Text(
            text = stringResource(R.string.studio_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.onSurface,
        )

        SectionHeading(title = stringResource(R.string.studio_appearance_section))
        InsetGroup {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(WpiosMetrics.Space12),
                horizontalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
            ) {
                ThemeMode.entries.forEach { mode ->
                    val labelRes = when (mode) {
                        ThemeMode.DARK -> R.string.studio_theme_dark
                        ThemeMode.LIGHT -> R.string.studio_theme_light
                        ThemeMode.SYSTEM -> R.string.studio_theme_system
                    }
                    FilterChip(
                        selected = state.themeMode == mode,
                        onClick = { onSetThemeMode(mode) },
                        label = { Text(text = stringResource(labelRes)) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = WpiosMetrics.MinTouchTarget),
                    )
                }
            }
            GroupDivider()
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
                        text = stringResource(R.string.studio_reduce_motion),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.studio_reduce_motion_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceMuted,
                    )
                }
                Switch(checked = state.reduceMotion, onCheckedChange = onSetReduceMotion)
            }
        }

        SectionHeading(title = stringResource(R.string.studio_language_section))
        InsetGroup {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(WpiosMetrics.Space12),
                verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
            ) {
                SupportedLocale.entries.forEach { loc ->
                    val displayLabel = when (loc) {
                        SupportedLocale.INDONESIAN -> "Bahasa Indonesia (${BidiUtils.isolateLtr(loc.bcp47Tag)})"
                        SupportedLocale.ENGLISH -> "English (${BidiUtils.isolateLtr(loc.bcp47Tag)})"
                        SupportedLocale.SPANISH -> "Español (${BidiUtils.isolateLtr(loc.bcp47Tag)})"
                        SupportedLocale.HINDI -> "हिन्दी (${BidiUtils.isolateLtr(loc.bcp47Tag)})"
                        SupportedLocale.ARABIC -> "العربية (${BidiUtils.isolateLtr(loc.bcp47Tag)})"
                    }
                    FilterChip(
                        selected = state.locale == loc,
                        onClick = { onSelectLocale(loc) },
                        label = { Text(text = displayLabel) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = WpiosMetrics.MinTouchTarget),
                    )
                }
            }
        }

        SectionHeading(title = stringResource(R.string.studio_launcher_icon_section))
        Text(
            text = stringResource(R.string.studio_launcher_icon_desc),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceMuted,
        )
        InsetGroup {
            val aliases = listOf(
                LauncherAliasGuard.DEFAULT_ALIAS to R.string.studio_alias_default,
                "com.mbios.line.LauncherDark" to R.string.studio_alias_dark,
                "com.mbios.line.LauncherMinimal" to R.string.studio_alias_minimal,
                "com.mbios.line.LauncherClassic" to R.string.studio_alias_classic,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(WpiosMetrics.Space12),
                horizontalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
            ) {
                aliases.forEach { (fqcn, labelRes) ->
                    FilterChip(
                        selected = state.activeAlias == fqcn,
                        onClick = { onSwitchAlias(fqcn) },
                        label = { Text(text = stringResource(labelRes)) },
                        modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
                    )
                }
            }
        }

        SectionHeading(title = stringResource(R.string.studio_themes_section))
        NoticeBanner(
            title = "${stringResource(R.string.studio_remote_title)} — ${stringResource(R.string.state_deferred_disabled)}",
            body = stringResource(R.string.studio_remote_desc),
            tone = BannerTone.INFO,
            iconRes = R.drawable.ic_info,
        )
        InsetGroup {
            val swatchCd = stringResource(R.string.cd_theme_swatch)
            state.availableThemes.forEachIndexed { idx, manifest ->
                if (idx > 0) GroupDivider()
                val isActive = manifest.id == state.activeThemeId
                val isBundled = BundledThemes.byId(manifest.id) != null
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = WpiosMetrics.MinTouchTarget)
                        .clickable(role = Role.Button) { onSelectTheme(manifest.id) }
                        .padding(horizontal = WpiosMetrics.Space16, vertical = WpiosMetrics.Space12),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val accentHex = parseHexColor(manifest.tokens["accent"]) ?: colors.primary
                        val bgHex = parseHexColor(manifest.tokens["background"]) ?: colors.background
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(bgHex)
                                .border(3.dp, accentHex, CircleShape)
                                .semantics { contentDescription = swatchCd },
                        )
                        Spacer(modifier = Modifier.width(WpiosMetrics.Space12))
                        Column {
                            Text(
                                text = manifest.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurface,
                            )
                            Text(
                                text = BidiUtils.isolateLtr("${manifest.id} v${manifest.versionCode}"),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceMuted,
                            )
                        }
                    }
                    if (isActive) {
                        StatusPill(
                            label = stringResource(R.string.studio_themes_active),
                            containerColor = colors.positiveContainer,
                            contentColor = colors.positive,
                        )
                    } else if (!isBundled) {
                        TextButton(
                            onClick = { onDeleteTheme(manifest.id) },
                            modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
                        ) {
                            Text(text = stringResource(R.string.action_delete))
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
        ) {
            OutlinedButton(
                onClick = { importJsonLauncher.launch(arrayOf("application/json", "text/plain")) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = WpiosMetrics.MinTouchTarget),
            ) {
                Text(text = stringResource(R.string.studio_theme_import_json))
            }
            OutlinedButton(
                onClick = { importZipLauncher.launch(arrayOf("application/zip", "application/octet-stream")) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = WpiosMetrics.MinTouchTarget),
            ) {
                Text(text = stringResource(R.string.studio_theme_import_zip))
            }
        }
        Button(
            onClick = { exportZipLauncher.launch("${state.activeThemeId}.zip") },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = WpiosMetrics.MinTouchTarget),
        ) {
            Text(text = stringResource(R.string.studio_theme_export_zip))
        }

        SectionHeading(title = stringResource(R.string.studio_wallpaper_section))
        InsetGroup {
            val saved = state.wallpaperSavedInfo
            KeyValueRow(
                label = stringResource(R.string.studio_wallpaper_section),
                value = if (saved != null) {
                    stringResource(
                        R.string.studio_wallpaper_saved,
                        saved.widthPx,
                        saved.heightPx,
                        saved.format,
                    )
                } else {
                    stringResource(R.string.studio_wallpaper_desc)
                },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
        ) {
            Button(
                onClick = {
                    wallpaperPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = WpiosMetrics.MinTouchTarget),
            ) {
                Text(text = stringResource(R.string.action_pick_wallpaper))
            }
            OutlinedButton(
                onClick = onClearWallpaper,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = WpiosMetrics.MinTouchTarget),
            ) {
                Text(text = stringResource(R.string.action_clear_wallpaper))
            }
        }
        Text(
            text = stringResource(R.string.studio_lock_section_note),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceMuted,
        )
    }
}

private fun parseHexColor(hex: String?): Color? {
    if (hex == null || !hex.startsWith("#") || (hex.length != 9 && hex.length != 7)) return null
    return runCatching {
        val normalized = if (hex.length == 7) "FF${hex.substring(1)}" else hex.substring(1)
        Color(normalized.toLong(16))
    }.getOrNull()
}
