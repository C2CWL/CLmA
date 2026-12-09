package com.clma.app.ui.components.ai

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import com.clma.ai.core.ReasoningLevel
import com.clma.app.data.datastore.ReasoningRailFx
import com.clma.app.data.datastore.ReasoningRailMotion
import com.clma.app.data.datastore.ReasoningRailParticle
import com.clma.app.data.datastore.ReasoningRailPalette
import com.clma.app.data.datastore.ReasoningRailTick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/*
 * Thinking-depth rail effects. Visual idea after the DSH (DeepSeek Harness) reasoning sliders: a
 * thick rounded track whose lit part runs from a cool start colour toward a deeper end colour and
 * fills with moving particles as the level rises. Written from scratch for Compose; nothing here is
 * taken from those plugins' code.
 */

/** How "charged" a level looks, 0 (off) .. 1 (max). Auto sits in the middle. */
internal fun railEnergyOf(level: ReasoningLevel): Float = when (level) {
    ReasoningLevel.OFF -> 0f
    ReasoningLevel.LOW -> .25f
    ReasoningLevel.AUTO, ReasoningLevel.MEDIUM -> .48f
    ReasoningLevel.HIGH -> .7f
    ReasoningLevel.XHIGH -> .87f
    ReasoningLevel.MAX -> 1f
}

/** Energy at a continuous rail position between the supported [levels]. */
internal fun railEnergyAt(levels: List<ReasoningLevel>, position: Float): Float {
    if (levels.isEmpty() || !position.isFinite()) return 0f
    val p = position.coerceIn(0f, (levels.size - 1).toFloat())
    val lo = floor(p).toInt()
    val hi = min(lo + 1, levels.size - 1)
    val f = p - lo
    return railEnergyOf(levels[lo]) * (1f - f) + railEnergyOf(levels[hi]) * f
}

internal const val RAIL_MAX_PARTICLES = 26

/** Particles lit at [energy]; any non-zero energy keeps a few so low levels still move. */
internal fun railParticleCount(energy: Float, max: Int = RAIL_MAX_PARTICLES): Int {
    if (!energy.isFinite() || energy <= .01f) return 0
    return (energy.coerceAtMost(1f) * max).roundToInt().coerceIn(3, max)
}

/** Motion speed multiplier: calm at low levels, about four times faster at max. */
internal fun railSpeedFor(energy: Float): Float = .45f + 1.55f * energy.coerceIn(0f, 1f)

/** Change velocity without re-scaling time that particles already travelled. */
internal fun advanceRailEffectPhase(phase: Float, elapsedSeconds: Float, energy: Float): Float =
    phase + elapsedSeconds.coerceIn(0f, .05f) * railSpeedFor(energy)

/** Inset from each track end to the first / last stop centre. */
internal fun railStopX(stop: Float, count: Int, width: Float, inset: Float, rtl: Boolean): Float {
    if (count < 2) return width / 2
    val span = (width - inset * 2).coerceAtLeast(0f)
    val f = (stop / (count - 1)).coerceIn(0f, 1f)
    return if (rtl) width - inset - span * f else inset + span * f
}

/** Continuous position (0..count-1) under [x]; NaN-safe, clamps outside the track. */
internal fun railPositionAt(x: Float, count: Int, width: Float, inset: Float, rtl: Boolean): Float? {
    if (count < 2 || !x.isFinite() || !width.isFinite() || width <= 0f) return null
    val span = width - inset * 2
    if (span <= 0f) return 0f
    val f = ((x - inset) / span).coerceIn(0f, 1f)
    return (if (rtl) 1f - f else f) * (count - 1)
}

internal data class RailColors(val start: Color, val mid: Color, val end: Color, val spark: Color) {
    /** Lit colour at [energy]: start → mid over the first half, mid → end over the second. */
    fun at(energy: Float): Color {
        val e = energy.coerceIn(0f, 1f)
        return if (e < .5f) lerp(start, mid, e * 2f) else lerp(mid, end, (e - .5f) * 2f)
    }
}

