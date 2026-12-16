package com.clma.app.ui.components.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun Modifier.bounceOverscroll(
    state: LazyListState,
    enabled: Boolean = true,
): Modifier {
    if (!enabled) return this

    val displacement = remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val springPosition = remember { Animatable(0f) }
    val height = remember { mutableFloatStateOf(1f) }
    val connection = remember {
        EdgePull(
            state, scope,
            limit = { height.floatValue * 0.25f },
            position = { displacement.floatValue },
            move = { displacement.floatValue = it },
            rebound = { start, update ->
                springPosition.snapTo(start)
                springPosition.animateTo(
                    0f,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                ) { update(value) }
            },
        )
    }
    return onSizeChanged { height.floatValue = it.height.toFloat().coerceAtLeast(1f) }
        .nestedScroll(connection)
        .graphicsLayer { translationY = displacement.floatValue }
}

private class EdgePull(
    private val list: LazyListState,
    private val scope: CoroutineScope,
    private val limit: () -> Float,
    private val position: () -> Float,
    private val move: (Float) -> Unit,
    private val rebound: suspend (Float, (Float) -> Unit) -> Unit,
) : NestedScrollConnection {
    private var release: Job? = null

    private fun drag(value: Float) {
        release?.cancel()
        move(value.coerceIn(-limit(), limit()))
    }

    private fun stretch(from: Float, distance: Float) {
        val resistance = (abs(from) / limit()).coerceIn(0f, 0.75f)
        drag(from + distance * (1f - resistance))
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        val from = position()
        val dy = available.y
        if (from == 0f || dy == 0f) return Offset.Zero
        if (from * dy > 0f) {
            stretch(from, dy)
            return available.copy(x = 0f)
        }
        val used = if (abs(dy) >= abs(from)) -from else dy
        val rest = from + used
        drag(if (abs(rest) < 0.5f) 0f else rest)
        return Offset(0f, used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        val dy = available.y
        val blocked = when {
            dy == 0f -> false
            dy > 0f -> !list.canScrollBackward
            dy < 0f -> !list.canScrollForward
            else -> true
        }
        if (blocked) stretch(position(), dy)
        return Offset.Zero
    }

    private fun settle(): Velocity {
        if (position() != 0f) {
            release?.cancel()
            val start = position()
            if (start != 0f) release = scope.launch { rebound(start, move) }
        }
        return Velocity.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity = settle()

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = settle()
}
