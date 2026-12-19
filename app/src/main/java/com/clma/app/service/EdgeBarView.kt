package com.clma.app.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.RectF
import android.view.View
import com.clma.app.data.datastore.EdgeBarColor
import com.clma.app.data.datastore.EdgeBarColors
import com.clma.app.data.datastore.EdgeBarStyle
import com.clma.app.service.EdgeBarLook.Signal

/** The floating bar and its settings preview share this static renderer. */
internal class EdgeBarView(context: Context) : View(context) {

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(EdgeBarLook.OUTLINE_DP)
    }
    private val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = dp(2f)
        color = Color.WHITE
    }
    private val pill = RectF()
    private val check = Path()
    private var gradientKey: GradientKey? = null

    private data class GradientKey(
        val x0: Float, val y0: Float, val x1: Float, val y1: Float,
        val lip: Int, val face: Int,
    )

    private val photoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val photoMatrix = Matrix()
    var photo: Bitmap? = null
        set(value) {
            if (field === value) return
            field = value
            photoPaint.shader = value?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
            invalidate()
        }

    var barStyle: EdgeBarStyle = EdgeBarStyle.CAPSULE
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var barColor: EdgeBarColor = EdgeBarColor.DEFAULT
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** Light / dark variant of the selected colour. */
    var darkMode: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var signal: Signal = Signal.IDLE
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** Screen edge the pill hugs. */
    var onRight: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /**
     * Lying along the top edge: the handle turns horizontal, flush with the top of the
     * window and centred horizontally in it.
     */
    var horizontal: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** Nothing here animates, so there is no frame loop and no lifecycle bookkeeping to do. */
    internal fun stopFrameLoop() {
        signal = Signal.IDLE
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val needsMarkWidth = signal == Signal.DONE || signal == Signal.INPUT || signal == Signal.APPROVAL
        val thin = dp(if (needsMarkWidth) maxOf(13f, barStyle.width) else barStyle.width)
        val long = dp(barStyle.length)
        val barW = (if (horizontal) long else thin).coerceAtMost(w)
        val barH = (if (horizontal) thin else long).coerceAtMost(h)
        var radius = dp(barStyle.corner).coerceAtMost(minOf(barW, barH) / 2f)
        val left = when {
            horizontal -> (w - barW) / 2f
            onRight -> w - barW
            else -> 0f
        }
        val top = if (horizontal) 0f else (h - barH) / 2f
        pill.set(left, top, left + barW, top + barH)

        val image = photo
        if (image != null && (barStyle == EdgeBarStyle.AVATAR || barStyle == EdgeBarStyle.TILE)) {
            val rim = barColor.colors(darkMode).face
            photoMatrix.setScale(barW / image.width, barH / image.height)
            photoMatrix.postTranslate(left, top)
            photoPaint.shader?.setLocalMatrix(photoMatrix)
            canvas.drawRoundRect(pill, radius, radius, photoPaint)
            val inset = outlinePaint.strokeWidth / 2f
            pill.inset(inset, inset)
            outlinePaint.color = rim
            canvas.drawRoundRect(pill, radius - inset, radius - inset, outlinePaint)
            if (signal == Signal.IDLE) return
            // Keep the status glyph upright, on the inward corner of the avatar.
            val size = dp(16f)
            val x = if (horizontal || !onRight) left + barW - size else left
            val y = top + barH - size
            pill.set(x, y, x + size, y + size)
            radius = size / 2f
        }
        val signal = signal
        val colors = when (signal) {
            Signal.IDLE -> barColor.colors(darkMode)
            Signal.WORKING -> EdgeBarColors(0xFF285FBD.toInt(), 0xFF598CE3.toInt(), 0xCC9CC6FF.toInt())
            Signal.DONE -> EdgeBarColors(0xFF207748.toInt(), 0xFF349B62.toInt(), 0xCC8BE0AD.toInt())
            Signal.APPROVAL, Signal.INPUT ->
                EdgeBarColors(0xFFF3AD4C.toInt(), 0xFFFCCB78.toInt(), 0xCCD49D5C.toInt())
        }
        val glass = barStyle == EdgeBarStyle.GLASS && signal == Signal.IDLE
        val face = if (glass) (colors.face and 0x00FFFFFF) or 0x9C000000.toInt() else colors.face
        val lip = if (glass) (colors.lip and 0x00FFFFFF) or 0xCF000000.toInt() else colors.lip
        // Orientation mirrors the highlight toward the usable screen. Reuse the shader until
        // size, orientation, theme, preset or signal actually change; no frame loop.
        val x0 = if (horizontal || onRight) pill.left else pill.right
        val x1 = if (horizontal) x0 else if (onRight) pill.right else pill.left
        val y0 = if (horizontal) pill.bottom else pill.top
        val y1 = pill.top
        val key = gradientKey
        if (
            key == null || key.x0 != x0 || key.y0 != y0 || key.x1 != x1 || key.y1 != y1 ||
                key.lip != lip || key.face != face
        ) {
            fillPaint.shader = LinearGradient(x0, y0, x1, y1, lip, face, Shader.TileMode.CLAMP)
            gradientKey = GradientKey(x0, y0, x1, y1, lip, face)
        }
        // Disconnected silhouettes become a solid badge while a status glyph is shown.
        if (signal == Signal.IDLE && (barStyle == EdgeBarStyle.BEADS || barStyle == EdgeBarStyle.WAVE)) {
            val cx = pill.centerX()
            val cy = pill.centerY()
            val wave = barStyle == EdgeBarStyle.WAVE
            for (i in -1..1) {
                val offset = i * dp(14f)
                val cross = dp(if (wave && i == 0) 9f else 5f)
                val along = dp(if (wave) 4f else 5f)
                if (horizontal) pill.set(cx + offset - along, cy - cross, cx + offset + along, cy + cross)
                else pill.set(cx - cross, cy + offset - along, cx + cross, cy + offset + along)
                drawBody(canvas, along, colors.rim)
            }
            return
        }
        drawBody(canvas, radius, colors.rim)
        if (signal == Signal.IDLE && barStyle == EdgeBarStyle.GRIP) {
            checkPaint.color = if (EdgeBarLook.isLightFill(face)) 0x99232A39.toInt() else 0xCCFFFFFF.toInt()
            for (i in -1..1) {
                val offset = i * dp(6f)
                val x = pill.centerX() + if (horizontal) offset else 0f
                val y = pill.centerY() + if (horizontal) 0f else offset
                canvas.drawPoint(x, y, checkPaint)
            }
            return
        }
        checkPaint.color = if (signal == Signal.APPROVAL || signal == Signal.INPUT) Color.rgb(61, 34, 8) else Color.WHITE

        when (signal) {
            Signal.IDLE -> Unit
            Signal.WORKING -> {
                val x = pill.centerX()
                val y = pill.centerY()
                if (horizontal) canvas.drawLine(x - dp(6f), y, x + dp(6f), y, checkPaint)
                else canvas.drawLine(x, y - dp(6f), x, y + dp(6f), checkPaint)
            }
            Signal.DONE -> drawCheck(canvas)
            Signal.APPROVAL, Signal.INPUT -> {
                val x = pill.centerX()
                val y = pill.centerY()
                if (signal == Signal.INPUT) {
                    canvas.drawLine(x - dp(3f), y - dp(4f), x - dp(3f), y + dp(4f), checkPaint)
                    canvas.drawLine(x + dp(3f), y - dp(4f), x + dp(3f), y + dp(4f), checkPaint)
                } else {
                    canvas.drawLine(x, y - dp(4f), x, y + dp(1f), checkPaint)
                    canvas.drawPoint(x, y + dp(5f), checkPaint)
                }
            }
        }
    }

    /** A small white check mark in the middle of the pill. */
    private fun drawBody(canvas: Canvas, radius: Float, rim: Int) {
        canvas.drawRoundRect(pill, radius, radius, fillPaint)
        outlinePaint.color = rim
        val inset = outlinePaint.strokeWidth / 2f
        if (pill.width() > inset * 2 && pill.height() > inset * 2) {
            pill.inset(inset, inset)
            canvas.drawRoundRect(pill, (radius - inset).coerceAtLeast(0f), (radius - inset).coerceAtLeast(0f), outlinePaint)
            pill.inset(-inset, -inset)
        }
    }

    private fun drawCheck(canvas: Canvas) {
        val cx = pill.centerX()
        val cy = pill.centerY()
        val s = (minOf(pill.width(), pill.height()) - dp(6f)).coerceAtLeast(dp(6f)) / 10f // 10dp-wide mark in a 16dp pill
        check.reset()
        check.moveTo(cx - 4.5f * s, cy + 0.2f * s)
        check.lineTo(cx - 1.4f * s, cy + 3.2f * s)
        check.lineTo(cx + 4.5f * s, cy - 3.2f * s)
        canvas.drawPath(check, checkPaint)
    }
}
