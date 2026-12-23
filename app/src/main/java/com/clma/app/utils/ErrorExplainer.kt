package com.clma.app.utils

import androidx.annotation.StringRes
import kotlinx.serialization.SerializationException
import com.clma.app.R
import com.clma.ai.util.isMediaTooLarge
import com.clma.ai.util.isRequestTooLarge
import android.content.Context
import java.io.FileNotFoundException
import java.io.IOException
import java.net.SocketException
import java.nio.file.FileSystemException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeoutException
import javax.net.ssl.SSLException

/**
 * Turns a raw [Throwable] into something a non-technical user can act on.
 *
 * The point is that the chat surface should never show `java.net.UnknownHostException:
 * Unable to resolve host "..."` as the primary message. Users get a plain-language title,
 * one sentence of likely cause, and at most one button that goes somewhere useful. The raw
 * text is still available under "details" so nothing is lost for troubleshooting.
 *
 * Matching is heuristic: exception types first, then keyword hints in the message. Providers
 * word their errors differently, so every explanation is a best guess — callers should show
 * [UserFacingError] together with the "for reference only" disclaimer string.
 */
data class UserFacingError(
    @StringRes val title: Int,
    @StringRes val reason: Int,
    val action: ErrorAction? = null,
    /** Raw exception text, shown under "details" and used by the copy button. */
    val detail: String,
)

/** Primary button on the error card. Only deterministic destinations — never a no-op tap. */
sealed interface ErrorAction {
    data object OpenModelSettings : ErrorAction
    data object OpenLogs : ErrorAction
    data object SwitchModel : ErrorAction
}

private fun Throwable.causeChain(): Sequence<Throwable> = generateSequence(this) { it.cause }.take(16)

private val RATE_LIMIT_HINTS = listOf(
    "429", "rate limit", "too many requests", "rate_limit_exceeded", "频率", "限流",
)
private val QUOTA_HINTS = listOf(
    "insufficient_quota", "quota", "billing", "payment", "credit", "余额", "欠费", "额度",
)
private val AUTH_HINTS = listOf(
    "401", "invalid api key", "incorrect api key", "unauthorized", "authentication",
    "api key", "apikey", "鉴权", "未授权", "密钥",
)
private val FORBIDDEN_HINTS = listOf(
    "403", "forbidden", "permission denied", "no permission", "access denied",
)
private val MODEL_HINTS = listOf(
    "404", "model not found", "does not exist", "no such model", "invalid model", "unknown model",
)
private val CONTEXT_HINTS = listOf(
    "context length", "context_length", "maximum context", "too many tokens",
    "token limit", "prompt is too long", "max_tokens", "上下文",
)
private val SERVER_HINTS = listOf(
    "500", "502", "503", "504", "internal server error", "bad gateway",
    "service unavailable", "gateway timeout", "overloaded",
)

private fun String.containsAny(hints: List<String>): Boolean =
    hints.any { hint -> if (hint.all { it.isDigit() }) Regex("\\b$hint\\b").containsMatchIn(this) else contains(hint) }

private val whitespace = Regex("""\s+""")

private fun transportTitle(text: String): Int? = when {
    "connection reset" in text -> R.string.ui_reset
    "broken pipe" in text -> R.string.ui_broken_pipe
    "unexpected end of stream" in text || "unexpected eof" in text -> R.string.ui_stream_end
    "stream was reset" in text || "stream reset" in text -> R.string.ui_stream_reset
    "connection closed" in text || "socket closed" in text || "socket is closed" in text ->
        R.string.chat_retry_connection_closed
    "connection refused" in text || "econnrefused" in text -> R.string.ui_refused
    "unable to resolve host" in text || "unknownhostexception" in text -> R.string.ui_dns
    "read timed out" in text || "read timeout" in text -> R.string.ui_read_timeout
    "timed out" in text || text == "timeout" || "sockettimeoutexception" in text -> R.string.error_explain_timeout_title
    text == "offline" || "network is unreachable" in text || "network unreachable" in text -> R.string.error_explain_network_title
    "ssl handshake" in text || "sslhandshakeexception" in text -> R.string.error_explain_ssl_title
    else -> null
}

