package com.mbios.line.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mbios.line.data.schema.ConfigSchema
import com.mbios.line.ui.theme.LocalMotionEnabled
import com.mbios.line.ui.theme.WpiosPrimitives
import com.mbios.line.ui.theme.WpiosTokens

/**
 * Custom vector emblem drawn with Compose Canvas (iOS squircle + chat bubble mark).
 */
@Composable
fun WpiosBrandMark(
    size: Dp = 56.dp,
    modifier: Modifier = Modifier,
) {
    val start = WpiosPrimitives.Blue500
    val end = WpiosPrimitives.Indigo600
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawRoundRect(
            brush = Brush.linearGradient(listOf(start, end), Offset.Zero, Offset(w, h)),
            cornerRadius = CornerRadius(w * 0.24f, h * 0.24f),
        )
        // Minimal speech bubble silhouette
        val bubbleW = w * 0.56f
        val bubbleH = h * 0.44f
        val left = (w - bubbleW) / 2f
        val top = h * 0.24f
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(left, top),
            size = Size(bubbleW, bubbleH),
            cornerRadius = CornerRadius(w * 0.16f, w * 0.16f),
        )
        val tail = Path().apply {
            moveTo(left + bubbleW * 0.26f, top + bubbleH * 0.90f)
            lineTo(left + bubbleW * 0.12f, top + bubbleH * 1.18f)
            lineTo(left + bubbleW * 0.48f, top + bubbleH * 0.94f)
            close()
        }
        drawPath(tail, color = Color.White)
        // Two crisp chat bars inside bubble
        val barColor = start
        drawRoundRect(
            color = barColor,
            topLeft = Offset(left + bubbleW * 0.22f, top + bubbleH * 0.32f),
            size = Size(bubbleW * 0.56f, h * 0.055f),
            cornerRadius = CornerRadius(h * 0.03f, h * 0.03f),
        )
        drawRoundRect(
            color = end,
            topLeft = Offset(left + bubbleW * 0.22f, top + bubbleH * 0.56f),
            size = Size(bubbleW * 0.36f, h * 0.055f),
            cornerRadius = CornerRadius(h * 0.03f, h * 0.03f),
        )
    }
}

/**
 * Authentic iOS 18 inset-grouped container with optional uppercase tracked header.
 */
@Composable
fun IosInsetSection(
    modifier: Modifier = Modifier,
    header: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = WpiosTokens.colors
    val tokens = WpiosTokens.components
    Column(modifier = modifier.fillMaxWidth()) {
        if (!header.isNullOrBlank()) {
            Text(
                text = header.uppercase(),
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                color = colors.inkTertiary,
                modifier = Modifier.padding(start = WpiosPrimitives.SpaceLg, bottom = 6.dp),
            )
        }
        Surface(
            color = colors.card,
            shape = RoundedCornerShape(tokens.cardRadius),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(content = content)
        }
    }
}

@Composable
fun IosHairlineDivider(startInset: Dp = 56.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startInset),
        thickness = WpiosPrimitives.StrokeHairline,
        color = WpiosTokens.colors.divider.copy(alpha = 0.5f),
    )
}

/**
 * Tinted rounded-square icon badge matching iOS Settings rows.
 */
@Composable
fun IosIconBadge(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val tokens = WpiosTokens.components
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(tokens.iconBadgeSize)
            .clip(RoundedCornerShape(tokens.iconBadgeRadius))
            .background(
                Brush.linearGradient(
                    listOf(tint, tint.copy(alpha = 0.78f))
                )
            ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * Authentic 50x30 dp iOS spring pill toggle wrapped in a 48 dp accessible touch target.
 */
@Composable
fun IosSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    contentDescriptionLabel: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = WpiosTokens.colors
    val motionEnabled = LocalMotionEnabled.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.switchActive else colors.switchInactive,
        animationSpec = if (motionEnabled) spring(stiffness = Spring.StiffnessMediumLow) else snap(),
        label = "ios_switch_track",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = if (motionEnabled) {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
        } else {
            snap()
        },
        label = "ios_switch_thumb",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .defaultMinSize(minWidth = 52.dp, minHeight = WpiosPrimitives.MinTouchTarget)
            .semantics { contentDescription = contentDescriptionLabel }
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onCheckedChange(!checked) },
            ),
    ) {
        Box(
            modifier = Modifier
                .width(50.dp)
                .height(30.dp)
                .clip(CircleShape)
                .background(if (enabled) trackColor else trackColor.copy(alpha = 0.45f)),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbOffset.roundToPx(), 0) }
                    .size(26.dp)
                    .shadow(2.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}

/**
 * Compact pill showing a live dot and state label (used on Hero Header & Status grids).
 */