internal fun railColors(palette: ReasoningRailPalette, primary: Color, dark: Boolean): RailColors = when (palette) {
    ReasoningRailPalette.NEBULA -> RailColors(Color(0xFF5B8CFF), Color(0xFF8B5CF6), Color(0xFF6A2BD8), Color(0xFFEDE7FF))
    ReasoningRailPalette.AURORA -> RailColors(Color(0xFF38BDF8), Color(0xFF2DD4BF), Color(0xFF10B981), Color(0xFFE6FFF8))
    ReasoningRailPalette.EMBER -> RailColors(Color(0xFFFFB648), Color(0xFFFF6A3D), Color(0xFFE0244F), Color(0xFFFFF2D9))
    ReasoningRailPalette.SAKURA -> RailColors(Color(0xFFFFA9C9), Color(0xFFF26BB2), Color(0xFFB62BD0), Color(0xFFFFF1F8))
    ReasoningRailPalette.MOONLIGHT -> if (dark) {
        RailColors(Color(0xFF6B7894), Color(0xFF95A3BF), Color(0xFFB8C4DA), Color.White)
    } else RailColors(Color(0xFF9AA6BC), Color(0xFF66738F), Color(0xFF384260), Color.White)
    ReasoningRailPalette.THEME -> RailColors(
        lerp(primary, Color.White, .35f), primary, lerp(primary, Color.Black, .28f), lerp(primary, Color.White, .85f),
    )
}

/** A different motion / particle / palette mix each time; never the static motion. */
internal fun railShuffled(random: Random = Random.Default): ReasoningRailFx = ReasoningRailFx(
    motion = ReasoningRailMotion.entries.filter { it != ReasoningRailMotion.NONE }.random(random),
    particle = ReasoningRailParticle.entries.random(random),
    palette = ReasoningRailPalette.entries.random(random),
    shuffle = true,
)

/** Deterministic 0..1 noise per particle so the field does not reshuffle between frames. */
internal fun railHash(i: Int, salt: Int): Float {
    val v = sin(i * 12.9898f + salt * 78.233f) * 43758.547f
    return v - floor(v)
}

private fun fract(v: Float) = v - floor(v)

internal class RailFrame(
    val left: Float,
    val right: Float,
    val centerY: Float,
    val trackHeight: Float,
    val thumbX: Float,
    val thumbRadius: Float,
    val rtl: Boolean,
    val energy: Float,
    val time: Float,
    val dragging: Float,
    val burst: Float,
    val stops: Int,
    val stopX: (Int) -> Float,
    val position: Float,
    val particlePhase: Float? = null,
)

