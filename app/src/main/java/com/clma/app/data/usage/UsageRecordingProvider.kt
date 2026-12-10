package com.clma.app.data.usage

import android.util.Log
import com.clma.ai.core.TokenUsage
import com.clma.ai.core.merge
import com.clma.ai.provider.NativeResponsesCompactionResult
import com.clma.ai.provider.Provider
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.provider.TextGenerationParams
import com.clma.ai.provider.TextGenerationResult
import com.clma.ai.ui.StreamChunk
import com.clma.ai.ui.UIMessage
import com.clma.app.data.ai.GenerationSummary
import com.clma.app.data.botmode.doctor.BotTurnTrace
import com.clma.common.android.DiagnosticRedactor
import com.clma.common.android.LogLevel
import com.clma.common.android.Logging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.uuid.Uuid

private const val TAG = "UsageLedger"

/**
 * P2-11c2 - the single collection point.
 *
 * Wraps whatever provider [com.clma.ai.provider.ProviderManager] would have returned, so
 * every text generation in the app - chat turn, tool-loop follow-ups, title, suggestion,
 * compaction, translation - is accounted for without changing a single call site.
 *
 * Only generateText is wrapped: it is the method all of those paths ultimately call, and it
 * returns the finished message with the provider-reported usage attached. The wrapper is
 * transparent: the delegate result is returned untouched, and a ledger failure is contained
 * here, because a chat turn must never fail because telemetry did.
 */
