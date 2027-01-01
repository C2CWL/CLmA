package com.clma.app.data.ai

import com.clma.app.utils.summaryTitle
import com.clma.app.data.ai.tools.PeerToolPolicy
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.clma.ai.core.MessageRole
import com.clma.ai.core.ReasoningLevel
import com.clma.ai.core.Tool
import com.clma.ai.provider.CustomBody
import com.clma.ai.provider.Modality
import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelAbility
import com.clma.ai.provider.PromptCacheDiagnosticPurpose
import com.clma.ai.provider.PromptCacheSystemSection
import com.clma.ai.provider.PromptCacheSystemSections
import com.clma.ai.provider.Provider
import com.clma.ai.provider.ProviderManager
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.provider.TextGenerationParams
import com.clma.ai.provider.supportsNativeResponsesCacheLayout
import com.clma.ai.provider.providers.openai.PromptCacheDiagnostics
import com.clma.ai.provider.providers.openai.ResponseStreamErrorException
import com.clma.ai.ui.StreamChunk
import com.clma.ai.ui.StreamChunkHandler
import com.clma.ai.ui.TextDegenerationGuard
import com.clma.ai.ui.ToolApprovalState
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.ai.ui.handleTextGenerationResult
import com.clma.ai.util.HttpException
import com.clma.ai.util.RequestTooLargeException
import com.clma.ai.util.isFatalForRetry
import com.clma.ai.util.isRequestTooLarge
import com.clma.ai.util.redactSecrets
import com.clma.app.data.ai.document.DocumentSizeEstimator
import com.clma.app.data.ai.limits.ConversationReasoningOverrides
import com.clma.app.data.ai.limits.SubAgentFinalStepPolicy
import com.clma.app.data.ai.limits.ToolRuntimeLimits
import com.clma.app.data.ai.tools.ToolExecutionRetryPolicy
import com.clma.app.data.ai.tools.ToolOutputNames
import com.clma.app.data.ai.tools.ToolOutputReader
import com.clma.app.data.ai.tools.buildMemoryTools
import com.clma.app.data.ai.tools.truncateToolResult
import com.clma.app.data.ai.transformers.InputMessageTransformer
import com.clma.app.data.ai.transformers.MessageTransformer
import com.clma.app.data.ai.transformers.OutputMessageTransformer
import com.clma.app.data.ai.transformers.VideoAttachmentTransformer
import com.clma.app.data.ai.transformers.VideoFrameBridgeTransformer
import com.clma.app.data.ai.transformers.applyContextBudgetReminderAfterProjection
import com.clma.app.data.ai.transformers.injectProgressCard
import com.clma.app.data.ai.transformers.onGenerationFinish
import com.clma.app.data.ai.transformers.supportsVideoTranscription
import com.clma.app.data.ai.transformers.transforms
import com.clma.app.data.ai.transformers.visualTransforms
import com.clma.app.data.usage.ConversationTurnTrace
import com.clma.app.data.datastore.NetworkSetting
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.findModelById
import com.clma.app.data.datastore.findProvider
import com.clma.app.data.datastore.getCatalogContextLength
import com.clma.app.data.datastore.getEffectiveContextLength
import com.clma.app.data.files.FileFolders
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.AssistantMemory
import com.clma.app.data.model.isBot
import com.clma.app.data.repository.MemoryRepository
import com.clma.app.data.repository.memoryScopeId
import com.clma.app.data.secrets.SecretVaultRegistry
import com.clma.app.reliability.spillAppLogPage
import com.clma.app.data.usage.UsageCallContext
import com.clma.app.data.usage.UsagePurpose
import com.clma.app.data.usage.UsageRunContexts
import com.clma.app.service.AgentOverlay
import com.clma.app.service.RikkaAccessibilityService
import com.clma.app.service.ProjectedContextLimitException
import com.clma.app.service.isContextLimitError
import com.clma.app.subagent.SubAgentCompletionNotice
import com.clma.app.subagent.SubAgentRegistry
import com.clma.common.android.DiagnosticRedactor
import com.clma.common.android.LogCorrelation
import com.clma.common.android.LogLevel
import com.clma.common.android.Logging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.io.File
import java.io.IOException
import kotlin.time.Clock
import kotlin.uuid.Uuid

private const val TAG = "GenerationHandler"

// Upper bound for the collector to acknowledge buffered message chunks before the pre-send
// compaction check. If it is not acknowledged the check is skipped for this request instead
// of suspending the turn forever without any log line.
internal const val AWAIT_MESSAGES_APPLIED_TIMEOUT_MS = 10_000L

private fun elapsedMsSince(startNanos: Long): Long = (System.nanoTime() - startNanos) / 1_000_000

private fun logPreSendStage(run: Long, step: Int, stage: String, startNanos: Long) {
    if (run == 0L) return // Callers outside a diagnosed turn.
    val elapsed = elapsedMsSince(startNanos)
    GenerationDiagnostics.preSend(run, step, stage, elapsed)
}

private class NoToolOutputRecovery : IllegalStateException()

private const val MAX_TOOL_OUTPUT_CHARS = 32 * 1024
private const val TOOL_OUTPUT_PREVIEW_CHARS = 4 * 1024
private const val GENERATION_STREAM_RETRY_INITIAL_DELAY_MS = 750L
private const val GENERATION_STREAM_RETRY_MAX_DELAY_MS = 4_000L
/** Longest slice of a provider error message that reaches the retry status line. */
private const val RETRY_FAILURE_REASON_MAX_CHARS = 240

/**
 * How often the loop polls for a pending user steer while no stream chunk is arriving - i.e.
 * during the first-token (TTFT) wait and while tools run. A chunk-driven check cannot see a
 * steer in either window; ~120ms keeps the interrupt feeling immediate without busy-looping.
 */
private const val STEER_POLL_INTERVAL_MS = 120L

/**
 * Upper bound for both stream-silence watchdogs, in seconds. Its only job is to keep a hand-typed
 * setting sane; the values themselves are user-configurable (Settings -> Network), defaulting to
 * 120s each. Kept in [NetworkSetting] so the settings screen clamps to the same number the
 * generation loop does.
 */
private const val STREAM_SILENCE_MAX_SECONDS = NetworkSetting.MAX_WATCHDOG_SECONDS

/**
 * U3 — how many times a mid-stream break is patched by asking the model to continue from the text
 * it had already produced, before falling back to restarting the whole reply.
 */
private const val MAX_STREAM_CONTINUATIONS = 2

/**
 * U3 — the synthetic user turn appended to a continuation request. It is sent to the provider but
 * never written back into the visible conversation, so the user only sees the streamed continuation
 * text (which merges into the same assistant message).
 */
internal const val CONTINUATION_INSTRUCTION =
    "Your previous reply was cut off by a network error. Continue it from exactly where it " +
        "stopped. Do not repeat anything you already wrote, do not restate the question, and do " +
        "not start over — just keep going to a natural end."

private val USER_CANCELLATION_MARKERS = listOf(
    "canceled by user",
    "cancelled by user",
    "user_canceled",
    "user_cancelled",
)

// A deterministic 4xx will not succeed on retry, so retrying it just burns quota and delay for
// an outcome that was never going to change. These four are the exceptions: they signal a
// transient condition (timeout, conflict, precondition, rate limit) rather than a request that
// is permanently invalid.
private val RETRYABLE_4XX_STATUS_CODES = setOf(408, 409, 425, 429)

/**
 * Hard cap on consecutive server-error (5xx) retries, independent of the user-facing
 * maxStreamRetries. A gateway that keeps answering 503 to the identical request will
 * not start working after more attempts; those retries only burn quota and leave the
 * chat spinning. Three is enough to ride out a transient blip.
 */
private const val SERVER_ERROR_MAX_RETRIES = 3L

private fun isCancellationFailure(failure: Throwable): Boolean =
    generateSequence(failure) { it.cause }
        .take(8)
        .any { cause ->
            cause is CancellationException ||
                USER_CANCELLATION_MARKERS.any { marker ->
                    cause.message?.contains(marker, ignoreCase = true) == true
                }
        }

/**
 * A clean stream close only signals a transport failure worth retrying when NOTHING was ever
 * received. If at least one chunk arrived but none of them yielded parseable parts (e.g. every
 * part shape was unrecognized), that is a permanent condition - retrying the whole generation
 * cannot help, so the caller should log it and let the generation end normally instead of
 * synthesizing a retryable failure.
 */
internal fun shouldReportEmptyGenerationStream(receivedAnyChunk: Boolean): Boolean =
    !receivedAnyChunk

internal fun shouldRetryGenerationStreamFailure(
    failure: Throwable,
    retryAttempt: Long,
    maxRetries: Int,
    receivedMeaningfulOutput: Boolean,
): Boolean {
    if (receivedMeaningfulOutput || retryAttempt >= maxRetries.coerceAtLeast(0).toLong()) {
        return false
    }
    // A persistent 5xx (e.g. repeated 503s to the same payload) is not fixed by
    // retrying the identical request. Stop after a small bounded number instead of
    // spinning through the user-configured limit and burning quota.
    if (retryAttempt >= SERVER_ERROR_MAX_RETRIES && isServerErrorFailure(failure)) {
        return false
    }
    // Out of memory (anywhere in the cause chain) or a request refused as too large: the next
    // attempt rebuilds the very same request and fails the same way, only slower.
    if (failure.isFatalForRetry()) {
        return false
    }
    if (failure is ResponseStreamErrorException || isContextLimitFailure(failure)) {
        return false
    }
    if (isNonRetryableClientError(failure)) {
        return false
    }
    if (isQuotaExhaustedFailure(failure)) {
        return false
    }
    // Retry provider, parsing, and local processing failures alike. Cancellation is kept
    // out of the retry loop so stop-generation and parent-scope cancellation propagate.
    return !isCancellationFailure(failure)
}

/**
 * U3 — should a stream that broke AFTER the model had already written something be CONTINUED,
 * i.e. re-issued with the partial text and an instruction to keep going, instead of being handed
 * to the caller as a truncated reply?
 *
 * This is deliberately the mirror image of [shouldRetryGenerationStreamFailure]: that one refuses
 * to retry once output has arrived (a fresh retry would regenerate and duplicate text), while this
 * one only fires once output HAS arrived. The permanent conditions — an explicit response-stream
 * error, a context-limit failure, an exhausted quota, and a deterministic non-retryable 4xx — stay
 * non-continuable, because asking the model again cannot fix any of them.
 */
internal fun shouldContinueGenerationStream(
    failure: Throwable,
    receivedMeaningfulOutput: Boolean,
    continuationsUsed: Int,
    maxContinuations: Int = MAX_STREAM_CONTINUATIONS,
): Boolean {
    if (!receivedMeaningfulOutput) return false
    if (continuationsUsed >= maxContinuations.coerceAtLeast(0)) return false
    if (isCancellationFailure(failure)) return false
    if (failure.isFatalForRetry()) return false
    if (failure is ResponseStreamErrorException || isContextLimitFailure(failure)) return false
    if (isNonRetryableClientError(failure)) return false
    if (isQuotaExhaustedFailure(failure)) return false
    return true
}

/**
 * U3 — can [partial] (the assistant message a broken stream left behind) seed a continuation
 * request? Only plain text is safe to continue: re-sending an assistant turn that holds a
 * half-streamed tool call would produce a request with a dangling tool call and no matching
 * result, which several providers reject outright.
 */
internal fun canContinueFromPartial(partial: UIMessage?): Boolean =
    partial != null &&
        partial.role == MessageRole.ASSISTANT &&
        partial.parts.none { it is UIMessagePart.ToolCall } &&
        partial.parts.any { it is UIMessagePart.Text && it.text.isNotBlank() }

/**
 * U3 — the request messages for a continuation attempt: the original system + context, then the
 * partial assistant turn, then a synthetic user instruction to keep going. The synthetic turn is
 * deliberately NOT written back into `messages`, so the visible conversation gains only the
 * streamed continuation text — merged into the same assistant message by [StreamChunkHandler].
 */
internal fun continuationRequestMessages(
    baseRequestMessages: List<UIMessage>,
    currentMessages: List<UIMessage>,
): List<UIMessage> {
    val partial = currentMessages.lastOrNull()
        ?.takeIf { it.role == MessageRole.ASSISTANT }
        ?: return baseRequestMessages
    return baseRequestMessages +
        UIMessage(role = MessageRole.ASSISTANT, parts = partial.parts) +
        UIMessage(
            role = MessageRole.USER,
            parts = listOf(UIMessagePart.Text(CONTINUATION_INSTRUCTION)),
            isSynthetic = true,
        )
}

/**
 * U3 — the final fallback: when a continuation is not possible, or has already been tried and the
 * stream broke again, restart the whole request ONCE from the pre-stream snapshot. The partial
 * reply is discarded, so the user sees the answer regenerate rather than stop mid-sentence.
 * [receivedMeaningfulOutput] here is the loop-wide flag, so this still fires when a continuation
 * attempt itself died before writing a single chunk.
 */
internal fun shouldRestartGenerationStreamAfterPartial(
    failure: Throwable,
    receivedMeaningfulOutput: Boolean,
    alreadyRestarted: Boolean,
): Boolean {
    if (!receivedMeaningfulOutput || alreadyRestarted) return false
    if (isCancellationFailure(failure)) return false
    if (failure.isFatalForRetry()) return false
    if (failure is ResponseStreamErrorException || isContextLimitFailure(failure)) return false
    if (isNonRetryableClientError(failure)) return false
    if (isQuotaExhaustedFailure(failure)) return false
    return true
}

/**
 * U3 — the "we lost the connection, keeping your reply going" note shown in the chat's status line
 * while a continuation attempt runs. Plain mirror of [retryStatusText], but for the post-output
 * case, which never carries a failure reason the user needs to read.
 */
private fun continueStatusText(
    context: Context,
    number: Int,
    max: Int,
): String = context.getString(com.clma.app.R.string.chat_page_continuing, number, max)

// A 4xx other than the RETRYABLE_4XX_STATUS_CODES exceptions is deterministic: the same
// request will fail the same way on every retry. 5xx and failures with no known status code
// (most providers don't attach one) keep the existing retry behaviour.
private fun isNonRetryableClientError(failure: Throwable): Boolean {
    val statusCode = generateSequence(failure) { it.cause }
        .take(8)
        .filterIsInstance<HttpException>()
        .firstOrNull()
        ?.statusCode
        ?: return false
    return statusCode in 400..499 && statusCode !in RETRYABLE_4XX_STATUS_CODES
}

private fun isServerErrorFailure(failure: Throwable): Boolean {
    val statusCode = generateSequence(failure) { it.cause }
        .take(8)
        .filterIsInstance<HttpException>()
        .firstOrNull()
        ?.statusCode
        ?: return false
    return statusCode in 500..599
}

// 429 is normally in RETRYABLE_4XX_STATUS_CODES because it usually signals ordinary rate
// limiting, which is worth retrying. But a 429 that also carries a RESOURCE_EXHAUSTED marker
// means the account is quota-blocked server-side (CCA returns this instantly): the same
// request will fail the same way on every retry, so retrying just burns time and requests.
private val QUOTA_EXHAUSTED_MARKERS = listOf(
    "resource exhausted",
    "resource has been exhausted",
)

private fun isQuotaExhaustedFailure(failure: Throwable): Boolean {
    val statusCode = generateSequence(failure) { it.cause }
        .take(8)
        .filterIsInstance<HttpException>()
        .firstOrNull()
        ?.statusCode
    if (statusCode != 429) {
        return false
    }
    return generateSequence(failure) { it.cause }
        .take(8)
        .any { cause ->
            val text = (cause.message.orEmpty() + " " + cause.toString())
                .lowercase()
                .replace('_', ' ')
            QUOTA_EXHAUSTED_MARKERS.any { marker -> marker in text }
        }
}

private fun isContextLimitFailure(failure: Throwable): Boolean =
    generateSequence(failure) { it.cause }
        .take(8)
        .any { cause ->
            val text = (cause.message.orEmpty() + " " + cause.toString())
                .lowercase()
                .replace('_', ' ')
            "context length exceeded" in text ||
                "maximum context length" in text ||
                "maximum context window" in text
        }

private fun generationStreamRetryDelayMs(retryAttempt: Long): Long =
    ((retryAttempt + 1) * GENERATION_STREAM_RETRY_INITIAL_DELAY_MS)
        .coerceAtMost(GENERATION_STREAM_RETRY_MAX_DELAY_MS)

/**
 * The provider's own failure text, collapsed onto one line. Truncation is marked with an ellipsis
 * instead of happening silently: the status row now shows the reason unabridged (see
 * ThinkingIndicators), so a quiet cut mid-word would read as a rendering bug rather than as
 * "there was more".
 */
private fun retryFailureReason(failure: Throwable): String =
    generateSequence(failure) { it.cause }
        .mapNotNull { it.message?.trim()?.takeIf(String::isNotBlank) }
        .firstOrNull()
        ?.replace(Regex("\\s+"), " ")
        ?.let { reason ->
            if (reason.length <= RETRY_FAILURE_REASON_MAX_CHARS) {
                reason
            } else {
                reason.take(RETRY_FAILURE_REASON_MAX_CHARS).trimEnd() + "…"
            }
        }
        ?: failure.javaClass.simpleName

internal fun displayRetryReason(failure: Throwable, strings: (Int) -> String): String {
    val reason = retryFailureReason(failure)
    val title = failure.summaryTitle(provider = true)
    return when {
        title == com.clma.app.R.string.error_explain_unknown_title || title == com.clma.app.R.string.ui_io ->
            if (reason.any { it in '一'..'鿿' }) reason else strings(com.clma.app.R.string.ui_raw_error).format(strings(title), reason)
        reason.equals("connection closed", true) || reason.equals("connection reset", true) ||
            reason.equals("socket closed", true) || reason.equals("broken pipe", true) ||
            reason.equals("read timed out", true) || reason.equals("timeout", true) ||
            reason.equals("unexpected end of stream", true) || reason.equals("connection refused", true) -> strings(title)
        else -> strings(com.clma.app.R.string.ui_raw_error).format(strings(title), reason)
    }
}

private fun retryStatusText(
    context: Context,
    retryNumber: Long,
    maxRetries: Int,
    failure: Throwable,
): String = context.getString(
    com.clma.app.R.string.chat_page_retrying,
    retryNumber,
    maxRetries,
    displayRetryReason(failure, context::getString),
)

/**
 * Poll [notifier] while a streamed reply is in flight and turn its verdict into the same
 * processing-status line the retry path already writes, so the chat can say "still working" or
 * "looks stalled" instead of counting seconds with no explanation. Never cancels anything: once
 * output has started the stream retry policy refuses to re-run the turn, so cancelling here would
 * only turn a slow-but-alive reply into a failure. See [StreamIdleNotifier].
 */
