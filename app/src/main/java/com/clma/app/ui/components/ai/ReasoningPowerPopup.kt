package com.clma.app.ui.components.ai

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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
import com.clma.app.ui.theme.SettingsDesign

/** Floating settings card anchored to the button, not a second full-screen sheet. */
@Composable
internal fun ReasoningPowerPopup(onDismissRequest: () -> Unit, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val inset = with(density) { 10.dp.roundToPx() }
    val gap = with(density) { 8.dp.roundToPx() }
    val position = remember(inset, gap) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val x = anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2
                val y = anchorBounds.top - popupContentSize.height - gap
                val bottom = anchorBounds.bottom + gap
                val placeBelow = y < inset && bottom + popupContentSize.height <= windowSize.height - inset
                return IntOffset(
                    fitPowerPopupAxis(x, windowSize.width, popupContentSize.width, inset),
                    fitPowerPopupAxis(if (placeBelow) bottom else y, windowSize.height, popupContentSize.height, inset),
                )
            }
        }
    }
    val width = with(density) {
        if (window.width <= 0) 262.dp else minOf(262.dp, (window.width - inset * 2).coerceAtLeast(1).toDp())
    }
    val height = with(density) {
        if (window.height <= 0) 300.dp else minOf(300.dp, (window.height - inset * 2).coerceAtLeast(1).toDp())
    }
    val enter = remember { MutableTransitionState(false).apply { targetState = true } }
    val easing = remember { CubicBezierEasing(.2f, 0f, 0f, 1f) }
    Popup(
        popupPositionProvider = position,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        AnimatedVisibility(
            visibleState = enter,
            enter = fadeIn(tween(170)) + slideInVertically(tween(170, easing = easing)) {
                with(density) { 8.dp.roundToPx() }
            } + scaleIn(
                initialScale = .985f,
                transformOrigin = TransformOrigin(.5f, 1f),
                animationSpec = tween(170, easing = easing),
            ),
        ) {
            Surface(
                modifier = Modifier.width(width).heightIn(max = height),
                shape = RoundedCornerShape(16.dp),
                color = SettingsDesign.card(),
                contentColor = SettingsDesign.primary(),
                border = BorderStroke(1.dp, SettingsDesign.primary().copy(alpha = .09f)),
                shadowElevation = 8.dp,
            ) {
                content()
            }
        }
    }
}
