package com.clma.common.android

internal class TemporaryLogContent(
    private val clockMs: () -> Long,
) {
    var expiresAtMs: Long? = null
        private set

    fun setEnabled(enabled: Boolean) {
        expiresAtMs = if (enabled) clockMs() + DURATION_MS else null
    }

    fun remainingMs(): Long = (expiresAtMs?.minus(clockMs()) ?: 0L).coerceAtLeast(0)

    fun isEnabled(): Boolean = remainingMs() > 0

    private companion object {
        const val DURATION_MS = 30 * 60 * 1000L
    }
}
