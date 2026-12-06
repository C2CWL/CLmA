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
