package com.mbios.line.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import com.mbios.line.R
import com.mbios.line.ui.theme.WpiosPrimitives
import com.mbios.line.ui.theme.WpiosTokens

@Composable
fun StatusBadge(
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    val tokens = WpiosTokens.components
    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(tokens.badgeRadius),
        modifier = modifier,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(
                horizontal = tokens.badgePaddingHorizontal,
                vertical = tokens.badgePaddingVertical,
            ),
        )
    }
}

@Composable
fun ErrorDetailsCard(
    title: String,
    message: String,
    errorCode: String,
    onDetailsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = WpiosTokens.colors
    val tokens = WpiosTokens.components
    val detailsLabel = stringResource(R.string.action_details)
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(tokens.cardRadius),
        colors = CardDefaults.cardColors(containerColor = colors.dangerContainer),
    ) {
        Column(modifier = Modifier.padding(tokens.cardPadding)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.danger,
            )
            Spacer(modifier = Modifier.height(WpiosPrimitives.SpaceXs))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkPrimary,
            )
            Spacer(modifier = Modifier.height(WpiosPrimitives.SpaceSm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = errorCode,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = colors.danger,
                )
                AssistChip(
                    onClick = onDetailsClick,
                    label = { Text(detailsLabel) },
                    modifier = Modifier
                        .defaultMinSize(minHeight = tokens.minTouchTarget)
                        .semantics { contentDescription = "$detailsLabel $errorCode" },
                )
            }
        }
    }
}

@Composable
fun KeyValueRow(
    label: String,
    value: String,
    monospace: Boolean = false,
    icon: ImageVector? = null,
) {
    val colors = WpiosTokens.colors
    val tokens = WpiosTokens.components
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = WpiosPrimitives.SpaceXs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(WpiosPrimitives.SpaceSm),
            modifier = Modifier.weight(1f),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(tokens.iconInlineSize),
                    tint = colors.inkSecondary,
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.inkSecondary,
            )
        }
        Text(
            text = value,
            style = if (monospace) {
                MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = colors.inkPrimary,
        )
    }
}
