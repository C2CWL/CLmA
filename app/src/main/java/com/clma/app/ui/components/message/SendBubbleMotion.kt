package com.clma.app.ui.components.message

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.uuid.Uuid

internal val LocalSendBubbleMotion = staticCompositionLocalOf<SendBubbleMotion?> { null }

/** Ephemeral UI only. Match the exact locally sent ID, never a position in chat history. */
internal class SendBubbleMotion {
    private var composer = Rect.Zero
    private var host = Rect.Zero
    var flight by mutableStateOf<SendBubbleFlight?>(null)
        private set

    fun placeComposer(coordinates: LayoutCoordinates) {
        composer = coordinates.rectInRoot()
    }

    fun start(): Uuid? {
        flight = composer.takeUnless { it.isEmpty }?.let { SendBubbleFlight(Uuid.random(), it) }
        return flight?.messageId
    }

    fun finish(current: SendBubbleFlight) {
        if (flight === current) flight = null
    }

    fun overlayModifier() = Modifier
        .onGloballyPositioned { host = it.rectInRoot() }
        .drawBehind {
            val current = flight ?: return@drawBehind
            val target = current.target ?: return@drawBehind
            val layer = current.recordedLayer ?: return@drawBehind
            if (!current.running) return@drawBehind
            val frame = sendBubbleFrame(current.source, target, current.progress.value)
            translate(frame.origin.x - host.left, frame.origin.y - host.top) {
                scale(frame.scale, frame.scale, pivot = Offset.Zero) { drawLayer(layer) }
            }
        }
}

internal class SendBubbleFlight(val messageId: Uuid, val source: Rect) {
    var target by mutableStateOf<Rect?>(null)
    var running by mutableStateOf(false)
    var recordedLayer by mutableStateOf<GraphicsLayer?>(null)
    val progress = Animatable(0f)
}

@Composable
internal fun RunSendBubbleMotion(motion: SendBubbleMotion) {
    val current = motion.flight
    LaunchedEffect(current) {
        if (current == null) return@LaunchedEffect
        try {
            if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
            // Let the existing scroll reveal the bubble. Never scroll for the animation itself.
            val ready = withTimeoutOrNull(450) { snapshotFlow { current.target != null }.first { it } }
            if (ready != true) return@LaunchedEffect
            // Let lazy placement settle before taking over drawing the real bubble.
            withFrameNanos { }
            if (current.target == null) return@LaunchedEffect
            current.running = true
            current.progress.animateTo(1f, tween(240, easing = CubicBezierEasing(0.2f, 0f, 0.2f, 1f)))
        } finally {
            motion.finish(current)
        }
    }
}

@Composable
internal fun sendBubbleTarget(messageId: Uuid?): Modifier {
    val motion = LocalSendBubbleMotion.current ?: return Modifier
    val current = motion.flight?.takeIf { it.messageId == messageId } ?: return Modifier
    val layer = rememberGraphicsLayer()
    DisposableEffect(current, layer) {
        onDispose {
            if (current.recordedLayer === layer) current.recordedLayer = null
            current.target = null
            if (current.running) motion.finish(current)
        }
    }
    return Modifier.onGloballyPositioned { coordinates ->
        val bounds = coordinates.rectInRoot()
        val visible = coordinates.boundsInRoot()
        if (bounds.isEmpty || visible.width + 1f < bounds.width || visible.height + 1f < bounds.height) {
            current.target = null
            if (current.running) motion.finish(current)
        } else {
            current.target = bounds
        }
    }.drawWithContent {
        // Hide the real bubble as soon as it has a visible destination; otherwise it can
        // briefly appear in the list before the moving copy starts at the composer.
        if (current.target != null && motion.flight === current) {
            layer.record { this@drawWithContent.drawContent() }
            if (current.recordedLayer !== layer) current.recordedLayer = layer
        } else {
            drawContent()
        }
    }
}

private fun LayoutCoordinates.rectInRoot() =
    Rect(positionInRoot(), Size(size.width.toFloat(), size.height.toFloat()))

internal data class SendBubbleFrame(val origin: Offset, val scale: Float)

internal fun sendBubbleFrame(source: Rect, target: Rect, progress: Float): SendBubbleFrame {
    val startScale = (source.height / target.height).coerceIn(0.72f, 0.88f)
    val start = Offset(
        x = (source.right - target.width * startScale).coerceAtLeast(source.left),
        y = source.center.y - minOf(source.height, target.height * startScale) / 2f,
    )
    return SendBubbleFrame(
        origin = start + (target.topLeft - start) * progress,
        scale = startScale + (1f - startScale) * progress,
    )
}