fun Throwable.explainForUser(provider: Boolean = true): UserFacingError {
    val detail = buildString {
        append(this@explainForUser.javaClass.simpleName)
        message?.takeIf { it.isNotBlank() }?.let { append(": ").append(it) }
    }
    val chain = causeChain().toList()
    // Coroutine stack recovery may repeat the same message in a nested cause.
    // Match exact transport labels per cause, not against "offline | offline".
    val messages = chain.mapNotNull { it.message?.lowercase()?.trim()?.replace(whitespace, " ") }
    val transport = messages.firstNotNullOfOrNull(::transportTitle)
    val text = messages.joinToString(" | ")
    val usageLimit = provider && ("usage_limit_reached" in text || "usage limit reached" in text ||
        "usage limit has been reached" in text)

    return when {
        // --- the request itself did not fit in memory: retrying cannot help --------------
        this@explainForUser.isMediaTooLarge() -> UserFacingError(
            R.string.error_explain_media_too_large_title,
            R.string.error_explain_media_too_large_reason,
            null,
            detail,
        )

        this@explainForUser.isRequestTooLarge() -> UserFacingError(
            R.string.error_explain_request_too_large_title,
            R.string.error_explain_request_too_large_reason,
            null,
            detail,
        )

        // A cooldown can include a prior HTTP or transport failure. Explain the current state first.
        provider && ("model_cooldown" in text || ("all credentials for model" in text && "cooling down" in text)) ->
            UserFacingError(
                R.string.error_model_cooldown,
                if (usageLimit) R.string.error_model_cooldown_limit_reason else R.string.error_model_cooldown_reason,
                ErrorAction.SwitchModel,
                detail,
            )

        usageLimit -> UserFacingError(
            R.string.error_usage_limit,
            R.string.error_usage_limit_reason,
            ErrorAction.SwitchModel,
            detail,
        )

        // --- transport-level failures: the type itself is unambiguous -------------------
        transport != null -> UserFacingError(
            transport, R.string.ui_interrupted_hint, ErrorAction.OpenLogs, detail,
        )

        chain.any { it is UnknownHostException } -> UserFacingError(
            R.string.error_explain_network_title,
            R.string.error_explain_network_reason,
            ErrorAction.OpenModelSettings,
            detail,
        )

        chain.any { it is ConnectException } -> UserFacingError(
            R.string.error_explain_connect_title,
            R.string.error_explain_connect_reason,
            ErrorAction.OpenModelSettings,
            detail,
        )

        chain.any { it is SocketTimeoutException || it is TimeoutException } -> UserFacingError(
            R.string.error_explain_timeout_title,
            R.string.error_explain_timeout_reason,
            ErrorAction.OpenModelSettings,
            detail,
        )

        chain.any { it is SSLException } -> UserFacingError(
            R.string.error_explain_ssl_title,
            R.string.error_explain_ssl_reason,
            ErrorAction.OpenLogs,
            detail,
        )

        chain.any { it is SocketException } -> UserFacingError(
            R.string.ui_interrupted, R.string.ui_interrupted_hint, ErrorAction.OpenLogs, detail,
        )

        "no space left on device" in text || "enospc" in text -> UserFacingError(
            R.string.ui_full, R.string.ui_full_hint, ErrorAction.OpenLogs, detail,
        )

        chain.any { it is FileNotFoundException || it is FileSystemException } -> UserFacingError(
            R.string.error_explain_storage_title, R.string.error_explain_storage_reason, ErrorAction.OpenLogs, detail,
        )

        // --- provider-side semantics: only the message tells us anything ---------------
        provider && text.containsAny(QUOTA_HINTS) -> UserFacingError(
            R.string.error_explain_quota_title,
            R.string.error_explain_quota_reason,
            ErrorAction.OpenModelSettings,
            detail,
        )

        provider && text.containsAny(RATE_LIMIT_HINTS) -> UserFacingError(
            R.string.error_explain_rate_limit_title,
            R.string.error_explain_rate_limit_reason,
            ErrorAction.OpenModelSettings,
            detail,
        )

        provider && text.containsAny(AUTH_HINTS) -> UserFacingError(
            R.string.error_explain_auth_title,
            R.string.error_explain_auth_reason,
            ErrorAction.OpenModelSettings,
            detail,
        )

        provider && text.containsAny(FORBIDDEN_HINTS) -> UserFacingError(
            R.string.error_explain_forbidden_title,
            R.string.error_explain_forbidden_reason,
            ErrorAction.OpenModelSettings,
            detail,
        )

        provider && text.containsAny(CONTEXT_HINTS) -> UserFacingError(
            R.string.error_explain_context_title,
            R.string.error_explain_context_reason,
            ErrorAction.OpenLogs,
            detail,
        )

        provider && text.containsAny(MODEL_HINTS) -> UserFacingError(
            R.string.error_explain_model_title,
            R.string.error_explain_model_reason,
            ErrorAction.OpenModelSettings,
            detail,
        )

        provider && text.containsAny(SERVER_HINTS) -> UserFacingError(
            R.string.error_explain_server_title,
            R.string.error_explain_server_reason,
            ErrorAction.OpenLogs,
            detail,
        )

        // --- local failures ------------------------------------------------------------
        chain.any { it is SerializationException } -> UserFacingError(
            R.string.error_explain_format_title,
            R.string.error_explain_format_reason,
            ErrorAction.OpenLogs,
            detail,
        )

        provider && text.contains("mcp") -> UserFacingError(
            R.string.error_explain_tool_title,
            R.string.error_explain_tool_reason,
            ErrorAction.OpenLogs,
            detail,
        )

        chain.any { it is SecurityException } -> UserFacingError(
            R.string.error_explain_permission_title,
            R.string.error_explain_permission_reason,
            ErrorAction.OpenLogs,
            detail,
        )

        chain.any { it is IOException } -> UserFacingError(
            R.string.ui_io,
            R.string.ui_io_hint,
            ErrorAction.OpenLogs,
            detail,
        )

        else -> UserFacingError(
            R.string.error_explain_unknown_title,
            R.string.error_explain_unknown_reason,
            ErrorAction.OpenLogs,
            detail,
        )
    }
}

