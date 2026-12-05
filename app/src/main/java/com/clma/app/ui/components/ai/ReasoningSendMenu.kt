package com.clma.app.ui.components.ai

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.clma.ai.core.ReasoningLevel
import com.clma.app.R
import kotlin.uuid.Uuid
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Tick02

private data class UpBeforeHold(val change: PointerInputChange?)

private class ReasoningSendAnchor {
    var coordinates: LayoutCoordinates? = null
    var menuBounds: IntRect? = null

    fun target(position: Offset, rowCount: Int): Int? {
        val bounds = menuBounds ?: return null
        val coordinates = coordinates?.takeIf { it.isAttached } ?: return null
        val point = coordinates.localToWindow(position)
        if (!point.x.isFinite() || !point.y.isFinite()) return null
        return reasoningSendTarget(point.x, point.y, bounds.left, bounds.top, bounds.width, bounds.height, rowCount)
    }
}

@Composable
internal fun ReasoningSendMenu(
    modelId: Uuid?,
    levels: List<ReasoningLevel>,
    currentLevel: ReasoningLevel,
    useMinimalLabel: Boolean,
    onSend: () -> Unit,
    onSendWithoutAnswer: () -> Unit,
    onSendWithReasoning: (ReasoningLevel) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // The last entry preserves the old long-press action as an explicit choice.
    val rowCount = levels.size + 1
    val latestSend by rememberUpdatedState(onSend)
    val latestWithoutAnswer by rememberUpdatedState(onSendWithoutAnswer)
    val latestSendWithReasoning by rememberUpdatedState(onSendWithReasoning)
    val haptic = LocalHapticFeedback.current
    val anchor = remember(modelId, levels) { ReasoningSendAnchor() }
    var showMenu by remember(modelId, levels) { mutableStateOf(false) }
    var explicitMenu by remember(modelId, levels) { mutableStateOf(false) }
    var highlighted by remember(modelId, levels) { mutableStateOf<Int?>(null) }

    fun dismiss() {
        showMenu = false
        highlighted = null
        anchor.menuBounds = null
    }

    fun sendChoice(index: Int) {
        dismiss()
        levels.getOrNull(index)?.let(latestSendWithReasoning) ?: latestWithoutAnswer()
    }

    val longClickLabel = stringResource(R.string.reasoning_send_choose)
    Box(
        modifier = modifier
            .onGloballyPositioned { anchor.coordinates = it }
            .semantics {
                role = Role.Button
                onClick {
                    dismiss()
                    latestSend()
                    true
                }
                // Assistive technology can open a focusable menu and select a row without dragging.
                onLongClick(label = longClickLabel) {
                    explicitMenu = true
                    showMenu = true
                    true
                }
            }
            .pointerInput(anchor, haptic) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val beforeHold = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        UpBeforeHold(waitForUpOrCancellation())
                    }
                    if (beforeHold != null) {
                        if (beforeHold.change != null) {
                            beforeHold.change.consume()
                            latestSend()
                        }
                        return@awaitEachGesture
                    }

                    explicitMenu = false
                    highlighted = null
                    anchor.menuBounds = null
                    showMenu = true
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (pointer.isConsumed || event.changes.count { it.pressed } > 1 || !showMenu) break
                            val index = anchor.target(pointer.position, rowCount)
                            if (index != highlighted) {
                                highlighted = index
                                if (index != null) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                            pointer.consume()
                            if (!pointer.pressed) {
                                if (index != null) sendChoice(index)
                                break
                            }
                        }
                    } finally {
                        dismiss()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        content()
        if (showMenu) {
            val window = LocalWindowInfo.current.containerSize
            val density = LocalDensity.current
            val marginPx = with(density) { 8.dp.roundToPx() }
            val gapPx = with(density) { 6.dp.roundToPx() }
            val fullWidth = with(density) {
                if (window.width > 0) minOf(168.dp, (window.width - marginPx * 2).coerceAtLeast(1).toDp()) else 168.dp
            }
            val availableHeight = with(density) {
                if (window.height > 0) (window.height - marginPx * 2).coerceAtLeast(1).toDp() else 360.dp
            }
            val rowHeight = minOf(42.dp, availableHeight / rowCount)
            val position = remember(anchor, marginPx, gapPx) {
                object : PopupPositionProvider {
                    override fun calculatePosition(
                        anchorBounds: IntRect,
                        windowSize: IntSize,
                        layoutDirection: LayoutDirection,
                        popupContentSize: IntSize,
                    ): IntOffset {
                        val x = if (layoutDirection == LayoutDirection.Ltr) {
                            anchorBounds.right - popupContentSize.width
                        } else {
                            anchorBounds.left
                        }
                        val above = anchorBounds.top - gapPx - popupContentSize.height
                        val below = anchorBounds.bottom + gapPx
                        val y = if (above < marginPx && below + popupContentSize.height <= windowSize.height - marginPx) {
                            below
                        } else {
                            above
                        }
                        val left = x.coerceIn(marginPx, (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx))
                        val top = y.coerceIn(marginPx, (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx))
                        anchor.menuBounds = IntRect(left, top, left + popupContentSize.width, top + popupContentSize.height)
                        return IntOffset(left, top)
                    }
                }
            }
            Popup(
                popupPositionProvider = position,
                onDismissRequest = { dismiss() },
                properties = PopupProperties(focusable = explicitMenu),
            ) {
                Surface(
                    modifier = Modifier.width(fullWidth),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 5.dp,
                    tonalElevation = 0.dp,
                ) {
                    Column {
                        repeat(rowCount) { index ->
                            val level = levels.getOrNull(index)
                            val title = when {
                                level == null -> stringResource(R.string.reasoning_send_only)
                                level == ReasoningLevel.OFF && useMinimalLabel ->
                                    stringResource(R.string.reasoning_picker_level_minimal)
                                else -> level.label()
                            }
                            val selected = highlighted == index
                            Surface(
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurface,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(rowHeight)
                                        .clickable(role = Role.Button) { sendChoice(index) }
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = title,
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (level == currentLevel) {
                                        Icon(HugeIcons.Tick02, contentDescription = null, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
