package com.clma.app.ui.pages.chat

import androidx.compose.animation.core.animate
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DragScope
import androidx.compose.foundation.gestures.DraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.material3.DrawerValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import com.clma.app.ui.motion.DrawerMotionScheme

internal class SwipeDrawerState(initialValue: DrawerValue) {
    private val drag = AnchoredDraggableState(initialValue)
    private var dragCanSettle = false

    val offset: Float get() = drag.offset
    val isOpen: Boolean get() = drag.settledValue == DrawerValue.Open
    val targetValue: DrawerValue get() = drag.targetValue
    val isVisible: Boolean by derivedStateOf { progress > 0f }
    val backEnabled: Boolean
        get() = isVisible || drawerBackEnabled(drag.settledValue, targetValue, drag.isAnimationRunning)
    private val closedAnchor: Float get() = drag.anchors.positionOf(DrawerValue.Closed)
    val revealedWidthPx: Float
        get() = drawerRevealedWidthPx(drag.offset, closedAnchor)
    val progress: Float
        get() = if (closedAnchor < 0f && !drag.offset.isNaN()) {
            revealedWidthPx / -closedAnchor
        } else {
            0f
        }

    fun updateWidth(width: Int) {
        if (width > 0 && closedAnchor != -width.toFloat()) {
            drag.updateAnchors(
                DraggableAnchors {
                    DrawerValue.Closed at -width.toFloat()
                    DrawerValue.Open at 0f
                },
                newTarget = targetValue,
            )
        }
    }

    val draggableState: DraggableState = object : DraggableState {
        override suspend fun drag(dragPriority: MutatePriority, block: suspend DragScope.() -> Unit) {
            dragCanSettle = false
            drag.anchoredDrag(dragPriority) { anchors ->
                val dragScope = object : DragScope {
                    override fun dragBy(pixels: Float) {
                        val offset = drag.requireOffset() + pixels
                        dragTo(offset.coerceIn(anchors.minPosition(), anchors.maxPosition()))
                    }
                }
                dragScope.block()
            }
            dragCanSettle = true
        }

        override fun dispatchRawDelta(delta: Float) {
            drag.dispatchRawDelta(delta)
        }
    }

    suspend fun animateTo(target: DrawerValue) {
        // Match touch input priority so either can interrupt the other.
        dragCanSettle = false
        animateTo(target, velocity = 0f, priority = MutatePriority.UserInput)
    }

    suspend fun settle(velocity: Float, velocityThreshold: Float) {
        // Draggable also reports a stop when a programmatic command cancels its drag.
        if (!dragCanSettle) return
        dragCanSettle = false
        val offset = drag.offset
        val closed = closedAnchor
        if (offset.isNaN() || closed.isNaN()) return
        val target = drawerSettleTarget(offset, velocity, closed, 0f, velocityThreshold)
        animateTo(target, velocity, MutatePriority.Default)
    }

    private suspend fun animateTo(target: DrawerValue, velocity: Float, priority: MutatePriority) {
        drag.anchoredDrag(target, priority) { anchors, latestTarget ->
            val start = drag.requireOffset()
            val end = anchors.positionOf(latestTarget)
            if (start != end) {
                val directedVelocity = if ((end - start) * velocity > 0f) velocity else 0f
                animate(start, end, directedVelocity, motionSpec(latestTarget)) { offset, speed ->
                    dragTo(offset.coerceIn(anchors.minPosition(), anchors.maxPosition()), speed)
                }
            }
            dragTo(end, 0f)
        }
    }

    private fun motionSpec(target: DrawerValue) = when (target) {
        DrawerValue.Open -> DrawerMotionScheme.defaultSpatialSpec<Float>()
        DrawerValue.Closed -> DrawerMotionScheme.fastEffectsSpec<Float>()
    }

    companion object {
        val Saver = Saver<SwipeDrawerState, DrawerValue>(
            save = { it.drag.settledValue },
            restore = ::SwipeDrawerState,
        )
    }
}

@Composable
internal fun rememberSwipeDrawerState(): SwipeDrawerState =
    rememberSaveable(saver = SwipeDrawerState.Saver) { SwipeDrawerState(DrawerValue.Closed) }

@Composable
internal fun rememberDrawerCommands(drawer: SwipeDrawerState): DrawerCommands {
    val scope = rememberCoroutineScope()
    val commands = remember(drawer, scope) {
        DrawerCommands(scope, drawer::animateTo)
    }
    DisposableEffect(commands) { onDispose { commands.dispose() } }
    return commands
}

/** Positive distance from the closed anchor; zero during initial measurement. */
internal fun drawerRevealedWidthPx(offset: Float, closedAnchor: Float): Float =
    if (closedAnchor.isFinite() && closedAnchor < 0f && offset.isFinite()) {
        (offset - closedAnchor).coerceIn(0f, -closedAnchor)
    } else {
        0f
    }
