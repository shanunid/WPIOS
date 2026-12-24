package com.mbios.line.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Videocam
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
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
    style: String = "ios_blue",
    modifier: Modifier = Modifier,
) {
    val (start, end, bubbleColor) = when (style) {
        "ios_green" -> Triple(Color(0xFF34C759), Color(0xFF047857), Color.White)
        "dark_graphite" -> Triple(Color(0xFF2C2C2E), Color(0xFF0A0A0C), Color(0xFFE5E5EA))
        "minimal_white" -> Triple(Color(0xFFF5F5F7), Color(0xFFE5E5EA), Color(0xFF007AFF))
        else -> Triple(WpiosPrimitives.Blue500, WpiosPrimitives.Indigo600, Color.White)
    }
    val barColor1 = if (style == "minimal_white") Color.White else start
    val barColor2 = if (style == "minimal_white") Color.White.copy(alpha = 0.85f) else end

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawRoundRect(
            brush = Brush.linearGradient(listOf(start, end), Offset.Zero, Offset(w, h)),
            cornerRadius = CornerRadius(w * 0.25f, h * 0.25f),
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.25f),
            style = Stroke(width = (w * 0.02f).coerceAtLeast(1f)),
            cornerRadius = CornerRadius(w * 0.25f, h * 0.25f),
        )
        val bubbleW = w * 0.56f
        val bubbleH = h * 0.44f
        val left = (w - bubbleW) / 2f
        val top = h * 0.23f
        drawRoundRect(
            color = bubbleColor,
            topLeft = Offset(left, top),
            size = Size(bubbleW, bubbleH),
            cornerRadius = CornerRadius(w * 0.16f, w * 0.16f),
        )
        val tail = Path().apply {
            moveTo(left + bubbleW * 0.26f, top + bubbleH * 0.88f)
            lineTo(left + bubbleW * 0.12f, top + bubbleH * 1.18f)
            lineTo(left + bubbleW * 0.50f, top + bubbleH * 0.92f)
            close()
        }
        drawPath(tail, color = bubbleColor)
        drawRoundRect(
            color = barColor1,
            topLeft = Offset(left + bubbleW * 0.22f, top + bubbleH * 0.30f),
            size = Size(bubbleW * 0.56f, h * 0.06f),
            cornerRadius = CornerRadius(h * 0.03f, h * 0.03f),
        )
        drawRoundRect(
            color = barColor2,
            topLeft = Offset(left + bubbleW * 0.22f, top + bubbleH * 0.55f),
            size = Size(bubbleW * 0.36f, h * 0.06f),
            cornerRadius = CornerRadius(h * 0.03f, h * 0.03f),
        )
    }
}

/**
 * Animated live indicator dot (respects Reduce Motion setting).
 */
@Composable
fun PulsingDot(
    color: Color,
    active: Boolean,
    size: Dp = 8.dp,
    modifier: Modifier = Modifier,
) {
    val motionEnabled = LocalMotionEnabled.current
    val pulseAlpha = if (active && motionEnabled) {
        val transition = rememberInfiniteTransition(label = "pulse_dot")
        val a by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "pulse_alpha",
        )
        a
    } else {
        1f
    }
    Box(
        modifier = modifier
            .size(size)
            .alpha(pulseAlpha)
            .clip(CircleShape)
            .background(color),
    )
}

/**
 * Authentic iOS 18 inset-grouped container with subtle specular hairline border.
 */
@Composable
fun IosInsetSection(
    modifier: Modifier = Modifier,
    header: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = WpiosTokens.colors
    val tokens = WpiosTokens.components
    Column(modifier = modifier.fillMaxWidth()) {
        if (!header.isNullOrBlank() || trailing != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = WpiosPrimitives.SpaceLg, end = WpiosPrimitives.SpaceSm, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!header.isNullOrBlank()) {
                    Text(
                        text = header.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.9.sp),
                        color = colors.inkTertiary,
                    )
                }
                trailing?.invoke()
            }
        }
        Surface(
            color = colors.card,
            shape = RoundedCornerShape(tokens.cardRadius),
            border = BorderStroke(0.5.dp, colors.cardBorder),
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
        color = WpiosTokens.colors.divider.copy(alpha = 0.45f),
    )
}

