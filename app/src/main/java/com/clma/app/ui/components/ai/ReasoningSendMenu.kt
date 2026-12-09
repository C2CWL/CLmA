package com.clma.app.ui.components.ai

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cancel01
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
    var highlighted by remember(modelId, levels) { mutableStateOf(levels.size) }
    var pointerInside by remember(modelId, levels) { mutableStateOf(false) }

    fun dismiss() {
        showMenu = false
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
                    pointerInside = true
                    showMenu = true
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (pointer.isConsumed || event.changes.any { it.id != down.id && (it.pressed || it.previousPressed) } || !showMenu) break
                            val index = anchor.target(pointer.position, levels.size)
                            if (index != null && (!pointerInside || index != highlighted)) {
                                highlighted = index
                                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            }
                            pointerInside = index != null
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
        val visibility = updateTransition(showMenu, label = "reasoning-send")
        if (showMenu || visibility.currentState || visibility.isRunning) {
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
                if (window.width > 0) minOf(164.dp, (window.width - marginPx * 2).coerceAtLeast(1).toDp()) else 164.dp
            }
            val origin = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else 0f
            val opacity by visibility.animateFloat(transitionSpec = {
                tween(if (targetState) 150 else 100)
            }, label = "opacity") { if (it) 1f else 0f }
            val scale by visibility.animateFloat(transitionSpec = {
                tween(if (targetState) 180 else 100, easing = FastOutSlowInEasing)
            }, label = "scale") { if (it) 1f else .96f }
            val canClick = explicitMenu && showMenu
            val currentIndex = orderedLevels.indexOf(currentLevel)
            val activeRow = if (explicitMenu) currentIndex + 1 else highlighted
            val hasHighlight = if (explicitMenu) currentIndex >= 0 else pointerInside
            val highlightOffset by animateDpAsState(
                rowHeight * activeRow,
                animationSpec = tween(110, easing = FastOutSlowInEasing),
                label = "reasoning-send-highlight-position",
            )
            val highlightAlpha by animateFloatAsState(
                if (hasHighlight) 1f else 0f,
                animationSpec = tween(100),
                label = "reasoning-send-highlight-opacity",
            )
            val scheme = MaterialTheme.colorScheme
            val shape = RoundedCornerShape(18.dp)
            Popup(
                popupPositionProvider = position,
                onDismissRequest = { dismiss() },
                properties = PopupProperties(focusable = canClick, dismissOnClickOutside = canClick),
            ) {
                // Keep this hit box stationary; only its painted child animates. The original
                // pointer can select a level even while the popup is entering.
                Box(Modifier.width(menuWidth).onGloballyPositioned { anchor.menu = it }) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().graphicsLayer {
                            alpha = opacity
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(origin, 1f)
                        },
                        shape = shape,
                        color = scheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = .6f)),
                        shadowElevation = 6.dp,
                    ) {
                        Box {
                            Box(
                                Modifier.fillMaxWidth()
                                    .offset { IntOffset(0, highlightOffset.roundToPx()) }
                                    .padding(horizontal = 4.dp, vertical = 3.dp)
                                    .height(rowHeight - 6.dp)
                                    .graphicsLayer { alpha = highlightAlpha }
                                    .background(scheme.primary.copy(alpha = .16f), RoundedCornerShape(12.dp)),
                            )
                            Column {
                                if (explicitMenu) {
                                    ReasoningSendRow(
                                        label = sendOnlyLabel,
                                        height = rowHeight,
                                        markerWidth = trackWidth,
                                        onClick = if (canClick) {
                                            {
                                                dismiss()
                                                latestWithoutAnswer()
                                            }
                                        } else null,
                                    )
                                }
                                orderedLevels.forEachIndexed { index, level ->
                                    ReasoningSendRow(
                                        label = labelFor(level),
                                        height = rowHeight,
                                        markerWidth = trackWidth,
                                        active = if (explicitMenu) level == currentLevel else pointerInside && index == highlighted,
                                        current = level == currentLevel,
                                        level = level,
                                        onClick = if (canClick) ({ sendChoice(index) }) else null,
                                    )
                                }
                                ReasoningSendRow(
                                    label = cancelLabel,
                                    height = rowHeight,
                                    markerWidth = trackWidth,
                                    active = !explicitMenu && pointerInside && highlighted == levels.size,
                                    cancel = true,
                                    onClick = if (canClick) ({ dismiss() }) else null,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReasoningSendRow(
    label: String,
    height: Dp,
    markerWidth: Dp,
    active: Boolean = false,
    current: Boolean = false,
    cancel: Boolean = false,
    level: ReasoningLevel? = null,
    onClick: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val textColor by animateColorAsState(
        if (active) scheme.onSurface else scheme.onSurfaceVariant,
        animationSpec = tween(100),
        label = "reasoning-send-label-color",
    )
    Row(
        modifier = Modifier.fillMaxWidth().height(height).then(
            if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (level != null) {
            Box(Modifier.padding(start = 10.dp), contentAlignment = Alignment.Center) {
                ReasoningTierMark(level, iconSize = 13.dp, tint = textColor, inline = true)
            }
        }
        Text(
            text = label,
            modifier = Modifier.weight(1f).padding(start = if (level != null) 6.dp else 12.dp),
            color = textColor,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(Modifier.width(markerWidth), contentAlignment = Alignment.Center) {
            if (cancel) {
                Icon(HugeIcons.Cancel01, null, Modifier.size(14.dp), tint = textColor)
            } else {
                Box(
                    Modifier.size(if (current) 7.dp else 4.dp).background(
                        if (current) scheme.primary else scheme.onSurfaceVariant.copy(alpha = .45f),
                        CircleShape,
                    ),
                )
            }
        }
    }
}
