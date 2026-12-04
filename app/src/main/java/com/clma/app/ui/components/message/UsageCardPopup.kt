package com.clma.app.ui.components.message

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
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
import kotlin.math.max

/** The reply footer is the anchor. Prefer above on a long chat and flip when below has more room. */
internal class UsageCardPosition(private val gap: Int, private val inset: Int) : PopupPositionProvider {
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
        val preferBelow = height > above && below > above
        val targetY = if (preferBelow) anchorBounds.bottom + gap else anchorBounds.top - gap - height
        val targetX = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - width else anchorBounds.left
        return IntOffset(
            targetX.coerceIn(padX, (windowSize.width - width - padX).coerceAtLeast(padX)),
            targetY.coerceIn(padY, (windowSize.height - height - padY).coerceAtLeast(padY)),
        )
    }
}

@Composable
internal fun UsageCardPopup(
    expanded: Boolean,
    anchorInWindow: () -> Rect?,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = expanded
    if (!visibility.currentState && !visibility.targetState && visibility.isIdle) return

    val anchor = anchorInWindow()
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val insetPx = with(density) { 8.dp.roundToPx() }
    val gapPx = with(density) { 8.dp.roundToPx() }
    val available = with(density) {
        if (window.height <= 0) 360.dp else (window.height - insetPx * 2).coerceAtLeast(1).toDp()
    }
    val above = (anchor?.top ?: 0f) - gapPx - insetPx
    val below = window.height - (anchor?.bottom ?: 0f) - gapPx - insetPx
    val tallestSide = with(density) { max(above, below).coerceAtLeast(0f).toDp() }
    val maxHeight = minOf(420.dp, available, if (tallestSide >= 140.dp) tallestSide else available)
    val cardWidth = with(density) {
        if (window.width <= 0) 268.dp else minOf(268.dp, (window.width - insetPx * 2).coerceAtLeast(1).toDp())
    }
    val slide = with(density) { 7.dp.roundToPx() } *
        if (above < with(density) { maxHeight.toPx() } && below > above) -1 else 1
    val position = remember(gapPx, insetPx) { UsageCardPosition(gapPx, insetPx) }
    val arrive = remember { CubicBezierEasing(0.22f, 0.72f, 0.24f, 1f) }
    val depart = remember { CubicBezierEasing(0.42f, 0f, 0.74f, 0.5f) }

    Popup(
        popupPositionProvider = position,
        onDismissRequest = { if (expanded) onDismiss() },
        properties = PopupProperties(focusable = true),
    ) {
        AnimatedVisibility(
            visibleState = visibility,
            enter = fadeIn(tween(180, easing = arrive)) +
                slideInVertically(tween(180, easing = arrive)) { slide },
            exit = fadeOut(tween(140, easing = depart)) +
                slideOutVertically(tween(140, easing = depart)) { slide / 2 },
        ) {
            Surface(
                modifier = Modifier.width(cardWidth).heightIn(max = maxHeight),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.24f)),
                tonalElevation = 0.dp,
                shadowElevation = 9.dp,
            ) {
                Column(content = content)
            }
        }
    }
}
