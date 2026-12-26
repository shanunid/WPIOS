package com.mbios.line.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mbios.line.ui.theme.LocalWpiosColors
import com.mbios.line.ui.theme.WpiosMetrics

@Composable
fun SectionHeading(
    title: String,
    modifier: Modifier = Modifier,
) {
    val colors = LocalWpiosColors.current
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        color = colors.onSurface,
        modifier = modifier
            .padding(top = WpiosMetrics.Space16, bottom = WpiosMetrics.Space8, start = WpiosMetrics.Space4)
            .semantics { heading() },
    )
}

/**
 * Restrained iOS inset-grouped surface (no nested cards, no drop-shadow slop, crisp border).
 */
@Composable
fun InsetGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalWpiosColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(WpiosMetrics.GroupRadius),
        color = colors.surface,
        border = BorderStroke(0.5.dp, colors.divider),
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
fun GroupDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = WpiosMetrics.Space16),
        thickness = 0.5.dp,
        color = LocalWpiosColors.current.divider,
    )
}

@Composable
fun StatusPill(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(WpiosMetrics.PillRadius))
            .background(containerColor)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

enum class BannerTone {
    INFO,
    POSITIVE,
    WARNING,
    DANGER,
}

/**
 * Full-bordered notice banner (never one-sided accent bar per craft floor).
 */
@Composable
fun NoticeBanner(
    title: String,
    body: String,
    tone: BannerTone,
    @DrawableRes iconRes: Int,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = LocalWpiosColors.current
    val (bg, accent) = when (tone) {
        BannerTone.INFO -> colors.infoContainer to colors.primary
        BannerTone.POSITIVE -> colors.positiveContainer to colors.positive
        BannerTone.WARNING -> colors.warningContainer to colors.warning
        BannerTone.DANGER -> colors.dangerContainer to colors.danger
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(WpiosMetrics.GroupRadius),
        color = bg,
        border = BorderStroke(1.dp, accent),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(WpiosMetrics.Space16),
            verticalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(WpiosMetrics.Space8),
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
            )
            if (action != null) {
                action()
            }
        }
    }
}

@Composable
fun KeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    badge: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = LocalWpiosColors.current
    val rowModifier = modifier
        .fillMaxWidth()
        .heightIn(min = WpiosMetrics.MinTouchTarget)
        .then(
            if (onClick != null) {
                Modifier.clickable(role = Role.Button, onClick = onClick)
            } else {
                Modifier
            },
        )
        .padding(horizontal = WpiosMetrics.Space16, vertical = WpiosMetrics.Space12)

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = colors.onSurface,
            )
            if (value.isNotEmpty()) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceMuted,
                )
            }
        }
        if (badge != null) {
            Spacer(modifier = Modifier.width(WpiosMetrics.Space8))
            badge()
        }
    }
}

@Composable
fun PendingSpinner(contentDescription: String) {
    CircularProgressIndicator(
        modifier = Modifier
            .size(20.dp)
            .semantics { this.contentDescription = contentDescription },
        strokeWidth = 2.dp,
        color = LocalWpiosColors.current.primary,
    )
}