/** Draws track, lit part, particles, stop dots and thumb. Reuses [scratch] for shape paths. */
internal fun DrawScope.drawReasoningRail(
    frame: RailFrame,
    fx: ReasoningRailFx,
    colors: RailColors,
    trackBase: Color,
    tickIdle: Color,
    scratch: Path,
    cardColor: Color = Color.Transparent,
    dark: Boolean = false,
) { with(frame) {
    val radius = trackHeight / 2
    val top = centerY - radius
    // Track
    drawRoundRect(trackBase, Offset(left, top), Size(right - left, trackHeight), CornerRadius(radius))

    // Lit part runs from the start end to just past the thumb, so the thumb sits on colour.
    val fillStart = if (rtl) right else left
    val fillEnd = if (rtl) (thumbX - thumbRadius).coerceAtLeast(left) else (thumbX + thumbRadius).coerceAtMost(right)
    val fillL = min(fillStart, fillEnd)
    val fillR = max(fillStart, fillEnd)
    val fillW = fillR - fillL
    val e = energy.coerceIn(0f, 1f)
    val head = colors.at(e)
    val strength = (.42f + 2.3f * e).coerceAtMost(1f)
    if (fillW > 1f) {
        drawRoundRect(
            brush = Brush.horizontalGradient(
                listOf(colors.start.copy(alpha = strength), head.copy(alpha = strength)),
                startX = fillStart, endX = fillEnd,
            ),
            topLeft = Offset(fillL, top),
            size = Size(fillW, trackHeight),
            cornerRadius = CornerRadius(radius),
        )
        val clip = Path().apply {
            addRoundRect(RoundRect(fillL, top, fillR, top + trackHeight, CornerRadius(radius)))
        }
        clipPath(clip) {
            drawRailGlow(frame, fx, colors, fillL, fillR, top)
            drawRailParticles(frame, fx, colors, fillStart, fillEnd, top, scratch)
        }
    }

    // Stop marks only on the grey, not-yet-reached part; the lit part never shows marks.
    val ahead = railAheadStops(stops, stopX, fillEnd, thumbX, thumbRadius + 4.dp.toPx(), rtl)
    drawRailTicks(fx.tick, ahead, stopX, fillEnd, if (rtl) left else right, min(left, right), max(left, right), top, trackHeight, rtl,
        trackBase, tickIdle, cardColor, dark)
    // One-shot sparks when landing on the top level.
    if (burst in 0f..0.999f) drawRailBurst(frame, fx, colors, scratch)

    // Thumb: soft shadow, coloured halo, white body and a small four-point star.
    val r = thumbRadius * (1f + .08f * dragging)
    drawCircle(Color.Black.copy(alpha = .10f), r + 2.2f, Offset(thumbX, centerY + 1.6f))
    drawCircle(Color.Black.copy(alpha = .08f), r + .8f, Offset(thumbX, centerY + .8f))
    if (e > .01f) {
        drawCircle(
            Brush.radialGradient(
                listOf(head.copy(alpha = .34f * e + .12f * dragging), Color.Transparent),
                center = Offset(thumbX, centerY), radius = r * 1.9f,
            ),
            r * 1.9f, Offset(thumbX, centerY),
        )
    }
    drawCircle(Color.White, r, Offset(thumbX, centerY))
    drawCircle(
        Brush.verticalGradient(listOf(Color.White, Color(0xFFF1F0F7)), startY = centerY - r, endY = centerY + r),
        r * .92f, Offset(thumbX, centerY),
    )
    val glyph = if (e > .01f) head else tickIdle.copy(alpha = .9f)
    starPath(scratch, Offset(thumbX, centerY), r * .46f, r * .13f)
    drawPath(scratch, glyph)
}}

private fun DrawScope.drawRailGlow(
    frame: RailFrame, fx: ReasoningRailFx, colors: RailColors, fillL: Float, fillR: Float, top: Float,
) { with(frame) {
    val e = energy
    if (e <= .01f) return@with
    val w = fillR - fillL
    val t = particlePhase ?: (time * railSpeedFor(e))
    when (fx.motion) {
        ReasoningRailMotion.DREAM -> {
            repeat(3) { k ->
                val cx = fillL + w * fract(.2f + .33f * k + .03f * t * (k + 1))
                val c = if (k == 1) colors.spark else colors.mid
                val a = (.16f + .1f * sin(t * .9f + k * 2f)) * e
                drawCircle(Brush.radialGradient(listOf(c.copy(alpha = a), Color.Transparent), Offset(cx, centerY), trackHeight * 1.6f),
                    trackHeight * 1.6f, Offset(cx, centerY))
            }
        }
        ReasoningRailMotion.TECH -> {
            // Scan line sweeping toward the thumb.
            val p = fract(t * .32f)
            val x = if (rtl) fillR - w * p else fillL + w * p
            val band = trackHeight * .9f
            drawRect(
                Brush.horizontalGradient(
                    listOf(Color.Transparent, colors.spark.copy(alpha = .45f * e), Color.Transparent),
                    startX = x - band, endX = x + band,
                ),
                Offset(x - band, top), Size(band * 2, trackHeight),
            )
            // Faint lane lines.
            for (lane in -1..1) {
                val y = centerY + lane * trackHeight * .27f
                drawLine(colors.spark.copy(alpha = .08f + .08f * e), Offset(fillL, y), Offset(fillR, y), 1f)
            }
        }
        else -> {
            // A soft nebula patch near the thumb and a sheen gliding along the lit part.
            val cx = if (rtl) fillL + trackHeight else fillR - trackHeight
            drawCircle(
                Brush.radialGradient(listOf(colors.end.copy(alpha = .45f * e), Color.Transparent), Offset(cx, centerY), trackHeight * 2f),
                trackHeight * 2f, Offset(cx, centerY),
            )
            if (fx.motion != ReasoningRailMotion.NONE) {
                val p = fract(t * (if (fx.motion == ReasoningRailMotion.FLUID) .22f else .14f))
                val x = if (rtl) fillR - w * p else fillL + w * p
                val band = trackHeight * 1.8f
                drawRect(
                    Brush.linearGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = .2f * e), Color.Transparent),
                        start = Offset(x - band, top), end = Offset(x + band, top + trackHeight),
                    ),
                    Offset(x - band, top), Size(band * 2, trackHeight),
                )
            }
        }
    }
}}

