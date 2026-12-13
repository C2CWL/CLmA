package com.clma.app.data.ai

import com.clma.ai.core.TokenUsage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.datastore.CompactionEngine
import com.clma.common.android.LogLevel
import com.clma.common.android.Logging
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/** Correlates a compaction with its generating step without persisting conversation IDs. */
internal class GenerationDiagnosticStep(val run: Long, val step: Int) :
    AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<GenerationDiagnosticStep>
}

/** Only fixed event names and numbers; never tool names, arguments, output or exceptions. */
internal object GenerationDiagnostics {
    private val runs = AtomicLong()
    fun nextRun(): Long = runs.incrementAndGet()

    fun step(run: Long, step: Int, messages: Int, trips: Int) = Logging.log(
        "GenerationDiag", "step run=$run step=$step messages=$messages guard_trips=$trips",
    )

    /**
     * Pre-send stage marker between the step log and the model request. Stage names are fixed
     * literals and only durations are logged, never content. A stage that never finishes leaves
     * its predecessor as the last marker, which pinpoints a silent wait.
     */
    fun preSend(run: Long, step: Int, stage: String, elapsedMs: Long) = Logging.log(
        "GenerationDiag",
        "pre_send run=$run step=$step stage=$stage elapsed_ms=$elapsedMs thread=${Thread.currentThread().name}",
    )

    /**
     * Send-path marker, logged on every send from the tap to the model request. Fixed stage names
     * plus counts only; the log line itself carries the timestamp. The thread name shows whether a
     * stage ran on the main thread.
     */
    fun sendPath(stage: String, detail: String = "") = Logging.log(
        "GenerationDiag",
        "send_path stage=$stage thread=${Thread.currentThread().name}" + if (detail.isEmpty()) "" else " $detail",
    )

    fun preSendTimeout(run: Long, step: Int, stage: String, waitedMs: Long) = Logging.log(
        "GenerationDiag", "pre_send_timeout run=$run step=$step stage=$stage waited_ms=$waitedMs",
        level = LogLevel.WARN,
    )

    fun slowTransformer(name: String, elapsedMs: Long) = Logging.log(
        "GenerationDiag", "slow_transformer name=$name elapsed_ms=$elapsedMs",
        level = LogLevel.WARN,
    )

    fun foregroundWait(ready: Boolean, elapsedMs: Long) = Logging.log(
        "GenerationDiag", "foreground_wait ready=$ready elapsed_ms=$elapsedMs",
        level = if (ready) LogLevel.INFO else LogLevel.WARN,
    )

    fun guard(run: Long, step: Int, trips: Int, occurrences: Int) = Logging.log(
        "GenerationDiag", "guard run=$run step=$step trips=$trips occurrences=$occurrences",
    )

    fun tool(run: Long, step: Int, executed: Boolean) = Logging.log(
        "GenerationDiag", "tool run=$run step=$step executed=$executed",
    )

    fun turnSummary(run: Long, finished: Boolean, summary: TurnSummary, durationMs: Long) = Logging.log(
        "GenerationDiag",
        "turn run=$run finished=$finished duration_ms=$durationMs events=${summary.eventCount} calls=${summary.toolCallCount} " +
            "completed=${summary.completedToolCallCount} pending=${summary.pendingToolCallIds.size} " +
            "failures=${summary.failureCount} recoveries=${summary.recoveryCount} compactions=${summary.compactionCount}",
    )

    enum class CompactionEntry { PRE_SEND, AFTER_TOOL, IDLE }

    enum class CompactionReason {
        TOKEN_THRESHOLD, BYTE_LIMIT, MEDIA_LIMIT, NO_THRESHOLD, NO_PROMPT_USAGE,
        NO_NEW_USER_TURN, ESTIMATION_FAILED, ALREADY_COMPACTED_THIS_TURN, NO_OLDER_RAW, CIRCUIT_OPEN,
        AFTER_TOOL_THRESHOLD, IDLE_THRESHOLD, CONTEXT_LIMIT, MANUAL, TOOL_REQUEST,
    }

    fun compactionDecision(
        entry: CompactionEntry,
        policy: AutomaticCompactionPolicy,
        estimatedTokens: Int?,
        usage: TokenUsage?,
        shouldCompact: Boolean,
        reason: CompactionReason,
        link: GenerationDiagnosticStep? = null,
        hasOlderRawMessages: Boolean? = null,
        isEstimated: Boolean? = null,
    ) {
        Logging.log(
            "GenerationDiag",
            "compaction_decision entry=$entry run=${link?.run ?: 0} step=${link?.step ?: -1} " +
                "mode=${policy.mode} configured=${policy.configured} trigger_tokens=${policy.triggerTokens} " +
                "fixed_token_fallback=${policy.fixedTokenFallback} " +
                "model_threshold=${policy.modelThreshold} target_tokens=${policy.targetTokens} " +
                "model_target=${policy.modelTarget} estimated_tokens=$estimatedTokens " +
                "usage_prompt=${usage?.promptTokens} usage_completion=${usage?.completionTokens} " +
                "usage_total=${usage?.totalTokens} should_compact=$shouldCompact reason=$reason " +
                "has_older_raw=$hasOlderRawMessages input_is_estimated=$isEstimated",
        )
    }

    fun fastCompactionRequest(request: ContextCompactionPlanner.FastRequest) = Logging.log(
        "GenerationDiag",
        "compaction_request engine=FAST source=${if (request.selectedEvidence) "evidence" else "previews"} " +
            "estimated_prompt_tokens=${ContextCompactionPlanner.estimateTokens(request.prompt)} " +
            "output_budget_tokens=${request.outputTokens}",
    )

    fun compaction(
        link: GenerationDiagnosticStep?,
        automatic: Boolean,
        triggerReason: CompactionReason,
        before: Int?,
        after: Int?,
        durationMs: Long,
        outcome: String,
        error: Throwable? = null,
        configuredEngine: CompactionEngine,
        usedEngine: CompactionEngine? = null,
        outcomeReason: CompactionOutcomeReason? = null,
    ) = Logging.log(
        "GenerationDiag",
        "compaction run=${link?.run ?: 0} step=${link?.step ?: -1} automatic=$automatic " +
            "trigger_reason=$triggerReason before_estimated_tokens=$before after_estimated_tokens=$after " +
            "configured_engine=$configuredEngine used_engine=$usedEngine " +
            "duration_ms=$durationMs outcome=$outcome outcome_reason=$outcomeReason" +
            (error?.let { " error=${it.javaClass.simpleName}" } ?: ""),
        level = if (error == null) LogLevel.INFO else LogLevel.ERROR,
    )
}

/** In-memory equality only. The digest and the source content never enter diagnostic logs. */
internal fun toolResultFingerprint(output: List<UIMessagePart>): String {
    val digest = MessageDigest.getInstance("SHA-256")
    output.forEach { part ->
        val text = if (part is UIMessagePart.Text) part.text else part.toString()
        digest.update(text.toByteArray())
        digest.update(0.toByte())
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