/**
 * Tinted rounded-square icon badge matching iOS 18 Settings rows.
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
                    listOf(tint, tint.copy(alpha = 0.72f)),
                ),
            )
            .border(0.5.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(tokens.iconBadgeRadius)),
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
 * Compact pill showing a dot and state label.
 */
@Composable
fun IosStatusPill(
    label: String,
    dotColor: Color,
    containerColor: Color,
    contentColor: Color,
    pulse: Boolean = false,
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
            PulsingDot(color = dotColor, active = pulse, size = 7.dp)
            Text(text = label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

/**
 * Realistic miniature iPhone bezel preview with Dynamic Island, live chat bubbles,
 * header styling, status blur simulation, typing bar, and privacy tick indicators.
 */
@Composable
fun IphoneFrameMockup(
    config: ConfigSchema,
    incomingSample: String,
    outgoingSample: String,
    editedLabel: String,
    onlineLabel: String,
    hiddenLabel: String,
    typingPlaceholder: String,
    previewMode: String = "chat",
    modifier: Modifier = Modifier,
) {
    val norm = config.normalized()
    val iface = norm.interfaceConfig!!
    val priv = norm.privacy!!
    val theme = iface.activeThemeName ?: "ios_default"
    val dark = iface.darkThemeEnabled == true || theme == "ios_oled_black"
    val iosTheme = iface.iosThemeEnabled == true

    val bg = when {
        theme == "ios_oled_black" -> Color(0xFF050507)
        theme == "ios_emerald" && dark -> Color(0xFF071A14)
        theme == "ios_emerald" -> Color(0xFFE7F5EE)
        theme == "ios_minimal_gray" && dark -> Color(0xFF101216)
        theme == "ios_minimal_gray" -> Color(0xFFECEEF2)
        dark -> Color(0xFF0B0E13)
        else -> Color(0xFFECE5DD)
    }
    val chromeBg = if (dark) Color(0xFF141417) else Color(0xFFF7F7FA)
    val incomingBg = if (dark) Color(0xFF242428) else Color.White
    val incomingInk = if (dark) Color.White else Color.Black
    val outgoingBg = when {
        theme == "ios_emerald" -> Color(0xFF059669)
        theme == "ios_minimal_gray" && dark -> Color(0xFF334155)
        theme == "ios_minimal_gray" -> Color(0xFF1E293B)
        iosTheme -> WpiosPrimitives.IosOutgoingBlue
        dark -> WpiosPrimitives.WaOutgoingDark
        else -> WpiosPrimitives.WaOutgoingLight
    }
    val outgoingInk = if (iosTheme || dark || theme == "ios_emerald" || theme == "ios_minimal_gray") {
        Color.White
    } else {
        Color(0xFF111B21)
    }
    val bubbleCorner = when (iface.bubbleStyle) {
        "pill_soft" -> 22.dp
        "flat_modern" -> 7.dp
        else -> 16.dp
    }
    val fontFamily = when (iface.fontFamily) {
        "inter" -> FontFamily.SansSerif
        "sf_pro" -> FontFamily.Default
        else -> FontFamily.SansSerif
    }
    val fontWeight = when (iface.fontFamily) {
        "sf_rounded", "inter" -> FontWeight.Medium
        else -> FontWeight.Normal
    }

    // Outer iPhone titanium bezel
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .background(if (dark) Color(0xFF262629) else Color(0xFF1C1C1E))
            .padding(6.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(bg),
        ) {
            // Dynamic Island + iOS status bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(chromeBg)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "09:41",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = incomingInk,
                )
                Box(
                    modifier = Modifier
                        .width(68.dp)
                        .height(18.dp)
                        .clip(CircleShape)
                        .background(Color.Black),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(WpiosPrimitives.Green400))
                    Text(
                        text = if (priv.aeroplaneMode == true) "AIR" else "5G",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (priv.aeroplaneMode == true) WpiosPrimitives.Orange500 else incomingInk,
                    )
                }
            }

            if (previewMode == "status") {
                // Live status blur simulation card
                val blurAmount = if (iface.statusViewBlurEnabled == true) {
                    ((iface.statusViewBlurIntensity ?: 40) / 7f).dp
                } else {
                    0.dp
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .then(if (blurAmount > 0.dp) Modifier.blur(blurAmount) else Modifier)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        Color(0xFF0A84FF),
                                        Color(0xFF5E5CE6),
                                        Color(0xFFFF375F),
                                    ),
                                ),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            WpiosBrandMark(size = 42.dp, style = iface.appIconStyle ?: "ios_blue")
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = incomingSample,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                            )
                        }
                    }
                    // Progress bars top
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f).height(2.5.dp).clip(CircleShape).background(Color.White))
                        Box(modifier = Modifier.weight(1f).height(2.5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.4f)))
                        Box(modifier = Modifier.weight(1f).height(2.5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.4f)))
                    }
                    Surface(
                        color = if (iface.statusViewBlurEnabled == true) Color(0xCC0A84FF) else Color(0x88000000),
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 24.dp, end = 12.dp),
                    ) {
                        Text(
                            text = if (iface.statusViewBlurEnabled == true) "Blur ${iface.statusViewBlurIntensity ?: 40}%" else "Blur OFF",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            } else {
                // Header bar adapting to headerStyle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(chromeBg)
                        .padding(
                            horizontal = 14.dp,
                            vertical = if (iface.headerStyle == "ios_large_title") 10.dp else 7.dp,
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        WpiosBrandMark(size = 28.dp, style = iface.appIconStyle ?: "ios_blue")
                        Column {
                            Text(
                                text = if (iosTheme) "WPIOS · iOS" else "WhatsApp",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = fontFamily,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = incomingInk,
                            )
                            Text(
                                text = if (priv.hideOnline == true) hiddenLabel else onlineLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (priv.hideOnline == true) WpiosPrimitives.DarkInkTertiary else WpiosPrimitives.Green400,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = if (iosTheme) WpiosPrimitives.Blue500 else incomingInk.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp),
                        )
                        Icon(
                            imageVector = Icons.Rounded.Call,
                            contentDescription = null,
                            tint = if (iosTheme) WpiosPrimitives.Blue500 else incomingInk.copy(alpha = 0.7f),
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }

                // Messages body
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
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
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = fontFamily,
                                fontWeight = fontWeight,
                            ),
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
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = fontFamily,
                                        fontWeight = fontWeight,
                                    ),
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
                                            color = outgoingInk.copy(alpha = 0.88f),
                                            modifier = if (isPill) {
                                                Modifier
                                                    .clip(CircleShape)
                                                    .background(Color.White.copy(alpha = 0.24f))
                                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                                            } else {
                                                Modifier
                                            },
                                        )
                                    }
                                    Text(
                                        text = "09:41",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = outgoingInk.copy(alpha = 0.72f),
                                    )
                                    Icon(
                                        imageVector = if (priv.hideSecondTickContacts == true) {
                                            Icons.Rounded.Done
                                        } else {
                                            Icons.Rounded.DoneAll
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                        tint = if (priv.hideBlueTickContacts == true || priv.hideSecondTickContacts == true) {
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

                // Miniature iOS composer bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(chromeBg)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = WpiosPrimitives.Blue500,
                        modifier = Modifier.size(20.dp),
                    )
                    Surface(
                        color = if (dark) Color(0xFF262629) else Color.White,
                        shape = CircleShape,
                        border = BorderStroke(0.5.dp, if (dark) Color(0xFF3A3A3C) else Color(0xFFD1D1D6)),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = typingPlaceholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = WpiosPrimitives.LightInkTertiary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = WpiosPrimitives.Blue500,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // Home indicator bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(chromeBg)
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(84.dp)
                        .height(3.5.dp)
                        .clip(CircleShape)
                        .background(incomingInk.copy(alpha = 0.28f)),
                )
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