private suspend fun watchStreamIdle(
    context: Context,
    notifier: StreamIdleNotifier,
    processingStatus: MutableStateFlow<String?>,
) {
    while (currentCoroutineContext().isActive) {
        delay(StreamIdleThresholds.POLL_MS)
        when (val notice = notifier.tick()) {
            null -> Unit
            StreamIdleNotice.Clear -> processingStatus.value = null
            is StreamIdleNotice.Waiting -> processingStatus.value = context.getString(
                com.clma.app.R.string.chat_stream_waiting_first_output,
                notice.idleMs / 1000,
            )
            is StreamIdleNotice.Stalled -> processingStatus.value = context.getString(
                com.clma.app.R.string.chat_stream_stalled,
                notice.idleMs / 1000,
            )
        }
    }
}

private fun clearRetryStatus(processingStatus: MutableStateFlow<String?>) {
    processingStatus.value = null
}

// Marks the retry loop's "meaningful output already arrived" flag. Only chunks that carry
// actual model output (text/reasoning/tool/image content, or annotations) count - the bare
// Start/End markers and Usage/Finish bookkeeping chunks don't, mirroring the old
// choice.delta/message.parts.isNotEmpty() check against the pre-refactor chunk shape.
/** Internal signal used to unwind the stream collect when text degeneration is detected. */
private class TextDegenerationAbort : RuntimeException("text degeneration detected")

/**
 * Drop the degenerate tail from the trailing assistant text part. Keeps the healthy
 * prefix and leaves the message otherwise untouched so earlier output is preserved.
 */
private fun trimDegenerateAssistantTail(
    messages: List<UIMessage>,
    guard: TextDegenerationGuard,
): List<UIMessage> {
    val last = messages.lastOrNull()?.takeIf { it.role == MessageRole.ASSISTANT } ?: return messages
    val cut = guard.degenerateTailLength()
    if (cut <= 0) return messages
    val updated = last.copy(
        parts = last.parts.map { part ->
            if (part is UIMessagePart.Text && part.text.length >= cut) {
                part.copy(text = part.text.dropLast(cut).trimEnd())
            } else part
        },
    )
    return messages.dropLast(1) + updated
}

private fun isMeaningfulStreamChunk(chunk: StreamChunk): Boolean = when (chunk) {
    is StreamChunk.TextDelta,
    is StreamChunk.ReasoningDelta,
    is StreamChunk.ToolCallDelta,
    is StreamChunk.ImageDelta,
    is StreamChunk.ImageSnapshot,
    is StreamChunk.ServerToolStart,
    is StreamChunk.ServerToolInputDelta,
    is StreamChunk.ServerToolEnd,
    is StreamChunk.Annotations -> true
    else -> false
}

private suspend fun <T> retryGenerationTransportRequest(
    maxRetries: Int,
    onRetry: (retryNumber: Long, failure: Throwable) -> Unit = { _, _ -> },
    isDeferredFailure: ((Throwable) -> Boolean)? = null,
    request: suspend () -> T,
): T {
    var retryAttempt = 0L
    while (true) {
        try {
            return request()
        } catch (failure: Throwable) {
            if (isDeferredFailure?.invoke(failure) == true || !shouldRetryGenerationStreamFailure(
                    failure = failure,
                    retryAttempt = retryAttempt,
                    maxRetries = maxRetries,
                    receivedMeaningfulOutput = false,
                )) {
                throw failure
            }
            val delayMs = generationStreamRetryDelayMs(retryAttempt)
            Log.w(
                TAG,
                "generateText: retrying after failure " +
                    "(${retryAttempt + 1}/$maxRetries) in ${delayMs}ms",
                failure,
            )
            onRetry(retryAttempt + 1, failure)
            delay(delayMs)
            retryAttempt++
        }
    }
}

/**
 * Replace older tool-result `Image` parts with a small text elision so the same JPEGs
 * aren't re-encoded into base64 on every subsequent step. We keep the
 * [IMAGE_KEEP_LAST_N_TOOL_RESULTS] most-recent tool-result-bearing assistant messages
 * verbatim and elide everything older. User uploads (`role=USER`) are NEVER elided —
 * those are real input the model needs to reason over. Assistant-generated images
 * (model image-gen output) are also kept verbatim as those are visible product, not
 * intermediate reasoning state.
 */
internal fun List<UIMessage>.ageOldToolImages(batch: Int = 1): List<UIMessage> {
    fun UIMessage.hasToolImage(): Boolean = role != MessageRole.USER && parts.any { p ->
        p is UIMessagePart.Tool && p.output.any { it is UIMessagePart.Image }
    }
    // [batch] > 1 (Bot cost-saving): age in steps so the request prefix only changes once per
    // batch of new screenshots; 1 keeps the classic "newest N verbatim" sliding window.
    val aged = ConversationGenerationPolicy.batchedAgedCount(
        total = count { it.hasToolImage() },
        keep = IMAGE_KEEP_LAST_N_TOOL_RESULTS,
        batch = batch,
    )
    var toolResultsWithImagesSeen = 0
    return this.map { msg ->
        if (!msg.hasToolImage()) return@map msg
        toolResultsWithImagesSeen++
        if (toolResultsWithImagesSeen > aged) return@map msg
        val newParts = msg.parts.map { part ->
            if (part is UIMessagePart.Tool) {
                val newOutput = part.output.map { o ->
                    if (o is UIMessagePart.Image) {
                        UIMessagePart.Text(
                            "[image elided — original at ${if (o.url.startsWith("data:")) "inline image" else o.url}; superseded by newer screenshots]"
                        )
                    } else o
                }
                part.copy(output = newOutput)
            } else part
        }
        msg.copy(parts = newParts)
    }
}

internal sealed interface GenerationChunk {
    data class Messages(
        val messages: List<UIMessage>
    ) : GenerationChunk

    data class AwaitMessagesApplied(val applied: CompletableDeferred<Unit>) : GenerationChunk
}

private const val TAG_GH_LOOP = "GenHandlerLoop"

/**
 * If the model calls the same tool with the same exact JSON args this many times within a
 * single user turn, we refuse the next execution and inject a "loop_detected" envelope. The
 * threshold is INCLUSIVE of the prior occurrences, so a value of 3 means: first call runs,
 * second call runs, third call runs — fourth identical call is blocked. Picked low enough
 * that runaway loops can't drain the user's API tokens but high enough to allow legitimate
 * retries (a notification key going stale between read and dismiss, etc.).
 */
private const val LOOP_GUARD_REPEAT_THRESHOLD = 3

/**
 * `compact_context` takes free-form instructions, so a model that re-compacts every step
 * emits a *different* fingerprint each time and slips past identical-args detection even
 * though it is doing exactly the same thing. Every compact_context call in a turn is
 * therefore treated as the same call, and one repeat is enough to block it: compacting
 * twice in one turn can never be progress (the first call already moved the stored summary
 * boundary as far as the retained tail allows).
 */
private const val COMPACT_CONTEXT_TOOL_NAME = "compact_context"
internal const val COMPACT_CONTEXT_REPEAT_THRESHOLD = 1

/**
 * Canonical loop-guard fingerprint for a tool call. Kept in one place so the per-step
 * re-scan and the amnesia-proof ledger below can never disagree about what "the same
 * call" means.
 */
internal fun loopGuardSignature(toolName: String, input: String): String =
    if (toolName == COMPACT_CONTEXT_TOOL_NAME) {
        "$COMPACT_CONTEXT_TOOL_NAME::*"
    } else {
        toolName + "::" + input
    }

/**
 * Union of the amnesia-proof ledger and whatever is still visible in the request history.
 *
 * While `messages` still holds this turn's calls both sources describe the same calls, so
 * summing them would double-count and trip the guard on a single legitimate retry. Per
 * signature keep the side that saw more calls — the ledger knows about everything it
 * persisted, the scan knows about everything still in `messages`, and the true count is the
 * larger of the two. Chronological order is restored afterwards for the search-loop rule.
 */
internal fun mergePriorCalls(
    ledger: List<PriorToolCall>,
    visible: List<PriorToolCall>,
): List<PriorToolCall> {
    if (ledger.isEmpty()) return visible
    if (visible.isEmpty()) return ledger
    val merged = mutableListOf<PriorToolCall>()
    (ledger.map { it.signature } + visible.map { it.signature }).distinct().forEach { signature ->
        val fromLedger = ledger.filter { it.signature == signature }
        val fromVisible = visible.filter { it.signature == signature }
        merged += if (fromLedger.size >= fromVisible.size) fromLedger else fromVisible
    }
    return merged.sortedBy { it.epochMs }
}


// The per-turn wall-clock budget was hardcoded here (most recently 10 min). It now lives in
// ToolRuntimeLimits.turnBudgetMs (default 30 min), user-configurable via Settings -> Termux;
// every read site below uses that holder directly.

/**
 * Max number of times the loop guard can trip in a single turn before we force-end the
 * turn entirely. Prevents the "model keeps trying different tools, each gets loop-detected"
 * pattern that produced the 27-step / 141K-token disaster: one trip means the model is
 * confused; six trips means it's not coming back.
 */
private const val MAX_LOOP_GUARD_TRIPS_PER_TURN = 6

/**
 * Number of most-recent tool-result-bearing messages whose `Image` parts are kept
 * verbatim in the prompt. Older tool-result images are replaced with a small text
 * elision so the same JPEG isn't re-encoded into base64 on every step. Without this
 * a screen-automation turn that takes 5 screenshots makes the provider re-pay
 * ~1–2MB × 5 base64 encode + upload on every subsequent step.
 *
 * 2 is the smallest value that lets the model do "look at this screenshot, decide
 * action; take new screenshot, compare" — needs both the previous and the current
 * screenshot in context. Anything older has been superseded.
 */
private const val IMAGE_KEEP_LAST_N_TOOL_RESULTS = 2

/**
 * Some read-only tools measure a real-time signal where re-calling after a TTL is
 * legitimate (battery drains, screens change, sensors update). For these, the loop guard
 * lets identical calls through if the most recent identical call is older than the TTL.
 * Without this, asking the model "what's the battery now?" after a previous reading just
 * regurgitates the stale value and the user has no idea.
 *
 * Tools NOT in this map are treated as side-effecting / idempotent-input: re-calling with
 * identical args is a loop, not a refresh. Add new freshness-sensitive tools here.
 */
private val FRESHNESS_TTL_MS_BY_TOOL: Map<String, Long> = mapOf(
    "get_battery_status" to 30_000L,
    "get_audio_info" to 30_000L,
    "get_telephony_info" to 30_000L,
    "get_wifi_info" to 30_000L,
    "get_storage_info" to 60_000L,
    "get_brightness" to 10_000L,
    "get_volume" to 10_000L,
    "get_location" to 30_000L,
    "get_time_info" to 5_000L,
    "read_sensor" to 5_000L,
    "take_screenshot" to 5_000L,
    "read_window_tree" to 5_000L,
    "list_active_notifications" to 5_000L,
    "list_jobs" to 60_000L,
)

/**
 * UI-observation tools that read screen/device state without changing it. Used by the loop
 * guard's reset rule below: when the model drives a UI it runs an act-observe cycle and
 * naturally repeats the same observation call (read_window_tree / take_screenshot with
 * identical args) after every action. Those repeats are progress, NOT a loop, so an
 * intervening ACTION (any executed tool NOT in this set) resets the observation repeat count.
 * Tools that ARE in this set do not reset each other, so a model that merely alternates
 * observers on a frozen screen still trips the guard (the token-drain case we must catch).
 *
 * This is the freshness-sensitive realtime readers plus find_node (the other pure screen
 * reader). Keep it to genuine read-only observers: wrongly adding an ACTION tool here would
 * stop it from resetting the counter and reintroduce the false-positive loop_detected.
 */
private val READ_ONLY_OBSERVATION_TOOLS: Set<String> =
    FRESHNESS_TTL_MS_BY_TOOL.keys + "find_node"

internal val SEARCH_READONLY_TOOLS: Set<String> = setOf(
    "current_conversation_search",
    "conversation_search",
    "search_web",
    "memory_search",
)

private val EXECUTION_PROGRESS_TOOLS = setOf(
    "ssh_exec_saved", "workspace_shell", "termux_run_command", "shizuku_exec",
)

internal const val SEARCH_SOFT_NUDGE_THRESHOLD = 3
internal const val SEARCH_EXHAUSTION_THRESHOLD = 5

internal enum class LoopBlockReason {
    IDENTICAL_ARGS,
    CONSECUTIVE_SEARCH_EXHAUSTED,
}

/** One prior executed tool call in the current turn, in chronological order. */
internal data class PriorToolCall(
    val toolName: String,
    val signature: String,
    val epochMs: Long,
    val resultFingerprint: String? = null,
    val executed: Boolean = true,
)

internal data class LoopGuardDecision(
    val block: Boolean,
    val priorOccurrences: Int,
    val blockReason: LoopBlockReason? = null,
    val softNudge: String? = null,
)

/**
 * Pure, testable loop-detection decision, extracted from [GenerationLoop.generateText] so
 * the act-observe reset and freshness-TTL rules can be unit-tested without an Android Context.
 */
internal object LoopGuard {
    fun evaluate(
        priorCalls: List<PriorToolCall>,
        toolName: String,
        signature: String,
        nowMs: Long,
        threshold: Int = LOOP_GUARD_REPEAT_THRESHOLD,
        readOnlyTools: Set<String> = READ_ONLY_OBSERVATION_TOOLS,
        freshnessTtlMs: Map<String, Long> = FRESHNESS_TTL_MS_BY_TOOL,
        searchTools: Set<String> = SEARCH_READONLY_TOOLS,
        searchSoftNudgeThreshold: Int = SEARCH_SOFT_NUDGE_THRESHOLD,
        searchExhaustionThreshold: Int = SEARCH_EXHAUSTION_THRESHOLD,
    ): LoopGuardDecision {
        // An execution tool is not automatically progress: repeating the same request and
        // result must not reset searches. A new command or changed result still resets them.
        if (toolName in searchTools) {
            val lastProgressIdx = priorCalls.indices.lastOrNull { index ->
                val call = priorCalls[index]
                call.toolName !in searchTools && call.executed && (
                    call.toolName !in EXECUTION_PROGRESS_TOOLS ||
                        call.resultFingerprint == null ||
                        priorCalls.take(index).lastOrNull {
                            it.executed && it.signature == call.signature
                        }?.resultFingerprint != call.resultFingerprint
                    )
            } ?: -1
            val consecutiveSearches = priorCalls.drop(lastProgressIdx + 1)
                .count { it.toolName in searchTools }
            if (consecutiveSearches >= searchExhaustionThreshold) {
                return LoopGuardDecision(
                    block = true,
                    priorOccurrences = consecutiveSearches,
                    blockReason = LoopBlockReason.CONSECUTIVE_SEARCH_EXHAUSTED,
                )
            }
            val softNudge = if (consecutiveSearches >= searchSoftNudgeThreshold) {
                "You have executed $consecutiveSearches consecutive search queries in this turn without taking operational action. If you cannot find what you are looking for, ask the user directly or proceed with available information instead of looping."
            } else {
                null
            }
            val identDecision = evaluateIdenticalCalls(
                priorCalls = priorCalls,
                toolName = toolName,
                signature = signature,
                nowMs = nowMs,
                threshold = threshold,
                readOnlyTools = readOnlyTools,
                freshnessTtlMs = freshnessTtlMs,
            )
            return identDecision.copy(softNudge = softNudge)
        }

        return evaluateIdenticalCalls(
            priorCalls = priorCalls,
            toolName = toolName,
            signature = signature,
            nowMs = nowMs,
            threshold = threshold,
            readOnlyTools = readOnlyTools,
            freshnessTtlMs = freshnessTtlMs,
        )
    }

    private fun evaluateIdenticalCalls(
        priorCalls: List<PriorToolCall>,
        toolName: String,
        signature: String,
        nowMs: Long,
        threshold: Int,
        readOnlyTools: Set<String>,
        freshnessTtlMs: Map<String, Long>,
    ): LoopGuardDecision {
        // For observation tools, only repeats since the most recent ACTION count: acting on
        // the world is progress, so identical observations taken before it are stale for
        // loop-detection purposes. Side-effecting tools count every identical call in the
        // turn (re-sending the same message 3x is a loop regardless of what ran between).
        val relevant = if (toolName in readOnlyTools) {
            val lastActionIdx = priorCalls.indexOfLast { it.toolName !in readOnlyTools }
            if (lastActionIdx >= 0) priorCalls.subList(lastActionIdx + 1, priorCalls.size)
            else priorCalls
        } else {
            priorCalls
        }
        val matching = relevant.filter { it.signature == signature }
        val priorOccurrences = matching.size
        if (priorOccurrences < threshold) return LoopGuardDecision(false, priorOccurrences)
        // Freshness-TTL bypass: a real-time reader re-called after its TTL is a refresh, not
        // a loop; let it through so the model gets a fresh reading instead of a stale one.
        val ttl = freshnessTtlMs[toolName]
        if (ttl != null && nowMs - matching.maxOf { it.epochMs } >= ttl) {
            return LoopGuardDecision(false, priorOccurrences)
        }
        return LoopGuardDecision(
            block = true,
            priorOccurrences = priorOccurrences,
            blockReason = LoopBlockReason.IDENTICAL_ARGS,
        )
    }
}

/**
 * On resume after a tool-approval decision, picks every tool from the same model step that
 * should execute now: the ones the user acted on ([UIMessagePart.Tool.canResumeExecution] -
 * Approved/Denied/Answered) plus any sibling that was classified `Auto` but never got to run
 * because the step broke early on a *different*, Pending sibling (#107 - otherwise those Auto
 * tools are orphaned forever and the model never learns their results). Order matches [tools],
 * i.e. the original call order. A tool still Pending is never included. This does not change
 * [canResumeToolExecution] itself - Auto stays false there ([ToolApprovalStateTest] and the
 * top-of-loop Pending-detection both rely on that); the inclusion happens only at this resume
 * call site.
 *
 * An Auto tool with [UIMessagePart.Tool.executionStartedAt] set is excluded from the "never
 * got to run" clause even though it isn't executed: that shape means a previous attempt was
 * interrupted mid-execute (see [UIMessagePart.Tool.isInterruptedAttempt]), not that it's
 * still waiting its turn. In production the top-of-generateText replay-safety pass already
 * flips that tool to Denied before this function runs, but this pure function must not rely
 * on that ordering to avoid re-running it.
 */
internal fun resumableToolsIncludingUnexecutedAuto(
    tools: List<UIMessagePart.Tool>,
): List<UIMessagePart.Tool> = tools.filter { tool ->
    tool.canResumeExecution ||
        (tool.approvalState is ToolApprovalState.Auto && !tool.isExecuted && tool.executionStartedAt == null)
}