@Composable
fun IosStatusPill(
    label: String,
    dotColor: Color,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = CircleShape,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(text = label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/**
 * Interactive miniature iPhone chat preview updating live as user tweaks interface toggles.
 */
@Composable
fun IosLiveChatPreview(
    config: ConfigSchema,
    incomingSample: String,
    outgoingSample: String,
    editedLabel: String,
    modifier: Modifier = Modifier,
) {
    val norm = config.normalized()
    val iface = norm.interfaceConfig!!
    val priv = norm.privacy!!
    val dark = iface.darkThemeEnabled == true
    val iosTheme = iface.iosThemeEnabled == true

    val bg = if (dark) Color(0xFF0B0E12) else Color(0xFFECE5DD)
    val surfaceTop = if (dark) Color(0xFF1C1C1E) else Color(0xFFF7F7FA)
    val incomingBg = if (dark) Color(0xFF262629) else Color.White
    val incomingInk = if (dark) Color.White else Color.Black
    val outgoingBg = when {
        iosTheme -> WpiosPrimitives.IosOutgoingBlue
        dark -> WpiosPrimitives.WaOutgoingDark
        else -> WpiosPrimitives.WaOutgoingLight
    }
    val outgoingInk = if (iosTheme || dark) Color.White else Color(0xFF111B21)
    val bubbleCorner = when (iface.bubbleStyle) {
        "pill_soft" -> 22.dp
        "flat_modern" -> 8.dp
        else -> 16.dp
    }
    val fontWeight = when (iface.fontFamily) {
        "sf_rounded", "inter" -> FontWeight.Medium
        else -> FontWeight.Normal
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = bg,
        shadowElevation = 2.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column {
            // Miniature iOS header bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(surfaceTop)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(listOf(WpiosPrimitives.Blue500, WpiosPrimitives.Teal500))
                            ),
                    )
                    Column {
                        Text(
                            text = if (iosTheme) "iOS Preview" else "WhatsApp",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = fontWeight),
                            color = incomingInk,
                        )
                        Text(
                            text = if (priv.hideOnline == true) "hidden" else "online",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (priv.hideOnline == true) WpiosPrimitives.DarkInkTertiary else WpiosPrimitives.Green400,
                        )
                    }
                }
                if (iface.statusViewBlurEnabled == true) {
                    StatusBadge(
                        label = "Blur ${iface.statusViewBlurIntensity ?: 40}%",
                        containerColor = WpiosPrimitives.Blue500.copy(alpha = 0.2f),
                        contentColor = WpiosPrimitives.Blue500,
                    )
                }
            }

            // Bubbles preview body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = incomingBg,
                    shape = RoundedCornerShape(
                        topStart = bubbleCorner,
                        topEnd = bubbleCorner,
                        bottomEnd = bubbleCorner,
                        bottomStart = if (iface.bubbleStyle == "ios_tail_less") bubbleCorner else 4.dp,
                    ),
                ) {
                    Text(
                        text = incomingSample,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = fontWeight),
                        color = incomingInk,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }

                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    Surface(
                        color = outgoingBg,
                        shape = RoundedCornerShape(
                            topStart = bubbleCorner,
                            topEnd = bubbleCorner,
                            bottomStart = bubbleCorner,
                            bottomEnd = if (iface.bubbleStyle == "ios_tail_less") bubbleCorner else 4.dp,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.End,
                        ) {
                            Text(
                                text = outgoingSample,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = fontWeight),
                                color = outgoingInk,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (iface.editedMessageStylingEnabled == true) {
                                    val isPill = iface.editedMessageStyleVariant == "pill"
                                    val isItalic = iface.editedMessageStyleVariant == "italic_badge"
                                    Text(
                                        text = editedLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontStyle = if (isItalic) FontStyle.Italic else FontStyle.Normal,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = outgoingInk.copy(alpha = 0.85f),
                                        modifier = if (isPill) {
                                            Modifier
                                                .clip(CircleShape)
                                                .background(Color.White.copy(alpha = 0.22f))
                                                .padding(horizontal = 6.dp, vertical = 1.dp)
                                        } else {
                                            Modifier
                                        },
                                    )
                                }
                                Text(
                                    text = "14:20",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = outgoingInk.copy(alpha = 0.72f),
                                )
                                Icon(
                                    imageVector = Icons.Rounded.DoneAll,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp),
                                    tint = if (priv.hideBlueTickContacts == true) {
                                        outgoingInk.copy(alpha = 0.55f)
                                    } else {
                                        Color(0xFF7DD3FC)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact numeric PIN pad with animated dot indicators for App Lock and Hide Chat flows.
 */
@Composable
fun IosPinPad(
    enteredLength: Int,
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
    maxLength: Int = 4,
) {
    val colors = WpiosTokens.colors
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(maxLength) { idx ->
                val filled = idx < enteredLength
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(if (filled) colors.accent else colors.cardMuted),
                )
            }
        }
        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("", "0", "DEL"),
        )
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                row.forEach { key ->
                    when (key) {
                        "" -> Spacer(modifier = Modifier.size(56.dp))
                        "DEL" -> Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onBackspace),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                contentDescription = "Backspace",
                                tint = colors.inkSecondary,
                            )
                        }
                        else -> Surface(
                            color = colors.cardMuted,
                            shape = CircleShape,
                            modifier = Modifier
                                .size(56.dp)
                                .clickable { if (enteredLength < maxLength) onDigit(key) },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = key,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = colors.inkPrimary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
