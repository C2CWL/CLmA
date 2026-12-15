package com.clma.app.ui.theme

import kotlin.math.exp

internal enum class StartupMotion(val id: String, val durationMs: Long) {
    SYSTEM("system", 0L),
    SILK("silk", 440L),
    ORBIT("orbit", 490L),
    OBSIDIAN("obsidian", 520L),
    BLOOM("bloom", 500L),
    RIPPLE("ripple", 520L),
    SHEEN("sheen", 480L),
    STARDUST("stardust", 520L),
    OFF("off", 0L);

    companion object {
        fun fromId(id: String?): StartupMotion = entries.firstOrNull { it.id == id } ?: SYSTEM
    }

    fun animate(animationsEnabled: Boolean): Boolean = animationsEnabled && durationMs > 0L
}

internal const val STARTUP_CUSTOM_MIN_MS = 100
internal const val STARTUP_CUSTOM_MAX_MS = 3_000
internal const val STARTUP_CUSTOM_DEFAULT_MS = 300

internal enum class StartupPace(val id: String) {
    FAST("fast"), STANDARD("standard"), SLOW("slow"), CUSTOM("custom"), OFF("off");

    companion object {
        fun fromId(id: String?): StartupPace = entries.firstOrNull { it.id == id } ?: STANDARD
    }

    fun usePlatformExit(style: StartupMotion): Boolean =
        style == StartupMotion.SYSTEM && this == STANDARD

    fun durationMs(style: StartupMotion, customMs: Int, animationsEnabled: Boolean): Long {
        if (!animationsEnabled || style == StartupMotion.OFF || this == OFF || usePlatformExit(style)) return 0L
        val standard = style.durationMs.takeIf { it > 0L } ?: 440L
        return when (this) {
            FAST -> standard * 65L / 100L
            STANDARD -> standard
            SLOW -> standard * 165L / 100L
            CUSTOM -> customMs.coerceIn(STARTUP_CUSTOM_MIN_MS, STARTUP_CUSTOM_MAX_MS).toLong()
            OFF -> 0L
        }
    }
}

/** Standard system exit stays native; explicitly adjusting its pace gets a visible logo motion. */
internal fun StartupMotion.exitVisual(): StartupMotion =
    if (this == StartupMotion.SYSTEM) StartupMotion.SILK else this

/** How the splash logo itself moves at a given point of the exit. liftDp is in real-splash dp. */
internal data class StartupIconPose(val scale: Float, val liftDp: Float, val rotationDeg: Float)

internal fun StartupMotion.iconPose(movement: Float): StartupIconPose = when (this) {
    StartupMotion.SILK -> StartupIconPose(1f - .105f * movement, 16f * movement, 0f)
    StartupMotion.ORBIT -> StartupIconPose(1f + .040f * movement, 5f * movement, 7f * movement)
    StartupMotion.OBSIDIAN -> StartupIconPose(1f - .065f * movement, 5f * movement, 0f)
    StartupMotion.BLOOM -> StartupIconPose(1f + .100f * movement, 2f * movement, 0f)
    StartupMotion.RIPPLE -> StartupIconPose(1f - .040f * movement, 3f * movement, 0f)
    StartupMotion.SHEEN -> StartupIconPose(1f - .030f * movement, 4f * movement, 0f)
    StartupMotion.STARDUST -> StartupIconPose(1f + .050f * movement, 4f * movement, 0f)
    else -> StartupIconPose(1f, 5f * movement, 0f)
}

internal data class StartupExitFrame(
    val movement: Float,
    val backdropAlpha: Float,
    val foregroundAlpha: Float,
    val traceAlpha: Float,
    val finished: Boolean,
)

/**
 * The custom exit already moves while the destination is preparing. Keep the opaque backdrop
 * until that destination signals readiness (or its existing deadline); if it needs longer than a
 * short preset, extend only the finish, not the initial hold. Time values share the same origin.
 */
internal fun startupExitFrame(
    elapsedMs: Long,
    readyAtMs: Long?,
    separateBackdrop: Boolean,
    durationMs: Long,
): StartupExitFrame {
    val elapsed = elapsedMs.coerceAtLeast(0L)
    val duration = durationMs.coerceAtLeast(1L)
    fun fade(start: Long, end: Long): Float {
        val t = ((elapsed - start).toFloat() / (end - start).coerceAtLeast(1L)).coerceIn(0f, 1f)
        return 1f - t * t * (3f - 2f * t)
    }

    val backdropFadeMs = (duration * 38L / 100L).coerceIn(50L, 220L)
    val tailMs = (duration * 30L / 100L).coerceIn(40L, 180L)
    val foregroundDelayPercent = if (separateBackdrop) 58L else 28L
    val foregroundStart = maxOf(readyAtMs ?: elapsed, duration * foregroundDelayPercent / 100L)
    val end = maxOf(duration, foregroundStart + tailMs)
    val foregroundAlpha = if (readyAtMs == null) 1f else fade(foregroundStart, end)
    val time = elapsed.toFloat() / duration
    return StartupExitFrame(
        // The quick pickup is followed by a slower, still-moving glide over the whole exit.
        movement = 0.6f * (1f - exp(-2.5f * time)) + 0.4f * (time / (time + 0.8f)),
        backdropAlpha = if (readyAtMs == null || !separateBackdrop) 1f else fade(readyAtMs, readyAtMs + backdropFadeMs),
        foregroundAlpha = foregroundAlpha,
        traceAlpha = (1f - fade(0L, (duration / 5L).coerceIn(25L, 120L))) * foregroundAlpha,
        finished = readyAtMs != null && elapsed >= end,
    )
}
