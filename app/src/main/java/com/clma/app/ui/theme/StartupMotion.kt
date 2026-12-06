package com.clma.app.ui.theme

internal enum class StartupMotion(val id: String, val durationMs: Long) {
    SYSTEM("system", 0L),
    SILK("silk", 220L),
    ORBIT("orbit", 270L),
    OBSIDIAN("obsidian", 285L),
    OFF("off", 0L);

    companion object {
        fun fromId(id: String?): StartupMotion = entries.firstOrNull { it.id == id } ?: SYSTEM
    }

    fun animate(animationsEnabled: Boolean): Boolean = animationsEnabled && durationMs > 0L
}

internal const val STARTUP_CUSTOM_MIN_MS = 100
internal const val STARTUP_CUSTOM_MAX_MS = 1_200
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
        val standard = style.durationMs.takeIf { it > 0L } ?: 240L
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

internal data class StartupExitFrame(
    val movement: Float,
    val backdropAlpha: Float,
    val foregroundAlpha: Float,
)

internal fun startupExitFrame(progress: Float, separateBackdrop: Boolean): StartupExitFrame {
    val p = progress.coerceIn(0f, 1f)
    fun fade(from: Float, to: Float): Float {
        val t = ((p - from) / (to - from)).coerceIn(0f, 1f)
        return 1f - t * t * (3f - 2f * t)
    }
    return StartupExitFrame(
        movement = p * (2f - p),
        backdropAlpha = fade(0f, .54f),
        foregroundAlpha = if (separateBackdrop) fade(.48f, 1f) else fade(.12f, 1f),
    )
}
