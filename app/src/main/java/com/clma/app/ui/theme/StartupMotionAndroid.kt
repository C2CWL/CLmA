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
import android.os.SystemClock
import android.view.View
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

internal fun SplashScreen.installStartupMotion(
    motion: StartupMotion,
    pace: StartupPace,
    customMs: Int,
    startup: StartupSplashGate,
) {
    val duration = pace.durationMs(motion, customMs, ValueAnimator.areAnimatorsEnabled())
    if (duration == 0L) {
        // No custom animator to cover the destination; keep Android's original bounded hold.
        setKeepOnScreenCondition { startup.keepOnScreen(SystemClock.uptimeMillis()) }
    }
    if (pace.usePlatformExit(motion)) return
    setOnExitAnimationListener { provider ->
        if (duration == 0L) {
            provider.remove()
            return@setOnExitAnimationListener
        }
        // Begin on the first app draw, not after its wallpaper/settings are ready. The exit
        // draws over that work and keeps its backdrop opaque during the same bounded startup gate.
        val visual = motion.exitVisual()
        val icon = provider.iconView
        if (icon.width > 0 && icon.height > 0) {
            animateStartupExit(provider, visual, duration, startup)
        } else {
            provider.view.postOnAnimation { animateStartupExit(provider, visual, duration, startup) }
        }
    }
}

private fun animateStartupExit(
    provider: SplashScreenViewProvider,
    motion: StartupMotion,
    durationMs: Long,
    startup: StartupSplashGate,
) {
    val splash = provider.view
    val icon = provider.iconView
    if (!splash.isAttachedToWindow) {
        provider.remove()
        return
    }
    val originalY = icon.translationY
    val originalRotation = icon.rotation
    val backdrop = (splash.background as? ColorDrawable)?.mutate() as? ColorDrawable
    val originalBackgroundAlpha = backdrop?.alpha ?: 255
    val originalScaleX = icon.scaleX
    val originalScaleY = icon.scaleY
    val density = splash.resources.displayMetrics.density
    val decoration = if (icon.width <= 0 || icon.height <= 0) null else {
        val splashPosition = IntArray(2).also { splash.getLocationInWindow(it) }
        val iconPosition = IntArray(2).also { icon.getLocationInWindow(it) }
        StartupTrace(
            motion = motion,
            centerX = (iconPosition[0] - splashPosition[0]) + icon.width / 2f,
            centerY = (iconPosition[1] - splashPosition[1]) + icon.height / 2f,
            radius = minOf(icon.width, icon.height) * .38f,
            density = density,
            dark = Color.luminance(backdrop?.color ?: Color.BLACK) < .42f,
        ).also {
            it.setBounds(0, 0, splash.width, splash.height)
            splash.overlay.add(it)
        }
    }
    val startedAt = SystemClock.uptimeMillis()
    var readyAt: Long? = null
    // ValueAnimator supplies frame callbacks; wall time is shared with the readiness gate.
    // A non-zero Android duration scale must not make the view detach before that gate opens.
    val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        repeatCount = ValueAnimator.INFINITE
    }
    val detach = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) = Unit
        override fun onViewDetachedFromWindow(view: View) { animator.cancel() }
    }
    splash.addOnAttachStateChangeListener(detach)
    animator.addUpdateListener { tick ->
        val now = SystemClock.uptimeMillis()
        val elapsed = now - startedAt
        if (readyAt == null && !startup.keepOnScreen(now)) readyAt = elapsed
        val frame = startupExitFrame(elapsed, readyAt, separateBackdrop = backdrop != null, durationMs = durationMs)
        backdrop?.alpha = (originalBackgroundAlpha * frame.backdropAlpha).toInt()
        splash.alpha = frame.foregroundAlpha
        val movement = frame.movement
        val scale = when (motion) {
            StartupMotion.SILK -> 1f - .105f * movement
            StartupMotion.ORBIT -> 1f + .040f * movement
            StartupMotion.OBSIDIAN -> 1f - .065f * movement
            else -> 1f
        }
        icon.translationY = originalY - (if (motion == StartupMotion.SILK) 16f else 5f) * density * movement
        if (motion == StartupMotion.ORBIT) icon.rotation = originalRotation + 7f * movement
        icon.scaleX = originalScaleX * scale
        icon.scaleY = originalScaleY * scale
        decoration?.let { trace ->
            trace.progress = movement
            trace.visibility = frame.traceAlpha
            trace.invalidateSelf()
        }
        if (frame.finished) tick.cancel()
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
internal class StartupTrace(
    private val motion: StartupMotion,
    private val centerX: Float,
    private val centerY: Float,
    private val radius: Float,
    private val density: Float,
    private val dark: Boolean,
) : Drawable() {
    var progress: Float = 0f
    var visibility: Float = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val oval = RectF()
    private val facet = Path()

    override fun draw(canvas: Canvas) {
        val phase = progress.coerceIn(0f, 1f)
        val size = radius * (1f + .22f * phase)
        when (motion) {
            StartupMotion.SILK -> {
                paint.color = if (dark) Color.rgb(201, 208, 219) else Color.rgb(82, 93, 110)
                paint.strokeWidth = density * 1.05f
                paint.alpha = (112 * visibility).toInt()
                // A fine silk stroke follows the mark up rather than surrounding it.
                val y = centerY + radius * (1.05f - .14f * phase)
                oval.set(centerX - size, y - radius * .40f, centerX + size, y)
                canvas.drawArc(oval, 42f + phase * 28f, 62f - phase * 16f, false, paint)
            }
            StartupMotion.ORBIT -> {
                oval.set(centerX - size, centerY - size * .83f, centerX + size, centerY + size * .83f)
                paint.color = if (dark) Color.rgb(140, 199, 216) else Color.rgb(42, 116, 142)
                paint.strokeWidth = density * 1.4f
                paint.alpha = (154 * visibility).toInt()
                canvas.drawArc(oval, -155f + phase * 120f, 64f + phase * 52f, false, paint)
                paint.strokeWidth = density * .8f
                paint.alpha = (58 * visibility).toInt()
                canvas.drawArc(oval, 38f + phase * 120f, 32f + phase * 31f, false, paint)
            }
            StartupMotion.OBSIDIAN -> {
                paint.color = if (dark) Color.rgb(225, 196, 146) else Color.rgb(129, 92, 48)
                // Two lightly illuminated facets, not a full diamond box.
                paint.strokeWidth = density * 1.2f
                paint.alpha = (142 * visibility).toInt()
                drawFacet(canvas, size * 1.12f, -1f)
                paint.strokeWidth = density * .85f
                paint.alpha = (77 * visibility).toInt()
                drawFacet(canvas, size * 1.12f, 1f)
            }
            else -> Unit
        }
    }

    private fun drawFacet(canvas: Canvas, r: Float, direction: Float) {
        facet.rewind()
        facet.moveTo(centerX + direction * r * .32f, centerY - direction * r * .95f)
        facet.lineTo(centerX + direction * r, centerY - direction * r * .42f)
        facet.lineTo(centerX + direction * r, centerY + direction * r * .24f)
        canvas.drawPath(facet, paint)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