internal class UsageRecordingProvider<T : ProviderSetting>(
    private val delegate: Provider<T>,
    private val ledger: UsageLedger,
) : Provider<T> by delegate {

    override suspend fun generateText(
        providerSetting: T,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): TextGenerationResult {
        val startedAt = System.currentTimeMillis()
        val trace = currentCoroutineContext()[BotTurnTrace]
        val traceStart = trace?.start()
        val diagnostics = ModelCallDiagnostics(providerSetting, messages, params)
        val result = try {
            withContext(diagnostics.context) { delegate.generateText(providerSetting, messages, params) }
        } catch (failure: Throwable) {
            diagnostics.finish(failure = failure)
            if (traceStart != null) trace?.finishModel(params, traceStart, startedAt, null, true)
            throw failure
        }
        diagnostics.finish(
            usage = result.usage,
            outputChars = GenerationSummary.of(listOf(result.message)).textChars,
        )
        if (traceStart != null) trace?.finishModel(params, traceStart, startedAt, result.usage, false)
        recordCall(
            usage = result.usage,
            context = currentUsageCallContext() ?: UsageCallContext(),
            providerSetting = providerSetting,
            params = params,
            startedAt = startedAt,
            streaming = false,
        )
        return result
    }

    override suspend fun compactResponses(
        providerSetting: T,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): NativeResponsesCompactionResult {
        val startedAt = System.currentTimeMillis()
        val diagnostics = ModelCallDiagnostics(providerSetting, messages, params)
        val result = try {
            withContext(diagnostics.context) { delegate.compactResponses(providerSetting, messages, params) }
        } catch (failure: Throwable) {
            diagnostics.finish(failure = failure)
            throw failure
        }
        diagnostics.finish(usage = result.usage)
        recordCall(
            usage = result.usage,
            context = currentUsageCallContext() ?: UsageCallContext(),
            providerSetting = providerSetting,
            params = params,
            startedAt = startedAt,
            streaming = false,
        )
        return result
    }

    /**
     * P2-12a - the streaming half of the same accounting.
     *
     * Before this override existed, interface delegation forwarded `streamText` verbatim, so a
     * streamed call - which is the default chat path (`Assistant.streamOutput = true`) - wrote
     * no ledger row at all. The provider reports usage as a `StreamChunk.Usage` inside the
     * flow, so the row is produced by wrapping that flow (see `recordUsageOnce`) instead of by
     * changing the caller's collection.
     *
     * The ambient [UsageCallContext] is read **eagerly**, here, and not inside the flow body:
     * the call site installs it around the `streamText(...)` invocation, while the flow may be
     * collected later (and re-collected by a retry chain), where that context is gone.
     */
    override suspend fun streamText(
        providerSetting: T,
        messages: List<UIMessage>,
        params: TextGenerationParams,
    ): Flow<StreamChunk> {
        val startedAt = System.currentTimeMillis()
        val context = currentUsageCallContext() ?: UsageCallContext()
        val trace = currentCoroutineContext()[BotTurnTrace]
        val traceStart = trace?.start()
        val diagnostics = ModelCallDiagnostics(providerSetting, messages, params)
        val source = try {
            withContext(diagnostics.context) { delegate.streamText(providerSetting, messages, params) }
        } catch (failure: Throwable) {
            diagnostics.finish(failure = failure)
            if (traceStart != null) trace?.finishModel(params, traceStart, startedAt, null, true)
            throw failure
        }
        val measured = if (trace != null && traceStart != null) {
            val firstCollection = AtomicBoolean(true)
            flow {
                // Transport retries can collect this same flow again.
                val first = firstCollection.getAndSet(false)
                val attemptStart = if (first) traceStart else trace.start()
                val attemptAt = if (first) startedAt else System.currentTimeMillis()
                var usage: TokenUsage? = null
                var interrupted = true
                try {
                    source.collect { chunk ->
                        if (chunk is StreamChunk.Usage) usage = chunk.usage
                        emit(chunk)
                    }
                    interrupted = false
                } finally {
                    trace.finishModel(params, attemptStart, attemptAt, usage, interrupted)
                }
            }
        } else source
        val firstCollection = AtomicBoolean(true)
        val logged = flow {
            val start = if (firstCollection.getAndSet(false)) diagnostics.startedAt else System.nanoTime()
            var firstTokenMs: Long? = null
            var outputChars = 0L
            var usage: TokenUsage? = null
            var failure: Throwable? = null
            try {
                measured.collect { chunk ->
                    val chars = when (chunk) {
                        is StreamChunk.TextDelta -> chunk.text.length
                        is StreamChunk.ReasoningDelta -> chunk.text.length
                        else -> 0
                    }
                    if (firstTokenMs == null && chars > 0) firstTokenMs = (System.nanoTime() - start) / 1_000_000
                    outputChars += chars
                    if (chunk is StreamChunk.Usage) usage = usage.merge(chunk.usage)
                    emit(chunk)
                }
            } catch (e: Throwable) {
                failure = e
                throw e
            } finally {
                diagnostics.finish(usage, outputChars, firstTokenMs, start, failure)
            }
        }.flowOn(diagnostics.context)
        return logged.recordMeasuredUsageOnce(
            select = { chunk -> (chunk as? StreamChunk.Usage)?.usage },
            isTextOutput = { chunk ->
                when (chunk) {
                    is StreamChunk.TextDelta -> chunk.text.isNotBlank()
                    is StreamChunk.ReasoningDelta -> chunk.text.isNotBlank()
                    else -> false
                }
            },
            firstStart = StreamAttemptStart(startedAt, diagnostics.startedAt),
            record = { usage, firstOutput ->
                recordCall(
                    usage = usage,
                    context = context,
                    providerSetting = providerSetting,
                    params = params,
                    startedAt = startedAt,
                    streaming = true,
                    firstOutput = firstOutput,
                )
            },
        )
    }

    private fun BotTurnTrace.finishModel(
        params: TextGenerationParams,
        start: Long,
        at: Long,
        usage: TokenUsage?,
        interrupted: Boolean,
    ) {
        val reported = usage?.cost?.takeIf { it.isFinite() }
        val estimated = if (reported == null && usage != null) {
            val rates = UsagePriceResolver.ratesAt(
                params.model.pricing, at, params.model.pricePromptPerToken, params.model.priceCompletionPerToken,
            )?.rates
            UsagePriceResolver.costMicros(usage, rates)?.div(1_000_000.0)
        } else null
        finish(
            params.model.modelId, true, start, interrupted,
            usage?.promptTokens, usage?.completionTokens, reported ?: estimated, estimated != null,
        )
    }

    /**
     * Prices a finished call and freezes the result into the ledger: editing the price table
     * later must not rewrite what this call already cost. Unpriced models yield null, never
     * zero. Shared by the non-stream and stream paths so both keep one set of rules.
     */
    private suspend fun recordCall(
        usage: TokenUsage?,
        context: UsageCallContext,
        providerSetting: T,
        params: TextGenerationParams,
        startedAt: Long,
        streaming: Boolean,
        firstOutput: FirstOutputTiming? = null,
    ) {
        val price = UsagePriceResolver.ratesAt(
            pricing = params.model.pricing,
            atEpochMs = startedAt,
            fallbackInputPerToken = params.model.pricePromptPerToken,
            fallbackOutputPerToken = params.model.priceCompletionPerToken,
        )
        val outcome = UsageCallRecorder.record(
            ledger = ledger,
            usage = usage,
            context = context,
            providerName = providerSetting.name,
            modelId = params.model.modelId,
            costMicros = usage?.let { UsagePriceResolver.costMicros(it, price?.rates) },
            priceVersionId = UsagePriceResolver.priceVersionId(price),
            streaming = streaming,
            latencyMs = System.currentTimeMillis() - startedAt,
            firstOutput = firstOutput,
        )
        if (outcome is UsageCallRecorder.Outcome.Failed) {
            Log.w(TAG, "usage ledger write failed for model ${params.model.modelId}", outcome.error)
        }
    }
}

