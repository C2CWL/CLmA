package com.clma.app.data.ai

import com.clma.ai.provider.ProviderSetting
import com.clma.app.data.datastore.Settings
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.isBot
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.uuid.Uuid

/**
 * Request aging and routing shared by all conversations, with legacy bot settings kept compatible.
 * Image aging and Responses routing also apply to classic assistants.
 *
 * What it changes for a cost-saving bot, and why:
 * - Automatic compaction on, reusing the existing precision compaction (S2 cache hysteresis:
 *   compact down to 35% of the trigger, so the next compaction - which rewrites the cached prefix
 *   once - comes later; S3/S4 ledger and slot contract). The trigger, the kept tool calls and the
 *   summary target are still the user's global compaction settings.
 * - A per-tool-result token budget ([DEFAULT_TOOL_RESULT_MAX_TOKENS]) when the bot has none set;
 *   the cut text still spills to /tool_outputs so nothing is lost.
 * - Request-only ageing (old screenshots, old user images, masked old read-only tool output) moves
 *   in batches instead of one message per step. Each ageing step rewrites an earlier message,
 *   which invalidates the provider's prompt cache from that message on; batching makes that
 *   happen once every [IMAGE_AGING_BATCH] / [OBSERVATION_MASK_BATCH] items instead of every time,
 *   at the price of keeping up to batch-1 extra items verbatim. Image ageing is batched for every
 *   assistant: a classic chat that sends a screenshot each turn rewrites one old tool message per
 *   request otherwise, and that drops the cached prefix each turn. Observation masking stays
 *   per-item outside cost-saving mode.
 * - Preserve the existing bot cache key on the official OpenAI API for both protocols.
 * - An idle pre-compaction that runs the same automatic compaction the next send would run anyway
 *   (see [idleCompactionDue]), so the user does not wait for it.
 */
object ConversationGenerationPolicy {
    /**
     * Per-tool-result budget for cost-saving bots without their own value. Same order of magnitude
     * as Codex CLI's sample `tool_output_token_limit = 12000`; only ever tightens the existing
     * 32 KB character spill gate (see GenerationLoop.maybeTruncateToolOutput).
     */
    const val DEFAULT_TOOL_RESULT_MAX_TOKENS = 12_000

    /** Old images are aged this many at a time, for every assistant. */
    const val IMAGE_AGING_BATCH = 4

    /** Old read-only tool outputs are masked this many at a time (classic: 1). */
    const val OBSERVATION_MASK_BATCH = 8

    /**
     * Quiet time after a finished turn before the idle pre-compaction looks at the conversation.
     * Long enough not to race a quick follow-up; any new generation cancels it.
     */
    const val IDLE_COMPACTION_DELAY_MS = 120_000L

    private const val OPENAI_API_HOST = "api.openai.com"
    const val PROMPT_CACHE_KEY_FIELD = "prompt_cache_key"

    /** True when [assistant] is a bot with the cost-saving defaults in effect. */
    fun isActive(assistant: Assistant?): Boolean =
        assistant != null && assistant.isBot && assistant.botCostSaving != false

    /**
     * Settings as a cost-saving bot sees them: automatic and precision compaction on. Returns
     * [settings] itself for everyone else. Idempotent. Never persist the result.
     */
    fun effectiveSettings(settings: Settings, assistant: Assistant?): Settings {
        if (!isActive(assistant)) return settings
        if (settings.enableAutoCompaction && settings.enablePrecisionCompaction) return settings
        return settings.copy(enableAutoCompaction = true, enablePrecisionCompaction = true)
    }

    /** The assistant a generation runs with: fills in the bot default tool-result budget. */
    fun effectiveAssistant(assistant: Assistant): Assistant =
        if (isActive(assistant) && assistant.toolResultMaxTokens == null) {
            assistant.copy(toolResultMaxTokens = DEFAULT_TOOL_RESULT_MAX_TOKENS)
        } else {
            assistant
        }

    /**
     * Image-ageing batch for [assistant]. Always [IMAGE_AGING_BATCH]: ageing one image per request
     * rewrites a message inside the cached prefix on every turn, and that drops the cached prefix each turn.
     * The assistant is unused and kept so callers share one call site with [observationMaskBatch].
     */
    fun imageAgingBatch(assistant: Assistant?): Int = IMAGE_AGING_BATCH

    fun observationMaskBatch(assistant: Assistant?): Int =
        if (isActive(assistant)) OBSERVATION_MASK_BATCH else 1

    /**
     * How many of the oldest [total] items to age when the newest [keep] stay verbatim, aging in
     * steps of [batch]. With batch 1 this is exactly `total - keep` (the classic behaviour); with a
     * larger batch the count only moves every [batch] new items, so the request prefix before the
     * newest items stays byte-identical between those steps.
     */
    fun batchedAgedCount(total: Int, keep: Int, batch: Int): Int {
        val over = total - keep.coerceAtLeast(0)
        if (over <= 0) return 0
        val step = batch.coerceAtLeast(1)
        return (over / step) * step
    }

    /**
     * Responses relays may use the body key independently of the X-Session-ID header. Use the
     * same conversation UUID across turns, tool calls and retries. GenerationLoop gives explicit
     * custom bodies precedence. Chat Completions keeps its official-host-only bot policy.
     */
    fun promptCacheKey(assistant: Assistant?, provider: ProviderSetting, conversationId: Uuid?): String? {
        if (conversationId == null || provider !is ProviderSetting.OpenAI || !provider.promptCaching) return null
        val host = provider.baseUrl.toHttpUrlOrNull()?.host ?: return null
        return when {
            isActive(assistant) && host == OPENAI_API_HOST -> "clma-bot:$conversationId"
            provider.useResponseApi -> conversationId.toString()
            else -> null
        }
    }

    /**
     * Whether a finished turn should arm the idle pre-compaction: a cost-saving bot, automatic
     * compaction on, a normal (not regenerate-range) turn and a persisted conversation.
     */
    fun shouldArmIdleCompaction(
        assistant: Assistant?,
        autoCompactionEnabled: Boolean,
        regeneratingRange: Boolean,
        temporaryConversation: Boolean,
    ): Boolean = isActive(assistant) && autoCompactionEnabled && !regeneratingRange && !temporaryConversation

    /**
     * Idle pre-compaction runs only when the request as it stands already reaches the automatic
     * compaction trigger. The next send adds a user message on top, so that send would compact
     * anyway: running it early costs the same one summary call, only earlier. Below the trigger it
     * never runs, so it never adds a compaction the user would not have had.
     */
    fun idleCompactionDue(estimatedTokens: Int, triggerTokens: Int?): Boolean =
        triggerTokens != null && triggerTokens > 0 && estimatedTokens >= triggerTokens
}
