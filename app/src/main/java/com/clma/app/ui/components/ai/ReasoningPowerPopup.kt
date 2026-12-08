package com.clma.app.ui.components.ai

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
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

/** Applies focus to the chat window, not the separate popup window. */
internal class ReasoningPowerFocus {
    var visible by mutableStateOf(false)
    var composerTop by mutableStateOf<Int?>(null)
}

internal val LocalReasoningPowerFocus = staticCompositionLocalOf<ReasoningPowerFocus?> { null }

@Composable
internal fun ReasoningPowerPopup(
    closing: Boolean,
    onDismissRequest: () -> Unit,
    onCloseFinished: () -> Unit,
    content: @Composable () -> Unit,
) {
    val focus = LocalReasoningPowerFocus.current
    val composerTop = focus?.composerTop
    DisposableEffect(focus, closing) {
        focus?.visible = !closing
        onDispose { focus?.visible = false }
    }
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val inset = with(density) { 10.dp.roundToPx() }
    val gap = with(density) { 8.dp.roundToPx() }
    val position = remember(inset, gap, composerTop) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                return IntOffset(
                    fitPowerPopupAxis(
                        (windowSize.width - popupContentSize.width) / 2,
                        windowSize.width,
                        popupContentSize.width,
                        inset,
                    ),
                    reasoningFocusPopupY(
                        composerTop, anchorBounds.top, windowSize.height,
                        popupContentSize.height, gap, inset,
                    ),
                )
            }
        }
    }
    val width = with(density) {
        if (window.width <= 0) 344.dp else minOf(344.dp, (window.width - inset * 2).coerceAtLeast(1).toDp())
    }
    val height = with(density) {
        if (window.height <= 0) 300.dp else minOf(300.dp, (window.height - inset * 2).coerceAtLeast(1).toDp())
    }
    val visibility = remember { MutableTransitionState(false) }
    LaunchedEffect(closing) { visibility.targetState = !closing }
    LaunchedEffect(closing, visibility.isIdle, visibility.currentState) {
        if (closing && visibility.isIdle && !visibility.currentState) onCloseFinished()
    }
    Popup(
        popupPositionProvider = position,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        AnimatedVisibility(
            visibleState = visibility,
            enter = fadeIn(tween(150)) +
                slideInVertically(tween(185)) { it / 7 } +
                scaleIn(tween(185), initialScale = 0.97f, transformOrigin = TransformOrigin(0.5f, 1f)),
            exit = fadeOut(tween(125)) +
                slideOutVertically(tween(140)) { it / 7 } +
                scaleOut(tween(140), targetScale = 0.94f, transformOrigin = TransformOrigin(0.5f, 1f)),
        ) {
            Surface(
                modifier = Modifier.width(width).heightIn(max = height),
                shape = RoundedCornerShape(22.dp),
                color = SettingsDesign.card(),
                contentColor = SettingsDesign.primary(),
                border = BorderStroke(1.dp, SettingsDesign.primary().copy(alpha = .14f)),
                shadowElevation = 12.dp,
            ) {
                content()
            }
        }
    }
}