private fun DrawScope.drawRailParticles(
    frame: RailFrame, fx: ReasoningRailFx, colors: RailColors,
    fillStart: Float, fillEnd: Float, top: Float, scratch: Path,
) { with(frame) {
    if (fx.motion == ReasoningRailMotion.NONE) return@with
    val count = railParticleCount(energy)
    if (count == 0) return@with
    val e = energy.coerceIn(0f, 1f)
    val t = particlePhase ?: (time * railSpeedFor(e))
    val dirX = if (fillEnd >= fillStart) 1f else -1f
    val len = kotlin.math.abs(fillEnd - fillStart)
    val half = trackHeight / 2
    val base = trackHeight * .055f
    for (i in 0 until count) {
        val s0 = railHash(i, 1); val s1 = railHash(i, 2); val s2 = railHash(i, 3); val s3 = railHash(i, 4)
        val bright = .5f + .5f * railHash(i, 5)
        var u: Float
        var v: Float
        var alpha: Float
        var hx = dirX
        var hy = 0f
        when (fx.motion) {
            ReasoningRailMotion.THRUST -> {
                // Blown back out of the thumb: dense and bright near it, fanning out behind.
                u = 1f - fract(s0 + t * (.34f + .3f * s1))
                v = (s2 * 2f - 1f) * (.12f + .7f * (1f - u))
                alpha = u * u
                hx = -dirX
            }
            ReasoningRailMotion.FLUID -> {
                u = fract(s0 + t * (.1f + .05f * s1))
                val wave = u * 2f * PI.toFloat() * 1.4f + t * 2.1f + (i % 2) * PI.toFloat()
                v = sin(wave) * (.3f + .3f * s2)
                hy = cos(wave) * .6f * dirX
                alpha = .55f + .45f * s3
            }
            ReasoningRailMotion.DREAM -> {
                u = fract(s0 + .035f * sin(t * .5f + s1 * 6.28f))
                v = 1f - 2f * fract(s2 + t * (.12f + .1f * s3))
                alpha = 1f - kotlin.math.abs(v)
                hx = 0f; hy = -1f
            }
            ReasoningRailMotion.TECH -> {
                u = fract(s0 + t * (.2f + .12f * floor(s1 * 3f)))
                v = (floor(s2 * 3f) - 1f) * .54f
                alpha = .6f + .4f * s3
            }
            else -> { // STARDUST
                u = fract(s0 + t * (.07f + .06f * s1))
                v = (s2 * 2f - 1f) * .72f + sin(t * 1.3f + s3 * 6.28f) * .1f
                alpha = .55f + .45f * sin(t * (2f + 3f * s3) + s1 * 6.28f)
            }
        }
        // Fade in/out at both ends so particles never pop.
        alpha *= (min(u, 1f - u) * 12f).coerceIn(0f, 1f)
        alpha *= (.55f + .45f * e) * bright
        if (alpha <= .02f) continue
        val x = fillStart + dirX * len * u
        val y = centerY + v.coerceIn(-1f, 1f) * half * .82f
        val size = base * (.7f + .6f * bright) * (if (fx.motion == ReasoningRailMotion.DREAM) 1.5f else 1f)
        drawRailParticle(fx.particle, Offset(x, y), size, hx, hy, alpha.coerceIn(0f, 1f), e, colors, scratch)
    }
}}

