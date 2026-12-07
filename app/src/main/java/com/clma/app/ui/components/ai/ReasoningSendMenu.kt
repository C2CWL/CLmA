package com.clma.app.ui.components.ai

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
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

private data class UpBeforeHold(val change: PointerInputChange?)

private class ReasoningSendAnchor {
    var coordinates: LayoutCoordinates? = null
    var menu: LayoutCoordinates? = null

    fun target(position: Offset, levels: Int): Int? {
        val origin = coordinates?.takeIf { it.isAttached } ?: return null
        val popup = menu?.takeIf { it.isAttached } ?: return null
        val point = popup.screenToLocal(origin.localToScreen(position))
        return reasoningSendVerticalTarget(point.x, point.y, popup.size.width, popup.size.height, levels)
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
    val latestSend by rememberUpdatedState(onSend)
    val latestWithoutAnswer by rememberUpdatedState(onSendWithoutAnswer)
    val orderedLevels = remember(levels) { levels.asReversed() }
    val latestSendWithReasoning by rememberUpdatedState(onSendWithReasoning)
    val haptic = LocalHapticFeedback.current
    val anchor = remember(modelId, levels) { ReasoningSendAnchor() }
    var showMenu by remember(modelId, levels) { mutableStateOf(false) }
    var explicitMenu by remember(modelId, levels) { mutableStateOf(false) }
    var highlighted by remember(modelId, levels) { mutableStateOf<Int?>(null) }

    fun dismiss() {
        showMenu = false
        highlighted = null
        anchor.menu = null
    }

    fun sendChoice(index: Int) {
        dismiss()
        orderedLevels.getOrNull(index)?.let(latestSendWithReasoning)
    }

    val sendOnlyLabel = stringResource(R.string.reasoning_send_only)
    val longClickLabel = stringResource(R.string.reasoning_send_choose)
    Box(
        modifier = modifier
            .onGloballyPositioned { anchor.coordinates = it }
            .semantics {
                role = Role.Button
                customActions = listOf(CustomAccessibilityAction(sendOnlyLabel) {
                    dismiss()
                    latestWithoutAnswer()
                    true
                })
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
                    highlighted = levels.size
                    anchor.menu = null
                    showMenu = true
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (pointer.isConsumed || event.changes.any { it.id != down.id && (it.pressed || it.previousPressed) } || !showMenu) break
                            val index = anchor.target(pointer.position, levels.size)
                            if (index != highlighted) {
                                highlighted = index
                                if (index != null) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                            pointer.consume()
                            if (!pointer.pressed) {
                                if (index != null && index < levels.size) sendChoice(index)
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
            val marginPx = with(density) { 4.dp.roundToPx() }
            val rowHeight = 44.dp
            val rowPx = with(density) { rowHeight.roundToPx() }
            val trackWidth = 36.dp
            val trackPx = with(density) { trackWidth.roundToPx() }
            val cancelLabel = stringResource(android.R.string.cancel)
            val labelFor: @Composable (ReasoningLevel) -> String = {
                if (it == ReasoningLevel.OFF && useMinimalLabel) stringResource(R.string.reasoning_picker_level_minimal)
                else it.label()
            }
            val position = remember(marginPx, rowPx, trackPx, explicitMenu) {
                object : PopupPositionProvider {
                    override fun calculatePosition(
                        anchorBounds: IntRect,
                        windowSize: IntSize,
                        layoutDirection: LayoutDirection,
                        popupContentSize: IntSize,
                    ): IntOffset {
                        val trackCenter = (anchorBounds.left + anchorBounds.right) / 2
                        val x = if (layoutDirection == LayoutDirection.Ltr) {
                            trackCenter + trackPx / 2 - popupContentSize.width
                        } else {
                            trackCenter - trackPx / 2
                        }
                        val y = if (explicitMenu) anchorBounds.top - popupContentSize.height
                        else (anchorBounds.top + anchorBounds.bottom + rowPx) / 2 - popupContentSize.height
                        return IntOffset(
                            x.coerceIn(marginPx, (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)),
                            y.coerceIn(marginPx, (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx)),
                        )
                    }
                }
            }
            val menuWidth = with(density) {
                if (window.width > 0) minOf(156.dp, (window.width - marginPx * 2).coerceAtLeast(1).toDp()) else 156.dp
            }
            val scheme = MaterialTheme.colorScheme
            Popup(
                popupPositionProvider = position,
                onDismissRequest = { dismiss() },
                properties = PopupProperties(focusable = explicitMenu, dismissOnClickOutside = explicitMenu),
            ) {
                Column(Modifier.width(menuWidth).onGloballyPositioned { anchor.menu = it }) {
                    if (explicitMenu) {
                        Box(
                            Modifier.fillMaxWidth().height(rowHeight).clip(RoundedCornerShape(16.dp))
                                .background(scheme.surfaceContainerHigh)
                                .clickable(role = Role.Button) { dismiss(); latestWithoutAnswer() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(sendOnlyLabel, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                    orderedLevels.forEachIndexed { index, level ->
                        val active = if (explicitMenu) level == currentLevel else index == highlighted
                        val roundedTrack = when (index) {
                            0 -> RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
                            orderedLevels.lastIndex -> RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
                            else -> RoundedCornerShape(0.dp)
                        }
                        Row(
                            Modifier.fillMaxWidth().height(rowHeight).then(
                                if (explicitMenu) Modifier.clickable(role = Role.Button) { sendChoice(index) } else Modifier,
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                                Text(
                                    labelFor(level),
                                    modifier = Modifier.clip(RoundedCornerShape(10.dp))
                                        .background(scheme.surfaceContainerHigh)
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    color = if (active) scheme.primary else scheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Box(
                                Modifier.width(trackWidth).height(rowHeight).clip(roundedTrack)
                                    .background(scheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (active) {
                                    Box(Modifier.size(28.dp).background(scheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                                        val tint = scheme.onPrimary
                                        Canvas(Modifier.size(14.dp)) {
                                            val x = size.width / 2
                                            val y = size.height / 4
                                            val stroke = 1.6.dp.toPx()
                                            drawLine(tint, Offset(x, y), Offset(x, size.height * .82f), stroke, StrokeCap.Round)
                                            drawLine(tint, Offset(x, y), Offset(size.width * .22f, size.height * .52f), stroke, StrokeCap.Round)
                                            drawLine(tint, Offset(x, y), Offset(size.width * .78f, size.height * .52f), stroke, StrokeCap.Round)
                                        }
                                    }
                                } else {
                                    Box(Modifier.size(7.dp).background(scheme.onSurfaceVariant, CircleShape))
                                }
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(rowHeight), contentAlignment = Alignment.CenterEnd) {
                        val active = !explicitMenu && highlighted == levels.size
                        Box(
                            Modifier.width(trackWidth).height(rowHeight).then(
                                if (explicitMenu) Modifier.semantics { contentDescription = cancelLabel }
                                    .clickable(role = Role.Button) { dismiss() } else Modifier,
                            ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.size(28.dp).background(
                                    if (active) scheme.onSurface else scheme.surfaceContainerHigh, CircleShape,
                                ),
                                contentAlignment = Alignment.Center,
                            ) {
                                val tint = if (active) scheme.surface else scheme.onSurface
                                Canvas(Modifier.size(11.dp)) {
                                    val stroke = 1.6.dp.toPx()
                                    val inset = stroke / 2
                                    drawLine(tint, Offset(inset, inset), Offset(size.width - inset, size.height - inset), stroke, StrokeCap.Round)
                                    drawLine(tint, Offset(size.width - inset, inset), Offset(inset, size.height - inset), stroke, StrokeCap.Round)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