/**
 * 用户插话打断当前 step 的内部信号。
 *
 * **不能**继承 [CancellationException]：取消路径会把它当成用户点了停止，从而走
 * stopGeneration 的收尾逻辑，插话就变成了"结束本轮"。
 */
private class SteerInterrupt : RuntimeException("interrupted by user steer") {
    override fun fillInStackTrace(): Throwable = this
}

/**
 * Stamps `finishedAt` on the trailing assistant message of a turn that failed (non-cancel).
 * Leaves it untouched when it already has one, and never touches a trailing user message.
 */
internal fun List<UIMessage>.markFailedTurnFinished(
    now: kotlinx.datetime.LocalDateTime = Clock.System.now()
        .toLocalDateTime(TimeZone.currentSystemDefault()),
): List<UIMessage> {
    val last = lastOrNull() ?: return this
    if (last.role != MessageRole.ASSISTANT || last.finishedAt != null) return this
    return dropLast(1) + last.copy(finishedAt = now)
}

/**
 * 插话打断后的消息整理：最后一条 assistant 消息若没有任何内容（空文本、空推理），
 * 把 parts 清空——UI 的 isEmptyUIMessage 会跳过它，provider 也会丢弃空 assistant。
 *
 * 注意**不能** dropLast：ChatService 的 updateCurrentMessages 只更新/追加节点、从不删除，
 * 删掉一条会让后续 messages 与 messageNodes 的 index 对应整体错位（插话消息会被写进
 * 上一条 assistant 的版本列表里）。保留一个空壳节点是唯一安全的做法。
 *
 * StreamChunkHandler 在 ToolCallStart 就创建 Tool，参数可能只收到一半。被打断的
 * 流不会进入工具执行分支；丢弃未启动的草稿，否则恢复逻辑会补写 finishedAt，拆散插话。
 */
internal fun List<UIMessage>.trimSteeredTail(): List<UIMessage> {
    val last = lastOrNull() ?: return this
    if (last.role != MessageRole.ASSISTANT) return this
    val retained = last.parts.filterNot { part ->
        part is UIMessagePart.Tool && part.approvalState is ToolApprovalState.Auto &&
            !part.isExecuted && part.executionStartedAt == null
    }
    val hasContent = retained.any { part ->
        part !is UIMessagePart.Text || part.text.isNotBlank()
    }
    if (hasContent && retained.size == last.parts.size) return this
    return dropLast(1) + last.copy(parts = if (hasContent) retained else emptyList())
}

