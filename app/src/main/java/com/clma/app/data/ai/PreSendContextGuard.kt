package com.clma.app.data.ai

import com.clma.ai.core.MessageRole
import com.clma.ai.core.TokenUsage
import com.clma.ai.provider.Model
import com.clma.ai.registry.ContextWindowCatalog
import com.clma.ai.provider.reportedContextLength
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.ai.util.MediaLimits
import com.clma.app.data.ai.document.DEFAULT_ATTACHMENT_INLINE_LIMIT_KIB
import com.clma.app.data.ai.document.exceedsAttachmentInlineLimit
import com.clma.app.data.ai.transformers.DocumentAsPromptTransformer
import com.clma.app.data.botmode.BotCostPolicy
import kotlinx.datetime.LocalDateTime

/** What to do with a new user turn before its request goes out. */
sealed interface PreSendContextDecision {
    /** Send as is. */
    data object Send : PreSendContextDecision

    /** Automatic compaction is on and the request already reaches its trigger: compact first. */
    data class Compact(val estimatedTokens: Int, val triggerTokens: Int) : PreSendContextDecision

    /**
     * Automatic compaction is off and the request is clearly larger than the model's window: it
     * would only come back as a "context too long" error (and be paid for), so do not send it.
     */
    data class OverHardLimit(val estimatedTokens: Int, val limitTokens: Int) : PreSendContextDecision

    /**
     * The request would be too large to build in memory (text plus base64 media), independent
     * of tokens: images count as ~1K tokens each but can be MBs of base64. [compact] is true when
     * automatic compaction is on and should run first; otherwise the turn is refused.
     */
    data class OverByteLimit(
        val estimatedBytes: Long,
        val limitBytes: Long,
        val compact: Boolean,
    ) : PreSendContextDecision

    /** An audio file in the message being sent is over [MediaLimits.MAX_INLINE_MEDIA_BYTES]. */
    data class MediaTooLarge(val fileName: String, val sizeBytes: Long) : PreSendContextDecision
}

/** True when the decision asks for a compaction before sending. */
val PreSendContextDecision.shouldCompact: Boolean
    get() = this is PreSendContextDecision.Compact ||
        (this is PreSendContextDecision.OverByteLimit && compact)

/**
 * Pre-send check for a new user turn.
 *
 * Automatic compaction otherwise only runs after a tool result (driven by provider-reported
 * usage) or after the provider already rejected a request as too long. A turn that starts over
 * the window - a long chat, a big attachment, the "继续" after a failed reply - was therefore
 * always sent, and always failed.
 *
 * Why this is cheap and does not over-trigger, which is why the original code avoided
 * estimating here:
 * - It only runs at the start of a new user turn (the last message is the user's). Tool
 *   continuations and approvals inside a turn keep the usage-driven path, so the model still
 *   gets to run its tools before anything is compacted.
 * - [ContextBudgetPlanner.estimateInputTokens] anchors on the newest provider-reported usage
 *   (which already includes system prompt and tool schemas) and only estimates the messages after
 *   it - typically just the new user message - so it is both accurate and O(new messages).
 * - After a compaction, usage reported before it describes the old, larger request; it is then
 *   ignored and the compacted view is estimated directly, the same check the compaction code
 *   uses to size its tail, so a fresh compaction does not immediately trigger another one.
 * - The hard-limit refusal only fires [HARD_LIMIT_TOLERANCE_PERCENT] over the known window, so
 *   the conservative estimator or a slightly rounded registry value cannot block a request
 *   that would have fit.
 */
object PreSendContextGuard {
    const val HARD_LIMIT_TOLERANCE_PERCENT = 110

    /** Upper bound of the request-size cap: 64 MB. */
    const val MAX_REQUEST_BYTES_CEILING: Long = 64L * 1024 * 1024

    /**
     * An image is re-encoded as JPEG (longest edge 4096 px) before it is sent, so its base64 is
     * usually far smaller than the original file (a 12 MB PNG screenshot becomes ~1-2 MB). Count
     * at most this much per image instead of the raw file size.
     */
    const val MAX_ESTIMATED_IMAGE_BYTES: Long = 4L * 1024 * 1024

    private const val DOCUMENT_OVERVIEW_BYTES = 4_096L
    private const val MAX_ESTIMATED_DOCUMENT_BYTES = DocumentAsPromptTransformer.INLINE_PREVIEW_CHARS * 4L

    /** min(64 MB, heap / 6): building a request briefly needs a few times its size. */
    fun defaultMaxRequestBytes(maxHeapBytes: Long = Runtime.getRuntime().maxMemory()): Long =
        minOf(MAX_REQUEST_BYTES_CEILING, maxHeapBytes / 6)

