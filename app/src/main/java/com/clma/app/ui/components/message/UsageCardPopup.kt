package com.clma.app.ui.components.message

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/** The reply footer is the anchor. Prefer above on a long chat and flip when below has more room. */
internal class UsageCardPosition(
    private val gap: Int,
    private val inset: Int,
    private val fixedBelow: Boolean? = null,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val width = popupContentSize.width
        val height = popupContentSize.height
        val padX = minOf(inset, ((windowSize.width - width) / 2).coerceAtLeast(0))
        val padY = minOf(inset, ((windowSize.height - height) / 2).coerceAtLeast(0))
        val above = anchorBounds.top - gap - padY
        val below = windowSize.height - padY - anchorBounds.bottom - gap
        val preferBelow = fixedBelow ?: (height > above && below > above)
        val targetY = if (preferBelow) anchorBounds.bottom + gap else anchorBounds.top - gap - height
        val targetX = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - width else anchorBounds.left
        return IntOffset(
            targetX.coerceIn(padX, (windowSize.width - width - padX).coerceAtLeast(padX)),
            targetY.coerceIn(padY, (windowSize.height - height - padY).coerceAtLeast(padY)),
        )
    }
}

/** Pick a side from free space, not content height; expanding rows must not flip the card. */
internal fun usageCardOpensBelow(above: Float, below: Float, comfortableHeight: Float): Boolean =
    above < comfortableHeight && below > above

@Composable
internal fun UsageCardPopup(
    expanded: Boolean,
    anchorInWindow: () -> Rect?,
    onDismiss: () -> Unit,
    onClosed: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = expanded
    val closed = !visibility.currentState && !visibility.targetState && visibility.isIdle
    val latestOnClosed by rememberUpdatedState(onClosed)
    LaunchedEffect(closed) { if (closed) latestOnClosed() }
    if (closed) return

    val anchor = anchorInWindow() ?: return
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val insetPx = with(density) { 8.dp.roundToPx() }
    val gapPx = with(density) { 8.dp.roundToPx() }
    val available = with(density) {
        if (window.height <= 0) 360.dp else (window.height - insetPx * 2).coerceAtLeast(1).toDp()
    }
    val above = anchor.top - gapPx - insetPx
    val below = window.height - anchor.bottom - gapPx - insetPx
    val comfortableHeight = with(density) { 168.dp.toPx() }
    val opensBelow = usageCardOpensBelow(above, below, comfortableHeight)
    val roomOnSide = if (opensBelow) below else above
    val maxHeight = if (window.height <= 0) available else minOf(
        420.dp, available, with(density) { roomOnSide.coerceAtLeast(1f).toDp() },
    )
    val cardWidth = with(density) {
        if (window.width <= 0) 268.dp else minOf(268.dp, (window.width - insetPx * 2).coerceAtLeast(1).toDp())
    }
    val position = remember(gapPx, insetPx, opensBelow) { UsageCardPosition(gapPx, insetPx, opensBelow) }
    val arrive = remember { CubicBezierEasing(0.16f, 0.8f, 0.25f, 1f) }

    Popup(
        popupPositionProvider = position,
        onDismissRequest = { if (expanded) onDismiss() },
        properties = PopupProperties(focusable = true),
    ) {
        AnimatedVisibility(
            visibleState = visibility,
            enter = fadeIn(tween(110, easing = arrive)) + scaleIn(
                initialScale = .985f,
                transformOrigin = TransformOrigin(.75f, if (opensBelow) 0f else 1f),
                animationSpec = tween(125, easing = arrive),
            ),
            exit = fadeOut(tween(85)),
        ) {
            Surface(
                modifier = Modifier.width(cardWidth).heightIn(max = maxHeight),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 0.dp,
                shadowElevation = 4.dp,
            ) {
                Column(content = content)
            }
        }
    }
}
