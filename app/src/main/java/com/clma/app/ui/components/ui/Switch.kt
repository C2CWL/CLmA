package com.clma.app.ui.components.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class SwitchSize {
    Small,
    Medium,
    Large
}

private data class SwitchDimensions(
    val trackWidth: Dp,
    val trackHeight: Dp,
    val thumbSize: Dp,
    val thumbPadding: Dp
)

private fun dimensionsFor(size: SwitchSize): SwitchDimensions = when (size) {
    SwitchSize.Small -> SwitchDimensions(36.dp, 20.dp, 16.dp, 2.dp)
    SwitchSize.Medium -> SwitchDimensions(44.dp, 24.dp, 20.dp, 2.dp)
    SwitchSize.Large -> SwitchDimensions(52.dp, 28.dp, 24.dp, 2.dp)
}

/**
 * Custom toggle switch. The thumb slides between the left and right ends in 150 ms.
 * Disabled switches use faded surface/outline colors and drop the thumb shadow.
 * Taps report the new value through [onCheckedChange]; the caller owns [checked].
 */
@Composable
fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
    size: SwitchSize = SwitchSize.Medium,
    enabled: Boolean = true,
    trackColor: Color = MaterialTheme.colorScheme.primary,
    trackColorUnchecked: Color = MaterialTheme.colorScheme.surfaceVariant,
    thumbColor: Color = MaterialTheme.colorScheme.onPrimary,
    thumbColorUnchecked: Color = MaterialTheme.colorScheme.outline
) {
    val dims = dimensionsFor(size)
    val scheme = MaterialTheme.colorScheme

    val travel = dims.trackWidth - dims.thumbSize - dims.thumbPadding * 2
    val thumbX by animateDpAsState(
        targetValue = if (checked) travel else 0.dp,
        animationSpec = tween(durationMillis = 150),
        label = "thumbOffset",
    )

    val track = when {
        !enabled -> scheme.surfaceVariant.copy(alpha = 0.5f)
        checked -> trackColor
        else -> trackColorUnchecked
    }
    val thumb = when {
        !enabled -> scheme.outline.copy(alpha = 0.5f)
        checked -> thumbColor
        else -> thumbColorUnchecked
    }
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .size(width = dims.trackWidth, height = dims.trackHeight)
            .clip(RoundedCornerShape(percent = 50))
            .background(track)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interaction,
                indication = null,
                onValueChange = { newValue -> onCheckedChange?.invoke(newValue) },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .padding(dims.thumbPadding)
                .offset(x = thumbX)
                .size(dims.thumbSize)
                .shadow(elevation = if (enabled) 2.dp else 0.dp, shape = CircleShape)
                .clip(CircleShape)
                .background(thumb),
        )
    }
}

@Composable
@Preview(showBackground = true)
private fun SwitchPreview() {
    Column(
        modifier = Modifier.padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        var checkedSmall by remember { mutableStateOf(true) }
        var checkedMedium by remember { mutableStateOf(true) }
        var checkedLarge by remember { mutableStateOf(true) }
        var unchecked by remember { mutableStateOf(false) }

        Text("Small", style = MaterialTheme.typography.labelMedium)
        Switch(
            checked = checkedSmall,
            onCheckedChange = { checkedSmall = it },
            size = SwitchSize.Small
        )

        Text("Medium (Default)", style = MaterialTheme.typography.labelMedium)
        Switch(
            checked = checkedMedium,
            onCheckedChange = { checkedMedium = it },
            size = SwitchSize.Medium
        )

        Text("Large", style = MaterialTheme.typography.labelMedium)
        Switch(
            checked = checkedLarge,
            onCheckedChange = { checkedLarge = it },
            size = SwitchSize.Large
        )

        Text("Unchecked", style = MaterialTheme.typography.labelMedium)
        Switch(
            checked = unchecked,
            onCheckedChange = { unchecked = it },
            size = SwitchSize.Medium
        )

        Text("Disabled", style = MaterialTheme.typography.labelMedium)
        Switch(
            checked = true,
            onCheckedChange = {},
            size = SwitchSize.Medium,
            enabled = false
        )
    }
}