private val httpStatus = Regex("""(?:^|\bhttp(?:/\d(?:\.\d)?)?\s+|\b(?:status|code)[:= ]+)([45]\d{2})\b""")

/** Short UI summaries only. Never alter the exception, logs, or tool response. */
internal fun Throwable.summaryTitle(provider: Boolean = false): Int {
    val title = explainForUser(provider).title
    if (title != R.string.ui_io && title != R.string.error_explain_unknown_title) return title
    val text = causeChain().mapNotNull { it.message }.joinToString(" | ").lowercase().trim()
    return when (httpStatus.find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 0) {
        400 -> R.string.ui_bad_request
        401 -> R.string.ui_unauthorized
        403 -> R.string.error_explain_forbidden_title
        404 -> R.string.ui_not_found
        408, 504 -> R.string.error_explain_timeout_title
        429 -> R.string.error_explain_rate_limit_title
        in 500..599 -> R.string.ui_server_error
        else -> when {
            text == "no model selected" || text == "no video model selected" -> R.string.ui_missing_model
            text == "provider not found" -> R.string.ui_missing_provider
            text == "invalid font file" -> R.string.ui_invalid_font
            "permission denied" in text || "eacces" in text -> R.string.error_explain_permission_title
            "no such file or directory" in text -> R.string.error_explain_storage_title
            "unauthorized" in text -> R.string.ui_unauthorized
            "invalid json" in text || "jsonexception" in text -> R.string.ui_invalid_data
            else -> title
        }
    }
}

internal fun Throwable.userMessage(context: Context, provider: Boolean = false): String =
    userMessage(context::getString, provider)

internal fun Throwable.userMessage(strings: (Int) -> String, provider: Boolean = false): String {
    val title = summaryTitle(provider)
    if (title != R.string.error_explain_unknown_title && title != R.string.ui_io) return strings(title)
    // No details panel on toast-only surfaces. Keep unrecognised diagnostics accessible.
    val raw = causeChain().mapNotNull { it.message?.trim() }.firstOrNull { it.isNotBlank() }
    if (raw == null || raw.equals("unknown error", true) || raw.equals("unknown error occurred", true)) {
        return strings(if (title == R.string.ui_io) title else R.string.ui_unknown)
    }
    if (raw.any { it in '一'..'鿿' }) return raw
    return strings(R.string.ui_raw_error).format(strings(title), raw)
}
