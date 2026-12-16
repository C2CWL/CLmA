package com.clma.app.ui.components.easteregg

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import kotlinx.coroutines.flow.first
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

@Composable
fun EmojiBurstHost(
    modifier: Modifier = Modifier,
    emojiOptions: List<String>,
    burstCount: Int = 12,
    content: @Composable (onBurst: (Offset) -> Unit) -> Unit
) {
    val active = remember { mutableStateListOf<Spark>() }
    var serial by remember { mutableStateOf(0L) }
    val density = LocalDensity.current
    val radius = remember(density) { with(density) { 28.sp.toPx() / 2f } }
    val style = remember { TextStyle(fontSize = 28.sp) }
    val queue = remember { mutableStateListOf<Emission>() }

    BoxWithConstraints(modifier) {
        val area by rememberUpdatedState(Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()))
        content { point ->
            if (emojiOptions.isNotEmpty()) {
                val edges = Edges(radius, area)
                queue.add(Emission(edges.clamp(point), burstCount, edges))
            }
        }
        active.forEach { spark ->
            key(spark.id) {
                Text(spark.symbol, style = style, modifier = Modifier.offset {
                    val center = spark.at
                    IntOffset((center.x - radius).roundToInt(), (center.y - radius).roundToInt())
                })
            }
        }

        LaunchedEffect(Unit) {
            var previousFrame = 0L
            while (true) {
                if (queue.isEmpty() && active.isEmpty()) {
                    snapshotFlow { queue.isNotEmpty() }.first { it }
                    previousFrame = withFrameNanos { it }
                }
                val frame = withFrameNanos { it }
                val seconds = ((frame - previousFrame) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                previousFrame = frame
                if (queue.isNotEmpty()) emitBatch(queue, active, emojiOptions, radius) { serial++ }
                if (active.isNotEmpty()) {
                    val snapshot = active.toList()
                    val edges = Edges(radius, area)
                    val bodies = snapshot.map { Motion(it, seconds) }
                    repeat(2) {
                        for (i in bodies.indices) {
                            for (j in i + 1 until bodies.size) bodies[i].collide(bodies[j], radius * 2f)
                        }
                        for (body in bodies) body.point = edges.clamp(body.point)
                    }
                    for (body in bodies) body.bounce(edges)
                    active.clear()
                    bodies.mapNotNullTo(active) { it.finish(seconds, edges.bottom) }
                }
            }
        }
    }
}

private data class Spark(
    val id: Long,
    val symbol: String,
    val at: Offset,
    val prior: Offset,
    val age: Float = 0f,
)

private data class Edges(val inset: Float, val size: Size) {
    val right = (size.width - inset).coerceAtLeast(inset)
    val bottom = (size.height - inset).coerceAtLeast(inset)

    fun clamp(value: Offset) = Offset(value.x.coerceIn(inset, right), value.y.coerceIn(inset, bottom))
}

private data class Emission(val center: Offset, val left: Int, val edges: Edges) {
    fun launch(symbol: String, radius: Float, next: () -> Long): Spark {
        val angle = Math.toRadians(Random.nextDouble(0.0, 360.0)).toFloat()
        val distance = radius * 1.5f * Random.nextFloat()
        val origin = edges.clamp(center + Offset(cos(angle) * distance, sin(angle) * distance))
        val direction = Math.toRadians(Random.nextDouble(220.0, 320.0)).toFloat()
        val speed = 350f + Random.nextFloat() * 250f
        val velocity = Offset(cos(direction) * speed, sin(direction) * speed)
        return Spark(next(), symbol, origin, origin - velocity * (1f / 60f))
    }
}

private fun emitBatch(
    queue: MutableList<Emission>,
    active: MutableList<Spark>,
    choices: List<String>,
    radius: Float,
    next: () -> Long,
) {
    val requests = queue.listIterator()
    while (requests.hasNext()) {
        val request = requests.next()
        val count = minOf(4, request.left)
        repeat(count) {
            val symbol = choices[Random.nextInt(choices.size)]
            active.add(request.launch(symbol, radius, next))
        }
        if (request.left <= count) requests.remove()
        else requests.set(request.copy(left = request.left - count))
    }
}

// Keep intermediate collision corrections out of Compose state.
private class Motion(private val spark: Spark, dt: Float) {
    private var previous = spark.at
    var point = spark.at + (spark.at - spark.prior) * 0.99f + Offset(0f, 2500f * dt * dt)

    fun collide(other: Motion, diameter: Float) {
        val delta = other.point - point
        val squared = delta.x * delta.x + delta.y * delta.y
        if (squared >= diameter * diameter) return
        val distance = sqrt(squared).coerceAtLeast(0.01f)
        val normal = Offset(delta.x / distance, delta.y / distance)
        val correction = normal * (diameter - distance) / 2f
        point -= correction
        other.point += correction

        val a = point - previous
        val b = other.point - other.previous
        val relative = b - a
        val closing = relative.x * normal.x + relative.y * normal.y
        if (closing < 0f) {
            val impulse = normal * (-(1f + 0.75f) * closing / 2f)
            previous = point - (a - impulse)
            other.previous = other.point - (b + impulse)
        }
    }

    fun bounce(edges: Edges) {
        val velocity = point - previous
        val x = reflect(point.x, velocity.x, edges.inset, edges.right, 0.7f)
        val y = reflect(point.y, velocity.y, edges.inset, edges.bottom, 0.65f)
        previous = point - Offset(x, y)
    }

    private fun reflect(at: Float, speed: Float, low: Float, high: Float, damping: Float) = when {
        at <= low && speed < 0f -> -speed * 0.7f
        at >= high && speed > 0f -> -speed * damping
        else -> speed
    }

    fun finish(dt: Float, floor: Float): Spark? {
        val age = spark.age + dt
        if (point.y >= floor) {
            val x = (point.x - previous.x) / dt
            val y = (point.y - previous.y) / dt
            val speed = sqrt(x * x + y * y)
            if (speed < 20f) previous = point
            if (age >= 4f && speed < 200f) return null
        }
        return spark.copy(at = point, prior = previous, age = age)
    }
}