    /**
     * Rough in-memory size of the request built from [messages]: UTF-8 text bytes plus media file
     * sizes x 4/3 (base64). Applies the same request-only image ageing the generation loop does
     * ([ageOldToolImages], [ageOldUserImages]) so aged-out images are not counted. [fileSize]
     * returns the size of a `file:` URL, or null when unknown.
     *
     * [imageAgingBatch] must be the batch the generation loop uses for this conversation
     * ([com.clma.app.data.botmode.BotCostPolicy.imageAgingBatch]). The default matches it;
     * counting with a smaller batch would miss images the request still sends.
     *
     * Tool outputs are counted in full (before the observation mask and the tool-result budget),
     * so the text side is an upper bound for every batch size.
     */
    fun estimateRequestBytes(
        messages: List<UIMessage>,
        imageAgingBatch: Int = BotCostPolicy.IMAGE_AGING_BATCH,
        fileSize: (String) -> Long?,
    ): Long = estimateRequestBytes(messages, imageAgingBatch, DEFAULT_ATTACHMENT_INLINE_LIMIT_KIB, fileSize)

    private fun estimateRequestBytes(
        messages: List<UIMessage>,
        imageAgingBatch: Int,
        inlineLimitKiB: Int,
        fileSize: (String) -> Long?,
    ): Long = rawRequestBytes(
        messages.ageOldToolImages(batch = imageAgingBatch).ageOldUserImages(batch = imageAgingBatch),
        fileSize,
        inlineLimitKiB = inlineLimitKiB,
    )

    /** UTF-8 size without allocating a second copy of potentially large text. */
    internal fun utf8Bytes(text: String): Long {
        var bytes = 0L
        var index = 0
        while (index < text.length) {
            val char = text[index++]
            bytes += when {
                char.code < 0x80 -> 1
                char.code < 0x800 -> 2
                char.isHighSurrogate() && index < text.length && text[index].isLowSurrogate() -> {
                    index++
                    4
                }
                else -> 3
            }
        }
        return bytes
    }

    internal fun projectedLimitExceeded(estimatedTokens: Int, inputCapacity: Int?): Boolean =
        inputCapacity != null && estimatedTokens.toLong() > inputCapacity.toLong() * HARD_LIMIT_TOLERANCE_PERCENT / 100L

    /** Estimate wire bytes before request-only ageing, with video bounded by the native upload budget. */
    @Suppress("DEPRECATION")
    fun rawRequestBytes(
        messages: List<UIMessage>,
        fileSize: (String) -> Long?,
        includeUiParts: Boolean = true,
        inlineLimitKiB: Int = DEFAULT_ATTACHMENT_INLINE_LIMIT_KIB,
    ): Long {
        fun base64(bytes: Long) = bytes / 3 * 4 + 4
        fun media(url: String, cap: Long = Long.MAX_VALUE): Long = when {
            url.startsWith("data:") || url.startsWith("http") -> url.length.toLong()
            else -> base64(minOf(fileSize(url) ?: 0L, cap))
        }
        var videoBudget = MediaLimits.MAX_NATIVE_VIDEO_BYTES
        fun part(part: UIMessagePart): Long = when (part) {
            is UIMessagePart.Text -> utf8Bytes(part.text)
            is UIMessagePart.Reasoning -> if (includeUiParts) part.reasoning.length.toLong() else 0L
            is UIMessagePart.Image -> media(part.url, MAX_ESTIMATED_IMAGE_BYTES)
            is UIMessagePart.Video -> {
                val size = fileSize(part.url) ?: 0L
                if (size in 1..videoBudget) {
                    videoBudget -= size
                    base64(size)
                } else 0L
            }
            is UIMessagePart.Audio -> media(part.url)
            is UIMessagePart.Document -> if (includeUiParts) {
                val bytes = fileSize(part.url) ?: 0L
                if (exceedsAttachmentInlineLimit(bytes, inlineLimitKiB)) {
                    DOCUMENT_OVERVIEW_BYTES
                } else {
                    minOf(bytes, MAX_ESTIMATED_DOCUMENT_BYTES)
                }
            } else {
                0L
            }
            is UIMessagePart.Tool -> if (ContextCompactionPresentation.isDisplayTool(part)) {
                0L
            } else {
                utf8Bytes(part.input) + part.output.sumOf(::part)
            }
            is UIMessagePart.ToolCall -> utf8Bytes(part.arguments)
            is UIMessagePart.ToolResult -> utf8Bytes(part.content.toString())
            else -> 0L
        }
        return messages.sumOf { message ->
            val documentsInlined = message.parts.any {
                it is UIMessagePart.Text && ContextBudgetPlanner.isInlinedDocumentText(it.text)
            }
            message.parts.sumOf { if (documentsInlined && it is UIMessagePart.Document) 0L else part(it) } +
                (message.nativeResponsesContext?.wireBytes ?: 0)
        }
    }