private fun DrawScope.drawRailBurst(frame: RailFrame, fx: ReasoningRailFx, colors: RailColors, scratch: Path) { with(frame) {
    val p = burst.coerceIn(0f, 1f)
    val ease = 1f - (1f - p) * (1f - p)
    val reach = thumbRadius * (1.1f + 1.6f * ease)
    val a = 1f - p
    repeat(10) { i ->
        val ang = i / 10f * 2f * PI.toFloat() + railHash(i, 9) * .5f
        val d = reach * (.75f + .35f * railHash(i, 8))
        val c = Offset(thumbX + cos(ang) * d, centerY + sin(ang) * d * .8f)
        drawRailParticle(fx.particle, c, trackHeight * .07f, cos(ang), sin(ang), a, 1f, colors, scratch)
    }
    drawCircle(colors.spark.copy(alpha = .35f * a), reach, Offset(thumbX, centerY),
        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f + 2f * a))
}}

private fun DrawScope.drawRailParticle(
    kind: ReasoningRailParticle, c: Offset, s: Float, hx: Float, hy: Float,
    alpha: Float, energy: Float, colors: RailColors, scratch: Path,
) {
    val white = colors.spark.copy(alpha = alpha)
    val angle = atan2(hy, hx) * 180f / PI.toFloat()
    when (kind) {
        ReasoningRailParticle.DOT -> drawCircle(white, s, c)
        ReasoningRailParticle.STAR -> {
            starPath(scratch, c, s * 2.4f, s * .5f)
            drawPath(scratch, white)
        }
        ReasoningRailParticle.DIAMOND -> rotate(angle, c) {
            scratch.reset()
            scratch.moveTo(c.x + s * 1.8f, c.y); scratch.lineTo(c.x, c.y - s * 1.1f)
            scratch.lineTo(c.x - s * 1.8f, c.y); scratch.lineTo(c.x, c.y + s * 1.1f); scratch.close()
            drawPath(scratch, white)
        }
        ReasoningRailParticle.ROCKET_FLAME -> rotate(angle, c) {
            val tail = s * (5f + 8f * energy)
            scratch.reset()
            scratch.moveTo(c.x + s, c.y)
            scratch.quadraticTo(c.x - tail * .3f, c.y - s * 1.5f, c.x - tail, c.y)
            scratch.quadraticTo(c.x - tail * .3f, c.y + s * 1.5f, c.x + s, c.y)
            scratch.close()
            drawPath(
                scratch,
                Brush.horizontalGradient(
                    listOf(Color.Transparent, colors.end.copy(alpha = alpha * .7f), Color(0xFFFFD27A).copy(alpha = alpha)),
                    startX = c.x - tail, endX = c.x + s,
                ),
            )
            drawCircle(Color.White.copy(alpha = alpha), s * .85f, c)
        }
        ReasoningRailParticle.ION_ARROW -> rotate(angle, c) {
            val l = s * (5f + 6f * energy)
            drawLine(
                Brush.horizontalGradient(listOf(Color.Transparent, white), startX = c.x - l, endX = c.x),
                Offset(c.x - l, c.y), c, strokeWidth = s * .7f, cap = StrokeCap.Round,
            )
            drawLine(white, c, Offset(c.x - s * 1.4f, c.y - s * 1.1f), s * .55f, StrokeCap.Round)
            drawLine(white, c, Offset(c.x - s * 1.4f, c.y + s * 1.1f), s * .55f, StrokeCap.Round)
        }
        ReasoningRailParticle.OVERDRIVE_WARP -> rotate(angle, c) {
            val l = s * (6f + 20f * energy * energy)
            drawLine(
                Brush.horizontalGradient(listOf(Color.Transparent, colors.mid.copy(alpha = alpha), white),
                    startX = c.x - l, endX = c.x),
                Offset(c.x - l, c.y), c, strokeWidth = s * .8f, cap = StrokeCap.Round,
            )
            if (energy > .6f) drawLine(
                white.copy(alpha = alpha * .35f), Offset(c.x - l * .6f, c.y + s * 1.6f),
                Offset(c.x - s, c.y + s * 1.6f), s * .45f, StrokeCap.Round,
            )
        }
    }
}

