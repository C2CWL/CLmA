package com.clma.app.ui.pages.chat

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import com.clma.app.ui.motion.Motion
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.composables.icons.lucide.Bot
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MessageSquare

private val track = RoundedCornerShape(10.dp)
private val tab = RoundedCornerShape(8.dp)
private val cell = 30.dp

@Composable
private fun Modifier.modeTrack(agentMode: Boolean): Modifier {
    val description = stringResource(R.string.chat_agent_mode_toggle)
    val state = stringResource(
        if (agentMode) R.string.chat_agent_mode_on else R.string.chat_agent_mode_off,
    )
    return clip(track)
        .background(drawerTonalColor())
        .padding(3.dp)
        .semantics {
            contentDescription = description
            stateDescription = state
        }
}

@Composable
private fun indicatorOffset(agent: Boolean, distance: Dp, label: String): Dp {
    val position by animateDpAsState(
        targetValue = if (agent) distance else 0.dp,
        animationSpec = Motion.springGentle(),
        label = label,
    )
    return position
}

@Composable
private fun Indicator(bounds: Modifier) {
    Box(bounds.clip(tab).background(MaterialTheme.colorScheme.primaryContainer))
}

@Composable
internal fun DrawerModeSegmented(
    agentMode: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxWidth().height(36.dp).modeTrack(agentMode)) {
        val half = maxWidth / 2
        val x = indicatorOffset(agentMode, half, "modeThumb")
        Indicator(Modifier.offset(x = x).width(half).fillMaxHeight())
        Row(Modifier.fillMaxSize().selectableGroup()) {
            val bounds = Modifier.weight(1f).fillMaxHeight()
            ModeTab(false, agentMode, onChange, bounds, rail = false)
            ModeTab(true, agentMode, onChange, bounds, rail = false)
        }
    }
}

@Composable
internal fun DrawerModeRailToggle(
    agentMode: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val y = indicatorOffset(agentMode, cell, "railModeThumb")
    val bounds = modifier.width(cell + 6.dp).height(cell * 2 + 6.dp)
    Box(bounds.modeTrack(agentMode)) {
        Indicator(Modifier.offset(y = y).size(cell))
        Column(Modifier.selectableGroup()) {
            ModeTab(false, agentMode, onChange, Modifier.size(cell), rail = true)
            ModeTab(true, agentMode, onChange, Modifier.size(cell), rail = true)
        }
    }
}

@Composable
private fun ModeTab(
    agent: Boolean,
    agentMode: Boolean,
    onChange: (Boolean) -> Unit,
    bounds: Modifier,
    rail: Boolean,
) {
    val selected = agent == agentMode
    val icon = if (agent) Lucide.Bot else Lucide.MessageSquare
    val title = stringResource(if (agent) R.string.chat_agent_mode else R.string.chat_chat_mode)
    val palette = MaterialTheme.colorScheme
    val tint by animateColorAsState(
        targetValue = if (selected) palette.onPrimaryContainer else palette.onSurfaceVariant,
        animationSpec = Motion.enter(Motion.FAST),
        label = if (rail) "railModeColor" else "modeSegColor",
    )
    val clipped = bounds.clip(tab)
    val surface = if (rail) clipped.background(Color.Transparent) else clipped
    val action = surface.selectable(selected = selected, role = Role.Tab) { onChange(agent) }
    if (rail) {
        Box(action.semantics { contentDescription = title }, contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = tint)
        }
    } else {
        Row(
            modifier = action,
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp), tint = tint)
            Spacer(Modifier.width(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = tint,
            )
        }
    }
}