    /** The first audio attachment over the inline limit. Oversized video uses frame previews. */
    fun oversizedMedia(messages: List<UIMessage>, fileSize: (String) -> Long?): PreSendContextDecision.MediaTooLarge? {
        val last = messages.lastOrNull() ?: return null
        last.parts.forEach { part ->
            val (url, name) = when (part) {
                is UIMessagePart.Audio -> part.url to part.url.substringAfterLast('/')
                else -> return@forEach
            }
            val size = fileSize(url) ?: return@forEach
            if (size > MediaLimits.MAX_INLINE_MEDIA_BYTES) {
                return PreSendContextDecision.MediaTooLarge(name, size)
            }
        }
        return null
    }

    /**
     * The model's real window for the hard-limit check: provider metadata, else the registry.
     * Deliberately ignores the TOKENS-mode threshold, which is a compaction trigger the user
     * picked (8K by default), not a model limit.
     */
    fun hardContextLimit(
        model: Model,
        catalogWindow: Int? = ContextWindowCatalog.lookup(model.modelId),
    ): Int? = ContextWindowResolver.resolve(
        declaredCeiling = null,
        providerWindow = model.contextLength?.takeIf { it > 0 } ?: model.reportedContextLength(),
        registryWindow = catalogWindow,
    )

    /**
     * Estimated input tokens of [messages] (the request view). When [compactedAt] is set, usage
     * reported by a message created before that compaction is not trusted.
     */
    fun estimateTokens(messages: List<UIMessage>, compactedAt: LocalDateTime?): Int =
        estimateTokens(messages, compactedAt, onUsage = null)

    internal fun estimateTokens(
        messages: List<UIMessage>,
        compactedAt: LocalDateTime?,
        inlineLimitKiB: Int = DEFAULT_ATTACHMENT_INLINE_LIMIT_KIB,
        onUsage: ((TokenUsage) -> Unit)?,
    ): Int {
        if (compactedAt == null) return ContextBudgetPlanner.estimateInputTokens(messages, onUsage, inlineLimitKiB = inlineLimitKiB)
        val latestUsage = messages.lastOrNull { message ->
            val usage = message.usage
            usage != null && (usage.totalTokens > 0 || usage.promptTokens + usage.completionTokens > 0)
        }
        return if (latestUsage != null && latestUsage.createdAt >= compactedAt) {
            ContextBudgetPlanner.estimateInputTokens(messages, onUsage, inlineLimitKiB = inlineLimitKiB)
        } else {
            ContextBudgetPlanner.estimateContextTokens(messages, inlineLimitKiB)
        }
    }

    fun decide(
        messages: List<UIMessage>,
        autoCompactionEnabled: Boolean,
        triggerTokens: Int?,
        hardLimitTokens: Int?,
        compactedAt: LocalDateTime? = null,
        // Byte-size checks run only when a file-size lookup is supplied.
        fileSize: ((String) -> Long?)? = null,
        maxRequestBytes: Long = defaultMaxRequestBytes(),
        // Request-only image ageing batch of this conversation; defaults to the loop's batch.
        imageAgingBatch: Int = BotCostPolicy.IMAGE_AGING_BATCH,
        inlineLimitKiB: Int = DEFAULT_ATTACHMENT_INLINE_LIMIT_KIB,
        onThresholdEstimate: ((Int, TokenUsage?) -> Unit)? = null,
    ): PreSendContextDecision {
        // Only a brand-new user turn; tool resumes / approvals keep the usage-driven path.
        if (messages.lastOrNull()?.role != MessageRole.USER) return PreSendContextDecision.Send
        if (fileSize != null) {
            oversizedMedia(messages, fileSize)?.let { return it }
            val bytes = estimateRequestBytes(messages, imageAgingBatch, inlineLimitKiB, fileSize)
            if (bytes > maxRequestBytes) {
                return PreSendContextDecision.OverByteLimit(
                    estimatedBytes = bytes,
                    limitBytes = maxRequestBytes,
                    compact = autoCompactionEnabled,
                )
            }
        }
        if (autoCompactionEnabled) {
            val trigger = triggerTokens?.takeIf { it > 0 } ?: return PreSendContextDecision.Send
            var usage: TokenUsage? = null
            val estimated = estimateTokens(messages, compactedAt, inlineLimitKiB) { usage = it }
            onThresholdEstimate?.invoke(estimated, usage)
            return if (estimated >= trigger) {
                PreSendContextDecision.Compact(estimated, trigger)
            } else {
                PreSendContextDecision.Send
            }
        }
        val limit = hardLimitTokens?.takeIf { it > 0 } ?: return PreSendContextDecision.Send
        val estimated = estimateTokens(messages, compactedAt, inlineLimitKiB, onUsage = null)
        return if (projectedLimitExceeded(estimated, limit)) {
            PreSendContextDecision.OverHardLimit(estimated, limit)
        } else {
            PreSendContextDecision.Send
        }
    }
}