/** Four-point star centred on [c] with tip [outer] and waist [inner]. */
internal fun starPath(path: Path, c: Offset, outer: Float, inner: Float) {
    path.reset()
    path.moveTo(c.x, c.y - outer)
    path.quadraticTo(c.x + inner * .35f, c.y - inner * .35f, c.x + outer, c.y)
    path.quadraticTo(c.x + inner * .35f, c.y + inner * .35f, c.x, c.y + outer)
    path.quadraticTo(c.x - inner * .35f, c.y + inner * .35f, c.x - outer, c.y)
    path.quadraticTo(c.x - inner * .35f, c.y - inner * .35f, c.x, c.y - outer)
    path.close()
}

/**
 * Stops still ahead of the thumb, in track order from the thumb toward the far end. A stop counts
 * only when it is past the lit edge ([fillEnd]) and clear of the thumb by [clearance].
 */
internal fun railAheadStops(
    stops: Int,
    stopX: (Int) -> Float,
    fillEnd: Float,
    thumbX: Float,
    clearance: Float,
    rtl: Boolean,
): List<Int> {
    // Stop index grows from the start end toward the far end in both directions.
    val order = (0 until stops).toList()
    return order.filter { i ->
        val x = stopX(i)
        val pastLit = if (rtl) x < fillEnd - .5f else x > fillEnd + .5f
        pastLit && abs(x - thumbX) >= clearance
    }
}

/** One piece of the grey track for the segmented style, in left-to-right x order. */
internal data class RailGreySegment(val start: Float, val end: Float, val roundStart: Boolean, val roundEnd: Boolean)

/**
 * Splits the grey part between [fillEnd] and the far track end [farEnd] into capsules. There is a
 * gap centred on every ahead stop except the last one, so N ahead stops give N capsules and the
 * final capsule always reaches the track end intact.
 */
internal fun railGreySegments(
    fillEnd: Float,
    farEnd: Float,
    aheadX: List<Float>,
    gap: Float,
    rtl: Boolean,
): List<RailGreySegment> {
    val dir = if (rtl) -1f else 1f
    val cuts = aheadX.dropLast(1)
        .filter { if (rtl) it < fillEnd && it > farEnd else it > fillEnd && it < farEnd }
        .sortedBy { it * dir }
    val out = ArrayList<RailGreySegment>()
    var a = fillEnd
    for (c in cuts) {
        val b = c - dir * gap / 2
        if ((b - a) * dir > .5f) out += segment(a, b, roundStart = out.isNotEmpty() || abs(a - fillEnd) > .5f, roundEnd = true)
        a = c + dir * gap / 2
    }
    if ((farEnd - a) * dir > .5f) out += segment(a, farEnd, roundStart = cuts.isNotEmpty(), roundEnd = true)
    return out
}

private fun segment(a: Float, b: Float, roundStart: Boolean, roundEnd: Boolean): RailGreySegment =
    if (a <= b) RailGreySegment(a, b, roundStart, roundEnd) else RailGreySegment(b, a, roundEnd, roundStart)

