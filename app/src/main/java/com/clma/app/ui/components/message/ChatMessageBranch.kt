package com.clma.app.ui.components.message

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.model.MessageNode
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowLeft01
import me.rerere.hugeicons.stroke.ArrowRight01

/**
 * "< n/total >" switcher between alternative replies of one [MessageNode].
 * Shown only when the node has more than one message. Arrows at either end are dimmed and do
 * nothing; otherwise a tap reports a copy of [node] with selectIndex moved by one.
 */
@Composable
fun ChatMessageBranchSelector(
    node: MessageNode,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onUpdate: (MessageNode) -> Unit,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val count = node.messages.size
        if (count <= 1) return@Row
        val index = node.selectIndex
        val last = node.messages.lastIndex

        BranchArrow(
            icon = HugeIcons.ArrowLeft01,
            description = stringResource(R.string.accessibility_previous_branch),
            atEnd = index == 0,
            tint = color,
            onClick = { if (index > 0) onUpdate(node.copy(selectIndex = index - 1)) },
        )
        Text(
            text = "${index + 1}/$count",
            style = MaterialTheme.typography.bodySmall,
            color = color,
        )
        BranchArrow(
            icon = HugeIcons.ArrowRight01,
            description = stringResource(R.string.accessibility_next_branch),
            atEnd = index == last,
            tint = color,
            onClick = { if (index < last) onUpdate(node.copy(selectIndex = index + 1)) },
        )
    }
}

@Composable
private fun BranchArrow(
    icon: ImageVector,
    description: String,
    atEnd: Boolean,
    tint: Color,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Icon(
        imageVector = icon,
        contentDescription = description,
        tint = tint,
        modifier = Modifier
            .clip(CircleShape)
            .alpha(if (atEnd) 0.5f else 1f)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
            )
            .padding(8.dp)
            .size(16.dp),
    )
}
