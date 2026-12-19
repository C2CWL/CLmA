package com.clma.app.ui.theme

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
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
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.annotation.StyleRes
import androidx.core.splashscreen.SplashScreen
import androidx.core.view.doOnPreDraw
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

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
    activity: Activity,
    @StyleRes themeId: Int,
    motion: StartupMotion,
    pace: StartupPace,
    customMs: Int,
    startup: StartupSplashGate,
) {
    val duration = pace.durationMs(motion, customMs, ValueAnimator.areAnimatorsEnabled())
    if (duration == 0L) {
        // No custom animator to cover the destination; keep Android's original bounded hold.
        setKeepOnScreenCondition { startup.keepOnScreen(SystemClock.uptimeMillis()) }
        if (!pace.usePlatformExit(motion)) setOnExitAnimationListener { it.remove() }
        return
    }

    // Install above Compose before its first draw. Some starting windows have no
    // icon view or never transfer a splash to the activity at all.
    val art = SplashArtwork(activity, themeId)
    val splash = FrameLayout(activity).apply { setBackgroundColor(art.background) }
    val icon = ImageView(activity).apply {
        setImageDrawable(art.glyph)
        background = InsetDrawable(GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(art.circle)
        }, 1f / 6f)
        // Only the circle is inset. The vector already includes its safe margins.
        setPadding(0, 0, 0, 0)
    }
    val size = (240 * activity.resources.displayMetrics.density).toInt()
    splash.addView(icon, FrameLayout.LayoutParams(size, size, Gravity.CENTER))
    activity.addContentView(splash, ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
    ))

    var started = false
    fun start() {
        if (started || !splash.isAttachedToWindow) return
        started = true
        animateStartupExit(splash, icon, motion.exitVisual(), duration, startup)
    }
    splash.doOnPreDraw {
        // Allow the platform handoff first, but never depend on that callback.
        if (!started) splash.postDelayed({ start() }, 100L)
    }
    setOnExitAnimationListener { provider ->
        val side = runCatching { provider.iconView.width }.getOrDefault(0)
        provider.remove()
        if (!started && side > 0 && side != size) {
            icon.layoutParams = FrameLayout.LayoutParams(side, side, Gravity.CENTER)
        }
        splash.doOnPreDraw { start() }
        splash.invalidate()
    }
}

private fun animateStartupExit(
    splash: FrameLayout,
    icon: View,
    motion: StartupMotion,
    durationMs: Long,
    startup: StartupSplashGate,
) {
    val backdrop = splash.background as ColorDrawable
    val density = splash.resources.displayMetrics.density
    val decoration = StartupTrace(
        motion = motion,
        centerX = splash.width / 2f,
        centerY = splash.height / 2f,
        radius = icon.width * .38f,
        density = density,
        dark = Color.luminance(backdrop.color) < .42f,
    )
    decoration.setBounds(0, 0, splash.width, splash.height)
    splash.overlay.add(decoration)
    var startedAt = -1L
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
        // First actual frame, even if main-thread startup work delayed the animator.
        if (startedAt < 0) startedAt = now
        val elapsed = now - startedAt
        if (readyAt == null && !startup.keepOnScreen(now)) readyAt = elapsed
        val frame = startupExitFrame(elapsed, readyAt, separateBackdrop = true, durationMs = durationMs)
        backdrop.alpha = (255 * frame.backdropAlpha * frame.foregroundAlpha).toInt()
        icon.alpha = frame.foregroundAlpha
        val movement = frame.movement
        val pose = motion.iconPose(movement)
        icon.translationY = -pose.liftDp * density
        icon.rotation = pose.rotationDeg
        icon.scaleX = pose.scale
        icon.scaleY = pose.scale
        decoration.progress = movement
        decoration.visibility = frame.traceAlpha
        decoration.invalidateSelf()
        if (frame.finished) tick.cancel()
    }
    animator.addListener(object : AnimatorListenerAdapter() {
        override fun onAnimationEnd(animation: Animator) {
            splash.removeOnAttachStateChangeListener(detach)
            splash.overlay.remove(decoration)
            if (splash.isAttachedToWindow) (splash.parent as? ViewGroup)?.removeView(splash)
        }
    })
    animator.start()
}

