package com.clma.app.service

import android.content.Context
import android.animation.ValueAnimator
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.graphics.BitmapShader
import androidx.core.graphics.ColorUtils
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

/** The floating bar and its settings preview share this renderer. */
internal class EdgeBarView(context: Context) : View(context) {

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(EdgeBarLook.OUTLINE_DP)
    }
    private val edgePaint = Paint(outlinePaint).apply { strokeWidth = maxOf(1f, dp(0.65f)) }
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
        val colors: EdgeBarColors, val glass: Boolean,
    )

    private val photoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val photoMatrix = Matrix()
    private val mask = Path()
    var playMotion = false
    private fun syncMotion() {
        val drawable = photo?.animation ?: return
        if (!playMotion) return
        val motion = drawable as Animatable
        if (isAttachedToWindow && barStyle.usesPhoto && windowVisibility == VISIBLE) {
            drawable.callback = this
            if (!motion.isRunning) motion.start()
        } else if (drawable.callback === this) {
            motion.stop()
            drawable.callback = null
            unscheduleDrawable(drawable)
        }
    }

    override fun verifyDrawable(who: Drawable): Boolean =
        (playMotion && who === photo?.animation) || super.verifyDrawable(who)

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        syncMotion()
    }

    var photo: EdgeBarPhoto.Asset? = null
        set(value) {
            if (field === value) return
            photo?.animation?.let {
                if (it.callback === this) {
                    (it as Animatable).stop()
                    it.callback = null
                    unscheduleDrawable(it)
                }
            }
            field = value
            syncMotion()
            photoPaint.shader = value?.preview?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
            invalidate()
        }

    var barStyle: EdgeBarStyle = EdgeBarStyle.CAPSULE
        set(value) {
            if (field == value) return
            field = value
            syncMotion()
            wakeHandle()
        }

    var imageSize = 32
        set(value) {
            field = value.coerceIn(24, 64)
            invalidate()
        }
    private var hideIdle = false
    private var fadeIdle = false
    private var touching = false
    private var retreat = 0f
    private var expansion = 0f
    private var islandAnimator: ValueAnimator? = null
    private val idleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 240
        addUpdateListener {
            retreat = it.animatedValue as Float
            alpha = if (fadeIdle) 1f - retreat * 0.62f else 1f
            invalidate()
        }
    }
    private val rest = Runnable {
        if (!touching && signal == Signal.IDLE && isAttachedToWindow) idleAnimator.start()
    }

    fun idleOptions(hide: Boolean, fade: Boolean) {
        if (hideIdle == hide && fadeIdle == fade) return
        hideIdle = hide
        fadeIdle = fade
        wakeHandle()
    }

    private fun wakeHandle() {
        removeCallbacks(rest)
        idleAnimator.cancel()
        retreat = 0f
        alpha = 1f
        invalidate()
        if (isAttachedToWindow && !touching && signal == Signal.IDLE && (hideIdle || fadeIdle)) {
            postDelayed(rest, 3500L)
        }
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> { touching = true; wakeHandle() }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> { touching = false; wakeHandle() }
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncMotion()
        wakeHandle()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(rest)
        idleAnimator.cancel()
        islandAnimator?.cancel()
        super.onDetachedFromWindow()
        photo?.animation?.let {
            if (it.callback === this) {
                (it as Animatable).stop()
                it.callback = null
                unscheduleDrawable(it)
            }
        }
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
            wakeHandle()
            val target = if (value == Signal.WORKING) 1f else 0f
            islandAnimator?.cancel()
            if (barStyle == EdgeBarStyle.ISLAND && isAttachedToWindow) {
                islandAnimator = ValueAnimator.ofFloat(expansion, target).apply {
                    duration = 260
                    addUpdateListener { expansion = it.animatedValue as Float; invalidate() }
                    start()
                }
            } else expansion = target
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
        val thickness = barStyle.thickness(imageSize)
        val thin = dp(if (needsMarkWidth) maxOf(13f, thickness) else thickness)
        val long = when {
            barStyle.usesPhoto -> thin
            barStyle == EdgeBarStyle.ISLAND -> dp(30f + expansion * 42f)
            else -> dp(barStyle.length)
        }
        if (hideIdle && retreat > 0f) {
            val shift = retreat * thin / 2f
            if (horizontal) canvas.translate(0f, -shift) else canvas.translate(if (onRight) shift else -shift, 0f)
        }
        val barW = (if (horizontal) long else thin).coerceAtMost(w)
        val barH = (if (horizontal) thin else long).coerceAtMost(h)
        var radius = dp(if (barStyle.usesPhoto) barStyle.corner * imageSize / 32f else barStyle.corner).coerceAtMost(minOf(barW, barH) / 2f)
        val left = when {
            horizontal -> (w - barW) / 2f
            onRight -> w - barW
            else -> 0f
        }
        val top = if (horizontal) 0f else (h - barH) / 2f
        pill.set(left, top, left + barW, top + barH)

        val asset = photo
        if (asset != null && barStyle.usesPhoto) {
            val image = asset.preview
            val sticker = barStyle == EdgeBarStyle.STICKER
            val scale = if (sticker) minOf(barW / image.width, barH / image.height)
                else maxOf(barW / image.width, barH / image.height)
            val dx = pill.centerX() - image.width * scale / 2f
            val dy = pill.centerY() - image.height * scale / 2f
            val motion = asset.animation.takeIf { playMotion }
            if (motion != null || sticker) {
                val save = canvas.save()
                if (!sticker) {
                    mask.rewind()
                    mask.addRoundRect(pill, radius, radius, Path.Direction.CW)
                    canvas.clipPath(mask)
                }
                canvas.translate(dx, dy)
                canvas.scale(scale, scale)
                if (motion != null) motion.draw(canvas) else canvas.drawBitmap(image, 0f, 0f, null)
                canvas.restoreToCount(save)
            } else {
                photoMatrix.setScale(scale, scale)
                photoMatrix.postTranslate(dx, dy)
                photoPaint.shader?.setLocalMatrix(photoMatrix)
                canvas.drawRoundRect(pill, radius, radius, photoPaint)
            }
            if (!sticker) {
                outlinePaint.strokeWidth = maxOf(1f, dp(0.8f))
                val inset = outlinePaint.strokeWidth / 2f
                pill.inset(inset, inset)
                outlinePaint.color = ColorUtils.setAlphaComponent(barColor.colors(darkMode).face, 190)
                canvas.drawRoundRect(pill, radius - inset, radius - inset, outlinePaint)
            }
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
        val face = colors.face
        prepareFinish(colors, glass)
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
                drawBody(canvas, along)
            }
            return
        }
        drawBody(canvas, radius)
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

    // Light comes from the exposed edge. Keep the shader independent of the
    // long axis so island expansion doesn't recreate it every animation frame.
    private fun prepareFinish(colors: EdgeBarColors, glass: Boolean) {
        val x0 = if (horizontal) 0f else if (onRight) pill.left else pill.right
        val x1 = if (horizontal) 0f else if (onRight) pill.right else pill.left
        val y0 = if (horizontal) pill.bottom else 0f
        val y1 = if (horizontal) pill.top else 0f
        val key = gradientKey
        if (key != null && key.x0 == x0 && key.y0 == y0 && key.x1 == x1 && key.y1 == y1 &&
            key.colors == colors && key.glass == glass
        ) return

        val face = colors.face
        val soft = ColorUtils.blendARGB(face, colors.lip, 0.42f)
        val shade = ColorUtils.blendARGB(face, Color.BLACK, 0.055f)
        val stops = if (glass) {
            intArrayOf(
                ColorUtils.setAlphaComponent(ColorUtils.blendARGB(soft, Color.WHITE, 0.48f), 214),
                ColorUtils.setAlphaComponent(soft, 156),
                ColorUtils.setAlphaComponent(face, 112),
                ColorUtils.setAlphaComponent(shade, 158),
                ColorUtils.setAlphaComponent(colors.lip, 185),
            )
        } else {
            intArrayOf(soft, ColorUtils.blendARGB(soft, face, 0.65f), face, face, shade)
        }
        fillPaint.shader = LinearGradient(
            x0, y0, x1, y1, stops, floatArrayOf(0f, 0.16f, 0.56f, 0.88f, 1f), Shader.TileMode.CLAMP,
        )
        val light = EdgeBarLook.isLightFill(face)
        val highlight = if (glass) 0xCCFFFFFF.toInt() else if (light) 0x70FFFFFF else 0x42FFFFFF
        edgePaint.shader = LinearGradient(
            x0, y0, x1, y1, highlight, ColorUtils.setAlphaComponent(colors.rim, if (glass) 150 else 96),
            Shader.TileMode.CLAMP,
        )
        gradientKey = GradientKey(x0, y0, x1, y1, colors, glass)
    }

    private fun drawBody(canvas: Canvas, radius: Float) {
        canvas.drawRoundRect(pill, radius, radius, fillPaint)
        val inset = edgePaint.strokeWidth / 2f
        if (pill.width() > inset * 2 && pill.height() > inset * 2) {
            pill.inset(inset, inset)
            canvas.drawRoundRect(pill, (radius - inset).coerceAtLeast(0f), (radius - inset).coerceAtLeast(0f), edgePaint)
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
