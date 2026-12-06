package com.clma.app.ui.components.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
    var menuBounds: IntRect? = null
    var headerPx = 0
    var railAndLabelsPx = 0
    var sideInsetPx = 0
    var isRtl = false

    fun target(position: Offset, levels: Int): Int? {
        val bounds = menuBounds ?: return null
        val coordinates = coordinates?.takeIf { it.isAttached } ?: return null
        val point = coordinates.localToWindow(position)
        if (!point.x.isFinite() || !point.y.isFinite()) return null
        return reasoningSendRailTarget(
            x = point.x - bounds.left,
            y = point.y - bounds.top,
            width = bounds.width,
            height = bounds.height,
            header = headerPx,
            railEnd = headerPx + railAndLabelsPx,
            sideInset = sideInsetPx,
            levels = levels,
            rtl = isRtl,
        )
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
    // The last target preserves the existing Send without answer action.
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
                            val index = anchor.target(pointer.position, levels.size)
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
                if (window.width > 0) minOf(262.dp, (window.width - marginPx * 2).coerceAtLeast(1).toDp()) else 262.dp
            }
            val railTop = 32.dp
            val railHeight = 78.dp
            val sideInset = 10.dp
            val title = stringResource(R.string.reasoning_picker_sheet_title)
            val currentIndex = levels.indexOf(currentLevel).coerceAtLeast(0)
            val visualIndex = highlighted?.takeIf { it in levels.indices } ?: currentIndex
            val previewLevel = levels[visualIndex]
            val labelFor: @Composable (ReasoningLevel) -> String = {
                if (it == ReasoningLevel.OFF && useMinimalLabel) stringResource(R.string.reasoning_picker_level_minimal)
                else it.label()
            }
            val position = remember(anchor, density, marginPx, gapPx) {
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
                        anchor.headerPx = with(density) { railTop.roundToPx() }
                        anchor.railAndLabelsPx = with(density) { railHeight.roundToPx() }
                        anchor.sideInsetPx = with(density) { sideInset.roundToPx() }
                        anchor.isRtl = layoutDirection == LayoutDirection.Rtl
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
                    color = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .09f)),
                    shadowElevation = 6.dp,
                    tonalElevation = 0.dp,
                ) {
                    Column {
                        Box(Modifier.fillMaxWidth().height(railTop), contentAlignment = Alignment.Center) {
                            Text(
                                labelFor(previewLevel),
                                color = if (isPowerUltra(levels, previewLevel)) powerVioletLabel()
                                    else MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                        ReasoningStepRail(
                            count = levels.size,
                            index = visualIndex,
                            title = title,
                            labelFor = { labelFor(levels[it]) },
                            onPreview = { highlighted = it },
                            onCommit = ::sendChoice,
                            modifier = Modifier.padding(horizontal = sideInset),
                            acceptsDrag = explicitMenu,
                            intense = isPowerUltra(levels, previewLevel),
                        )
                        Box(
                            Modifier.fillMaxWidth().height(44.dp)
                                .clickable(role = Role.Button) { sendChoice(levels.size) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                stringResource(R.string.reasoning_send_only),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (highlighted == levels.size) powerVioletLabel()
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
