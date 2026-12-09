package com.clma.app.ui.components.ai

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.clma.app.ui.theme.LocalDarkMode
import io.github.ntvien.liquidglass.GlassColors
import io.github.ntvien.liquidglass.GlassDefaults
import io.github.ntvien.liquidglass.LiquidGlassScene
import io.github.ntvien.liquidglass.LiquidGlassTheme
import io.github.ntvien.liquidglass.component.LiquidGradientBackground
import io.github.ntvien.liquidglass.liquidGlass
import me.rerere.hugeicons.stroke.Tick02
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
            val rowHeight = 52.dp
            val rowPx = with(density) { rowHeight.roundToPx() }
            val trackWidth = 36.dp
            val trackPx = with(density) { trackWidth.roundToPx() }
            val cancelLabel = stringResource(R.string.reasoning_send_cancel)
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
                if (window.width > 0) minOf(212.dp, (window.width - marginPx * 2).coerceAtLeast(1).toDp()) else 212.dp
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
            val highlightAlpha by animateFloatAsState(
                if (hasHighlight) 1f else 0f,
                animationSpec = tween(100),
                label = "reasoning-send-highlight-opacity",
            )
            val scheme = MaterialTheme.colorScheme
            val dark = LocalDarkMode.current
            val shape = RoundedCornerShape(26.dp)
            val dropletShape = RoundedCornerShape(18.dp)
            val rowCount = orderedLevels.size + 1 + if (explicitMenu) 1 else 0
            // The droplet springs to the row under the finger and stretches a little while it travels.
            val dropletOffset by animateDpAsState(
                rowHeight * activeRow,
                animationSpec = spring(dampingRatio = .72f, stiffness = 650f),
                label = "reasoning-send-droplet-position",
            )
            val dropletTarget by rememberUpdatedState(rowHeight * activeRow)
            val dragging = !explicitMenu && pointerInside
            val dropletSwell by animateFloatAsState(
                if (dragging) 1f else 0f,
                animationSpec = spring(dampingRatio = .6f, stiffness = 500f),
                label = "reasoning-send-droplet-swell",
            )
            val glassColors = remember(dark, scheme.primary) {
                (if (dark) GlassColors.dark() else GlassColors.light()).copy(
                    accent = scheme.primary,
                    accentSoft = scheme.primary.copy(alpha = .18f),
                    onAccent = scheme.onPrimary,
                )
            }
            Popup(
                popupPositionProvider = position,
                onDismissRequest = { dismiss() },
                properties = PopupProperties(focusable = canClick, dismissOnClickOutside = canClick),
            ) {
                // Keep this hit box stationary; only its painted child animates. The original
                // pointer can select a level even while the popup is entering. Rows have equal
                // heights so reasoningSendVerticalTarget still maps the finger to a row.
                Box(Modifier.width(menuWidth).onGloballyPositioned { anchor.menu = it }) {
                    Box(
                        modifier = Modifier.fillMaxWidth()
                            .graphicsLayer {
                                alpha = opacity
                                scaleX = scale
                                scaleY = scale
                                transformOrigin = TransformOrigin(origin, 1f)
                            }
                            .shadow(18.dp, shape, ambientColor = Color.Black.copy(alpha = .18f), spotColor = Color.Black.copy(alpha = .22f))
                            .clip(shape)
                            .border(
                                1.dp,
                                Brush.verticalGradient(
                                    listOf(Color.White.copy(alpha = if (dark) .22f else .85f), Color.White.copy(alpha = if (dark) .06f else .30f)),
                                ),
                                shape,
                            ),
                    ) {
                        // Real refraction on Android 13+, lighter glass on 12, frosted fallback on older
                        // devices, low-RAM devices and in Battery Saver (decided by the library).
                        LiquidGlassTheme(colors = glassColors, overlaySamplesContent = false) {
                            LiquidGlassScene(
                                modifier = Modifier.fillMaxWidth().height(rowHeight * rowCount),
                                background = {
                                    LiquidGradientBackground(
                                        dark = dark,
                                        baseColor = scheme.surfaceContainerHigh,
                                        blobColors = listOf(
                                            scheme.primary.copy(alpha = if (dark) .30f else .22f),
                                            scheme.tertiary.copy(alpha = if (dark) .22f else .16f),
                                            scheme.secondary.copy(alpha = if (dark) .20f else .14f),
                                        ),
                                    )
                                },
                            ) {
                                val control = GlassDefaults.control()
                                Box(
                                    Modifier.fillMaxWidth()
                                        .offset { IntOffset(0, dropletOffset.roundToPx()) }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                        .height(rowHeight - 8.dp)
                                        .graphicsLayer {
                                            alpha = highlightAlpha
                                            val travel = (kotlin.math.abs((dropletOffset - dropletTarget).toPx()) / rowHeight.toPx()).coerceIn(0f, 1f)
                                            scaleX = 1f + .025f * dropletSwell - .04f * travel
                                            scaleY = 1f + .06f * dropletSwell + .14f * travel
                                        }
                                        .liquidGlass(
                                            style = control.copy(
                                                surface = Color.White.copy(alpha = if (dark) .10f else .50f),
                                                fallbackSurface = Color.White.copy(alpha = if (dark) .14f else .80f),
                                                highlightWidth = 1.dp,
                                                shadowRadius = 14.dp,
                                                shadowColor = Color.Black.copy(alpha = if (dark) .35f else .14f),
                                            ),
                                            shape = dropletShape,
                                        ),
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
                                            sublabel = if (level == ReasoningLevel.OFF && useMinimalLabel) "Minimal" else level.tierBadge(),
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
                                        divider = true,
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
}

@Composable
private fun ReasoningSendRow(
    label: String,
    height: Dp,
    markerWidth: Dp,
    sublabel: String? = null,
    active: Boolean = false,
    current: Boolean = false,
    cancel: Boolean = false,
    divider: Boolean = false,
    level: ReasoningLevel? = null,
    onClick: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val textColor by animateColorAsState(
        when {
            active && cancel -> scheme.error
            active || current -> scheme.onSurface
            else -> scheme.onSurface.copy(alpha = .82f)
        },
        animationSpec = tween(120),
        label = "reasoning-send-label-color",
    )
    val iconColor by animateColorAsState(
        when {
            active && cancel -> scheme.error
            active || current -> scheme.primary
            else -> scheme.onSurfaceVariant
        },
        animationSpec = tween(120),
        label = "reasoning-send-icon-color",
    )
    Box(
        modifier = Modifier.fillMaxWidth().height(height).then(
            if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier,
        ),
    ) {
        if (divider) {
            Box(
                Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp).fillMaxWidth().height(.5.dp)
                    .background(scheme.outlineVariant.copy(alpha = .7f)),
            )
        }
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.padding(start = 16.dp).size(22.dp), contentAlignment = Alignment.Center) {
                when {
                    level != null -> ReasoningIcon(level, Modifier.size(20.dp), iconColor)
                    cancel -> Icon(HugeIcons.Cancel01, null, Modifier.size(17.dp), tint = iconColor)
                }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    text = label,
                    color = textColor,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (cancel) FontWeight.Medium else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (sublabel != null && !sublabel.equals(label, ignoreCase = true)) {
                    Text(
                        text = sublabel,
                        color = scheme.onSurfaceVariant.copy(alpha = .78f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
            Box(Modifier.width(markerWidth), contentAlignment = Alignment.Center) {
                if (current && !cancel) {
                    Icon(HugeIcons.Tick02, null, Modifier.size(17.dp), tint = scheme.primary)
                }
            }
        }
    }
}
