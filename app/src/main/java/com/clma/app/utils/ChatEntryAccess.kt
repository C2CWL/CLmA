package com.clma.app.utils

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

internal enum class ChatEntryAccess { Checking, Allowed, Unavailable, Retryable }

/** Don't reveal a chat until its library can be verified. Timeouts and storage errors can retry. */
internal suspend fun checkChatEntryAccess(
    timeoutMs: Long = 5_000L,
    onError: (Exception) -> Unit = {},
    canOpen: suspend () -> Boolean,
): ChatEntryAccess = try {
    withTimeoutOrNull(timeoutMs) {
        if (canOpen()) ChatEntryAccess.Allowed else ChatEntryAccess.Unavailable
    } ?: ChatEntryAccess.Retryable
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    onError(e)
    ChatEntryAccess.Retryable
}