/** Shared by the app exit and settings preview. */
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
    private val clip = Path()

    override fun draw(canvas: Canvas) {
        val phase = progress.coerceIn(0f, 1f)
        val size = radius * (1f + .22f * phase)
        // Movement settles near .8, so the newer styles stretch it to a full 0..1 run.
        val run = (phase / .8f).coerceIn(0f, 1f)
        val out = 1f - (1f - run) * (1f - run)
        paint.style = Paint.Style.STROKE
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
            StartupMotion.BLOOM -> {
                // A soft warm glow: stacked translucent discs, brightest in the middle.
                paint.style = Paint.Style.FILL
                paint.color = if (dark) Color.rgb(255, 214, 170) else Color.rgb(226, 150, 110)
                val base = (15f * visibility * (1f - .45f * run)).toInt()
                for (i in 0 until 6) {
                    paint.alpha = base
                    canvas.drawCircle(centerX, centerY, radius * (.55f + .24f * i) * (1f + .6f * out), paint)
                }
            }
            StartupMotion.RIPPLE -> {
                // Three thin rings spreading outward one after another, like touching glass.
                paint.color = if (dark) Color.rgb(170, 205, 235) else Color.rgb(70, 120, 170)
                for (i in 0 until 3) {
                    val local = (run * 1.3f - i * .24f).coerceIn(0f, 1f)
                    if (local <= 0f) continue
                    val ease = 1f - (1f - local) * (1f - local)
                    paint.strokeWidth = density * 1.3f * (1f - .5f * local)
                    paint.alpha = (140f * (1f - local) * visibility).toInt()
                    canvas.drawCircle(centerX, centerY, radius * (.78f + 1.0f * ease), paint)
                }
            }
            StartupMotion.SHEEN -> {
                // A diagonal band of light glides across the logo disc.
                paint.style = Paint.Style.FILL
                paint.color = if (dark) Color.WHITE else Color.rgb(200, 125, 99)
                val disc = radius * .9f
                clip.rewind()
                clip.addCircle(centerX, centerY, disc, Path.Direction.CW)
                canvas.save()
                canvas.clipPath(clip)
                val glow = sin(PI.toFloat() * run)
                val bandX = centerX + disc * (-1.5f + 3.0f * out)
                val slant = disc * .55f
                for (i in 0 until 4) {
                    val half = disc * (.34f - .07f * i)
                    paint.alpha = (34f * glow * visibility).toInt()
                    facet.rewind()
                    facet.moveTo(bandX - half + slant, centerY - disc)
                    facet.lineTo(bandX + half + slant, centerY - disc)
                    facet.lineTo(bandX + half - slant, centerY + disc)
                    facet.lineTo(bandX - half - slant, centerY + disc)
                    facet.close()
                    canvas.drawPath(facet, paint)
                }
                canvas.restore()
            }
            StartupMotion.STARDUST -> {
                // A few dozen specks drift off the logo and fade, like fine dust in light.
                paint.style = Paint.Style.FILL
                paint.color = if (dark) Color.rgb(236, 210, 160) else Color.rgb(200, 125, 99)
                for (i in 0 until 16) {
                    val seed = ((i * 53) % 11) / 10f
                    val angle = i * 2.3999631f
                    val reach = radius * (.95f + (.9f + .9f * seed) * out)
                    val fade = (1f - .75f * run) * (.55f + .45f * seed)
                    paint.alpha = (190f * fade * visibility).toInt()
                    canvas.drawCircle(
                        centerX + cos(angle) * reach,
                        centerY + sin(angle) * reach,
                        density * (1.0f + 1.3f * seed) * (1f - .5f * run),
                        paint,
                    )
                }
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
