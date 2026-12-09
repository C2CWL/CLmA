package com.clma.app.data.ai

import com.clma.ai.core.TokenUsage
import com.clma.ai.core.Tool
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.ui.ClaudeReasoningMetadata
import com.clma.ai.ui.GoogleThoughtMetadata
import com.clma.ai.ui.OpenAIReasoningMetadata
import com.clma.ai.ui.ReasoningType
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.ai.ui.metadataAs
import kotlin.uuid.Uuid

/** Usage calibrates a projected request delta. Even that delta is a local estimate. */
internal data class RequestTokenEstimate(
    val inputTokens: Int,
    val providerUsage: TokenUsage?,
    val isEstimated: Boolean,
)

internal class RequestTokenBudget {
    private data class Snapshot(val projectedTokens: Int, val historyIds: List<Uuid>, val usage: TokenUsage)

    @Volatile
    private var latest: Snapshot? = null

    fun estimate(projectedTokens: Int, historyIds: List<Uuid> = emptyList()): RequestTokenEstimate {
        val previous = latest
        if (previous == null || previous.historyIds.size > historyIds.size ||
            previous.historyIds.indices.any { previous.historyIds[it] != historyIds[it] }
        ) {
            return RequestTokenEstimate(projectedTokens, null, true)
        }
        val delta = projectedTokens.toLong() - previous.projectedTokens
        val tokens = (previous.usage.promptTokens + delta).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        // Equal sizes can still be different prompts.
        return RequestTokenEstimate(tokens, previous.usage, true)
    }

    fun startAttempt(projectedTokens: Int, historyIds: List<Uuid> = emptyList()) =
        Attempt(projectedTokens, historyIds)

    fun reset() {
        latest = null
    }

    inner class Attempt(private val projectedTokens: Int, private val historyIds: List<Uuid>) {
        private var usage: TokenUsage? = null

        fun observe(snapshot: TokenUsage?) {
            if (snapshot != null && snapshot.promptTokens > 0) usage = snapshot
        }

        fun reset() {
            usage = null
        }

        fun complete() {
            latest = usage?.let { Snapshot(projectedTokens, historyIds, it) }
        }
    }

    /** Count tool schema text once per model step, not on each projection or continuation. */
    class ProjectedRequest(tools: List<Tool>, private val provider: ProviderSetting?) {
        private val toolText = tools.flatMap { listOf(it.name, it.description, it.parameters()?.toString().orEmpty()) }
        private val schemaTokens = toolText.sumOf(ContextBudgetPlanner::estimateTextTokens)
        val toolBytes = toolText.sumOf(PreSendContextGuard::utf8Bytes)

        fun tokens(messages: List<UIMessage>): Int {
            val messageTokens = ContextBudgetPlanner.estimateProjectedTokens(messages) { reasoning ->
                val text = replayedReasoning(reasoning, provider)
                ContextBudgetPlanner.estimateTextTokens(text)
            }
            return (messageTokens + schemaTokens)
                .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }
    }

    companion object {
        fun projectedTokens(messages: List<UIMessage>, tools: List<Tool>, provider: ProviderSetting? = null): Int =
            ProjectedRequest(tools, provider).tokens(messages)

        private fun replayedReasoning(part: UIMessagePart.Reasoning, provider: ProviderSetting?): String =
            when (provider) {
                is ProviderSetting.Claude -> part.reasoning.takeIf {
                    !part.metadataAs<ClaudeReasoningMetadata>()?.signature.isNullOrBlank()
                }.orEmpty()
                is ProviderSetting.Google, is ProviderSetting.GeminiOAuth -> part.reasoning.takeIf {
                    !part.metadataAs<GoogleThoughtMetadata>()?.thoughtSignature.isNullOrBlank()
                }.orEmpty()
                is ProviderSetting.OpenAI -> if (provider.useResponseApi) {
                    responsesReasoning(part)
                } else if (provider.includeHistoryReasoning) {
                    part.reasoning
                } else {
                    ""
                }
                is ProviderSetting.Codex, is ProviderSetting.Grok -> responsesReasoning(part)
                else -> ""
            }

        private fun responsesReasoning(part: UIMessagePart.Reasoning): String {
            if (part.reasoningType == ReasoningType.SUMMARY_TEXT) return part.reasoning
            return part.metadataAs<OpenAIReasoningMetadata>()?.encryptedContent ?: part.reasoning
        }
    }
}
