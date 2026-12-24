package com.mbios.line.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mbios.line.data.schema.ConfigChange
import com.mbios.line.ui.theme.WpiosPrimitives
import com.mbios.line.ui.theme.WpiosTokens
import com.mbios.line.xposed.HookHealthSnapshot

/**
 * Dynamic frosted floating Apply capsule that springs up above the bottom tab bar whenever
 * unsaved config changes exist.
 */
@Composable
fun FloatingApplyBar(
    visible: Boolean,
    pendingCount: Int,
    waiting: Boolean,
    canApply: Boolean,
    labelText: String,
    applyButtonText: String,
    onApply: () -> Unit,
    onResetDraft: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WpiosTokens.colors
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(
            initialOffsetY = { it / 2 },
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        ) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
        modifier = modifier,
    ) {
        Surface(
            shape = CircleShape,
            color = colors.card.copy(alpha = 0.96f),
            border = BorderStroke(0.8.dp, colors.accent.copy(alpha = 0.38f)),
            modifier = Modifier
                .fillMaxWidth()
                .shadow(16.dp, CircleShape, clip = false),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(colors.accent),
                ) {
                    Text(
                        text = pendingCount.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                    )
                }
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onResetDraft),
                )
                Button(
                    onClick = onApply,
                    enabled = canApply && !waiting,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                    modifier = Modifier.defaultMinSize(minHeight = 40.dp),
                ) {
                    if (waiting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.White,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.RocketLaunch,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = applyButtonText, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

/**
 * Curated one-tap preset card for the Home Command Center carousel.
 */
@Composable
fun QuickPresetCard(
    badge: String,
    title: String,
    subtitle: String,
    selected: Boolean,
    gradient: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.Transparent,
        border = if (selected) BorderStroke(2.dp, Color.White.copy(alpha = 0.85f)) else null,
        modifier = modifier
            .width(156.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(gradient))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = Color.White.copy(alpha = 0.22f),
                    shape = CircleShape,
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.84f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Visual theme swatch card for StudioScreen.
 */
@Composable
fun MiniThemeSwatchCard(
    name: String,
    swatches: List<Color>,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WpiosTokens.colors
    Surface(
        color = colors.card,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            width = if (selected) 2.dp else 0.75.dp,
            color = if (selected) colors.accent else colors.cardBorder,
        ),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(RoundedCornerShape(12.dp)),
            ) {
                swatches.forEach { c ->
                    Box(modifier = Modifier.weight(1f).height(42.dp).background(c))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/**
 * Visual chat bubble silhouette card for StudioScreen.
 */
@Composable
fun MiniBubbleShapeCard(
    styleKey: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WpiosTokens.colors
    val corner = when (styleKey) {
        "pill_soft" -> 20.dp
        "flat_modern" -> 6.dp
        else -> 14.dp
    }
    Surface(
        color = colors.card,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            width = if (selected) 2.dp else 0.75.dp,
            color = if (selected) colors.accent else colors.cardBorder,
        ),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.canvas)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .width(46.dp)
                        .height(14.dp)
                        .clip(
                            RoundedCornerShape(
                                topStart = corner,
                                topEnd = corner,
                                bottomEnd = corner,
                                bottomStart = if (styleKey == "ios_tail_less") corner else 3.dp,
                            ),
                        )
                        .background(colors.cardMuted),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .width(56.dp)
                        .height(16.dp)
                        .clip(
                            RoundedCornerShape(
                                topStart = corner,
                                topEnd = corner,
                                bottomStart = corner,
                                bottomEnd = if (styleKey == "ios_tail_less") corner else 3.dp,
                            ),
                        )
                        .background(colors.accent),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) colors.accent else colors.inkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Custom Canvas app icon picker card.
 */
@Composable
fun AppIconGlyphCard(
    styleKey: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WpiosTokens.colors
    Surface(
        color = colors.card,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            width = if (selected) 2.dp else 0.75.dp,
            color = if (selected) colors.accent else colors.cardBorder,
        ),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            WpiosBrandMark(size = 48.dp, style = styleKey)
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) colors.accent else colors.inkPrimary,
                maxLines = 1,
            )
        }
    }
}

/**
 * Structured Before -> After pending diff row replacing raw monospace dumps.
 */
@Composable
fun DiffComparisonRow(change: ConfigChange) {
    val colors = WpiosTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = change.path.substringAfter('.'),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = colors.inkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(color = colors.cardMuted, shape = RoundedCornerShape(6.dp)) {
                Text(
                    text = change.oldValue,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = colors.inkSecondary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(13.dp),
            )
            Surface(color = colors.accentContainer, shape = RoundedCornerShape(6.dp)) {
                Text(
                    text = change.newValue,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = colors.onAccentContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/**
 * Segmented hook health meter visualizing Active / Skipped / Unsupported / Error counts.
 */
@Composable
fun HookHealthMeter(
    health: HookHealthSnapshot,
    activeLabel: String,
    unsupportedLabel: String,
    errorsLabel: String,
    blockedLabel: String,
    modifier: Modifier = Modifier,
) {
    val colors = WpiosTokens.colors
    val total = (health.active + health.skipped + health.unsupported + health.errors).coerceAtLeast(1)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(CircleShape)
                .background(colors.cardMuted),
        ) {
            if (health.active > 0) {
                Box(modifier = Modifier.weight(health.active.toFloat() / total).height(8.dp).background(colors.success))
            }
            if (health.skipped > 0) {
                Box(modifier = Modifier.weight(health.skipped.toFloat() / total).height(8.dp).background(colors.accent))
            }
            if (health.unsupported > 0) {
                Box(modifier = Modifier.weight(health.unsupported.toFloat() / total).height(8.dp).background(colors.warning))
            }
            if (health.errors > 0) {
                Box(modifier = Modifier.weight(health.errors.toFloat() / total).height(8.dp).background(colors.danger))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            MetricPill(activeLabel, health.active.toString(), colors.success)
            MetricPill(unsupportedLabel, health.unsupported.toString(), colors.warning)
            MetricPill(errorsLabel, health.errors.toString(), colors.danger)
            MetricPill(blockedLabel, health.intercepted.toString(), colors.accent)
        }
    }
}

@Composable
private fun MetricPill(label: String, value: String, color: Color) {
    val colors = WpiosTokens.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = color,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.inkTertiary,
        )
    }
}
