package com.clma.app.ui.theme

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.splashscreen.SplashScreen
import androidx.core.splashscreen.SplashScreenViewProvider

// Separate from theme synchronization: we need the choice before DataStore/Compose are ready.
private const val PREFS = "splash_motion"
private const val KEY = "exit_motion"
private const val PACE_KEY = "exit_pace"
private const val CUSTOM_MS_KEY = "exit_custom_duration_ms"

internal fun Context.readStartupMotion(): StartupMotion =
    StartupMotion.fromId(getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

internal fun Context.saveStartupMotion(motion: StartupMotion) {
    getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, motion.id).apply()
}

internal fun Context.readStartupPace(): StartupPace =
    StartupPace.fromId(getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PACE_KEY, null))

internal fun Context.saveStartupPace(pace: StartupPace) {
    getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(PACE_KEY, pace.id).apply()
}

internal fun Context.readStartupCustomMs(): Int =
    getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(CUSTOM_MS_KEY, STARTUP_CUSTOM_DEFAULT_MS)
        .coerceIn(STARTUP_CUSTOM_MIN_MS, STARTUP_CUSTOM_MAX_MS)

internal fun Context.saveStartupCustomMs(ms: Int) {
    getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        .putInt(CUSTOM_MS_KEY, ms.coerceIn(STARTUP_CUSTOM_MIN_MS, STARTUP_CUSTOM_MAX_MS)).apply()
}

internal fun SplashScreen.installStartupMotion(motion: StartupMotion, pace: StartupPace, customMs: Int) {
    // Preserve the platform's own exit when both settings are left at default.
    if (pace.usePlatformExit(motion)) return
    setOnExitAnimationListener { provider ->
        val duration = pace.durationMs(motion, customMs, ValueAnimator.areAnimatorsEnabled())
        if (duration > 0L) {
            val visual = motion.exitVisual()
            val icon = provider.iconView
            if (icon.width > 0 && icon.height > 0) {
                animateStartupExit(provider, visual, duration)
            } else {
                // Some system builds dispatch the callback before the icon is laid out.
                // Retry once; the background fade still works if there is no icon at all.
                provider.view.postOnAnimation { animateStartupExit(provider, visual, duration) }
            }
        } else {
            provider.remove()
        }
    }
}

private fun animateStartupExit(provider: SplashScreenViewProvider, motion: StartupMotion, durationMs: Long) {
    val splash = provider.view
    val icon = provider.iconView
    if (!splash.isAttachedToWindow) {
        provider.remove()
        return
    }
    val originalY = icon.translationY
    val originalRotation = icon.rotation
    val backdrop = (splash.background as? ColorDrawable)?.mutate()
    val originalBackgroundAlpha = backdrop?.alpha ?: 255
    val originalScaleX = icon.scaleX
    val originalScaleY = icon.scaleY
    val density = splash.resources.displayMetrics.density
    val decoration = if (icon.width <= 0 || icon.height <= 0 ||
        (motion != StartupMotion.ORBIT && motion != StartupMotion.OBSIDIAN)
    ) null else {
        val splashPosition = IntArray(2).also { splash.getLocationInWindow(it) }
        val iconPosition = IntArray(2).also { icon.getLocationInWindow(it) }
        StartupTrace(
            motion = motion,
            centerX = (iconPosition[0] - splashPosition[0]) + icon.width / 2f,
            centerY = (iconPosition[1] - splashPosition[1]) + icon.height / 2f,
            radius = minOf(icon.width, icon.height) * .38f,
            density = density,
        ).also {
            it.setBounds(0, 0, splash.width, splash.height)
            splash.overlay.add(it)
        }
    }
    val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = durationMs
        interpolator = LinearInterpolator()
    }
    val detach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) = Unit
        override fun onViewDetachedFromWindow(view: View) { animator.cancel() }
    }
    splash.addOnAttachStateChangeListener(detach)
    animator.addUpdateListener {
        val progress = it.animatedValue as Float
        val frame = startupExitFrame(progress, separateBackdrop = backdrop != null, durationMs = durationMs)
        // Let the actual page appear before the logo and brand lettering finish moving.
        backdrop?.alpha = (originalBackgroundAlpha * frame.backdropAlpha).toInt()
        splash.alpha = frame.foregroundAlpha
        val movement = frame.movement
        val scale = when (motion) {
            StartupMotion.SILK -> 1f - .12f * movement
            StartupMotion.ORBIT -> 1f + .065f * movement
            StartupMotion.OBSIDIAN -> 1f - .09f * movement
            else -> 1f
        }
        if (motion == StartupMotion.SILK) icon.translationY = originalY - 22f * density * movement
        if (motion == StartupMotion.ORBIT) icon.rotation = originalRotation + 9f * movement
        icon.scaleX = originalScaleX * scale
        icon.scaleY = originalScaleY * scale
        decoration?.let { trace ->
            trace.progress = progress
            trace.visibility = frame.traceAlpha
            trace.invalidateSelf()
        }
    }
    animator.addListener(object : AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: Animator) {
            splash.removeOnAttachStateChangeListener(detach)
            decoration?.let { splash.overlay.remove(it) }
            provider.remove()
        }
    })
    animator.start()
}

/** A single small, allocation-free motif on the existing Android splash, never a second screen. */
private class StartupTrace(
    private val motion: StartupMotion,
    private val centerX: Float,
    private val centerY: Float,
    private val radius: Float,
    private val density: Float,
) : Drawable() {
    var progress: Float = 0f
    var visibility: Float = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val oval = RectF()
    private val diamond = Path()

    override fun draw(canvas: Canvas) {
        val phase = progress.coerceIn(0f, 1f)
        val size = radius * (1f + .3f * phase)
        if (motion == StartupMotion.ORBIT) {
            oval.set(centerX - size, centerY - size, centerX + size, centerY + size)
            paint.color = Color.rgb(101, 173, 219)
            paint.strokeWidth = density * 1.3f
            paint.alpha = (46 * visibility).toInt()
            canvas.drawOval(oval, paint)
            paint.color = Color.rgb(94, 190, 183)
            paint.strokeWidth = density * 1.85f
            paint.alpha = (184 * visibility).toInt()
            canvas.drawArc(oval, -125f + phase * 135f, 84f + phase * 74f, false, paint)
        } else {
            paint.color = Color.rgb(188, 149, 88)
            paint.strokeWidth = density * 1.4f
            paint.alpha = (150 * visibility).toInt()
            drawDiamond(canvas, size * 1.24f, size * 1.09f)
            paint.strokeWidth = density * .8f
            paint.alpha = (64 * visibility).toInt()
            drawDiamond(canvas, size * 1.40f, size * 1.23f)
        }
    }

    private fun drawDiamond(canvas: Canvas, x: Float, y: Float) {
        diamond.rewind()
        diamond.moveTo(centerX, centerY - y)
        diamond.lineTo(centerX + x, centerY)
        diamond.lineTo(centerX, centerY + y)
        diamond.lineTo(centerX - x, centerY)
        diamond.close()
        canvas.drawPath(diamond, paint)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