private fun DrawScope.drawRailTicks(
    tick: ReasoningRailTick,
    ahead: List<Int>,
    stopX: (Int) -> Float,
    fillEnd: Float,
    farEnd: Float,
    trackLeft: Float,
    trackRight: Float,
    top: Float,
    trackHeight: Float,
    rtl: Boolean,
    trackBase: Color,
    tickColor: Color,
    cardColor: Color,
    dark: Boolean,
) {
    if (tick == ReasoningRailTick.NONE || ahead.isEmpty()) return
    val cy = top + trackHeight / 2
    when (tick) {
        ReasoningRailTick.LINES -> {
            val w = 1.3.dp.toPx()
            val half = trackHeight * .26f
            for (i in ahead) {
                val x = stopX(i)
                drawLine(tickColor, Offset(x, cy - half), Offset(x, cy + half), w, StrokeCap.Round)
            }
        }
        ReasoningRailTick.GROOVE -> {
            val len = 11.dp.toPx()
            val h = 3.2.dp.toPx()
            for (i in ahead) {
                val x = stopX(i)
                // Light lower lip, then the darker recessed slot on top of it.
                drawRoundRect(
                    Color.White.copy(alpha = if (dark) .22f else .95f),
                    Offset(x - len / 2, cy - h / 2 + .7.dp.toPx()), Size(len, h), CornerRadius(h / 2),
                )
                drawRoundRect(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = if (dark) .55f else .30f), Color.Black.copy(alpha = if (dark) .30f else .12f)),
                        startY = cy - h / 2, endY = cy + h / 2,
                    ),
                    Offset(x - len / 2, cy - h / 2), Size(len, h), CornerRadius(h / 2),
                )
            }
        }
        ReasoningRailTick.DIAMOND -> {
            val d = trackHeight * .13f
            val path = Path()
            for (i in ahead) {
                val x = stopX(i)
                path.reset()
                path.moveTo(x, cy - d)
                path.lineTo(x + d, cy)
                path.lineTo(x, cy + d)
                path.lineTo(x - d, cy)
                path.close()
                drawPath(path, tickColor.copy(alpha = tickColor.alpha * .9f), style = Stroke(width = 1.1.dp.toPx()))
            }
        }
        ReasoningRailTick.SEGMENTS -> {
            val radius = trackHeight / 2
            val segments = railGreySegments(fillEnd, farEnd, ahead.map(stopX), 5.dp.toPx(), rtl)
            if (segments.isEmpty()) return
            // Erase the grey base only ahead of the lit edge, then lay the capsules back down.
            // Bound the redraw to the track outline and to the grey side of the lit edge, so the
            // lit part and both end caps keep their shape.
            val greyL = if (rtl) farEnd else fillEnd
            val greyR = if (rtl) fillEnd else farEnd
            val outline = Path().apply {
                addRoundRect(RoundRect(trackLeft, top, trackRight, top + trackHeight, CornerRadius(radius)))
            }
            val side = Path().apply { addRect(androidx.compose.ui.geometry.Rect(greyL, top - 1f, greyR, top + trackHeight + 1f)) }
            val clip = Path().apply { op(outline, side, androidx.compose.ui.graphics.PathOperation.Intersect) }
            clipPath(clip) {
                drawRect(cardColor, Offset(greyL, top - 1f), Size(greyR - greyL, trackHeight + 2f))
                for (seg in segments) {
                    val w = seg.end - seg.start
                    val r = min(radius, w / 2)
                    val rs = if (seg.roundStart) r else 0f
                    val re = if (seg.roundEnd) r else 0f
                    scratchSegment.reset()
                    scratchSegment.addRoundRect(
                        RoundRect(seg.start, top, seg.end, top + trackHeight,
                            topLeftCornerRadius = CornerRadius(rs), bottomLeftCornerRadius = CornerRadius(rs),
                            topRightCornerRadius = CornerRadius(re), bottomRightCornerRadius = CornerRadius(re)),
                    )
                    drawPath(scratchSegment, trackBase)
                }
            }
        }
        ReasoningRailTick.NONE -> Unit
    }
}

private val scratchSegment = Path()
