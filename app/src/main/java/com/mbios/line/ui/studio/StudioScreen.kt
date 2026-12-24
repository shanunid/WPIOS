package com.mbios.line.ui.studio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mbios.line.R
import com.mbios.line.ui.components.AppIconGlyphCard
import com.mbios.line.ui.components.IosInsetSection
import com.mbios.line.ui.components.IosSwitch
import com.mbios.line.ui.components.IphoneFrameMockup
import com.mbios.line.ui.components.MiniBubbleShapeCard
import com.mbios.line.ui.components.MiniThemeSwatchCard
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.state.ControllerViewModel
import com.mbios.line.ui.theme.WpiosPrimitives
import com.mbios.line.ui.theme.WpiosTokens

/**
 * Interactive Visual Theme, Icon, Bubble, Typography & Status Blur Studio.
 * Changes preview instantaneously in the live iPhone bezel and re-skin WPIOS itself.
 */
@Composable
fun StudioScreen(
    uiState: ControllerUiState,
    viewModel: ControllerViewModel,
) {
    val colors = WpiosTokens.colors
    val tokens = WpiosTokens.components
    val cfg = uiState.draftConfig.normalized()
    val iface = cfg.interfaceConfig!!
    var previewMode by remember { mutableStateOf("chat") }

    val themePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
            viewModel.updateDraft(
                cfg.copy(
                    interfaceConfig = iface.copy(
                        themeCustomizationEnabled = true,
                        customThemeFileName = name,
                        activeThemeName = "custom",
                    ),
                ),
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = tokens.screenHorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(tokens.sectionGap),
    ) {
        item {
            Spacer(modifier = Modifier.height(WpiosPrimitives.SpaceSm))
            Text(
                text = stringResource(R.string.studio_title),
                style = MaterialTheme.typography.displaySmall,
                color = colors.inkPrimary,
            )
            Text(
                text = stringResource(R.string.studio_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkSecondary,
            )
        }

        // Segmented preview mode switcher
        item {
            Surface(
                color = colors.cardMuted,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf("chat" to R.string.studio_tab_chat, "status" to R.string.studio_tab_status).forEach { (key, labelRes) ->
                        val selected = previewMode == key
                        Surface(
                            color = if (selected) colors.card else Color.Transparent,
                            shape = CircleShape,
                            shadowElevation = if (selected) 2.dp else 0.dp,
                            modifier = Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .clickable { previewMode = key },
                        ) {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) colors.inkPrimary else colors.inkSecondary,
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }

        item {
            IphoneFrameMockup(
                config = cfg,
                incomingSample = stringResource(R.string.preview_msg_incoming),
                outgoingSample = stringResource(R.string.preview_msg_outgoing),
                editedLabel = stringResource(R.string.preview_edited_label),
                onlineLabel = stringResource(R.string.preview_online_label),
                hiddenLabel = stringResource(R.string.preview_hidden_label),
                typingPlaceholder = stringResource(R.string.preview_composer_hint),
                previewMode = previewMode,
            )
        }

        // Theme gallery (re-skins both WPIOS AND hooked WhatsApp chrome)
        item {
            IosInsetSection(header = stringResource(R.string.studio_themes_header)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MiniThemeSwatchCard(
                            name = "iOS 18 Blue",
                            swatches = listOf(Color(0xFF007AFF), Color(0xFF5856D6), Color(0xFFF2F2F7)),
                            selected = iface.activeThemeName == "ios_default",
                            onClick = {
                                viewModel.setDarkMode(false)
                                viewModel.updateDraft(
                                    cfg.copy(
                                        interfaceConfig = iface.copy(
                                            iosThemeEnabled = true,
                                            themeCustomizationEnabled = true,
                                            darkThemeEnabled = false,
                                            activeThemeName = "ios_default",
                                        ),
                                    ),
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                        MiniThemeSwatchCard(
                            name = "OLED Black",
                            swatches = listOf(Color(0xFF000000), Color(0xFF1C1C1E), Color(0xFF0A84FF)),
                            selected = iface.activeThemeName == "ios_oled_black",
                            onClick = {
                                viewModel.setDarkMode(true)
                                viewModel.updateDraft(
                                    cfg.copy(
                                        interfaceConfig = iface.copy(
                                            iosThemeEnabled = true,
                                            themeCustomizationEnabled = true,
                                            darkThemeEnabled = true,
                                            activeThemeName = "ios_oled_black",
                                        ),
                                    ),
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MiniThemeSwatchCard(
                            name = "Minimal Gray",
                            swatches = listOf(Color(0xFF3A4150), Color(0xFF8E9AAF), Color(0xFFECEEF2)),
                            selected = iface.activeThemeName == "ios_minimal_gray",
                            onClick = {
                                viewModel.updateDraft(
                                    cfg.copy(
                                        interfaceConfig = iface.copy(
                                            iosThemeEnabled = true,
                                            themeCustomizationEnabled = true,
                                            activeThemeName = "ios_minimal_gray",
                                        ),
                                    ),
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                        MiniThemeSwatchCard(
                            name = "Emerald",
                            swatches = listOf(Color(0xFF047857), Color(0xFF10B981), Color(0xFFD1FAE5)),
                            selected = iface.activeThemeName == "ios_emerald",
                            onClick = {
                                viewModel.updateDraft(
                                    cfg.copy(
                                        interfaceConfig = iface.copy(
                                            iosThemeEnabled = true,
                                            themeCustomizationEnabled = true,
                                            activeThemeName = "ios_emerald",
                                        ),
                                    ),
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedButton(
                        onClick = { themePicker.launch(arrayOf("application/json", "application/zip", "*/*")) },
                        shape = RoundedCornerShape(WpiosPrimitives.RadiusMd),
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = tokens.minTouchTarget),
                    ) {
                        Text(stringResource(R.string.action_import_theme))
                    }
                }
            }
        }

        // Chat bubble gallery
        item {
            IosInsetSection(header = stringResource(R.string.studio_bubbles_header)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val rows = listOf(
                        listOf("ios_classic" to "iOS Classic", "ios_tail_less" to "Tail-less"),
                        listOf("pill_soft" to "Pill Soft", "flat_modern" to "Flat Modern"),
                    )
                    rows.forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            pair.forEach { (key, label) ->
                                MiniBubbleShapeCard(
                                    styleKey = key,
                                    label = label,
                                    selected = iface.bubbleStyle == key,
                                    onClick = {
                                        viewModel.updateDraft(
                                            cfg.copy(
                                                interfaceConfig = iface.copy(
                                                    bubbleCustomizationEnabled = true,
                                                    bubbleStyle = key,
                                                ),
                                            ),
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }

        // App icon glyph gallery
        item {
            IosInsetSection(header = stringResource(R.string.studio_icons_header)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        "ios_blue" to "Blue",
                        "ios_green" to "Green",
                        "dark_graphite" to "Dark",
                        "minimal_white" to "Light",
                    ).forEach { (key, label) ->
                        AppIconGlyphCard(
                            styleKey = key,
                            label = label,
                            selected = iface.appIconStyle == key,
                            onClick = {
                                viewModel.updateDraft(
                                    cfg.copy(
                                        interfaceConfig = iface.copy(
                                            appIconCustomizationEnabled = true,
                                            appIconStyle = key,
                                        ),
                                    ),
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // Status blur live slider
        item {
            val blurCd = stringResource(R.string.feat_status_blur_title)
            IosInsetSection(header = stringResource(R.string.feat_status_blur_title)) {
                Column(
                    modifier = Modifier.padding(tokens.cardPadding),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.sub_blur_intensity, iface.statusViewBlurIntensity ?: 40),
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.inkPrimary,
                            )
                            Text(
                                text = stringResource(R.string.studio_blur_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.inkSecondary,
                            )
                        }
                        IosSwitch(
                            checked = iface.statusViewBlurEnabled == true,
                            onCheckedChange = { enabled ->
                                previewMode = "status"
                                viewModel.updateDraft(
                                    cfg.copy(interfaceConfig = iface.copy(statusViewBlurEnabled = enabled)),
                                )
                            },
                            contentDescriptionLabel = blurCd,
                        )
                    }
                    Slider(
                        value = (iface.statusViewBlurIntensity ?: 40).toFloat(),
                        onValueChange = {
                            previewMode = "status"
                            viewModel.updateDraft(
                                cfg.copy(
                                    interfaceConfig = iface.copy(
                                        statusViewBlurEnabled = it.toInt() > 0,
                                        statusViewBlurIntensity = it.toInt(),
                                    ),
                                ),
                            )
                        },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = colors.accent,
                            activeTrackColor = colors.accent,
                        ),
                    )
                }
            }
        }

        // Typography & Edited badge gallery
        item {
            IosInsetSection(header = stringResource(R.string.studio_type_header)) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            "sf_rounded" to "Rounded",
                            "sf_pro" to "Clean",
                            "inter" to "Compact",
                            "system" to "System",
                        ).forEach { (key, label) ->
                            val selected = iface.fontFamily == key
                            Surface(
                                color = if (selected) colors.accentContainer else colors.canvas,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    if (selected) 1.5.dp else 0.5.dp,
                                    if (selected) colors.accent else colors.cardBorder,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        viewModel.updateDraft(
                                            cfg.copy(
                                                interfaceConfig = iface.copy(
                                                    fontCustomizationEnabled = key != "system",
                                                    fontFamily = key,
                                                ),
                                            ),
                                        )
                                    },
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        text = "Aa",
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontWeight = if (key == "sf_rounded") FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        color = if (selected) colors.onAccentContainer else colors.inkPrimary,
                                    )
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.inkSecondary,
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("subtle", "pill", "italic_badge").forEach { variant ->
                            val selected = iface.editedMessageStyleVariant == variant
                            Surface(
                                color = if (selected) colors.accentContainer else colors.canvas,
                                shape = CircleShape,
                                border = BorderStroke(
                                    if (selected) 1.5.dp else 0.5.dp,
                                    if (selected) colors.accent else colors.cardBorder,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .clickable {
                                        viewModel.updateDraft(
                                            cfg.copy(
                                                interfaceConfig = iface.copy(
                                                    editedMessageStylingEnabled = true,
                                                    editedMessageStyleVariant = variant,
                                                ),
                                            ),
                                        )
                                    },
                            ) {
                                Text(
                                    text = stringResource(R.string.preview_edited_label),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontStyle = if (variant == "italic_badge") FontStyle.Italic else FontStyle.Normal,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = if (selected) colors.onAccentContainer else colors.inkPrimary,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    modifier = Modifier.padding(vertical = 10.dp),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(tokens.bottomBarClearance))
        }
    }
}