private class ModelCallDiagnostics(
    provider: ProviderSetting,
    messages: List<UIMessage>,
    params: TextGenerationParams,
) {
    private val correlation = Logging.currentCorrelation(
        params.sessionId?.let { runCatching { Uuid.parse(it) }.getOrNull() },
    )
    val context = Logging.correlationContext(correlation)
    val startedAt = System.nanoTime()
    private val summary = GenerationSummary.of(messages)
    private val providerName = provider.name
    private val model = params.model.modelId

    fun finish(
        usage: TokenUsage? = null,
        outputChars: Long = 0,
        firstTokenMs: Long? = null,
        start: Long = startedAt,
        failure: Throwable? = null,
    ) {
        val durationMs = (System.nanoTime() - start) / 1_000_000
        val tokens = if (usage == null) {
            val input = (summary.textChars + 3) / 4
            val output = (outputChars + 3) / 4
            "usage=estimated input_tokens=$input output_tokens=$output total_tokens=${input + output} cache_hit_tokens=unreported"
        } else {
            val cached = usage.cachedTokens.takeIf { usage.cachedTokensReported }?.toString() ?: "unreported"
            "usage=actual input_tokens=${usage.promptTokens} output_tokens=${usage.completionTokens} " +
                "total_tokens=${usage.totalTokens} cache_hit_tokens=$cached"
        }
        val outcome = when (failure) {
            null -> "outcome=completed"
            is CancellationException -> "outcome=cancelled"
            else -> "outcome=failed error=${DiagnosticRedactor.text(failure.message ?: failure.javaClass.simpleName).take(2048)}"
        }
        Logging.log(
            "GenerationDiag",
            "model_call provider=$providerName model=$model messages=${summary.messageCount} " +
                "request_text_chars=${summary.textChars} ttft_ms=$firstTokenMs duration_ms=$durationMs $tokens $outcome",
            level = if (failure != null && failure !is CancellationException) LogLevel.ERROR else LogLevel.INFO,
            correlation = correlation,
        )
    }
}

/**
 * ProviderManager hands out star-projected providers while the decorator is generic over the
 * setting type, so the capture happens here once instead of at every call site. The cast is
 * the same unchecked one ProviderManager itself performs when it maps a setting to a
 * registered provider.
 */
@Suppress("UNCHECKED_CAST")
internal fun decorateForUsage(provider: Provider<*>, ledger: UsageLedger): Provider<*> =
    UsageRecordingProvider(provider as Provider<ProviderSetting>, ledger)
