package com.clma.app.ui.components.message

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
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
    private val onAnchorPivot: ((Float) -> Unit)? = null,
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
        val x = targetX.coerceIn(padX, (windowSize.width - width - padX).coerceAtLeast(padX))
        val y = targetY.coerceIn(padY, (windowSize.height - height - padY).coerceAtLeast(padY))
        // Use the anchor's actual horizontal centre relative to the placed popup: this
        // follows both layout directions and remains on the card when the window clamps it.
        val anchorCenter = anchorBounds.left + anchorBounds.width * .5f
        onAnchorPivot?.invoke(if (width > 0) ((anchorCenter - x) / width).coerceIn(0f, 1f) else .5f)
        return IntOffset(x, y)
    }
}

/** Pick a side from free space, not content height; expanding rows must not flip the card. */
internal fun usageCardOpensBelow(above: Float, below: Float, comfortableHeight: Float): Boolean =
    above < comfortableHeight && below > above

private val UsageCardArrivalEasing = CubicBezierEasing(.18f, .76f, .27f, 1f)

@Composable
internal fun UsageCardPopup(
    expanded: Boolean,
    anchorInWindow: () -> Rect?,
    onDismiss: () -> Unit,
    onClosed: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val progress = remember { Animatable(0f) }
    val hidden by remember { derivedStateOf { progress.value == 0f } }
    val closed = !expanded && hidden
    val latestOnClosed by rememberUpdatedState(onClosed)
    LaunchedEffect(closed) { if (closed) latestOnClosed() }
    LaunchedEffect(expanded) {
        if (expanded) {
            progress.animateTo(1f, tween(165, easing = UsageCardArrivalEasing))
        } else if (progress.value > 0f) {
            progress.animateTo(0f, tween(105, easing = FastOutLinearInEasing))
        }
    }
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
    val pivotX = remember { mutableFloatStateOf(.5f) }
    val position = remember(gapPx, insetPx, opensBelow) {
        UsageCardPosition(gapPx, insetPx, opensBelow) { pivotX.floatValue = it }
    }
    val cardShape = remember { RoundedCornerShape(16.dp) }

    Popup(
        popupPositionProvider = position,
        onDismissRequest = { if (expanded) onDismiss() },
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            modifier = Modifier
                .width(cardWidth)
                .heightIn(max = maxHeight)
                .graphicsLayer {
                    // Only the drawing changes per frame. Popup bounds, its anchor and
                    // LazyColumn measurements stay the same throughout the transition.
                    val fraction = progress.value
                    alpha = fraction
                    scaleX = .96f + .04f * fraction
                    scaleY = scaleX
                    transformOrigin = TransformOrigin(pivotX.floatValue, if (opensBelow) 0f else 1f)
                    // Put elevation on this same layer: a nested Surface shadow can be
                    // clipped by the alpha layer until its last opaque frame.
                    shape = cardShape
                    shadowElevation = 4.dp.toPx()
                },
            shape = cardShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 0.dp,
        ) {
            Column(content = content)
        }
    }
}