class GenerationLoop(
    private val context: Context,
    private val providerManager: ProviderManager,
    private val json: Json,
    private val memoryRepo: MemoryRepository,
    private val aiLoggingManager: AILoggingManager,
    private val systemPromptBuilder: SystemPromptBuilder,
    private val subAgentRegistry: SubAgentRegistry,
) {
    private val toolOutputProjections = androidx.collection.LruCache<Uuid, MicroCompaction>(32)

    @Synchronized
    private fun toolOutputProjection(conversationId: Uuid): MicroCompaction =
        toolOutputProjections[conversationId] ?: MicroCompaction().also { toolOutputProjections.put(conversationId, it) }

    internal fun generateText(
        settings: Settings,
        model: Model,
        messages: List<UIMessage>,
        inputTransformers: List<InputMessageTransformer> = emptyList(),
        outputTransformers: List<OutputMessageTransformer> = emptyList(),
        assistant: Assistant,
        memories: List<AssistantMemory>? = null,
        tools: List<Tool> = emptyList(),
        // P2-05 — re-resolved before every step of the tool loop, including the request that
        // follows a tool result. The progressive surface uses this to inject a schema the model
        // activated with `tool_open` a moment ago, so activation lands inside the SAME turn
        // instead of waiting for the next user message. Null = `tools` is the whole story
        // (every existing caller); a fresh list is requested per step, so the provider must be
        // cheap — ChatToolSurface only re-reads the activation set.
        toolsProvider: (suspend () -> List<Tool>)? = null,
        /**
         * When non-null, the combined tool list (including the separately-injected
         * `memory_tool`) is filtered to these names before schemas / tool system prompts
         * are sent. Used by chat mode ([com.clma.app.data.ai.tools.ChatModeTools]); null
         * keeps Agent / legacy behaviour.
         */
        allowedToolNames: Set<String>? = null,
        // P2-05 — answers "this name exists in the catalog but is not loaded": given a tool name,
        // returns its real schema JSON (name/description/parameters) or null. Used only to
        // explain a call to a tool the model never opened, so it can retry correctly in the same
        // turn instead of guessing parameters.
        unloadedToolSchema: (suspend (String) -> String?)? = null,
        // Read live from the runtime holder, not captured once: the default expression is
        // evaluated per call, so a settings change takes effect on the next turn.
        maxSteps: Int = ToolRuntimeLimits.maxToolSteps,
        processingStatus: MutableStateFlow<String?> = MutableStateFlow(null),
        onProjectedRequest: (suspend (List<UIMessage>, List<UIMessage>, RequestTokenEstimate, Long) -> List<UIMessage>?)? = null,
        requestTokenBudget: RequestTokenBudget = RequestTokenBudget(),
        // Called immediately before every model request, including the request after a tool
        // result. ChatService uses this to reassert the foreground service before a background
        // continuation opens a new socket.
        onBeforeModelRequest: suspend () -> Unit = {},
        onTurnOutput: () -> Unit = {},
        isDeferredFailure: ((Throwable) -> Boolean)? = null,
        // 用户插话（steer）：生成中投递的新用户消息。hasPendingSteer 在每个 stream chunk
        // 到达时检查，正文开始后延迟到 step 边界；drainSteerMessages 只在即将发起模型请求前
        // 调用（见 pendingTools.isEmpty 分支），返回的消息会并入 messages 并 emit，
        // 因此既进入请求上下文，也作为真实用户消息落盘。
        hasPendingSteer: () -> Boolean = { false },
        drainSteerMessages: () -> List<UIMessage> = { emptyList() },
        // Returns true when the loop may run [toolName] without flipping it to Pending.
        // ChatService injects a closure over the user's blacklist + the YOLO toggle + the
        // non-waivable floor + the in-memory "allow for this chat" grants (see
        // ToolApprovalPolicy). Default returns false so callers that don't care still get
        // vanilla approval gating.
        isToolAutoApproved: suspend (toolName: String) -> Boolean = { false },
        enforceBotApproval: Boolean = false,
        // Optional per-call addendum appended to the system prompt. Used by surfaces that
        // need the model to know runtime context (e.g. "you're talking via Telegram, the
        // chat_id is 12345") without polluting the user message body — without this the
        // preamble is replayed in user history every turn, burning ~80 tokens × N turns.
        systemAddendum: String? = null,
        coldMemoryIndex: String? = null,
        conversationSystemPrompt: String? = null,
        conversationId: Uuid? = null,
        conversationModeInjectionIds: Set<Uuid> = emptySet(),
        conversationLorebookIds: Set<Uuid> = emptySet(),
        workspaceCwd: String? = null,
        // When true, appends a synthetic user instruction after the conversation
        // messages asking the model to continue from the partial assistant text
        // left behind by a failed generation. Used by model routing (cross-model
        // continuation). The synthetic message is request-only: it is never
        // written back into the visible conversation.
        continuationFromPartial: Boolean = false,
        progressPrompt: String = "",
        recordBotTrace: Boolean = true,
        previewRequest: (suspend (List<UIMessage>, RequestTokenEstimate) -> Unit)? = null,
        reasoningOverride: ReasoningLevel? = null,
    ): Flow<GenerationChunk> = channelFlow {
        // channelFlow, not flow: the TTFT steer watchdog (PR #71) collects the provider
        // stream in a child Job so it can cancel just that request. flow { emit() } rejects
        // emission from another coroutine (SafeCollector: "Emission from another coroutine
        // is detected"), which crashed every streamed turn and then retry/fallback-stormed
        // the gateway into HTTP 429. ProducerScope.send() is the supported way to publish
        // from children; the rest of this loop is unchanged.
        val provider = model.findProvider(settings.providers) ?: error("Provider not found")
        val providerImpl = providerManager.getProviderByType(provider)

        // Replay safety: scan the input messages for tools that were Approved + began
        // execution but never produced output (process killed mid-execute). Without this
        // pass, the loop below would treat them as "Approved, ready to run" and execute
        // them AGAIN on replay — could double-charge a remote, duplicate a message send,
        // re-overwrite a file. Flip them to Denied so the model sees a deterministic
        // envelope and decides whether to retry deliberately.
        var messages: List<UIMessage> = messages.map { msg ->
            val newParts = msg.parts.map { part ->
                if (part is UIMessagePart.Tool && part.isInterruptedAttempt) {
                    Log.w(TAG, "replay: ${part.toolName} (${part.toolCallId}) had executionStartedAt set with empty output → Denied(interrupted_unknown_outcome)")
                    part.copy(approvalState = ToolApprovalState.Denied(
                        "interrupted_unknown_outcome: a previous attempt to execute this tool started " +
                            "but did not complete (process killed mid-execute). The side effect MAY OR " +
                            "MAY NOT have happened. Verify the target state before retrying — do not " +
                            "blindly re-run the same call."
                    ))
                } else part
            }
            if (newParts == msg.parts) msg else msg.copy(parts = newParts)
        }

        val trace = conversationId?.takeIf { assistant.isBot && recordBotTrace && previewRequest == null }?.let {
            ConversationTurnTrace(context, assistant.id.toString(), it.toString())
        }
        val traceInputIds = trace?.let { messages.mapTo(hashSetOf()) { message -> message.id } }
        val traceResponseIds = trace?.let { linkedSetOf<String>() }
        val diagnosticRun = GenerationDiagnostics.nextRun()
        val turnEvents = TurnEventLog()
        val outputProjection = conversationId?.let(::toolOutputProjection) ?: MicroCompaction()
        turnEvents.append(TurnEvent.Started(diagnosticRun.toString()))
        var answerFinished = false
        val videoBridge = if (VideoAttachmentTransformer in inputTransformers) {
            suspend fun readMedia(
                targetModel: Model,
                targetProvider: ProviderSetting,
                parts: List<UIMessagePart>,
            ): String {
                val attribution = conversationId?.let { UsageRunContexts.get(it.toString()) }
                return withContext(
                    UsageCallContext(
                        purpose = attribution?.purpose ?: UsagePurpose.TOOL_LOOP,
                        conversationId = conversationId?.toString(),
                        assistantId = assistant.id.toString(),
                        runId = attribution?.runId,
                        parentRunId = attribution?.parentRunId,
                    ),
                ) {
                    providerManager.getProviderByType(targetProvider).generateText(
                        providerSetting = targetProvider,
                        messages = listOf(UIMessage(role = MessageRole.USER, parts = parts)),
                        params = TextGenerationParams(
                            model = targetModel.copy(tools = emptySet()),
                            maxTokens = 1024,
                            customHeaders = targetModel.customHeaders,
                            customBody = targetModel.customBodies,
                        ),
                    ).message.parts.filterIsInstance<UIMessagePart.Text>().joinToString("\n") { it.text }
                }
            }

            val audioModelId = assistant.mediaReading.audioModelId
            val audioModel = if (audioModelId == null) model else settings.findModelById(audioModelId)
            val audioProvider = audioModel?.findProvider(settings.providers)
            val transcribe: (suspend (UIMessagePart.Audio) -> String)? = if (
                previewRequest == null && audioModel != null && audioProvider != null && audioProvider.enabled &&
                supportsVideoTranscription(audioProvider, audioModel)
            ) {
                { audio ->
                    readMedia(audioModel, audioProvider, listOf(UIMessagePart.Text(VideoFrameBridgeTransformer.SPEECH_PROMPT), audio))
                }
            } else null
            val visionModel = settings.findModelById(assistant.mediaReading.videoVisionModelId)
            val visionProvider = visionModel?.findProvider(settings.providers)
            val describe: (suspend (List<UIMessagePart>) -> String)? = if (
                previewRequest == null && visionModel != null && Modality.IMAGE in visionModel.inputModalities &&
                visionProvider != null && visionProvider.enabled && visionProvider !is ProviderSetting.LlamaCppLocal
            ) {
                { parts -> readMedia(visionModel, visionProvider, parts) }
            } else null
            val detailName = VideoFrameBridgeTransformer.DETAIL_TOOL
            val allowDetail = detailName !in assistant.disabledLocalTools &&
                (allowedToolNames == null || detailName in allowedToolNames)
            VideoFrameBridgeTransformer(
                context, provider, model, allowDetail, transcribe, assistant.mediaReading, describe,
            )
        } else null
        val turnInputTransformers = inputTransformers.map {
            if (it === VideoAttachmentTransformer && videoBridge != null) videoBridge else it
        }
        val turnStartMs = android.os.SystemClock.elapsedRealtime()
        try {
        var loopGuardTripCount = 0
        val queuedRepeatReminders = linkedSetOf<RepeatBreaker.Grade>()
        val deliveredRepeatReminders = mutableSetOf<RepeatBreaker.Grade>()
        // Amnesia-proof ledger of everything already executed in this turn.
        //
        // The projected request check may hand back a compacted request history, and the loop
        // swaps `messages` for it. That list is [summary] + raw tail, so every call the
        // model made earlier in this turn is gone from it — including the very calls the
        // loop guard is supposed to count. Deriving prior calls from `messages` therefore
        // makes the guard blind right after a compaction, and the model re-runs the same
        // step until maxSteps. This ledger lives outside `messages` so it survives.
        val executedThisTurn = mutableListOf<PriorToolCall>()
        // Only IDs actually drained here are known to be interjections.
        val interjectionAnchors = mutableSetOf<Uuid>()

        for (stepIndex in 0 until maxSteps) {
            // Wall-clock cap: any single user turn that has been running longer than the
            // budget is force-ended, regardless of whether the model wants more steps.
            // This is the second line of defence after maxSteps; without it a model that
            // discovers many distinct tool calls (each within the loop guard) can still
            // run for hours.
            val elapsedMs = android.os.SystemClock.elapsedRealtime() - turnStartMs
            if (elapsedMs > ToolRuntimeLimits.turnBudgetMs) {
                Log.w(TAG, "generateText: wall-clock cap (${ToolRuntimeLimits.turnBudgetMs}ms) hit at step #$stepIndex; force-ending turn")
                break
            }
            // Repeated loop-guard trips mean the model is flailing: it bumps into the
            // guard, picks a different tool, that one also gets guarded, and so on. After
            // N trips we just stop — the model is not going to recover, and every extra
            // step is paid for in tokens.
            if (loopGuardTripCount >= MAX_LOOP_GUARD_TRIPS_PER_TURN) {
                Log.w(TAG, "generateText: loop-guard tripped $loopGuardTripCount times this turn; force-ending")
                break
            }

            turnEvents.append(TurnEvent.ModelStep(stepIndex))
            GenerationDiagnostics.step(diagnosticRun, stepIndex, messages.size, loopGuardTripCount)
            val stepStartedAt = System.nanoTime()
            Log.i(TAG, "streamText: start step #$stepIndex (${model.id})")

            val finalSummaryStep = SubAgentFinalStepPolicy.isFinalStep(
                UsageRunContexts.get(conversationId?.toString())?.purpose,
                stepIndex,
                maxSteps,
            )
            val toolsInternal = if (finalSummaryStep) emptyList() else buildList {
                Log.i(TAG, "generateInternal: build tools($assistant)")
                if (!assistant.isBot && assistant.enableMemory) {
                    val memoryAssistantId = assistant.memoryScopeId()
                    buildMemoryTools(
                        json = json,
                        existing = { memoryRepo.getMemoriesOfAssistant(memoryAssistantId) },
                        onCreation = { content ->
                            memoryRepo.addMemory(memoryAssistantId, content)
                        },
                        onUpdate = { id, content ->
                            memoryRepo.updateContent(id, content)
                        },
                        onDelete = { id ->
                            memoryRepo.deleteMemory(id)
                        }
                    ).let(this::addAll)
                }
                addAll(toolsProvider?.invoke() ?: tools)
            }.let { built ->
                val allow = allowedToolNames
                val available = if (allow == null) built else built.filter { it.name in allow }
                val detail = videoBridge?.takeUnless { finalSummaryStep }?.toolFor(messages)
                    ?.takeUnless { available.any { tool -> tool.name == it.name } }
                available + listOfNotNull(detail)
            }
            logPreSendStage(diagnosticRun, stepIndex, "tools_ready", stepStartedAt)

            // Check if we have tool calls ready to continue after user interaction.
            val pendingTools = messages.lastOrNull()?.getTools()?.filter {
                it.canResumeExecution
            } ?: emptyList()
            if (previewRequest != null && pendingTools.isNotEmpty()) return@channelFlow

            // Mixed-state guard: if the last message has tools STILL in Pending (waiting
            // on user approval keyboard) but nothing canResumeExecution, the existing
            // path would call generateInternal and start a brand-new assistant turn,
            // orphaning the Pending tool. Bail out instead and let handleToolApproval
            // re-enter when the user taps the keyboard.
            if (pendingTools.isEmpty()) {
                val lastHasPending = messages.lastOrNull()?.parts?.any { p ->
                    p is UIMessagePart.Tool && p.isPending
                } == true
                if (lastHasPending) {
                    Log.i(TAG, "generateText: last message has Pending tools; waiting for approval, not regenerating")
                    break
                }
            }

            val toolsToProcess: List<UIMessagePart.Tool>

            // Skip generation if we have approved/denied tool calls to handle
            if (pendingTools.isEmpty()) {
                // 本 step 是否被用户插话打断：决定收尾后继续下一 step 还是走工具分支。
                var steered = false
                var delivery: SubAgentRegistry.Delivery? = null
                try {
                    if (previewRequest == null) {
                        onBeforeModelRequest()
                        logPreSendStage(diagnosticRun, stepIndex, "foreground_ready", stepStartedAt)
                    }
                    // 用户插话：并入当前回合。位置必须在 pendingTools 判定之后 ——
                    // 放到循环顶部会把 messages 末尾变成 USER，已批准的待执行工具
                    // 会被 pendingTools 判定跳过。
                    val steers = if (previewRequest == null) drainSteerMessages() else emptyList()
                    if (steers.isNotEmpty()) {
                        // One instruction per batch of adjacent user interjections.
                        interjectionAnchors.add(steers.last().id)
                        messages = messages + steers
                        send(
                            GenerationChunk.Messages(
                                messages.visualTransforms(
                                    transformers = outputTransformers,
                                    context = context,
                                    model = model,
                                    assistant = assistant,
                                    settings = settings
                                )
                            )
                        )
                    }
                    // Claim without removing: failure, steer and cancellation keep the inbox.
                    // Exact conversation + assistant ownership prevents automatic cross-assistant delivery.
                    if (previewRequest == null) {
                        delivery = conversationId?.takeUnless {
                            com.clma.app.data.ai.tools.HeadlessConversations.isHeadless(it)
                        }?.let { subAgentRegistry.claim(it.toString(), assistant.id.toString()) }
                    }
                    val injections = delivery?.runs.orEmpty().map {
                        SubAgentCompletionNotice.format(it, null)
                    }
                    videoBridge?.prepareStep(messages, toolsInternal)
                    val repeatReminder = queuedRepeatReminders.maxByOrNull { it.ordinal }
                    var checkedBudget = false
                    var replacement: List<UIMessage>? = null
                    val budgetCheck: (suspend (List<UIMessage>, RequestTokenEstimate, Long) -> Boolean)? =
                        if (onProjectedRequest == null) null else {
                            { projected, estimate, bytes ->
                                if (!checkedBudget) {
                                    checkedBudget = true
                                    // The flow is buffered. Drain pending writes before the service
                                    // reads the conversation and changes its active summary boundary.
                                    val waitStartedAt = System.nanoTime()
                                    val applied = CompletableDeferred<Unit>()
                                    val acknowledged = withTimeoutOrNull(AWAIT_MESSAGES_APPLIED_TIMEOUT_MS) {
                                        send(GenerationChunk.AwaitMessagesApplied(applied))
                                        applied.await()
                                    } != null
                                    if (!acknowledged) {
                                        // Without the acknowledgement the service may still hold an older
                                        // conversation view, so do not move the summary boundary. Send the
                                        // request as projected; the hard size limits below still apply.
                                        GenerationDiagnostics.preSendTimeout(
                                            diagnosticRun, stepIndex, "await_messages_applied", elapsedMsSince(waitStartedAt),
                                        )
                                    } else {
                                        logPreSendStage(diagnosticRun, stepIndex, "await_messages_applied", waitStartedAt)
                                        replacement = withContext(GenerationDiagnosticStep(diagnosticRun, stepIndex)) {
                                            onProjectedRequest(messages, projected, estimate, bytes)
                                        }
                                        logPreSendStage(diagnosticRun, stepIndex, "compaction_check", waitStartedAt)
                                    }
                                }
                                replacement != null
                            }
                        }
                    suspend fun sendModelRequest(recoverToolOutputs: Boolean) = generateInternal(
                        assistant = assistant,
                        settings = settings,
                        systemAddendum = systemAddendum,
                        coldMemoryIndex = coldMemoryIndex,
                        finalStepInstruction = SubAgentFinalStepPolicy.INSTRUCTION.takeIf { finalSummaryStep },
                        messages = messages,
                        interjectionAnchors = interjectionAnchors,
                        injectedNotices = injections + listOfNotNull(repeatReminder?.let {
                            "<system-reminder>${it.reminder}</system-reminder>"
                        }),
                        hasPendingSteer = hasPendingSteer,
                        onTurnOutput = onTurnOutput,
                        isDeferredFailure = isDeferredFailure,
                        onUpdateMessages = {
                            messages = it.transforms(
                                transformers = outputTransformers,
                                context = context,
                                model = model,
                                assistant = assistant,
                                settings = settings
                            )
                            if (traceResponseIds != null && traceInputIds != null) {
                                messages.lastOrNull()?.takeIf { message ->
                                    message.role == MessageRole.ASSISTANT && message.id !in traceInputIds
                                }?.let { message -> traceResponseIds.add(message.id.toString()) }
                            }
                            send(
                                GenerationChunk.Messages(
                                    messages.visualTransforms(
                                        transformers = outputTransformers,
                                        context = context,
                                        model = model,
                                        assistant = assistant,
                                        settings = settings
                                    )
                                )
                            )
                        },
                        transformers = turnInputTransformers,
                        model = model,
                        reasoningOverride = reasoningOverride,
                        providerImpl = providerImpl,
                        stepIndex = stepIndex,
                        diagnosticRun = diagnosticRun,
                        provider = provider,
                        tools = toolsInternal,
                        maxToolSteps = maxSteps,
                        isToolAutoApproved = isToolAutoApproved,
                        unloadedToolSchema = if (finalSummaryStep) null else unloadedToolSchema,
                        memories = memories ?: emptyList(),
                        stream = assistant.streamOutput,
                        processingStatus = processingStatus,
                        conversationSystemPrompt = conversationSystemPrompt,
                        conversationId = conversationId,
                        conversationModeInjectionIds = conversationModeInjectionIds,
                        conversationLorebookIds = conversationLorebookIds,
                        workspaceCwd = workspaceCwd,
                        continuationFromPartial = continuationFromPartial && stepIndex == 0,
                        progressPrompt = progressPrompt,
                        turnEvents = turnEvents,
                        outputProjection = outputProjection,
                        recoverToolOutputs = recoverToolOutputs,
                        requestTokenBudget = requestTokenBudget,
                        requestBudgetCheck = budgetCheck,
                        previewRequest = previewRequest,
                        trace = trace,
                    )
                    var beforeRequest = messages
                    suspend fun requestModel(recoverToolOutputs: Boolean = false): Boolean {
                        sendModelRequest(recoverToolOutputs)?.let { return it }
                        val compacted = checkNotNull(replacement)
                        Log.i(TAG, "generateText: replacing request history after context compaction")
                        turnEvents.append(TurnEvent.CompactionStarted("context", messages.size))
                        messages = compacted
                        beforeRequest = compacted
                        replacement = null
                        requestTokenBudget.reset()
                        turnEvents.append(TurnEvent.CompactionFinished(messages.size))
                        return checkNotNull(sendModelRequest(recoverToolOutputs))
                    }
                    if (previewRequest != null) {
                        sendModelRequest(recoverToolOutputs = false)
                        return@channelFlow
                    }
                    steered = try {
                        requestModel()
                    } catch (failure: Exception) {
                        if (failure is CancellationException || messages != beforeRequest) throw failure
                        if (videoBridge?.fallBackAfterVideoRejection(failure) == true) {
                            requestModel()
                        } else if (ModelAbility.TOOL in model.abilities &&
                            toolsInternal.any { it.name == "tool_output_read" } &&
                            (failure.isContextLimitError() || failure.isRequestTooLarge())
                        ) {
                            try {
                                requestModel(recoverToolOutputs = true)
                            } catch (_: NoToolOutputRecovery) {
                                throw failure
                            }
                        } else {
                            throw failure
                        }
                    }
                    if (!steered) delivery?.let { subAgentRegistry.acknowledge(it) }
                } catch (t: Throwable) {
                    if (previewRequest != null) throw t
                    // CancellationException is honoured verbatim — stopGeneration has its
                    // own cancelToolByUser path that marks tools cancelled. We only need
                    // to handle non-cancel failures here.
                    if (t !is CancellationException) {
                        // Server 5xx, JSON parse failure, OOM during chunk-merge, etc. Without
                        // this transition, any tool already at Auto/Pending in the just-built
                        // assistant message is stranded — the next user turn replays the
                        // conversation with tool parts in an in-between state and downstream
                        // filtering misbehaves. We mark them Denied with a generation_failed
                        // envelope so the shape is deterministic on replay.
                        val lastMsg = messages.lastOrNull()
                        if (lastMsg != null) {
                            val newParts = lastMsg.parts.finishFailedTools(
                                "${t.javaClass.simpleName}: ${t.message.orEmpty()}"
                            )
                            messages = messages.dropLast(1) + lastMsg.copy(parts = newParts)
                        }
                        // A failed reply is over: stamp finishedAt so it is not mistaken for
                        // the unfinished front half of an interjection (finishedAt == null is
                        // that marker, see groupAutomaticCompactionMessages). Without this,
                        // "failed reply + 继续 + next reply" rendered as one merged message.
                        messages = messages.markFailedTurnFinished()
                        if (lastMsg != null) {
                            send(GenerationChunk.Messages(messages))
                        }
                    } else {
                        // Never suspend a final send after downstream cancellation: a full
                        // channel plus NonCancellable can keep stopGeneration.join waiting forever.
                        // Transformer cleanup is best-effort and bounded.
                        try {
                            finalizeCancelledGeneration {
                                messages = messages.visualTransforms(
                                    transformers = outputTransformers,
                                    context = context,
                                    model = model,
                                    assistant = assistant,
                                    settings = settings
                                )
                                messages = messages.onGenerationFinish(
                                    transformers = outputTransformers,
                                    context = context,
                                    model = model,
                                    assistant = assistant,
                                    settings = settings
                                )
                                if (messages.isNotEmpty()) {
                                    messages = messages.slice(0 until messages.lastIndex) + messages.last().copy(
                                        finishedAt = Clock.System.now()
                                            .toLocalDateTime(TimeZone.currentSystemDefault())
                                    )
                                }
                                trySend(GenerationChunk.Messages(messages))
                            }
                        } catch (finalizeError: Throwable) {
                            Log.w(TAG, "generateText: cancellation finalize failed, stop proceeds without it", finalizeError)
                        }
                    }
                    throw t
                } finally {
                    delivery?.let { subAgentRegistry.release(it) }
                }
                if (!steered) {
                    deliveredRepeatReminders.addAll(queuedRepeatReminders)
                    queuedRepeatReminders.clear()
                }
                // 正文流完后先接收插话，避免旧指令的工具先弹出审批或开始执行。
                if (steered || hasPendingSteer()) {
                    steered = true
                    // 插话打断：清除未启动的工具草稿，保留空节点以维持索引；
                    // 保留已有正文和思考（不 finalize，不出操作栏）。
                    messages = messages.trimSteeredTail()
                }
                if (messages.lastOrNull()?.role == MessageRole.ASSISTANT) {
                    messages = messages.visualTransforms(
                        transformers = outputTransformers,
                        context = context,
                        model = model,
                        assistant = assistant,
                        settings = settings
                    )
                    // onGenerationFinish 负责关闭进行中的 part（reasoning 的思考计时等），
                    // 插话打断时也必须跑，否则前半的思考块会一直显示“思考中”。
                    messages = messages.onGenerationFinish(
                        transformers = outputTransformers,
                        context = context,
                        model = model,
                        assistant = assistant,
                        settings = settings
                    )
                    send(GenerationChunk.Messages(messages))
                }

                if (steered) {
                    // 插话已入队：跳过本 step 的工具分支，下一 step 会 drain 并重新请求。
                    continue
                }

                val toolCalls = messages.last().getTools().filter { !it.isExecuted }
                if (toolCalls.isEmpty()) {
                    // Catch a late arrival during the suspending output transforms above.
                    if (hasPendingSteer()) continue
                    answerFinished = true
                    // 整轮正常完结：无后续工具调用且未被插话打断，在此处标记最终完成时间并通知 UI。
                    // 有未执行工具或等待用户审批时保持 finishedAt == null，避免多 step 交互中提前出现操作栏与双气泡分裂。
                    if (!steered && messages.lastOrNull()?.role == MessageRole.ASSISTANT) {
                        messages = messages.dropLast(1) + messages.last().copy(
                            finishedAt = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
                        )
                        send(GenerationChunk.Messages(messages))
                    }
                    // no tool calls, break
                    break
                }

                // Imperative loop (was .map) so we can call the suspending
                // [isToolAutoApproved] FRESH per-tool, not from a frozen pre-resolved set.
                // Without this, a grant landing between the pre-resolve and the .map
                // (user taps Always-Allow on tool X mid-iteration) gets ignored — X
                // flips to Pending and a duplicate prompt is emitted even though X is
                // now persisted-approved.
                var hasPendingApproval = false
                val updatedTools = ArrayList<UIMessagePart.Tool>(toolCalls.size)
                for (tool in toolCalls) {
                    val toolDef = toolsInternal.find { it.name == tool.toolName }
                    // HARDLINE check: destructive command patterns (rm -rf /, mkfs,
                    // fork bomb, …) are blocked unconditionally — even "Always Allow"
                    // can't override. We check BEFORE the auto-approval lookup so a
                    // permanently-allowed termux/ssh tool still can't smuggle one of
                    // these through. Result: tool is marked Denied with the hardline
                    // reason, the regular Denied branch downstream emits an error
                    // envelope to the model without executing.
                    val hardlineReason = com.clma.app.data.ai.tools
                        .HardlineCommandGuard.checkTool(tool.toolName, tool.input, allowSshPower = true)
                    val peerTurn = conversationId?.let {
                        PeerToolPolicy.isPeer(it)
                    } == true
                    val peerDenied = peerTurn && (!PeerToolPolicy.allows(tool.toolName) ||
                        toolDef != null && (enforceBotApproval || toolDef.needsApproval(tool.inputAsJson())) &&
                        !isToolAutoApproved(tool.toolName))
                    val transformed = when {
                        finalSummaryStep -> tool.copy(approvalState = ToolApprovalState.Denied(
                            "subagent_final_summary: tool budget reserved for the final text reply"
                        ))
                        peerDenied -> tool.copy(approvalState = ToolApprovalState.Denied(
                            "peer_tool_denied: not read-only or requires human approval"
                        ))
                        hardlineReason != null && tool.approvalState is ToolApprovalState.Auto -> {
                            Log.w(TAG, "hardline-blocked ${tool.toolName}: $hardlineReason")
                            tool.copy(approvalState = ToolApprovalState.Denied(
                                "blocked by safety floor (hardline): $hardlineReason. " +
                                    "This command cannot run via the agent under any " +
                                    "circumstances. If the user genuinely needs it, they " +
                                    "should run it themselves in a terminal outside the agent."
                            ))
                        }
                        // Bot routine runs (HeadlessConversations.markParkable): a tool that needs
                        // a person parks the run on an approval card instead of being refused.
                        // The worker sees the Pending tool, saves the run and notifies the user;
                        // their answer re-queues it. Plain headless runs keep the refusals below.
                        tool.approvalState is ToolApprovalState.Auto &&
                            conversationId != null &&
                            com.clma.app.data.ai.tools.HeadlessConversations.canParkForApproval(conversationId) &&
                            com.clma.app.data.ai.tools.HeadlessToolApprovalPolicy
                                .needsHumanToRun(tool.toolName, tool.input) -> {
                            hasPendingApproval = true
                            tool.copy(approvalState = ToolApprovalState.Pending)
                        }
                        com.clma.app.data.ai.tools.HardlineCommandGuard
                            .requiresSshPowerApproval(tool.toolName, tool.input) &&
                            tool.approvalState is ToolApprovalState.Auto -> {
                            val headless = conversationId?.let {
                                com.clma.app.data.ai.tools.HeadlessConversations.shouldAutoApprove(it)
                            } ?: false
                            if (headless) {
                                tool.copy(approvalState = ToolApprovalState.Denied(
                                    "SSH power operation requires per-call approval; no approval channel is available."
                                ))
                            } else {
                                hasPendingApproval = true
                                tool.copy(approvalState = ToolApprovalState.Pending)
                            }
                        }
                        com.clma.app.connectors.ConnectorWriteApproval.requiresApproval(tool.toolName) &&
                            tool.approvalState is ToolApprovalState.Auto -> {
                            if (conversationId == null || com.clma.app.data.ai.tools.HeadlessConversations
                                    .isHeadless(conversationId)
                            ) {
                                tool.copy(approvalState = ToolApprovalState.Denied(
                                    "Connector writes require a fresh per-call human approval; unavailable headless."
                                ))
                            } else {
                                hasPendingApproval = true
                                tool.copy(approvalState = ToolApprovalState.Pending)
                            }
                        }
                        // Bot policy also covers tools that come without an approval gate.
                        toolDef != null && (toolDef.needsApproval(tool.inputAsJson()) ||
                            (enforceBotApproval && !peerTurn)) &&
                            tool.approvalState is ToolApprovalState.Auto -> {
                            // Fresh per-tool auto-approval check (was a frozen pre-
                            // resolved set). Costs a DataStore.first() per tool but tools
                            // are typically <5 per turn so the latency is negligible, and
                            // freshness matters for the YOLO toggle / mid-iteration grants.
                            if (isToolAutoApproved(tool.toolName)) {
                                tool  // leave as Auto so the executor runs it without prompting
                            } else if (enforceBotApproval && conversationId != null &&
                                com.clma.app.data.ai.tools.HeadlessConversations.shouldAutoApprove(conversationId) &&
                                !com.clma.app.data.ai.tools.HeadlessConversations.canParkForApproval(conversationId)
                            ) {
                                tool.copy(approvalState = ToolApprovalState.Denied(
                                    context.getString(com.clma.app.R.string.bot_settings_headless_denied),
                                ))
                            } else {
                                hasPendingApproval = true
                                tool.copy(approvalState = ToolApprovalState.Pending)
                            }
                        }
                        // State is Pending -> keep waiting
                        tool.approvalState is ToolApprovalState.Pending -> {
                            hasPendingApproval = true
                            tool
                        }

                        else -> tool
                    }
                    updatedTools.add(transformed)
                }

                // If any tools were updated to Pending, update the message and break
                if (updatedTools != toolCalls) {
                    val lastMessage = messages.last()
                    val updatedParts = lastMessage.parts.map { part ->
                        if (part is UIMessagePart.Tool) {
                            updatedTools.find { it.toolCallId == part.toolCallId } ?: part
                        } else {
                            part
                        }
                    }
                    messages = messages.dropLast(1) + lastMessage.copy(parts = updatedParts)
                    send(GenerationChunk.Messages(messages))
                }

                // If there are pending approvals, break and wait for user
                if (hasPendingApproval) {
                    Log.i(TAG, "generateText: waiting for tool approval")
                    break
                }

                toolsToProcess = updatedTools
            } else {
                // Resuming after user interaction - use the resumable tools, plus any Auto
                // sibling from the same step that never executed because the step broke early
                // on a Pending tool (#107).
                toolsToProcess = resumableToolsIncludingUnexecutedAuto(messages.last().getTools())
                Log.i(TAG, "generateText: resuming with ${toolsToProcess.size} resumable tools")
            }

            // Handle tools (execute approved tools, handle denied tools)
            if (toolsToProcess.isNotEmpty()) onTurnOutput()
            val executedTools = arrayListOf<UIMessagePart.Tool>()
            val resultFingerprints = mutableMapOf<String, String>()
            // 工具执行期同样要能被打断：一个工具跑几十秒时，chunk 驱动的检查根本不会触发。
            // 命中插话后本轮剩余工具一律不再执行，但都必须落下一条结果 —— 没有结果的
            // tool_call 是 dangling call，provider 会拒绝下一次请求。
            var steerAbortedTools = false
            toolsToProcess.forEach { tool ->
                turnEvents.append(TurnEvent.ToolCalled(tool.toolCallId, tool.toolName))
                // Also covers resumed calls: no tool body may run in the summary step.
                if (finalSummaryStep) {
                    executedTools += tool.copy(
                        approvalState = ToolApprovalState.Denied("subagent_final_summary"),
                        output = listOf(UIMessagePart.Text("{\"error\":\"subagent_final_summary\"}")),
                    )
                    return@forEach
                }
                if (!steerAbortedTools && hasPendingSteer()) {
                    steerAbortedTools = true
                    Log.i(TAG, "generateText: user steer during tool execution, skipping the remaining tools")
                }
                if (steerAbortedTools) {
                    executedTools += tool.copy(
                        output = listOf(
                            UIMessagePart.Text(
                                json.encodeToString(
                                    buildJsonObject {
                                        put(
                                            "error",
                                            JsonPrimitive(
                                                "tool_interrupted_by_user_steer: the user sent a new message " +
                                                    "before this tool ran, so it was NOT executed and there is no " +
                                                    "result. Do not assume any output; re-plan around the new " +
                                                    "instruction."
                                            )
                                        )
                                    }
                                )
                            )
                        )
                    )
                    return@forEach
                }
                if (conversationId?.let { PeerToolPolicy.isPeer(it) } == true &&
                    !PeerToolPolicy.allows(tool.toolName)
                ) {
                    executedTools += tool.copy(output = listOf(UIMessagePart.Text(
                        "{\"error\":\"peer_tool_denied\"}"
                    )))
                    return@forEach
                }
                when (tool.approvalState) {
                    is ToolApprovalState.Denied -> {
                        // Tool was denied by user
                        val reason = (tool.approvalState as ToolApprovalState.Denied).reason
                        executedTools += tool.copy(
                            output = listOf(
                                UIMessagePart.Text(
                                    json.encodeToString(
                                        buildJsonObject {
                                            put(
                                                "error",
                                                JsonPrimitive(
                                                    if (tool.generationFailure != null) tool.interruptionResult()
                                                    else "Tool execution denied. Reason: ${reason.ifBlank { "No reason provided" }}"
                                                )
                                            )
                                        }
                                    )
                                )
                            )
                        )
                    }

                    is ToolApprovalState.Answered -> {
                        // Tool was answered by user (e.g., ask_user / request_secret).
                        // Scrub secret-shaped keys from the stored tool input as well.
                        val answer = (tool.approvalState as ToolApprovalState.Answered).answer
                        executedTools += tool.copy(
                            input = redactSecrets(tool.inputAsJson()).toString(),
                            output = listOf(
                                UIMessagePart.Text(answer)
                            )
                        )
                    }

                    is ToolApprovalState.Pending -> {
                        // Should not reach here, but just in case
                    }

                    else -> {
                        // Auto or Approved - execute the tool.
                        //
                        // Defence-in-depth HARDLINE re-check: the primary check at line ~442
                        // only runs when approvalState is Auto (the generation step that just
                        // proposed the tool). On the resume path (pendingTools branch above)
                        // tools arrive here with state=Approved and skip that block entirely.
                        // Re-check here so that a hardline-matched tool persisted in Approved
                        // state from an old DB row (pre-hardline schema, direct DB edit) can
                        // never execute via the resume path.
                        val resumeHardlineReason = com.clma.app.data.ai.tools
                            .HardlineCommandGuard.checkTool(
                                tool.toolName,
                                tool.input,
                                // A person approved it: either an interactive chat, or a parked
                                // Bot routine whose card the user answered.
                                allowSshPower = tool.approvalState is ToolApprovalState.Approved &&
                                    (conversationId?.let {
                                        !com.clma.app.data.ai.tools.HeadlessConversations.shouldAutoApprove(it) ||
                                            com.clma.app.data.ai.tools.HeadlessConversations.canParkForApproval(it)
                                    } ?: true),
                            )
                        if (resumeHardlineReason != null) {
                            Log.w(TAG, "generateText: resume-path hardline re-check blocked ${tool.toolName}: $resumeHardlineReason")
                            executedTools += tool.copy(
                                output = listOf(
                                    UIMessagePart.Text(
                                        json.encodeToString(buildJsonObject {
                                            put("error", JsonPrimitive(
                                                "blocked by safety floor (hardline): $resumeHardlineReason. " +
                                                    "This command cannot run via the agent under any circumstances."
                                            ))
                                        })
                                    )
                                )
                            )
                            return@forEach
                        }

                        // T-10 / (9) — headless auto-approval floor. A conversation registered
                        // via HeadlessConversations.mark() (cron / sub-agent / skill-tester /
                        // external-automation) has NO approval channel, so ChatService's
                        // isToolAutoApproved hands it every tool. That must not extend to the
                        // tools the user reserved for a per-call confirmation, nor to the ones
                        // that capture the user's surroundings. The refusal cannot be a plain
                        // "not approved": that flips the tool to Pending and the loop below
                        // breaks waiting for an answer that can never come. Emit an envelope
                        // instead — the same shape as the hardline floor above — so the model
                        // sees a structured refusal and can pivot. Sitting here rather than in
                        // the approval lookup is deliberate: it also covers the resume path,
                        // where tools arrive already Approved.
                        val headlessRefusal = com.clma.app.data.ai.tools.HeadlessToolApprovalPolicy
                            .refusalEnvelopeFor(
                                toolName = tool.toolName,
                                // A parked Bot routine call the user approved on its card runs.
                                headless = conversationId?.let { id ->
                                    com.clma.app.data.ai.tools.HeadlessConversations
                                        .shouldAutoApprove(id) &&
                                        !(tool.approvalState is ToolApprovalState.Approved &&
                                            com.clma.app.data.ai.tools.HeadlessConversations.canParkForApproval(id))
                                } ?: false,
                            )
                        if (headlessRefusal != null) {
                            Log.w(TAG, "generateText: ${tool.toolName} refused — headless conversation has no approval channel")
                            executedTools += tool.copy(
                                output = listOf(UIMessagePart.Text(headlessRefusal))
                            )
                            return@forEach
                        }

                        // Loop-guard: check whether the model has already called this exact
                        // tool with the same args multiple times in this turn. Refuse a
                        // repeat run and inject a "loop_detected" envelope so the model has
                        // to pivot to a different approach. Cost safety net.
                        val signature = loopGuardSignature(tool.toolName, tool.input)
                        // "This turn" = since the most recent user message. Earlier
                        // identical calls in PREVIOUS turns aren't the model flailing
                        // now — they're history, and counting them produces a confusing
                        // "you already called this 3 times in this turn" envelope after
                        // a single fresh call.
                        val turnStartIndex = messages.indexOfLast { it.role == MessageRole.USER }
                        val turnSlice = messages.subList(
                            (turnStartIndex + 1).coerceAtLeast(0),
                            messages.size
                        )
                        // Flatten this turn's executed tool calls in chronological order. The
                        // epoch ms (for the freshness-TTL bypass) comes from the parent
                        // message's finish/create time, matching the prior inline behaviour.
                        //
                        // The ledger is authoritative: `messages` stops holding this turn's
                        // earlier calls as soon as a mid-turn compaction replaces it with a
                        // summary, which is exactly when the guard is needed most. Anything
                        // still visible in `messages` but missing from the ledger (a resumed
                        // tool call, a steer-injected message) is merged on top.
                        val visibleCalls = turnSlice.flatMap { msg ->
                            val epochMs = (msg.finishedAt ?: msg.createdAt)
                                .toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds()
                            msg.parts.filterIsInstance<UIMessagePart.Tool>()
                                .filter { it.isExecuted }
                                .map {
                                    PriorToolCall(
                                        it.toolName,
                                        loopGuardSignature(it.toolName, it.input),
                                        epochMs,
                                        toolResultFingerprint(it.output),
                                        it.executionStartedAt != null,
                                    )
                                }
                        }
                        val priorCalls = mergePriorCalls(executedThisTurn, visibleCalls)
                        val loopDecision = LoopGuard.evaluate(
                            priorCalls = priorCalls,
                            toolName = tool.toolName,
                            signature = signature,
                            nowMs = System.currentTimeMillis(),
                            threshold = if (tool.toolName == COMPACT_CONTEXT_TOOL_NAME) {
                                COMPACT_CONTEXT_REPEAT_THRESHOLD
                            } else {
                                LOOP_GUARD_REPEAT_THRESHOLD
                            },
                        )
                        val priorOccurrences = loopDecision.priorOccurrences
                        RepeatBreaker.grade(loopDecision, loopGuardTripCount + 1)?.let {
                            if (it !in deliveredRepeatReminders) queuedRepeatReminders.add(it)
                        }
                        if (loopDecision.block) {
                            loopGuardTripCount++
                            val (errorType, recoveryMsg) = if (loopDecision.blockReason == LoopBlockReason.CONSECUTIVE_SEARCH_EXHAUSTED) {
                                "search_loop_detected" to (
                                    "You have executed $priorOccurrences consecutive search queries in this turn without any operational progress. " +
                                        "Stop searching. Do not retry searching with different keywords. Either: (a) summarize what you have found so far, " +
                                        "(b) ask the user directly for missing details or clarification, or (c) take concrete operational actions."
                                )
                            } else {
                                "loop_detected" to (
                                    "You have already called ${tool.toolName} with identical arguments " +
                                        "${priorOccurrences} time(s) in this turn without making progress. " +
                                        "Stop retrying. Either: (a) change the args meaningfully, (b) try a " +
                                        "different tool that addresses the underlying request, or (c) hand " +
                                        "back to the user with what you have so far. Examples: for 'search " +
                                        "X in chrome' use open_url(\"https://www.google.com/search?q=X\") " +
                                        "instead of fighting Chrome's URL bar via set_text; for terminal " +
                                        "tasks use termux_run_command instead of typing into Termux."
                                )
                            }
                            GenerationDiagnostics.guard(diagnosticRun, stepIndex, loopGuardTripCount, priorOccurrences)
                            Log.w(TAG, "generateText: loop-guard tripped ($errorType, $priorOccurrences occurrences, trip #$loopGuardTripCount this turn)")
                            executedTools += tool.copy(
                                output = listOf(
                                    UIMessagePart.Text(
                                        json.encodeToString(
                                            buildJsonObject {
                                                put("error", JsonPrimitive(errorType))
                                                put("recovery", JsonPrimitive(recoveryMsg))
                                            }
                                        )
                                    )
                                )
                            )
                            // Skip the actual execution. The next generation step will see
                            // this envelope and (if the model is well-prompted by the skill
                            // docs) will pivot to a different approach.
                            return@forEach
                        }
                        // Pre-parse args BEFORE the runCatching block so we can surface a
                        // clean structured envelope when the LLM provider truncates the
                        // streaming response mid-string (max_tokens hit, network drop, etc.).
                        // Without this, kotlinx.serialization's raw exception message —
                        // which includes the entire failed input — lands in the LLM-facing
                        // `detail` field, can be thousands of tokens, and the model often
                        // retries the same too-big call.
                        val parsedArgs = runCatching {
                            json.parseToJsonElement(tool.input.ifBlank { "{}" })
                        }
                        if (parsedArgs.isFailure) {
                            val cause = parsedArgs.exceptionOrNull()
                            Log.w(TAG, "tool ${tool.toolName} args failed to parse (likely truncated stream)", cause)
                            executedTools += tool.copy(
                                output = listOf(
                                    UIMessagePart.Text(
                                        json.encodeToString(buildJsonObject {
                                            put("error", JsonPrimitive("invalid_tool_args"))
                                            put(
                                                "detail",
                                                JsonPrimitive(
                                                    (cause?.message ?: cause?.javaClass?.simpleName ?: "json_parse_failed")
                                                        .take(200)
                                                ),
                                            )
                                            put(
                                                "recovery",
                                                JsonPrimitive(
                                                    "Tool args JSON failed to parse — most often the provider's " +
                                                        "stream was cut off mid-string by max_tokens or a network drop. " +
                                                        "Retry with a shorter call. For long payloads (e.g. a 4000-char " +
                                                        "message), split into multiple smaller tool calls or shrink the " +
                                                        "content."
                                                ),
                                            )
                                            put(
                                                "exception",
                                                JsonPrimitive(cause?.javaClass?.simpleName ?: "JsonParseException"),
                                            )
                                        })
                                    )
                                )
                            )
                            return@forEach
                        }
                        // Resolve the tool def BEFORE the runCatching block, same reason as
                        // parsedArgs above: this is not a random tool-body throw, so it gets
                        // its own structured envelope naming exactly what was called and what
                        // was actually available — rather than the generic 500-char-capped
                        // exception message the runCatching/.onFailure below produces (#88:
                        // this is the self-diagnosing surface for a server that connects and
                        // lists tools but contributes zero entries to the dispatch list, e.g.
                        // a newly mcp_add-ed server never enabled for this assistant).
                        val toolDef = toolsInternal.find { toolDef -> toolDef.name == tool.toolName }
                        if (toolDef == null) {
                            // P2-05 — the name may simply be catalogued but not opened yet. Answering
                            // with the real schema turns a dead end into a one-step recovery: the
                            // model opens it (or calls it with the exact parameters below) and the
                            // next step of THIS turn can run it.
                            val unloadedSchema = unloadedToolSchema?.invoke(tool.toolName)
                            if (unloadedSchema != null) {
                                Log.w(TAG, "tool ${tool.toolName} called while unloaded; returning its schema")
                                executedTools += tool.copy(
                                    output = listOf(
                                        UIMessagePart.Text(
                                            json.encodeToString(buildJsonObject {
                                                put("error", JsonPrimitive("tool_not_loaded"))
                                                put(
                                                    "detail",
                                                    JsonPrimitive("Tool '${tool.toolName}' exists in the tool catalog but was not activated, so this call did NOT execute. Nothing ran."),
                                                )
                                                put("tool", json.parseToJsonElement(unloadedSchema))
                                                put(
                                                    "recovery",
                                                    JsonPrimitive("Call tool_open with names=[\"${tool.toolName}\"] and retry, or retry now with exactly the parameters described in `tool`. Activation lands on your next step — the same turn continues."),
                                                )
                                            })
                                        )
                                    )
                                )
                                return@forEach
                            }
                            Log.w(TAG, "tool ${tool.toolName} not found among ${toolsInternal.size} tools available this turn")
                            executedTools += tool.copy(
                                output = listOf(
                                    UIMessagePart.Text(
                                        json.encodeToString(buildJsonObject {
                                            put("error", JsonPrimitive("tool_not_found"))
                                            put(
                                                "detail",
                                                JsonPrimitive("Tool '${tool.toolName}' was called but is not among the tools available this turn."),
                                            )
                                            put(
                                                "tools_available_this_turn",
                                                JsonPrimitive(toolsInternal.joinToString(", ") { it.name }.take(1500)),
                                            )
                                        })
                                    )
                                )
                            )
                            return@forEach
                        }
                        runCatching {
                            val args = parsedArgs.getOrThrow()
                            // Mark the tool as "execution started" BEFORE actually running.
                            // ChatService persists this when it sees the chunk so a process
                            // kill between mark-and-output leaves a clear breadcrumb on disk:
                            // on replay we'll see Approved + executionStartedAt + empty output
                            // and refuse to silently re-run. The mark survives via the
                            // existing emit-and-persist plumbing — see ChatService chunk
                            // handler's needsImmediatePersist branch.
                            val toolStartedAt = System.nanoTime()
                            val markedTool = tool.copy(executionStartedAt = System.currentTimeMillis())
                            run {
                                val lastMsg = messages.lastOrNull()
                                if (lastMsg != null) {
                                    val markedParts = lastMsg.parts.map { p ->
                                        if (p is UIMessagePart.Tool && p.toolCallId == tool.toolCallId) markedTool else p
                                    }
                                    messages = messages.dropLast(1) + lastMsg.copy(parts = markedParts)
                                    send(GenerationChunk.Messages(messages))
                                }
                            }
                            // Hard-cap individual tool execution at the remaining wall-clock
                            // budget so a single tool with its OWN long timeout (camera 5min,
                            // ssh_exec timeout_seconds=300) can't carry the turn past the
                            // global ${ToolRuntimeLimits.turnBudgetMs}ms cap. If the budget is
                            // already blown when we start the tool, return a structured
                            // wall-clock envelope instead of even attempting.
                            val remainingMs = ToolRuntimeLimits.turnBudgetMs -
                                (android.os.SystemClock.elapsedRealtime() - turnStartMs)
                            val result = kotlinx.coroutines.withContext(
                                com.clma.app.data.ai.tools.ToolCallId(tool.toolCallId) +
                                    GenerationDiagnosticStep(diagnosticRun, stepIndex)
                            ) {
                                val running = CompletableDeferred<List<UIMessagePart>>()
                                val worker = launch {
                                    val started = trace?.takeIf { remainingMs > 0 }?.start()
                                    var interrupted = true
                                    var timedOut = false
                                    try {
                                        val output = if (remainingMs <= 0L) {
                                            Log.w(TAG, "generateText: ${toolDef.name} skipped — wall-clock budget already exceeded")
                                            listOf(UIMessagePart.Text(json.encodeToString(buildJsonObject {
                                                put("error", JsonPrimitive("tool_cancelled_wall_clock"))
                                                put("detail", JsonPrimitive("turn budget exceeded before tool started"))
                                            })))
                                        } else if (assistant.enableToolExecutionRetry &&
                                            ToolExecutionRetryPolicy.isIdempotentReadOnly(toolDef.name, args)
                                        ) {
                                            executeReadOnlyToolWithRetry(
                                                toolDef = toolDef,
                                                args = args,
                                                turnStartMs = turnStartMs,
                                                firstAttemptRemainingMs = remainingMs,
                                            )
                                        } else {
                                            withTimeoutOrNull(remainingMs) {
                                                com.clma.app.connectors.ConnectorWriteApproval.execute(
                                                    tool = toolDef,
                                                    args = args,
                                                    conversationId = conversationId?.toString(),
                                                    toolCallId = tool.toolCallId,
                                                    approved = tool.approvalState is ToolApprovalState.Approved,
                                                    headless = conversationId == null ||
                                                        com.clma.app.data.ai.tools.HeadlessConversations.isHeadless(conversationId) &&
                                                        !com.clma.app.data.ai.tools.HeadlessConversations.canParkForApproval(conversationId),
                                                )
                                            } ?: run {
                                                timedOut = true
                                                Log.w(TAG, "generateText: ${toolDef.name} cancelled — wall-clock budget exhausted mid-execution")
                                                listOf(UIMessagePart.Text(json.encodeToString(buildJsonObject {
                                                    put("error", JsonPrimitive("tool_cancelled_wall_clock"))
                                                    put(
                                                        "detail",
                                                        JsonPrimitive("tool execution exceeded the ${ToolRuntimeLimits.turnBudgetMs / 1000}s turn budget")
                                                    )
                                                })))
                                            }
                                        }
                                        interrupted = timedOut
                                        running.complete(output)
                                    } catch (failure: Throwable) {
                                        running.completeExceptionally(failure)
                                    } finally {
                                        if (started != null) trace?.finish(toolDef.name, false, started, interrupted)
                                    }
                                }
                                try {
                                    var published: String? = null
                                    while (isActive && !running.isCompleted) {
                                        val snapshot = toolDef.progress?.let { runCatching { it() }.getOrNull() }
                                        val lastMsg = messages.lastOrNull()
                                        if (snapshot != null && snapshot != published && lastMsg != null) {
                                            published = snapshot
                                            val meta = kotlinx.serialization.json.Json.parseToJsonElement(snapshot) as? kotlinx.serialization.json.JsonObject
                                            val updated = lastMsg.parts.map { part ->
                                                if (part is UIMessagePart.Tool &&
                                                    part.toolCallId == tool.toolCallId &&
                                                    part.output.isEmpty()
                                                ) part.copy(metadata = meta) else part
                                            }
                                            if (updated != lastMsg.parts) {
                                                messages = messages.dropLast(1) + lastMsg.copy(parts = updated)
                                                send(GenerationChunk.Messages(messages))
                                            }
                                        }
                                        if (running.isCompleted) break
                                        delay(1_000)
                                    }
                                    worker.join()
                                    running.await()
                                } finally {
                                    worker.cancel()
                                }
                            }
                            val toolDurationMs = (System.nanoTime() - toolStartedAt) / 1_000_000
                            resultFingerprints[tool.toolCallId] = toolResultFingerprint(result)
                            val adjustedResult = if (loopDecision.softNudge != null) {
                                result + UIMessagePart.Text(
                                    json.encodeToString(
                                        buildJsonObject {
                                            put("notice", JsonPrimitive("soft_nudge"))
                                            put("message", JsonPrimitive(loopDecision.softNudge))
                                        }
                                    )
                                )
                            } else {
                                result
                            }
                            // Upstream tool-output truncation: when the workspace shell is
                            // available, oversized text output is spilled to /tool_outputs/
                            // and replaced with a preview + read/grep instructions so the
                            // model can pull the full payload on demand instead of burning
                            // the context window.
                            val hasShellAccess = toolsInternal.any { it.name == "workspace_shell" }
                            // Persist a redacted copy of tool args so password/private_key never
                            // stay in conversation history (and thus never re-enter the next
                            // provider request even if a code path forgets to redact on encode).
                            val (output, truncated) = maybeTruncateToolOutput(
                                toolCallId = tool.toolCallId,
                                toolName = tool.toolName,
                                output = adjustedResult,
                                hasShellAccess = hasShellAccess,
                                hasOutputReader = toolsInternal.any { it.name == "tool_output_read" },
                                // Bot cost-saving fills in a default budget when the
                                // bot has none; classic assistants keep their own value.
                                maxTokens = ConversationGenerationPolicy.effectiveAssistant(assistant).toolResultMaxTokens,
                            )
                            Logging.log("GenerationDiag", "tool_result step=$stepIndex duration_ms=$toolDurationMs truncated=$truncated")
                            executedTools += markedTool.copy(
                                metadata = null,
                                input = redactSecrets(markedTool.inputAsJson()).toString(),
                                output = output,
                            )
                        }.onFailure {
                            // runCatching also captures CancellationException (e.g. the user
                            // pressed stop mid tool execution). That must propagate, not turn
                            // into a tool_failed envelope: a swallowed cancellation leaves a
                            // misleading tool_failed result instead of the clean
                            // cancelled-by-user one from cancelToolByUser, and the loop may
                            // wrongly continue to the next sibling tool. Same pattern as the
                            // catch above this runCatching block.
                            if (it is CancellationException) throw it
                            // Keep the model-facing envelope separate from diagnostic logs.
                            Log.w(TAG, "tool ${tool.toolName} threw: ${it.javaClass.simpleName}")
                            executedTools += tool.copy(
                                output = listOf(
                                    UIMessagePart.Text(
                                        json.encodeToString(
                                            buildJsonObject {
                                                put("error", JsonPrimitive("tool_failed"))
                                                put(
                                                    "detail",
                                                    // Cap at 500 chars so a tool that throws with
                                                    // a giant message (e.g. an OkHttp body dump or
                                                    // an echoed input arg) doesn't ship 8000+
                                                    // tokens back to the LLM on every failure.
                                                    JsonPrimitive((it.message ?: it.javaClass.simpleName).take(500)),
                                                )
                                                // Class name as a separate hint so the LLM can
                                                // distinguish validation (IllegalStateException /
                                                // IllegalArgumentException) from runtime issues.
                                                put(
                                                    "exception",
                                                    JsonPrimitive(it.javaClass.simpleName),
                                                )
                                            }
                                        )
                                    )
                                )
                            )
                        }
                    }
                }
            }

            if (executedTools.isEmpty()) {
                // No results to add (all tools were pending)
                break
            }

            // Update last message with executed tools (NOT create TOOL message)
            // Recorded before the projected request check gets a chance to swap `messages` for a
            // compacted history: from that point on the request no longer contains these
            // calls, so the ledger is the loop guard's only memory of them.
            executedTools.forEach { tool ->
                executedThisTurn += PriorToolCall(
                    toolName = tool.toolName,
                    signature = loopGuardSignature(tool.toolName, tool.input),
                    epochMs = System.currentTimeMillis(),
                    resultFingerprint = resultFingerprints[tool.toolCallId]
                        ?: toolResultFingerprint(tool.output),
                    executed = tool.executionStartedAt != null,
                )
                val reportedError = tool.output.filterIsInstance<UIMessagePart.Text>().any {
                    it.text.trimStart().startsWith('{') &&
                        (runCatching { json.parseToJsonElement(it.text) }.getOrNull() as? JsonObject)?.containsKey("error") == true
                }
                turnEvents.append(TurnEvent.ToolCompleted(
                    tool.toolCallId, tool.toolName, tool.executionStartedAt != null && !reportedError,
                ))
                GenerationDiagnostics.tool(diagnosticRun, stepIndex, tool.executionStartedAt != null)
            }
            val lastMessage = messages.last()
            val updatedParts = lastMessage.parts.map { part ->
                if (part is UIMessagePart.Tool) {
                    executedTools.find { it.toolCallId == part.toolCallId } ?: part
                } else part
            }
            messages = messages.dropLast(1) + lastMessage.copy(parts = updatedParts)
            send(
                GenerationChunk.Messages(
                    messages.transforms(
                        transformers = outputTransformers,
                        context = context,
                        model = model,
                        assistant = assistant,
                        settings = settings
                    )
                )
            )

            if (finalSummaryStep) break
        }
        } catch (failure: Throwable) {
            if (failure !is CancellationException) {
                turnEvents.append(TurnEvent.Failed("turn", "generation", false))
                Logging.log("GenerationDiag", "turn_failed error=${DiagnosticRedactor.text(failure.message.orEmpty()).take(2048)}", LogLevel.ERROR)
            }
            throw failure
        } finally {
            videoBridge?.close()
            turnEvents.append(TurnEvent.Finished(answerFinished))
            GenerationDiagnostics.turnSummary(
                diagnosticRun,
                answerFinished,
                turnEvents.summary(),
                android.os.SystemClock.elapsedRealtime() - turnStartMs,
            )
            trace?.save(traceResponseIds.orEmpty())
        }

    }
        .onStart {
            if (previewRequest != null) return@onStart
            // Reset per-turn navigation tracking and surface the overlay so the user
            // sees that automation is happening even when the agent runs from Telegram.
            AgentTurnTracker.reset()
            // Screen-automation observations are per-turn too: they are flushed to the app's
            // cold-memory playbook when the turn ends (ChatService.flushAutomationPlaybook).
            AutomationRecorder.reset()
            // Per-conversation: several chats can be generating at once, and the indicator must
            // stay up until the last of them ends (see AgentOverlay).
            AgentOverlay.show(context, conversationId)
        }
        .onCompletion {
            if (previewRequest != null) return@onCompletion
            AgentOverlay.hide(context, conversationId)
            handleAutoReturnAfterTurn()
            // Screen-automation screenshots are working artifacts: unless the model asked to
            // keep one (keep=true), drop the files now that the turn is over. Gated on the turn
            // having actually driven the screen, so a plain "take a screenshot" request keeps
            // its gallery copy. Either way the ledger is cleared, so a file remembered by a
            // non-automation turn can never be swept by a later automation turn.
            if (AgentTurnTracker.didAutomate()) {
                ScreenshotLedger.purge()
            } else {
                ScreenshotLedger.clear()
            }
        }
        .flowOn(Dispatchers.IO + Logging.correlationContext(LogCorrelation(conversationId ?: Uuid.random())))

    /**
     * If the agent navigated away from RikkaHub during this turn (launch_app / open_url) and
     * the user is still on that destination, bring RikkaHub back to the foreground so the
     * user is not stranded inside Chrome / Termux / etc. If the user manually switched apps
     * mid-turn, we skip the auto-return and surface a Toast explaining the safety behavior.
     */
    private fun handleAutoReturnAfterTurn() {
        if (!AgentTurnTracker.didNavigateAway()) return
        // Only auto-return when the agent actually drove the destination app via screen
        // automation (tap, click_node, set_text, swipe, scroll, global_action). A pure
        // "open Chrome and stay there" request is just launch_app + a text reply — yanking
        // the user back to RikkaHub in that case defeats the purpose of the request.
        if (!AgentTurnTracker.didAutomate()) return
        val destination = AgentTurnTracker.lastDestination()
        val currentForeground = RikkaAccessibilityService.instance
            ?.rootInActiveWindow?.packageName?.toString()

        val userSwitchedAway = destination != null
            && currentForeground != null
            && currentForeground != destination
            && currentForeground != context.packageName

        if (userSwitchedAway) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(
                    context.applicationContext,
                    "CLmA: skipped auto-return because you switched apps. (Safety feature)",
                    Toast.LENGTH_LONG
                ).show()
            }
            return
        }

        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            // startActivity throws ActivityNotFoundException / SecurityException —
            // both Exception. Catching Throwable here would also swallow JVM errors
            // (OOM, StackOverflowError); let those propagate.
            Log.w(TAG, "auto-return launch failed", e)
        }
    }

    private suspend fun generateInternal(
        assistant: Assistant,
        settings: Settings,
        systemAddendum: String? = null,
        coldMemoryIndex: String? = null,
        finalStepInstruction: String? = null,
        messages: List<UIMessage>,
        onUpdateMessages: suspend (List<UIMessage>) -> Unit,
        transformers: List<MessageTransformer>,
        model: Model,
        reasoningOverride: ReasoningLevel?,
        providerImpl: Provider<ProviderSetting>,
        provider: ProviderSetting,
        tools: List<Tool>,
        maxToolSteps: Int,
        isToolAutoApproved: suspend (String) -> Boolean,
        unloadedToolSchema: (suspend (String) -> String?)?,
        memories: List<AssistantMemory>,
        stream: Boolean,
        processingStatus: MutableStateFlow<String?> = MutableStateFlow(null),
        conversationSystemPrompt: String? = null,
        conversationId: Uuid? = null,
        conversationModeInjectionIds: Set<Uuid> = emptySet(),
        conversationLorebookIds: Set<Uuid> = emptySet(),
        workspaceCwd: String? = null,
        stepIndex: Int = 0,
        diagnosticRun: Long = 0L,
        continuationFromPartial: Boolean = false,
        interjectionAnchors: Set<Uuid> = emptySet(),
        /**
         * System notices to append after the conversation messages for THIS request only
         * (e.g. a background sub-agent's completion). They join `internalMessages` — the
         * request-only assembly that is never written back via [onUpdateMessages] — as
         * synthetic user messages, so they reach the model without ever rendering in the
         * chat page, persisting, or being embedded. Default empty: every existing caller
         * sends exactly what it sent before.
         */
        injectedNotices: List<String> = emptyList(),
        turnEvents: TurnEventLog,
        outputProjection: MicroCompaction,
        recoverToolOutputs: Boolean,
        requestTokenBudget: RequestTokenBudget,
        requestBudgetCheck: (suspend (List<UIMessage>, RequestTokenEstimate, Long) -> Boolean)?,
        previewRequest: (suspend (List<UIMessage>, RequestTokenEstimate) -> Unit)?,
        trace: ConversationTurnTrace?,
        // 每个 stream chunk 到达时检查是否有待处理的用户插话（见 generateText 的同名参数）。
        hasPendingSteer: () -> Boolean = { false },
        onTurnOutput: () -> Unit,
        isDeferredFailure: ((Throwable) -> Boolean)?,
        progressPrompt: String = "",
    ): Boolean? {
        // Null asks the caller to rebuild the projected request with a new history.
        // 本 step 是否被用户插话打断（SteerInterrupt）。调用方据此决定是否继续下一 step。
        var steered = false
        var inspectionMemoryPrompt = ""
        val dispatchNames = listOf("subagent_dispatch", "mission_dispatch")
        val availableDispatchNames = mutableListOf<String>()
        for (name in dispatchNames) {
            if (tools.any { it.name == name } || unloadedToolSchema?.invoke(name) != null) {
                availableDispatchNames += name
            }
        }
        // A conversation with no dispatch tools at all (headless cron / workflow / delegated
        // sub-agent, or an assistant with the Sub-agents group switched off) must be told the
        // capability is unavailable — not that an explicit user request could enable it.
        val dispatchProfile = settings.subAgentDispatchProfile
        val dispatchLine = if (availableDispatchNames.isNotEmpty()) {
            // Every posture registers the dispatch tools now, so the tool-discovery hint must be
            // available under NEVER too — otherwise an explicit user request could not find them
            // when the assistant uses on-demand tool loading. Under NEVER the hint is explicitly
            // gated on the user having asked, so it never becomes a nudge to delegate proactively.
            val hint = if (tools.any { it.name == "tool_search" }) {
                if (com.clma.app.subagent.SubAgentDispatchProfileRules
                        .allowsProactiveDispatch(dispatchProfile)
                ) {
                    " Discover and open the dispatch tools with tool_search/tool_open if not attached yet."
                } else {
                    " If the user explicitly asks for a sub-agent, open subagent_dispatch or " +
                        "mission_dispatch with tool_search/tool_open first."
                }
            } else ""
            com.clma.app.subagent.SubAgentDispatchProfileRules.dispatchGuidance(dispatchProfile) + hint
        } else {
            "Sub-agent dispatch: UNAVAILABLE — the dispatch tools are not exposed in this " +
                "conversation. Do all work inline."
        }
        val approvalLines = mutableListOf<String>()
        // NEVER keeps "Call directly; do not request an extra conversational confirmation"
        // out of the policy: under an on-demand posture that sentence would read as a nudge
        // to delegate. The tools still carry their own approval requirement.
        if (availableDispatchNames.isNotEmpty() &&
            com.clma.app.subagent.SubAgentDispatchProfileRules.allowsProactiveDispatch(dispatchProfile)
        ) {
            for (name in availableDispatchNames) {
                val approval = if (isToolAutoApproved(name)) "auto-approved by current policy"
                    else "app confirmation required on submission"
                approvalLines += "$name: $approval"
            }
        }
        val approvalLine = if (approvalLines.isEmpty()) "" else approvalLines.joinToString("; ") +
            ". Call directly; do not request an extra conversational confirmation. Safety constraints still apply."
        val runtimePolicy = RuntimePolicyPrompt.render(approvalLine, dispatchLine, maxToolSteps)
        // Conversation-level override replaces the assistant prompt when enabled.
        val effectiveSystemPrompt = if (assistant.allowConversationSystemPrompt && !conversationSystemPrompt.isNullOrBlank()) {
            conversationSystemPrompt
        } else {
            assistant.systemPrompt
        }
        val memoryPrompt = if (!assistant.isBot && assistant.enableMemory) buildMemoryPrompt(memories) else ""
        inspectionMemoryPrompt = memoryPrompt
        val requestBuildStartedAt = System.nanoTime()
        val toolPrompts = tools.map { tool -> tool.systemPrompt(model, messages) }
        val cacheSystemSections = if (PromptCacheDiagnostics.isEnabled()) PromptCacheSystemSections(mapOf(
            PromptCacheSystemSection.ASSISTANT to effectiveSystemPrompt,
            PromptCacheSystemSection.TOOLS to distinctToolPrompts(toolPrompts).joinToString("\n"),
            PromptCacheSystemSection.MEMORY to memoryPrompt,
            PromptCacheSystemSection.ADDENDUM to listOfNotNull(systemAddendum, coldMemoryIndex, finalStepInstruction)
                .filter { it.isNotBlank() }.joinToString("\n\n"),
            PromptCacheSystemSection.POLICY to runtimePolicy,
        ).filterValues { it.isNotBlank() }) else null
        val nativeResponsesCacheLayout = supportsNativeResponsesCacheLayout(
            provider, model.modelId, assistant.customBodies + model.customBodies,
        )
        val (stableSystem, volatileSystem, referenceTail) = systemPromptBuilder.buildRequestSections(
            provider = provider,
            assistantPrompt = effectiveSystemPrompt,
            memoryPrompt = memoryPrompt,
            toolPrompts = toolPrompts,
            systemAddendum = systemAddendum,
            coldMemoryIndex = coldMemoryIndex,
            policyPrompt = runtimePolicy,
            finalStepInstruction = finalStepInstruction,
            nativeResponsesCacheLayout = nativeResponsesCacheLayout,
        )
        val internalMessages = buildList {
            val systemParts = buildList {
                if (stableSystem.isNotBlank()) add(UIMessagePart.Text(stableSystem))
                // Middle slot, only when there is a real system prompt. Workspace reminders and
                // BEFORE injections land here so they sit after OpenRouter's first-block
                // breakpoint and before Claude's last-block breakpoint. Appending them to the
                // stable part rewrites the cached prefix. An empty slot with no other text
                // would invent a system message on requests that have none.
                if (stableSystem.isNotBlank() || volatileSystem.isNotBlank()) add(UIMessagePart.Text(""))
                if (volatileSystem.isNotBlank()) add(UIMessagePart.Text(volatileSystem))
            }
            if (systemParts.isNotEmpty()) {
                add(UIMessage(role = MessageRole.SYSTEM, parts = systemParts, isSynthetic = true))
            }
            // Keeps the fork's multi-part system assembly and tool-image ageing, on top of
            // upstream's isSynthetic marker (keeps this built-up system prompt out of
            // TemplateTransformer) and its stepped truncation (which now preserves
            // prompt caching instead of trimming one message at a time).
            // limitContext 是位置驱动的, 条数超限时会连开头的压缩摘要一起丢掉; 用保留
            // 前置合成消息的版本, 只对尾部原文限流。
            addAll(
                messages.limitContextPreservingLeadingSynthetic(assistant.contextMessageLimit)
                    .ageOldToolImages(batch = ConversationGenerationPolicy.imageAgingBatch(assistant))
                    .ageOldUserImages(batch = ConversationGenerationPolicy.imageAgingBatch(assistant))
            )
            // Cross-model continuation: when the previous model's generation failed
            // mid-stream and routing switched to this model, append a synthetic user
            // instruction so the new model continues from the partial assistant text
            // instead of starting over. Request-only — never written back to messages.
            if (continuationFromPartial) {
                add(UIMessage(
                    role = MessageRole.USER,
                    parts = listOf(UIMessagePart.Text(CONTINUATION_INSTRUCTION)),
                    isSynthetic = true,
                ))
            }
            // System injections ride this request-only assembly for the same reason the
            // continuation instruction does: the model must see them, the conversation
            // must not keep them.
            injectedNotices.forEach { notice ->
                add(UIMessage(
                    role = MessageRole.USER,
                    parts = listOf(UIMessagePart.Text(notice)),
                    isSynthetic = true,
                ))
            }
        }.transforms(
            transformers = transformers,
            context = context,
            model = model,
            assistant = assistant,
            settings = settings,
            conversationModeInjectionIds = conversationModeInjectionIds,
            conversationLorebookIds = conversationLorebookIds,
            processingStatus = processingStatus,
            workspaceCwd = workspaceCwd,
        ).withInterjectionContinuationGuidance(interjectionAnchors)

        logPreSendStage(diagnosticRun, stepIndex, "transforms", requestBuildStartedAt)

        val canReadSavedOutputs = ModelAbility.TOOL in model.abilities && tools.any { it.name == "tool_output_read" }
        val sentTools = if (ModelAbility.TOOL in model.abilities) tools else emptyList()
        val budgetedRequest = RequestTokenBudget.ProjectedRequest(sentTools, provider)
        fun estimateRequest(request: List<UIMessage>): Int = budgetedRequest.tokens(request)
        suspend fun projectRequest(
            request: List<UIMessage>,
            pressure: MicroCompaction.RecentOutputPressure? = null,
            allowOverflowRecovery: Boolean = recoverToolOutputs,
        ): List<UIMessage> {
            val projectedMessages = if (!canReadSavedOutputs) {
                request
            } else {
                val outputDir = File(context.filesDir, FileFolders.TOOL_OUTPUTS)
                val projected = withContext(Dispatchers.IO) {
                    outputProjection.project(
                        request, inputBudget = null,
                        isReadable = { runCatching { ToolOutputReader.resolveSafeFile(outputDir, it).canRead() }.getOrDefault(false) },
                        recoverFromOverflow = allowOverflowRecovery,
                        trimPriorTurnOutputs = stepIndex == 0 && previewRequest == null && pressure == null && settings.enableAutoCompaction,
                        recentOutputPressure = pressure,
                        redactPreview = ::redactToolOutputText,
                    ) { id, text ->
                        spillToolOutput(ToolOutputNames.fileNameFor(id), redactToolOutputText(text))
                    }
                }
                if (allowOverflowRecovery && projected.newResults == 0) throw NoToolOutputRecovery()
                if (projected.newResults > 0) {
                    turnEvents.append(TurnEvent.CompactionStarted("tool_output_projection", request.size))
                    turnEvents.append(TurnEvent.CompactionFinished(projected.messages.size))
                }
                projected.messages
            }
            // Estimate and inject after tool-output projection so the reminder reports the
            // request that will actually be sent, not the stale raw tool outputs.
            // Append after transforms (which assume the system prompt is leading) and after the
            // complete history, so an update cannot invalidate retained history or split tool pairs.
            val withReferences = if (referenceTail == null) projectedMessages else projectedMessages + referenceTail
            val withProgress = injectProgressCard(withReferences, progressPrompt)
            val calibratedTokens = if (assistant.enableCompactContextTool) {
                val ids = preStreamMessages.map { it.id }
                requestTokenBudget.estimate(estimateRequest(withProgress), ids).inputTokens
            } else {
                null
            }
            return applyContextBudgetReminderAfterProjection(
                messages = withProgress,
                enabled = assistant.enableCompactContextTool,
                contextLength = settings.getEffectiveContextLength(model),
                reminderPercent = assistant.contextBudgetReminderPercent,
                calibratedTokens = calibratedTokens,
            )
        }

        val preStreamMessages = messages
        var messages: List<UIMessage> = preStreamMessages
        val params = TextGenerationParams(
            captureQuotaRefusal = isDeferredFailure != null,
            model = model,
            temperature = assistant.temperature,
            topP = assistant.topP,
            maxTokens = assistant.maxTokens,
            // Auto-retry is forced on: retrying a transient network failure is strictly better
            // than surfacing it as a dead error, so the switch was removed and the flag ignored.
            maxStreamRetries = settings.responseStreamMaxRetries,
            tools = tools,
            textToolCallParsing = settings.parseTextToolCalls,
            // An explicit composer choice is scoped to this turn. A sub-agent override
            // remains scoped to its run. Otherwise the saved model or assistant applies.
            reasoningLevel = reasoningOverride
                ?: conversationId?.let { ConversationReasoningOverrides.get(it) }
                ?: model.reasoningLevel
                ?: assistant.reasoningLevel,
            customHeaders = buildList {
                addAll(assistant.customHeaders)
                addAll(model.customHeaders)
            },
            customBody = buildList {
                addAll(assistant.customBodies)
                addAll(model.customBodies)
                // Relays that opted into speed tiers: forward service_tier on the request.
                // CodexProvider already injects it in withCodexParams — skip to avoid doubles.
                if (provider !is ProviderSetting.Codex && model.supportsSpeedTiers) {
                    model.serviceTier?.let { tier ->
                        if (none { it.key == "service_tier" }) {
                            add(CustomBody("service_tier", JsonPrimitive(tier)))
                        }
                    }
                }
                // Bot cost-saving: a stable per-conversation prompt_cache_key, official OpenAI
                // host only (see ConversationGenerationPolicy.promptCacheKey). A user-supplied one wins.
                ConversationGenerationPolicy.promptCacheKey(assistant, provider, conversationId)?.let { key ->
                    if (none { it.key == ConversationGenerationPolicy.PROMPT_CACHE_KEY_FIELD }) {
                        add(CustomBody(ConversationGenerationPolicy.PROMPT_CACHE_KEY_FIELD, JsonPrimitive(key)))
                    }
                }
            },
            sessionId = (conversationId ?: Uuid.random()).toString(),
            promptCacheDiagnosticPurpose = PromptCacheDiagnosticPurpose.CHAT,
            promptCacheSystemSections = cacheSystemSections,
            promptCacheFirstTurn = if (cacheSystemSections != null) {
                conversationId != null && stepIndex == 0 && !continuationFromPartial &&
                    preStreamMessages.singleOrNull { !it.isSynthetic }?.role == MessageRole.USER
            } else null,
            nativeResponsesCacheLayout = nativeResponsesCacheLayout,
        )
        val firstRequest = projectRequest(internalMessages)
        logPreSendStage(diagnosticRun, stepIndex, "projection", requestBuildStartedAt)

        val hardWindow = PreSendContextGuard.hardContextLimit(model, settings.getCatalogContextLength(model))
        val inputCapacity = modelInputCapacity(hardWindow, params.maxTokens)
        val historyIds = preStreamMessages.map { it.id }
        val byteLimit = PreSendContextGuard.defaultMaxRequestBytes()
        suspend fun estimateBytes(request: List<UIMessage>): Long = withContext(Dispatchers.IO) {
            PreSendContextGuard.rawRequestBytes(
                request, { url -> DocumentSizeEstimator.fileFromUrl(url)?.takeIf { it.isFile }?.length() },
                includeUiParts = false, inlineLimitKiB = settings.attachmentInlineLimitKiB,
            ) + budgetedRequest.toolBytes
        }
        fun enforceLimits(tokens: Int, bytes: Long) {
            if (bytes > byteLimit) throw RequestTooLargeException(context.getString(
                com.clma.app.R.string.chat_request_too_large_detail,
                (bytes / (1024 * 1024)).toString(), (byteLimit / (1024 * 1024)).toString(),
            ))
            if (PreSendContextGuard.projectedLimitExceeded(tokens, inputCapacity)) throw ProjectedContextLimitException(
                context.getString(com.clma.app.R.string.chat_page_context_over_limit, tokens.toString(), inputCapacity.toString()),
            )
        }
        val firstRequestTokens = estimateRequest(firstRequest)
        if (previewRequest != null) {
            previewRequest(firstRequest, requestTokenBudget.estimate(firstRequestTokens, historyIds))
            return false
        }
        val requestBytes = estimateBytes(firstRequest)
        logPreSendStage(diagnosticRun, stepIndex, "estimate", requestBuildStartedAt)
        val estimate = requestTokenBudget.estimate(firstRequestTokens, historyIds)
        if (requestBudgetCheck?.invoke(firstRequest, estimate, requestBytes) == true) return null

        // First let ChatService summarize eligible history once; then shed only enough recoverable
        // output to fit. Byte pressure is independent of the token trigger (e.g. media or CJK).
        val trigger = if (settings.enableAutoCompaction) {
            settings.automaticCompactionPolicy(model, assistant.maxTokens).triggerTokens
        } else null
        val followsTool = preStreamMessages.lastOrNull { !it.isSynthetic }?.getTools()?.any { it.isExecuted } == true
        suspend fun fitRequest(
            raw: List<UIMessage>, projected: List<UIMessage>, projectedTokens: Int, bytes: Long,
        ): Pair<List<UIMessage>, Int> {
            val before = requestTokenBudget.estimate(projectedTokens, historyIds).inputTokens
            val pressure = MicroCompaction.requestPressure(
                before, bytes, trigger.takeIf { followsTool }, inputCapacity, byteLimit,
            )
            var fitted = projected
            var fittedTokens = projectedTokens
            var fittedBytes = bytes
            if (pressure != null && settings.enableAutoCompaction && !recoverToolOutputs) {
                if (canReadSavedOutputs) {
                    fitted = projectRequest(raw, pressure)
                    fittedTokens = estimateRequest(fitted)
                    fittedBytes = estimateBytes(fitted)
                }
                val after = requestTokenBudget.estimate(fittedTokens, historyIds).inputTokens
                val outcome = when {
                    !canReadSavedOutputs -> "no_read_tool"
                    after >= before && fittedBytes >= bytes -> "no_reduction"
                    MicroCompaction.requestPressure(after, fittedBytes, trigger.takeIf { followsTool }, inputCapacity, byteLimit) != null ->
                        "still_above_threshold"
                    else -> "below_threshold"
                }
                Logging.log(
                    "GenerationDiag",
                    "tool_output_compaction step=$stepIndex trigger_tokens=$trigger " +
                        "before_estimated_tokens=$before after_estimated_tokens=$after " +
                        "before_bytes=$bytes after_bytes=$fittedBytes outcome=$outcome",
                )
            }
            enforceLimits(requestTokenBudget.estimate(fittedTokens, historyIds).inputTokens, fittedBytes)
            return fitted to fittedTokens
        }
        val (fittedRequest, fittedTokens) = fitRequest(internalMessages, firstRequest, firstRequestTokens, requestBytes)

        // Capture the first provider invocation rather than the arrival of its first content.
        // Transport retries and continuations belong to the same logical reply.
        var requestStartedAt: LocalDateTime? = null
        fun markRequestStarted() {
            if (requestStartedAt == null) {
                requestStartedAt = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
            }
        }
        try {
            if (stream) {
                var receivedMeaningfulOutput = false
                var receivedAnyChunk = false
                // U3 — a transport failure AFTER the model started writing used to end the turn
                // mid-sentence. The stream is now attempted in a loop that, in order: (1) asks the
                // model to continue from the partial text (up to MAX_STREAM_CONTINUATIONS times);
                // (2) if that is unavailable or also fails, restarts the whole request once from
                // the pre-stream snapshot. `everReceivedMeaningfulOutput` survives the per-attempt
                // reset so (2) still fires when a continuation attempt itself dies before writing.
                var everReceivedMeaningfulOutput = false
                var continuationsUsed = 0
                var restartedAfterPartial = false
                // A transport continuation still belongs to the same visible reply.
                val steerGate = StreamSteerGate(hasPendingSteer)
                while (true) {
                    receivedMeaningfulOutput = false
                    receivedAnyChunk = false
                    val (attemptMessages, attemptTokens) = if (continuationsUsed == 0) {
                        fittedRequest to fittedTokens
                    } else {
                        val raw = continuationRequestMessages(internalMessages, messages)
                        val projected = projectRequest(raw, allowOverflowRecovery = false)
                        fitRequest(raw, projected, estimateRequest(projected), estimateBytes(projected))
                    }
                    val attemptBudget = if (requestBudgetCheck != null) {
                        requestTokenBudget.startAttempt(attemptTokens, historyIds)
                    } else null
                    aiLoggingManager.recordGeneration(params, attemptMessages, stream = true, memoryPrompt = inspectionMemoryPrompt)
                    val attemptStartMessages = messages
                    // Text-degeneration guard: a model stuck emitting a wall of `**`
                    // (or any tiny repeated token) has no tool call for the loop guard to
                    // catch, so it previously ran until the user stopped it by hand.
                    val textGuard = TextDegenerationGuard()
                    var textDegenerationDetected = false
                    try {
                    var streamChunkHandler = StreamChunkHandler(model)
                    // Stream-idle watchdog: lets the chat say "still working" vs "wedged"
                    // instead of counting seconds with no explanation (see StreamIdleNotifier).
                    val idleNotifier = StreamIdleNotifier()
                    // Stream-silence watchdog (see abortIfSilent). Two phases, two settings:
                    //
                    //  - first element: a socket that is silently dead emits nothing and fails
                    //    nothing, so without this the shared client's 10-minute readTimeout is the
                    //    only thing that ever notices. Armed only when a retry is actually
                    //    available - otherwise aborting would just turn a slow-but-alive reply into
                    //    a hard failure. 0 disables it.
                    //  - mid-reply: after the stream has started, a reply can still go quiet for
                    //    minutes while the socket stays open (a stalled provider, a gateway holding
                    //    the request, a dead connection the pings don't catch). The idle notifier
                    //    only *says* "stalled"; this is what actually recovers, by failing the
                    //    stream into the existing continue / restart path. Armed whenever the user
                    //    asked for it, because the post-output recovery does not need a retry.
                    val firstOutputTimeoutMs = if (params.maxStreamRetries > 0) {
                        settings.networkSetting.streamFirstOutputTimeoutSeconds
                            .coerceIn(0, STREAM_SILENCE_MAX_SECONDS)
                            .toLong() * 1_000L
                    } else {
                        0L
                    }
                    val stallTimeoutMs = settings.networkSetting.streamStallTimeoutSeconds
                        .coerceIn(0, STREAM_SILENCE_MAX_SECONDS)
                        .toLong() * 1_000L
                    // P2-12a - a streamed call is a model round trip exactly like the non-stream
                    // one below, so it carries the same ambient context. It was previously left
                    // unwrapped, which (once the decorator started wrapping `streamText`) would have
                    // filed every streamed call as UNKNOWN with no conversation / assistant.
                    // P2-12d — a sub-agent conversation carries a run attribution registered by
                    // SubAgentEngine; interactive turns resolve to null and keep today's context.
                    val usageAttribution = conversationId?.let { UsageRunContexts.get(it.toString()) }
                        coroutineScope {
                            val idleWatchdog = launch { watchStreamIdle(context, idleNotifier, processingStatus) }
                            // TTFT 等待期一个 chunk 都不会到达，collect 里的 hasPendingSteer 检查在这段
                            // 窗口里永远不触发：用户按了插话，界面却还在死等 provider 的首包。
                            // 于是把整条流扣进一个子 Job，另起一个短周期 watchdog 巡检；
                            // 命中就取消子 Job，再由下面的 steerCancelled 把这次取消翻译成
                            // SteerInterrupt —— 只结束本 step，不动整轮协程。
                            var steerCancelled = false
                            val streamJob = launch {
                                try {
                                    withContext(
                                        UsageCallContext(
                                            purpose = usageAttribution?.purpose
                                                ?: if (stepIndex > 0) UsagePurpose.TOOL_LOOP else UsagePurpose.MAIN,
                                            conversationId = conversationId?.toString(),
                                            assistantId = assistant.id.toString(),
                                            runId = usageAttribution?.runId,
                                            parentRunId = usageAttribution?.parentRunId,
                                        ) + (trace ?: kotlin.coroutines.EmptyCoroutineContext)
                                    ) {
                                        markRequestStarted()
                                        providerImpl.streamText(
                                            providerSetting = provider,
                                            messages = attemptMessages,
                                            params = params
                                        )
                                    }.abortIfSilent(
                                        firstElementTimeoutMs = firstOutputTimeoutMs,
                                        interChunkTimeoutMs = stallTimeoutMs,
                                        noFirstElement = {
                                            // A dead socket produces neither bytes nor an error; make
                                            // it an ordinary transport failure so retryWhen re-issues
                                            // the request on a fresh connection. Only reached before
                                            // ANY output, which is exactly when a retry is safe.
                                            IOException(
                                                "Model stream produced no output within " +
                                                    "${firstOutputTimeoutMs / 1000}s"
                                            )
                                        },
                                        stalled = {
                                            // Reached with the reply already under way: the retry
                                            // policy refuses to re-run the turn here (that would
                                            // duplicate visible text), so this failure is what feeds
                                            // the continue / restart path instead.
                                            IOException(
                                                "Model stream went silent for " +
                                                    "${stallTimeoutMs / 1000}s after its first output"
                                            )
                                        },
                                    ).onCompletion { cause ->
                                        // Some SSE implementations report an abruptly closed socket through onClosed
                                        // without an exception. Treat a clean close with no chunks at all as a transport
                                        // failure so the retry policy can recover a background continuation. A clean
                                        // close after chunks arrived but none produced parseable parts is a permanent
                                        // condition (unrecognized part shapes), not a transport hiccup, so it must not
                                        // burn retries - log it and let the generation end normally with an empty reply.
                                        if (cause == null && shouldReportEmptyGenerationStream(receivedAnyChunk)) {
                                            throw IOException("Model stream closed without meaningful output")
                                        }
                                        if (cause == null && receivedAnyChunk && !receivedMeaningfulOutput) {
                                            Log.w(
                                                TAG,
                                                "streamText: stream closed after chunks arrived but none contained " +
                                                    "parseable parts; ending without retry",
                                            )
                                        }
                                    }.retryWhen { cause, retryAttempt ->
                                        val shouldRetry = isDeferredFailure?.invoke(cause) != true && shouldRetryGenerationStreamFailure(
                                            failure = cause,
                                            retryAttempt = retryAttempt,
                                            maxRetries = params.maxStreamRetries,
                                            receivedMeaningfulOutput = receivedMeaningfulOutput,
                                        )
                                        if (shouldRetry) {
                                            // A new attempt is about to start collecting from scratch: reset the
                                            // per-attempt "did anything arrive" flag so onCompletion's transport-failure
                                            // check reflects this attempt, not a chunk seen in an earlier one.
                                            receivedAnyChunk = false
                                            attemptBudget?.reset()
                                            // A retried attempt starts fresh text; do not
                                            // carry a stale degeneration verdict forward.
                                            textGuard.reset()
                                            textDegenerationDetected = false
                                            idleNotifier.onAttemptStart()
                                            // Drop the empty parts the failed attempt's Start markers left
                                            // behind, and the handler's id->index map that points at them.
                                            messages = messagesForStreamRetry(
                                                current = messages,
                                                attemptStart = attemptStartMessages,
                                                receivedMeaningfulOutput = receivedMeaningfulOutput,
                                            )
                                            streamChunkHandler = StreamChunkHandler(model)
                                            onUpdateMessages(messages)
                                            val delayMs = generationStreamRetryDelayMs(retryAttempt)
                                            processingStatus.value = retryStatusText(
                                                context = context,
                                                retryNumber = retryAttempt + 1,
                                                maxRetries = params.maxStreamRetries,
                                                failure = cause,
                                            )
                                            Log.w(
                                                TAG,
                                                "streamText: retrying after failure " +
                                                    "(${retryAttempt + 1}/${params.maxStreamRetries}) in ${delayMs}ms",
                                                cause,
                                            )
                                            Logging.log("GenerationDiag", "stream_retry step=$stepIndex retry_count=${retryAttempt + 1}")
                                            delay(delayMs)
                                        }
                                        shouldRetry
                                    }.collect {
                                        if (steerGate.shouldInterrupt(it)) throw SteerInterrupt()
                                        receivedAnyChunk = true
                                        if (it is StreamChunk.Usage) attemptBudget?.observe(it.initialRequestUsage)
                                        val meaningful = isMeaningfulStreamChunk(it)
                                        if (meaningful) {
                                            onTurnOutput()
                                            receivedMeaningfulOutput = true
                                            everReceivedMeaningfulOutput = true
                                            clearRetryStatus(processingStatus)
                                        }
                                        idleNotifier.onChunk(meaningful)
                                        // Merge first, then guard: the trim length from the
                                        // guard covers exactly the text already in the message.
                                        val previousMessage = messages.lastOrNull()
                                        messages = streamChunkHandler.handle(messages, it)
                                            .stampNewAssistantRequest(previousMessage, requestStartedAt)
                                        // Plain-text degeneration has no tool call, so the
                                        // tool loop guard cannot see it. If the tail collapses
                                        // into `**`-style repeated short lines, stop feeding
                                        // the stream instead of burning tokens until stopped.
                                        if (it is StreamChunk.TextDelta && textGuard.observe(it.text)) {
                                            textDegenerationDetected = true
                                            Log.w(TAG, "streamText: text degeneration detected; stopping stream")
                                            messages = trimDegenerateAssistantTail(messages, textGuard)
                                            onUpdateMessages(messages)
                                            throw TextDegenerationAbort()
                                        }
                                        onUpdateMessages(messages)
                                    }
                                } finally {
                                    idleWatchdog.cancel()
                                }
                            }
                            val steerWatchdog = launch {
                                while (isActive) {
                                    delay(STEER_POLL_INTERVAL_MS)
                                    if (steerGate.shouldInterrupt()) {
                                        // 流刚好自己结束时不要误判成插话打断。
                                        if (streamJob.isCompleted) return@launch
                                        steerCancelled = true
                                        streamJob.cancel()
                                        return@launch
                                    }
                                }
                            }
                            try {
                                streamJob.join()
                            } finally {
                                steerWatchdog.cancel()
                            }
                            if (steerCancelled) throw SteerInterrupt()
                        }
                        attemptBudget?.complete()
                        // The stream finished normally: leave the attempt loop. Without this the
                        // `while (true)` above immediately re-issues the very same request, so a
                        // plain reply never ends (and a tool-call reply never reaches the tool).
                        break
                    } catch (failure: Throwable) {
                        if (textDegenerationDetected || failure is TextDegenerationAbort) {
                            // Already trimmed to the last healthy text and logged; end the
                            // turn here. No continuation/restart - those would ask the model
                            // to keep going from a degenerate tail and amplify the loop.
                            Log.w(TAG, "streamText: ending turn after text degeneration")
                            break
                        }
                        if (failure is SteerInterrupt) {
                            Log.i(TAG, "streamText: step #$stepIndex interrupted by user steer")
                            steered = true
                            break
                        }
                        // Only a plain-text partial can be continued; a half-streamed tool call
                        // would produce a dangling call and no result, which providers reject.
                        val partial = messages.lastOrNull()
                            ?.takeIf { it.role == MessageRole.ASSISTANT }
                        if (isDeferredFailure?.invoke(failure) != true && canContinueFromPartial(partial) &&
                            shouldContinueGenerationStream(
                                failure = failure,
                                receivedMeaningfulOutput = receivedMeaningfulOutput,
                                continuationsUsed = continuationsUsed,
                            )
                        ) {
                            continuationsUsed++
                            turnEvents.append(TurnEvent.Recovered(null, "stream_continuation"))
                            Logging.log("GenerationDiag", "stream_continuation step=$stepIndex count=$continuationsUsed")
                            processingStatus.value = continueStatusText(
                                context = context,
                                number = continuationsUsed,
                                max = MAX_STREAM_CONTINUATIONS,
                            )
                            Log.w(
                                TAG,
                                "streamText: continuing after a mid-stream failure " +
                                    "($continuationsUsed/$MAX_STREAM_CONTINUATIONS)",
                                failure,
                            )
                            continue
                        }
                        if (shouldRestartGenerationStreamAfterPartial(
                                failure = failure,
                                receivedMeaningfulOutput = everReceivedMeaningfulOutput,
                                alreadyRestarted = restartedAfterPartial,
                            )
                        ) {
                            restartedAfterPartial = true
                            turnEvents.append(TurnEvent.Recovered(null, "stream_restart"))
                            Logging.log("GenerationDiag", "stream_restart step=$stepIndex count=1")
                            continuationsUsed = 0
                            messages = preStreamMessages
                            onUpdateMessages(preStreamMessages)
                            Log.w(
                                TAG,
                                "streamText: restarting the reply after a mid-stream failure",
                                failure,
                            )
                            continue
                        }
                        throw failure
                    }
                }
            } else {
                val requestMessages = fittedRequest
                aiLoggingManager.recordGeneration(params, requestMessages, stream = false, memoryPrompt = inspectionMemoryPrompt)
                val result = retryGenerationTransportRequest(
                    maxRetries = params.maxStreamRetries,
                    isDeferredFailure = isDeferredFailure,
                    onRetry = { retryNumber, failure ->
                        Logging.log("GenerationDiag", "request_retry step=$stepIndex retry_count=$retryNumber")
                        processingStatus.value = retryStatusText(
                            context = context,
                            retryNumber = retryNumber,
                            maxRetries = params.maxStreamRetries,
                            failure = failure,
                        )
                    },
                ) {
                    val usageAttribution = conversationId?.let { UsageRunContexts.get(it.toString()) }
                    withContext(
                        UsageCallContext(
                            purpose = usageAttribution?.purpose
                                ?: if (stepIndex > 0) UsagePurpose.TOOL_LOOP else UsagePurpose.MAIN,
                            conversationId = conversationId?.toString(),
                            assistantId = assistant.id.toString(),
                            runId = usageAttribution?.runId,
                            parentRunId = usageAttribution?.parentRunId,
                        ) + (trace ?: kotlin.coroutines.EmptyCoroutineContext)
                    ) {
                        markRequestStarted()
                        providerImpl.generateText(
                            providerSetting = provider,
                            messages = requestMessages,
                            params = params,
                        )
                    }
                }
                if (requestBudgetCheck != null) {
                    requestTokenBudget.startAttempt(fittedTokens, historyIds).apply {
                        observe(result.initialRequestUsage)
                        complete()
                    }
                }
                onTurnOutput()
                val previousMessage = messages.lastOrNull()
                messages = messages.handleTextGenerationResult(result = result, model = model)
                    .stampNewAssistantRequest(previousMessage, requestStartedAt)
                onUpdateMessages(messages)
            }
        } finally {
            processingStatus.value = null
        }
        return steered
    }

    /**
     * T-05 / (3) — run an idempotent READ-ONLY tool with a bounded number of retries when an
     * attempt fails transiently.
     *
     * Only reached when the assistant opted in via
     * [com.clma.app.data.model.Assistant.enableToolExecutionRetry] AND
     * [ToolExecutionRetryPolicy.isIdempotentReadOnly] accepts the call — for `web_fetch` that
     * means its arguments were inspected and the verb is GET/HEAD (T-11). With the flag off the
     * caller's single-attempt path stays byte-identical. Two failure shapes are retried:
     *  - a thrown transient exception (socket timeout / IO / retryable HTTP status), and
     *  - a returned transient error envelope — most local network tools swallow the failure
     *    into `{"error":"timeout"|"network_error"}` instead of throwing, so an exception-only
     *    retry would never fire for the very tools this exists for.
     * Cancellation always propagates, and the wall-clock turn budget still bounds every attempt,
     * so retries can never carry a turn past its budget.
     */
    private suspend fun executeReadOnlyToolWithRetry(
        toolDef: Tool,
        args: kotlinx.serialization.json.JsonElement,
        turnStartMs: Long,
        firstAttemptRemainingMs: Long,
    ): List<UIMessagePart> {
        val outcome = ToolExecutionRetryPolicy.runWithRetries(
            firstAttemptRemainingMs = firstAttemptRemainingMs,
            remainingMsProvider = {
                ToolRuntimeLimits.turnBudgetMs -
                    (android.os.SystemClock.elapsedRealtime() - turnStartMs)
            },
            execute = { budgetMs -> withTimeoutOrNull(budgetMs) { toolDef.execute(args) } },
            onRetry = { attemptNumber, failure ->
                Log.w(
                    TAG,
                    "generateText: ${toolDef.name} transient failure, retrying " +
                        "($attemptNumber/${ToolExecutionRetryPolicy.MAX_RETRIES})",
                    failure,
                )
            },
        )
        return when (outcome) {
            is ToolExecutionRetryPolicy.RetryOutcome.Completed -> outcome.output
            is ToolExecutionRetryPolicy.RetryOutcome.Failed -> throw outcome.failure
            is ToolExecutionRetryPolicy.RetryOutcome.TimedOut -> {
                Log.w(TAG, "generateText: ${toolDef.name} cancelled — wall-clock budget exhausted mid-execution")
                listOf(UIMessagePart.Text(json.encodeToString(buildJsonObject {
                    put("error", JsonPrimitive("tool_cancelled_wall_clock"))
                    put(
                        "detail",
                        JsonPrimitive("tool execution exceeded the ${ToolRuntimeLimits.turnBudgetMs / 1000}s turn budget")
                    )
                })))
            }
            is ToolExecutionRetryPolicy.RetryOutcome.BudgetExhausted -> {
                Log.w(TAG, "generateText: ${toolDef.name} skipped — wall-clock budget already exceeded")
                listOf(UIMessagePart.Text(json.encodeToString(buildJsonObject {
                    put("error", JsonPrimitive("tool_cancelled_wall_clock"))
                    put("detail", JsonPrimitive("turn budget exceeded before tool started"))
                })))
            }
        }
    }

    private suspend fun maybeTruncateToolOutput(
        toolCallId: String,
        toolName: String,
        output: List<UIMessagePart>,
        hasShellAccess: Boolean,
        hasOutputReader: Boolean,
        maxTokens: Int? = null,
    ): Pair<List<UIMessagePart>, Boolean> {
        // 先按保险箱明文做值级脱敏, 再走截断/落盘: 否则 spill 到 /tool_outputs 的全文
        // 仍会带着 token, 模型 cat 一下就又读回来了。
        val scrubbed = redactToolOutputValues(output)
        if (toolName == "read_app_logs" && hasOutputReader) {
            val page = scrubbed.firstOrNull() as? UIMessagePart.Text
            val preview = page?.let {
                withContext(Dispatchers.IO) {
                    val fileName = newToolOutputFileName()
                    spillAppLogPage(it.text, fileName, maxTokens) { text ->
                        spillToolOutput(fileName, text) != null
                    }
                }
            }
            if (page != null && preview != null) {
                return (listOf(page.copy(text = preview)) + scrubbed.drop(1)) to true
            }
        }
        val textParts = scrubbed.filterIsInstance<UIMessagePart.Text>()
        val nonTextParts = scrubbed.filter { it !is UIMessagePart.Text }
        val totalChars = textParts.sumOf { it.text.length }

        // Phase 17 (⑥): optional per-tool-result token budget. Off by default (null = the
        // char-based gate below, i.e. upstream behaviour untouched). When it IS set it can only
        // ever tighten that gate, never loosen it: output that fits the token budget still has
        // to clear the character gate.
        if (maxTokens != null) {
            val fullText = textParts.joinToString("\n") { it.text }
            val outcome = truncateToolResult(text = fullText, maxTokens = maxTokens)
            if (outcome.truncated) {
                Log.i(
                    TAG,
                    "maybeTruncateToolOutput: tool $toolCallId trimmed to the ${maxTokens}-token budget " +
                        "(${outcome.originalTokens} -> ${outcome.resultTokens} tokens, " +
                        "${outcome.elidedChars} chars elided)"
                )
                val fileName = withContext(Dispatchers.IO) { spillToolOutput(newToolOutputFileName(), fullText) }
                return (listOf(
                    UIMessagePart.Text(
                        buildBudgetedTruncationNotice(
                            totalChars = totalChars,
                            fileName = fileName,
                            showShellHints = hasShellAccess,
                            budgetTokens = maxTokens,
                            body = outcome.text,
                        )
                    )
                ) + nonTextParts) to true
            }
        }

        if (totalChars <= MAX_TOOL_OUTPUT_CHARS) return scrubbed to false

        Log.i(TAG, "maybeTruncateToolOutput: truncating tool $toolCallId output ($totalChars chars)")

        val fullText = textParts.joinToString("\n") { it.text }
        val preview = com.clma.app.data.ai.tools.toolOutputPreview(fullText, TOOL_OUTPUT_PREVIEW_CHARS)

        val fileName = withContext(Dispatchers.IO) { spillToolOutput(newToolOutputFileName(), fullText) } ?: run {
            // 落盘失败时仍返回脱敏后的预览, 绝不能把原文塞回模型。
            return (listOf(UIMessagePart.Text(preview)) + nonTextParts) to true
        }

        return (listOf(
            UIMessagePart.Text(
                buildString {
                    appendLine("[Tool output truncated: $totalChars characters total]")
                    appendLine("Full output saved to: /tool_outputs/$fileName")
                    appendLine("Use tool_output_read tool: `tool_output_read(file = \"$fileName\", offset = 1, limit = 200)`")
                    if (hasShellAccess) {
                        appendLine("Or use shell to read: `cat /tool_outputs/$fileName`")
                        appendLine("Or use shell to search: `grep \"pattern\" /tool_outputs/$fileName`")
                    }
                    appendLine()
                    append(preview)
                }
            )
        ) + nonTextParts) to true
    }

    /**
     * Provider call IDs are not unique across conversations or provider requests. Never use
     * them as filenames for output persisted in chat history.
     */
    private fun newToolOutputFileName() = ToolOutputNames.fileNameFor("spill-${Uuid.random()}")

    private fun spillToolOutput(fileName: String, fullText: String): String? = runCatching {
        val outputDir = File(context.filesDir, FileFolders.TOOL_OUTPUTS).apply { mkdirs() }
        val temp = File.createTempFile("spill-", ".tmp", outputDir)
        try {
            temp.writeText(fullText)
            java.nio.file.Files.move(temp.toPath(), File(outputDir, fileName).toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            fileName
        } finally {
            temp.delete()
        }
    }.getOrNull()

    /**
     * 值级脱敏: 把保险箱里的明文 (及 Base64 / URL 编码变形) 从工具输出里抠掉。
     * 只动 Text 部分; 图片/文件引用保持原样。
     */
    private fun redactToolOutputText(text: String): String =
        redactToolOutputValues(listOf(UIMessagePart.Text(text)))
            .filterIsInstance<UIMessagePart.Text>().joinToString("\n") { it.text }

    private fun redactToolOutputValues(output: List<UIMessagePart>): List<UIMessagePart> {
        val secrets = SecretVaultRegistry.snapshotValues()
        if (secrets.isEmpty()) return output
        return output.map { part ->
            if (part is UIMessagePart.Text) {
                part.copy(
                    text = com.clma.app.data.secrets.SecretValueRedactor.redact(part.text, secrets),
                )
            } else {
                part
            }
        }
    }

    /**
     * Header for a budget-trimmed tool result. The `cat`/`grep` hints are only advertised when a
     * workspace shell is actually on the table this turn — pointing the model at a path it cannot
     * read is worse than saying nothing.
     */
    private fun buildBudgetedTruncationNotice(
        totalChars: Int,
        fileName: String?,
        showShellHints: Boolean,
        budgetTokens: Int,
        body: String,
    ): String = buildString {
        appendLine("[Tool output truncated to fit the ${budgetTokens}-token per-result budget]")
        appendLine("[Original size: $totalChars characters]")
        if (fileName != null) {
            appendLine("Full output saved to: /tool_outputs/$fileName")
            appendLine("Use tool_output_read tool: `tool_output_read(file = \"$fileName\", offset = 1, limit = 200)`")
            if (showShellHints) {
                appendLine("Or use shell to read: `cat /tool_outputs/$fileName`")
                appendLine("Or use shell to search: `grep \"pattern\" /tool_outputs/$fileName`")
            }
        } else {
            appendLine("Full output could not be saved to disk; the trimmed text below is all that remains.")
        }
        appendLine()
        append(body)
    }

}

/** Stamps newly generated replies only, leaving resumed legacy turns and tool-loop continuations intact. */
internal fun List<UIMessage>.stampNewAssistantRequest(
    previousMessage: UIMessage?,
    requestStartedAt: LocalDateTime?,
): List<UIMessage> {
    if (requestStartedAt == null) return this
    val last = lastOrNull() ?: return this
    if (last.role != MessageRole.ASSISTANT || last.id == previousMessage?.id || last.requestStartedAt != null) return this
    return dropLast(1) + last.copy(requestStartedAt = requestStartedAt)
}
