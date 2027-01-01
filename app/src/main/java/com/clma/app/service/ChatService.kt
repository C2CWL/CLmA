package com.clma.app.service

import com.clma.app.data.ai.tools.RetiredChatToolIds
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import com.clma.ai.core.MessageRole
import com.clma.ai.core.ReasoningLevel
import com.clma.ai.core.Tool
import com.clma.ai.provider.CustomBody
import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelAbility
import com.clma.ai.provider.PromptCacheDiagnosticPurpose
import com.clma.ai.provider.ProviderManager
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.provider.nativeResponsesCompactionRoute
import com.clma.ai.provider.TextGenerationParams
import com.clma.ai.provider.chatReasoningLevels
import com.clma.ai.provider.nearestSupportedReasoningLevel
import com.clma.ai.provider.TextGenerationResult
import com.clma.ai.ui.ToolApprovalState
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.ai.ui.canResumeToolExecution
import com.clma.ai.ui.finishPendingTools
import com.clma.ai.ui.finishReasoning
import com.clma.ai.ui.isEmptyInputMessage
import com.clma.ai.util.MediaTooLargeException
import com.clma.ai.util.RequestTooLargeException
import com.clma.ai.util.isRequestTooLarge
import com.clma.app.AppScope
import com.clma.app.CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID
import com.clma.app.CHAT_LIVE_UPDATE_NOTIFICATION_CHANNEL_ID
import com.clma.app.R
import com.clma.app.RouteActivity
import com.clma.app.data.ai.AssistantResolver
import com.clma.app.data.ai.AutomationRecorder
import com.clma.app.data.ai.CompactedMessageView
import com.clma.app.data.ai.CompactionQuality
import com.clma.app.data.ai.ContextBudgetPlanner
import com.clma.app.data.ai.ContextCompactionPlanner
import com.clma.app.data.ai.ContextCompactionPresentation
import com.clma.app.data.ai.ConversationHandoff
import com.clma.app.data.ai.canReceiveHandoff
import com.clma.app.data.ai.HandoffDraft
import com.clma.app.data.ai.ContextCompactionView
import com.clma.app.data.ai.GenerationChunk
import com.clma.app.data.ai.CompactionOutcomeReason
import com.clma.app.data.ai.completedCompactionEngine
import com.clma.app.data.ai.GenerationDiagnosticStep
import com.clma.app.data.ai.GenerationDiagnostics
import com.clma.app.data.ai.GenerationDiagnostics.CompactionEntry
import com.clma.app.data.ai.GenerationDiagnostics.CompactionReason
import com.clma.app.data.ai.GenerationLoop
import com.clma.app.data.ai.ModelRouter
import com.clma.app.data.ai.PreSendContextGuard
import com.clma.app.data.ai.RequestTokenEstimate
import com.clma.app.data.ai.ToolSurfaceResolver
import com.clma.app.data.ai.local.TranslationRouter
import com.clma.app.data.ai.compaction.PrecisionObservationMaskTransformer
import com.clma.app.data.ai.compaction.tomc.TomcAgentCompiler
import com.clma.app.data.ai.compaction.tomc.TomcSummaryLedger
import com.clma.app.data.ai.compaction.tomc.TomcTurn
import com.clma.app.data.ai.document.DocumentInlineNotices
import com.clma.app.data.ai.document.DocumentSizeEstimator
import com.clma.app.data.ai.mcp.McpManager
import com.clma.app.data.ai.privacy.CloudTextMaskingSession
import com.clma.app.data.ai.prepareNativeCompactionHistory
import com.clma.app.data.ai.shouldCompact
import com.clma.app.data.ai.tools.AppPlaybookFile
import com.clma.app.data.ai.tools.AppPlaybookRules
import com.clma.app.data.ai.tools.CORE_LOCAL_TOOL_GROUPS
import com.clma.app.data.ai.tools.ChatModeTools
import com.clma.app.data.ai.tools.ChatToolFactory
import com.clma.app.data.ai.tools.ChatToolSurface
import com.clma.app.data.ai.tools.ColdMemoryDoc
import com.clma.app.data.ai.tools.ColdMemoryRules
import com.clma.app.data.ai.tools.ColdMemoryWriteResult
import com.clma.app.data.ai.tools.CompactionToolResult
import com.clma.app.data.ai.tools.HeadlessConversations
import com.clma.app.data.ai.tools.buildHandoffTool
import com.clma.app.data.ai.tools.buildProgressTool
import com.clma.app.data.ai.tools.InvalidMcpServerNamesException
import com.clma.app.data.ai.tools.LocalToolOption
import com.clma.app.data.ai.tools.LocalToolPalette
import com.clma.app.data.ai.tools.LocalTools
import com.clma.app.data.ai.tools.TOOL_CATALOG_MAX_SUMMARY_CHARS
import com.clma.app.data.ai.tools.ToolActivationState
import com.clma.app.data.ai.tools.ToolApprovalPolicy
import com.clma.app.data.ai.tools.ToolCatalog
import com.clma.app.data.ai.tools.ToolCatalogEntry
import com.clma.app.data.ai.tools.ToolCatalogSource
import com.clma.app.data.ai.tools.ToolSurfaceMode
import com.clma.app.data.ai.tools.buildColdMemoryTools
import com.clma.app.data.ai.tools.buildCompactionTools
import com.clma.app.data.ai.tools.buildMemorySearchTool
import com.clma.app.data.ai.tools.catalogCategoryKey
import com.clma.app.data.ai.tools.createConversationTools
import com.clma.app.data.ai.tools.createSearchTools
import com.clma.app.data.ai.tools.createSkillTools
import com.clma.app.data.ai.tools.createWorkspaceTools
import com.clma.app.data.ai.tools.matchAll
import com.clma.app.data.ai.tools.shouldUseExternalWebSearch
import com.clma.app.data.ai.transformers.Base64ImageToLocalFileTransformer
import com.clma.app.data.ai.transformers.DocumentAsPromptTransformer
import com.clma.app.data.ai.transformers.OcrTransformer
import com.clma.app.data.ai.transformers.PlaceholderTransformer
import com.clma.app.data.ai.transformers.PromptInjectionTransformer
import com.clma.app.data.ai.transformers.RegexOutputTransformer
import com.clma.app.data.ai.transformers.TemplateTransformer
import com.clma.app.data.ai.transformers.ThinkTagTransformer
import com.clma.app.data.ai.transformers.TimeReminderTransformer
import com.clma.app.data.ai.transformers.VideoAttachmentTransformer
import com.clma.app.data.ai.transformers.WorkspaceReminderTransformer
import com.clma.app.data.assistant.isInActiveLibrary
import com.clma.app.data.assistant.libraryScopeOf
import com.clma.app.data.assistant.withAssistantInLibrary
import com.clma.app.data.ai.automaticCompactionPolicy
import com.clma.app.data.datastore.CompactionEngine
import com.clma.app.data.ai.ScheduledJobModelPins
import com.clma.app.data.ai.scheduledJobModel
import com.clma.app.data.datastore.DEFAULT_AUTO_MODEL_ID
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.datastore.SkillGroupRules
import com.clma.app.data.datastore.findModelById
import com.clma.app.data.datastore.findProvider
import com.clma.app.data.datastore.getContextCompactionTargetTokens
import com.clma.app.data.datastore.getCurrentAssistant
import com.clma.app.data.datastore.getCurrentChatModel
import com.clma.app.data.datastore.getCatalogContextLength
import com.clma.app.data.datastore.resolveChatModel
import com.clma.app.data.event.AppEventBus
import com.clma.app.data.files.FilesManager
import com.clma.app.data.files.SkillManager
import com.clma.app.data.memory.AssistantColdMemoryStore
import com.clma.app.data.memory.ColdMemoryLexicalSearch
import com.clma.app.data.memory.ColdMemorySearchOutcome
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.AssistantAffectScope
import com.clma.app.data.model.Conversation
import com.clma.app.data.model.ConversationCompaction
import com.clma.app.data.model.MessageNode
import com.clma.app.data.model.detachedFromParent
import com.clma.app.data.model.isBot
import com.clma.app.data.model.localFileUrls
import com.clma.app.data.model.replaceRegexes
import com.clma.app.data.model.toMessageNode
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.data.repository.FolderRepository
import com.clma.app.data.repository.MemoryRepository
import com.clma.app.data.repository.WorkspaceRepository
import com.clma.app.data.repository.memoryScopeId
import com.clma.app.data.usage.UsageCallContext
import com.clma.app.data.usage.UsagePurpose
import com.clma.app.diagnostics.FunctionalDiagnostics
import com.clma.app.utils.applyPlaceholders
import com.clma.app.utils.cancelNotification
import com.clma.app.utils.sendNotification
import com.clma.app.web.BadRequestException
import com.clma.app.web.NotFoundException
import com.clma.common.android.Logging
import com.clma.tts.provider.TTSManager
import com.clma.workspace.WorkspaceShellStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.completeWith
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.time.Instant
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.uuid.Uuid

private const val TAG = "ChatService"
// Preserve the ordinary chat cache prefix across image-ageing batches.
private const val COMPACTION_REQUEST_TIMEOUT_MS = 3 * 60_000L
private const val COMPACTION_TOTAL_TIMEOUT_MS = 8 * 60_000L
private const val COMPACTION_MAX_REQUEST_OUTPUT_TOKENS = 16_384
private const val COMPACTION_MAX_RECOVERY_REQUESTS = 12
private const val MAX_PARALLEL_COMPACTION_REQUESTS = 4
private const val MAX_FULL_CONTEXT_MAP_GROUPS = 8
/**
 * Raw messages a model-initiated `compact_context` call keeps verbatim. Matches the default of
 * the manual compress dialog (`CompressContextDialog`) so the two entry points behave the same.
 */
private const val COMPACTION_TOOL_KEEP_RECENT_MESSAGES = 32
private const val COMPACTION_TOOL_LEDGER_MAX_TOKENS = 1_500
private const val COMPACTION_SUMMARY_HEADER = "[Summary of previous conversation]"
/**
 * Streaming chunks can arrive once per token. Persisting every chunk rewrites all message nodes
 * and can throttle the provider, while persisting only at the end loses the visible response when
 * the user changes screens or the process is killed. Keep the durable snapshot reasonably fresh
 * without turning Room into the stream's bottleneck.
 */
private const val STREAMING_PERSIST_INTERVAL_MS = 500L

internal class ProjectedContextLimitException(message: String) : IllegalArgumentException(message)

internal fun Throwable.isContextLimitError(): Boolean {
    val markers = listOf(
        "context length",
        "context window",
        "maximum context",
        "max context",
        "context length exceeded",
        "maximum tokens",
        "prompt is too long",
        "prompt too long",
        "too many tokens",
        "token limit",
        "input is too long",
        "exceeds the model",
        "exceed.*context",
        // OpenAI-compatible gateways answer an oversized request with 413 and this wording.
        // Without these markers the failure looks like an ordinary provider error, so the
        // automatic "compact and retry" pass never runs and the user sees the raw 413.
        "message length exceeds limit",
        "messages you submitted were too long",
        "request entity too large",
    )
    return generateSequence(this) { it.cause }
        .take(8)
        .any { cause ->
            if (cause is ProjectedContextLimitException) return@any true
            val text = (cause.message.orEmpty() + " " + cause.toString())
                .lowercase()
                .replace('_', ' ')
            markers.any { marker ->
                if (marker.contains(".*")) Regex(marker).containsMatchIn(text) else marker in text
            }
        }
}

internal fun compactionTextGenerationParams(
    model: Model,
    conversationId: Uuid,
    reasoningLevel: ReasoningLevel = ReasoningLevel.OFF,
): TextGenerationParams = TextGenerationParams(
    model = model,
    reasoningLevel = reasoningLevel,
    customHeaders = model.customHeaders,
    customBody = model.customBodies,
    sessionId = conversationId.toString(),
    promptCacheDiagnosticPurpose = PromptCacheDiagnosticPurpose.COMPACTION,
)

/** Custom bodies are merged after provider defaults, so bound their output overrides too. */
internal fun boundedCompactionOutputBody(bodies: List<CustomBody>, limit: Int): List<CustomBody> = bodies.map { body ->
    fun bounded(value: JsonElement): JsonPrimitive =
        JsonPrimitive((value as? JsonPrimitive)?.intOrNull?.coerceIn(1, limit) ?: limit)

    when (body.key) {
        "max_tokens", "max_completion_tokens", "max_output_tokens" -> body.copy(value = bounded(body.value))
        "generationConfig" -> (body.value as? JsonObject)?.let { config ->
            val output = config["maxOutputTokens"] ?: return@let body
            body.copy(value = JsonObject(config + ("maxOutputTokens" to bounded(output))))
        } ?: body
        else -> body
    }
}

internal class CompactionOutputTruncated(reason: String?) :
    IllegalStateException("Compression model reached its output limit ($reason)")

private val COMPACTION_OUTPUT_LIMIT_REASONS = setOf(
    "length",
    "max_tokens",
    "max_output_tokens",
    "incomplete:max_output_tokens",
)

private val COMPACTION_HARD_FAILURE_REASONS = setOf(
    "model_length",
    "model_context_window_exceeded",
    "incomplete",
    "content_filter",
    "safety",
    "blocked",
    "refusal",
    "failed",
    "cancelled",
    "tool_calls",
    "tool_use",
    "pause_turn",
)

/**
 * Keep any usable summary text even when a provider reports an output limit: some gateways
 * quantize token usage to 256-token steps and emit a length reason for a complete summary.
 * Reject only hard refusals/tool turns and empty output-limit responses.
 */
internal fun TextGenerationResult.requireCompleteCompactionText(): String {
    val reason = finishReason?.trim()?.lowercase()
    val normalizedReason = if (reason?.startsWith("incomplete:max_output_tokens") == true) {
        "incomplete:max_output_tokens"
    } else {
        reason?.substringBefore(':')
    }
    if (normalizedReason in COMPACTION_HARD_FAILURE_REASONS) {
        error("Compression model did not finish the summary ($finishReason)")
    }
    val text = message.toText().trim()
    if (text.isBlank()) {
        if (normalizedReason in COMPACTION_OUTPUT_LIMIT_REASONS) {
            throw CompactionOutputTruncated(finishReason)
        }
        error("Failed to generate compressed summary")
    }
    return text
}

/** A chat compaction trigger must not override the summary model's declared window. */
internal fun compactionContextLength(settings: Settings, model: Model): Int? =
    PreSendContextGuard.hardContextLimit(model, settings.getCatalogContextLength(model))

/**
 * Resolve the model to compress against. `settings.compressModelId` defaults to (and is
 * user-selectable as) the legacy "Auto" placeholder id. That model belonged to the built-in
 * "RikkaHub" provider, which is no longer shipped — resolving the placeholder as a real model
 * would surface as an opaque failure. Falls through, in order: the configured model (unless
 * it's the Auto placeholder or its provider is disabled), the current chat model (same guard),
 * then the first model belonging to any enabled provider. Returns null only when none of
 * those is usable.
 */
internal fun resolveCompressionModel(settings: Settings): Model? {
    if (settings.compactionEngine == CompactionEngine.LOCAL) return resolveLocalCompressionModel(settings)
    return resolveConfiguredCompressionModel(settings)
}

/** Budget for original evidence stored alongside the summary, not for model input. */
internal fun compactionEvidenceBudget(engine: CompactionEngine, targetTokens: Int): Int? = when (engine) {
    CompactionEngine.MODEL, CompactionEngine.FAST, CompactionEngine.NATIVE -> null
    CompactionEngine.TOMC -> targetTokens
    CompactionEngine.HYBRID, CompactionEngine.LOCAL -> targetTokens / 3
}

/** Local compaction failed: the turn must surface the error, never route to a billed model. */
internal class LocalCompactionException(cause: Exception) :
    IllegalStateException(
        "Local compaction failed; context unchanged and cloud fallback is disabled: ${cause.message}",
        cause,
    )

/** Local mode requires an explicit choice and never consults cloud/current-chat fallbacks. */
internal fun resolveLocalCompressionModel(settings: Settings): Model? {
    val model = settings.findModelById(settings.compressModelId) ?: return null
    val provider = model.findProvider(settings.providers)
    return model.takeIf {
        provider is com.clma.ai.provider.ProviderSetting.LlamaCppLocal && provider.enabled &&
            com.clma.llamacpp.LlamaCppCatalog.ENTRIES.none { entry ->
                entry.file == model.modelId && entry.projectorFile != null
            }
    }
}

private fun resolveConfiguredCompressionModel(settings: Settings): Model? {
    fun Model.takeIfUsable(): Model? {
        if (id == DEFAULT_AUTO_MODEL_ID) return null
        val provider = findProvider(settings.providers) ?: return null
        return if (provider.enabled) this else null
    }

    settings.findModelById(settings.compressModelId)?.takeIfUsable()?.let { return it }
    settings.getCurrentChatModel()?.takeIfUsable()?.let { return it }
    return settings.providers
        .filter { it.enabled }
        .flatMap { it.models }
        .firstNotNullOfOrNull { it.takeIfUsable() }
}

/**
 * The model a generation runs on: a routed fallback ([overrideModelId]) wins for that single
 * attempt, otherwise [Settings.resolveChatModel] - the same chain the chat page's top bar, model
 * chip and send guard read, so what they show is what gets called. Peer turns alone may
 * inherit the requester model when the entire target chain is unresolved.
 */
internal fun resolveGenerationModel(
    settings: Settings,
    conversation: Conversation,
    overrideModelId: Uuid? = null,
    peerFallbackModelId: Uuid? = null,
): Model? =
    overrideModelId?.let { settings.findModelById(it) }
        ?: settings.resolveChatModel(conversation.chatModelId, conversation.assistantId)
        ?: peerFallbackModelId?.let { settings.findModelById(it) }

/** Message for the compression failure thrown when [resolveCompressionModel] finds nothing
 *  usable, naming the setting so the resulting error card is actionable. */
internal fun compressionModelUnavailableMessage(): String =
    "No enabled provider is available for compression. Set a different model under " +
        "\"Compress Model\" in Settings."

/**
 * Locates the [UIMessagePart.Tool] with [toolCallId] anywhere in [conversation]'s message
 * nodes, across every message version in each node (not just the currently-selected
 * branch) - the same scope [ChatService.handleToolApproval] mutates. Returns null if no
 * such part exists.
 */
internal fun findToolCallPart(conversation: Conversation, toolCallId: String): UIMessagePart.Tool? =
    conversation.messageNodes.asSequence()
        .flatMap { it.messages.asSequence() }
        .flatMap { it.parts.asSequence() }
        .filterIsInstance<UIMessagePart.Tool>()
        .firstOrNull { it.toolCallId == toolCallId }

/**
 * Returns [conversation] with the [UIMessagePart.Tool] matching [toolCallId] replaced by
 * [transform]'s result, wherever it appears (see [findToolCallPart]). Returns [conversation]
 * unchanged if no matching part exists.
 */
internal fun replaceToolCallPart(
    conversation: Conversation,
    toolCallId: String,
    transform: (UIMessagePart.Tool) -> UIMessagePart.Tool,
): Conversation {
    var found = false
    val updatedNodes = conversation.messageNodes.map { node ->
        node.copy(
            messages = node.messages.map { msg ->
                msg.copy(
                    parts = msg.parts.map { part ->
                        if (part is UIMessagePart.Tool && part.toolCallId == toolCallId) {
                            found = true
                            transform(part)
                        } else part
                    }
                )
            }
        )
    }
    return if (found) conversation.copy(messageNodes = updatedNodes) else conversation
}

/**
 * A non-advancing automatic-compaction boundary is a no-op: keep the existing view and continue
 * the turn. Short conversations held back by the recent-message floor must not abort generation.
 */
internal fun automaticCompactionBoundaryIsNoOp(
    rawTailStartIndex: Int,
    currentTailStartIndex: Int,
    messageCount: Int,
): Boolean = rawTailStartIndex <= currentTailStartIndex || rawTailStartIndex !in 1..messageCount
/**
 * Keeps recent context raw when a compaction boundary is chosen: at least the latest
 * [keepRecentMessages] messages and the latest two user turns (and everything after them).
 * Context compaction is a summary of older history, not a replacement for the messages the user
 * is actively working with; letting a boundary pass either floor makes recent context appear to
 * disappear. Overflow recovery can opt out via [allowCompactingRecentTurns].
 */
internal fun compactionTailStartPreservingRecentTurns(
    requestedTailStart: Int,
    messages: List<UIMessage>,
    keepRecentMessages: Int = COMPACTION_TOOL_KEEP_RECENT_MESSAGES,
    allowCompactingRecentTurns: Boolean = false,
): Int {
    if (allowCompactingRecentTurns) return requestedTailStart
    val userTurnFloor = ContextCompactionPlanner.recentUserTurnsStartIndex(messages)
    val recentMessageFloor = (messages.size - keepRecentMessages.coerceAtLeast(0)).coerceAtLeast(0)
    return minOf(requestedTailStart, userTurnFloor, recentMessageFloor)
}

/** Automatic compaction never folds the latest user turn, including all following tool calls. */
internal fun automaticCompactionTailStart(requestedTailStart: Int, messages: List<UIMessage>): Int {
    val currentTurn = messages.indexOfLast { it.role == MessageRole.USER && !it.isSynthetic }
    return if (currentTurn < 0) requestedTailStart else minOf(requestedTailStart, currentTurn)
}

/**
 * `compact_context` tail boundary. A flat message-count floor (32 messages) breaks on tool-heavy
 * conversations because CLmA stores every tool call and its result inside ONE assistant message:
 * 32 messages can hold 100K+ tokens, or nearly the whole uncompressed history, so the boundary
 * cannot advance and compaction fails with "not enough messages" (or reduces nothing).
 *
 * Keep the latest real user turn, bounded by [tailTokenBudget] estimated tokens and at least
 * [minRetainMessages] trailing messages; advance past [currentRawTailStart] when possible.
 */
internal fun toolCompactionTailStart(
    messages: List<UIMessage>,
    currentRawTailStart: Int,
    tailTokenBudget: Int = 16_384,
    minRetainMessages: Int = 4,
): Int {
    val size = messages.size
    if (size <= 1) return currentRawTailStart
    val lastUserIndex = messages.indexOfLast { it.role == MessageRole.USER && !it.isSynthetic }
    val userTurnFloor = if (lastUserIndex >= 0) lastUserIndex else size

    var tailTokens = 0L
    var tokenFloor = size
    for (index in size - 1 downTo 0) {
        tailTokens += ContextBudgetPlanner.estimateContextTokens(listOf(messages[index])).toLong()
        if (tailTokens > tailTokenBudget.coerceAtLeast(1_024)) {
            tokenFloor = index + 1
            break
        }
        tokenFloor = index
    }

    val minCountFloor = (size - minRetainMessages.coerceAtLeast(1)).coerceAtLeast(0)
    val candidate = minOf(userTurnFloor, tokenFloor.coerceAtLeast(minCountFloor)).coerceAtMost(size - 1)
    return if (candidate > currentRawTailStart) candidate else currentRawTailStart
}

/**
 * Records [compaction] via [onCreated] only when it is non-null, then returns it unchanged.
 * [ChatService.createAutomaticCompaction] returns null for a no-op boundary rather than the
 * pre-existing compaction (see its kdoc), specifically so its callers can tell a no-op apart
 * from a freshly created compaction when populating
 * [com.clma.app.data.ai.CompactedMessageView.newlyCreatedAutoCompaction] -- recording a
 * no-op there would attach a "context compacted" tool card announcing a compaction that never
 * happened. Pure so the capture rule is unit-testable without constructing a [ChatService].
 */
internal fun recordAutoCompactionIfCreated(
    compaction: ConversationCompaction?,
    onCreated: (ConversationCompaction) -> Unit,
): ConversationCompaction? {
    compaction?.let(onCreated)
    return compaction
}

/**
 * A turn "stalled" when it ended without producing text the user can read: a hard failure
 * (any error, including retry exhaustion), or a success whose final assistant message carries
 * only reasoning/tool parts (or a blank text part) with no non-blank [UIMessagePart.Text].
 * Deliberate non-goal: detecting mid-sentence truncation of a turn that DID produce text -
 * there is no reliable signal for that, so it is treated as not stalled.
 */
internal fun isStalledTurn(succeeded: Boolean, lastMessage: UIMessage?): Boolean {
    if (!succeeded) return true
    if (lastMessage == null || lastMessage.role != MessageRole.ASSISTANT) return false
    return lastMessage.parts.filterIsInstance<UIMessagePart.Text>().none { it.text.isNotBlank() }
}

internal fun createForkConversation(
    source: Conversation,
    messageNodes: List<MessageNode>,
): Conversation = Conversation(
    id = Uuid.random(),
    assistantId = source.assistantId,
    messageNodes = messageNodes,
    customSystemPrompt = source.customSystemPrompt,
    modeInjectionIds = source.modeInjectionIds,
    lorebookIds = source.lorebookIds,
    workspaceCwd = source.workspaceCwd,
    folderId = source.folderId,
    isTemporary = source.isTemporary,
)

data class ChatError(
    val id: Uuid = Uuid.random(),
    val title: String? = null,
    val error: Throwable,
    val conversationId: Uuid? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val solution: ChatErrorSolution? = null,
)

enum class ChatErrorSolution {
    CheckFastModelSettings,
}

private val inputTransformers by lazy {
    listOf(
        TimeReminderTransformer,
        PromptInjectionTransformer,
        PlaceholderTransformer,
        DocumentAsPromptTransformer,
        OcrTransformer,
        VideoAttachmentTransformer,
    )
}

private val outputTransformers by lazy {
    listOf(
        ThinkTagTransformer,
        Base64ImageToLocalFileTransformer,
        RegexOutputTransformer,
    )
}

/** Aux-generation kind tracked by [AuxJobRegistry]. */
internal enum class AuxJobKind { TITLE, SUGGESTION, IDLE_COMPACTION }

/**
 * Tracks the in-flight title/suggestion job per (conversation, kind) so a burst of aux
 * generations can't pile up against the same llama.cpp server slot and evict the main
 * conversation's cached prompt prefix. [launch] cancels-and-replaces any previous job
 * registered for the same key; [cancelAll] cancels every job for one conversation without
 * touching another conversation's. Jobs deregister themselves on completion (success,
 * failure, or cancellation) so the map never accumulates entries for finished work.
 * Extracted as a small dependency-free class so this is unit-testable without an Android
 * runtime or a constructed [ChatService].
 */
internal class AuxJobRegistry {
    private val jobs = ConcurrentHashMap<Pair<Uuid, AuxJobKind>, Job>()

    fun launch(
        scope: CoroutineScope,
        conversationId: Uuid,
        kind: AuxJobKind,
        block: suspend () -> Unit,
    ): Job {
        val key = conversationId to kind
        jobs[key]?.cancel()
        // LAZY-start + register-before-start (mirrors ConversationSession.setJob) so the
        // completion handler below can never fire before the job is in the map.
        val job = scope.launch(start = CoroutineStart.LAZY) { block() }
        job.invokeOnCompletion { jobs.remove(key, job) }
        jobs[key] = job
        job.start()
        return job
    }

    fun cancelAll(conversationId: Uuid) {
        jobs.keys
            .filter { it.first == conversationId }
            .forEach { key -> jobs[key]?.cancel() }
    }

    /** True while a job is registered for this key. Test-observability hook for the
     *  deregister-on-completion guarantee [launch] documents. */
    internal fun isTracked(conversationId: Uuid, kind: AuxJobKind): Boolean =
        jobs.containsKey(conversationId to kind)
}

class ChatService(
    private val context: Application,
    private val appScope: AppScope,
    private val appEventBus: AppEventBus,
    private val settingsStore: SettingsStore,
    private val conversationRepo: ConversationRepository,
    private val memoryRepository: MemoryRepository,
    private val generationLoop: GenerationLoop,
    private val translationHandler: TranslationRouter,
    private val templateTransformer: TemplateTransformer,
    private val providerManager: ProviderManager,
    private val localTools: LocalTools,
    private val chatToolFactory: ChatToolFactory,
    val mcpManager: McpManager,
    private val filesManager: FilesManager,
    private val skillManager: SkillManager,
    private val toolApprovalPreferences: com.clma.app.data.preferences.ToolApprovalPreferences,
    private val workspaceRepository: WorkspaceRepository,
    private val cloudTextMasking: CloudTextMaskingSession,
    private val folderRepository: FolderRepository,
    private val ttsManager: TTSManager,
) {
    // workspace 系统提示注入 (依赖 workspaceRepository, 故在类内构造)
    private val workspaceReminderTransformer = WorkspaceReminderTransformer(workspaceRepository)

    // 统一会话管理
    private val sessions = ConcurrentHashMap<Uuid, ConversationSession>()

    private val _sessionsVersion = MutableStateFlow(0L)

    // Title/suggestion aux-generation jobs, keyed per conversation - see AuxJobRegistry.
    private val auxJobs = AuxJobRegistry()

    // Model routing state: when the current model's generation fails after all
    // internal retries, this holds cooldown timers and picks the next candidate
    // from the user's favourites list. Pure in-memory — nothing persists.
    private val modelRouter = ModelRouter(
        nowMs = { android.os.SystemClock.elapsedRealtime() },
    )

    /**
     * Per-conversation mutex serialising state-mutating operations: handleToolApproval,
     * stopGeneration, the chunk-handling save path, and explicit DB writes. Without this
     * the audit reports identified multiple write races where a fresh approval mutation
     * gets clobbered by a concurrent write from a stale snapshot. Generation chunks
     * themselves are NOT held under this mutex — only the persist boundaries.
     */
    private val sessionMutexes = ConcurrentHashMap<Uuid, Mutex>()
    private fun mutexFor(conversationId: Uuid): Mutex =
        sessionMutexes.getOrPut(conversationId) { Mutex() }

    private val compactionMutexes = ConcurrentHashMap<Uuid, Mutex>()
    private fun compactionMutexFor(conversationId: Uuid): Mutex =
        compactionMutexes.getOrPut(conversationId) { Mutex() }

    private val autoCompactionFailureCounts = ConcurrentHashMap<Uuid, Int>()

    private fun isAutoCompactionCircuitBroken(conversationId: Uuid): Boolean =
        !CompactionQuality.canRetry(autoCompactionFailureCounts[conversationId] ?: 0)

    private fun recordAutoCompactionFailure(conversationId: Uuid, error: Throwable) {
        if (error is CancellationException && error !is TimeoutCancellationException) return
        val count = autoCompactionFailureCounts.compute(conversationId) { _, current -> (current ?: 0) + 1 } ?: 1
        Log.w(
            TAG,
            "Auto compaction failure #$count for $conversationId (limit=${CompactionQuality.FAILURE_LIMIT})",
            error,
        )
        if (count == CompactionQuality.FAILURE_LIMIT) {
            addError(
                IllegalStateException(context.getString(R.string.auto_compaction_paused)),
                conversationId = conversationId,
            )
        }
    }

    private fun clearAutoCompactionFailure(conversationId: Uuid) {
        autoCompactionFailureCounts.remove(conversationId)
    }

    /** Serialises full conversation rewrites, including periodic streaming snapshots. */
    private val persistenceMutexes = ConcurrentHashMap<Uuid, Mutex>()
    private fun persistenceMutexFor(conversationId: Uuid): Mutex =
        persistenceMutexes.getOrPut(conversationId) { Mutex() }

    /**
     * T-03 / (1) - per-conversation activation state for the progressive tool catalog.
     *
     * Deliberately session-scoped and never persisted: which schemas the model opened is
     * discovery state, not user data, and losing it merely costs the model one extra
     * `tool_search` round-trip. [ToolActivationState] prunes names that leave the catalog on the
     * next turn, so a deleted server cannot leave a stale activation behind.
     */
    private val toolActivations = ConcurrentHashMap<Uuid, ToolActivationState>()

    private fun toolActivationFor(conversationId: Uuid): ToolActivationState =
        toolActivations.getOrPut(conversationId) { ToolActivationState() }

    /**
     * Builds the model-facing definition for one MCP tool. Extracted from the tool assembly block
     * so the direct surface and the catalog surface emit byte-identical definitions - if they
     * ever drift, a tool the model activates would behave differently from the same tool when
     * exposed directly.
     */
    private fun buildMcpTool(
        serverId: Uuid,
        serverName: String,
        tool: com.clma.app.data.ai.mcp.McpTool,
    ): Tool {
        // Namespace MCP tools by a server-id slug so two enabled servers that each expose a tool
        // of the same name don't collide (which would 400 or mis-route to whichever server
        // registered last). Built by the same buildMcpToolName helper mcp_list_tools uses to
        // advertise this name to the model (#88), so the two can never drift. The execute lambda
        // below still calls callTool with the REAL tool.name, since the namespacing exists only
        // on the model-facing surface.
        val mcpToolName = com.clma.app.data.ai.mcp.buildMcpToolName(serverId, serverName, tool.name)
        return Tool(
            name = mcpToolName,
            description = tool.description ?: "",
            parameters = { tool.inputSchema },
            // MCP servers' tool surfaces are opaque to us - we can't tell read from write or safe
            // from destructive - so every MCP call asks by default. `mcp__*` asks in Semi/Manual
            // regardless of the user's blacklist; Auto mode waives it (拍板 2026-10-16), and only
            // the named floor (mcp_add / mcp_update / …) still confirms every call. The HARDLINE
            // floor still applies via HardlineCommandGuard's `mcp__*` branch, which scans every
            // string arg for shell-content patterns (rm -rf /, mkfs, shutdown, encoded payloads).
            needsApproval = { true },
            execute = { mcpManager.callTool(serverId, tool.name, it.jsonObject) },
        )
    }

    /**
     * Catalog summary for one MCP tool. Kept short on purpose: the catalog exists to avoid
     * shipping full schemas, so a summary that grew to schema size would defeat it. The
     * `[untrusted]` marker matters - an MCP server's description is data we did not author, and
     * it is now the only thing the model sees before deciding to open the tool.
     */
    private fun mcpCatalogSummary(tool: com.clma.app.data.ai.mcp.McpTool): String {
        val firstLine = tool.description
            .orEmpty()
            .lineSequence()
            .firstOrNull { line -> line.isNotBlank() }
            .orEmpty()
            .trim()
        if (firstLine.isEmpty()) {
            return "[untrusted] External MCP tool with no description."
        }
        return "[untrusted] " + firstLine.take(TOOL_CATALOG_MAX_SUMMARY_CHARS)
    }


    /**
     * A monotonically increasing marker lets a flush tell whether a newer stream chunk arrived
     * while the Room transaction was in progress. Removing only the marker we observed avoids
     * dropping that newer dirty state.
     */
    private val streamingPersistenceSequence = AtomicLong(0L)
    private val pendingStreamingPersistence = ConcurrentHashMap<Uuid, Long>()
    private val lastStreamingPersistAt = ConcurrentHashMap<Uuid, Long>()

    // This starts before the chat coroutine is dispatched, so a user can background the app
    // immediately after pressing Send without racing the foreground-service promotion.
    private val foregroundWorkTracker = ForegroundWorkTracker(
        onFirstAcquire = { ChatGenerationForegroundService.start(context) },
        onLastRelease = { ChatGenerationForegroundService.stop(context) },
    )

    /**
     * P2-08 — a foreground-service claim for work that is not a chat generation.
     *
     * [com.clma.app.subagent.SubAgentEngine] holds one claim for the whole life of a
     * sub-agent run, because a background dispatch can outlive the parent turn and spans gaps —
     * tool execution, a concurrency-slot wait, the parent-notification wait — where none of our
     * generations is in flight, so the service would otherwise stop and the process become
     * reclaimable mid-orchestration.
     *
     * The claim lands on the same [foregroundWorkTracker] the generations use, so the service
     * starts on the first claim and stops on the last: an orchestration ending cannot stop a
     * service a live generation still needs, and a tracker back at zero cannot leave the service
     * running with no active run (the P2-08 red line). The returned callback is idempotent; call
     * it from the `finally` that ends the owning work so a cancelled or failed run releases too.
     */
    fun retainForegroundForActiveRun(): () -> Unit = foregroundWorkTracker.acquire()

    /**
     * Per-conversation notification id / PendingIntent request-code allocator.
     *
     * conversationId.hashCode() (the previous scheme) can collide across different
     * conversationIds, which would let one conversation's live-update notification refresh
     * clobber another's, or let a stale PendingIntent's FLAG_UPDATE_CURRENT silently repoint
     * at the wrong conversation. This registry hands out a distinct, stable sequence number
     * per conversationId instead: stable so repeated calls keep landing on the same
     * notification/PendingIntent (update-in-place, no stacking), collision-free since two
     * different conversationIds can never share a slot.
     */
    private val conversationNotificationSequence = ConcurrentHashMap<Uuid, Int>()
    private val nextConversationNotificationSequence = AtomicInteger(0)

    private fun notificationSequenceFor(conversationId: Uuid): Int =
        conversationNotificationSequence.computeIfAbsent(conversationId) {
            nextConversationNotificationSequence.incrementAndGet()
        }

    /**
     * Hydrate the in-memory session for [conversationId] from disk if it's currently
     * blank. Used by entry points (callback handlers, approval handlers) that may be hit
     * after a process restart with an empty session map — without this they read an
     * empty Conversation, mutate it, and `saveConversation` then OVERWRITES the persisted
     * state with empty content (silent data loss). Idempotent and cheap when the session
     * is already populated.
     */
    suspend fun ensureHydrated(conversationId: Uuid) {
        val session = getOrCreateSession(conversationId)
        if (session.state.value.messageNodes.isEmpty()) {
            val fromDb = conversationRepo.getConversationById(conversationId) ?: return
            if (fromDb.messageNodes.isNotEmpty()) {
                updateConversation(conversationId, fromDb)
            }
        }
    }

    // Conversations we have already told that the selected model can't use tools. Kept so the
    // warning below fires once per conversation instead of on every turn — see its call site.
    private val toolUnavailableWarned = ConcurrentHashMap.newKeySet<Uuid>()

    // 错误状态
    private val _errors = MutableStateFlow<List<ChatError>>(emptyList())
    val errors: StateFlow<List<ChatError>> = _errors.asStateFlow()

    fun addError(
        error: Throwable,
        conversationId: Uuid? = null,
        title: String? = null,
        solution: ChatErrorSolution? = null,
    ) {
        if (error is CancellationException) return
        FunctionalDiagnostics.failure("chat.error")
        _errors.update { it + ChatError(title = title, error = error, conversationId = conversationId, solution = solution) }
    }

    /**
     * Tells the user when an attached document was too large for the model's context and only
     * its beginning was sent (DocumentAsPromptTransformer reports this per document). Shown once
     * per document, through the same card as other chat warnings.
     */
    private fun surfaceDocumentTruncations(conversationId: Uuid) {
        if (!DocumentInlineNotices.hasPending()) return
        val urls = getConversationFlow(conversationId).value.currentMessages.flatMap { message ->
            message.parts.filterIsInstance<UIMessagePart.Document>().map { it.url }
        }
        DocumentInlineNotices.takeFor(urls).forEach { notice ->
            addError(
                IllegalStateException(
                    context.getString(R.string.document_truncated_warning, notice.fileName, notice.shownPercent)
                ),
                conversationId,
                title = context.getString(R.string.document_truncated_title),
            )
        }
    }

    fun dismissError(id: Uuid) {
        _errors.update { list -> list.filter { it.id != id } }
    }

    fun clearAllErrors() {
        _errors.value = emptyList()
    }

    // 生成完成流
    private val _generationDoneFlow = MutableSharedFlow<Uuid>()
    val generationDoneFlow: SharedFlow<Uuid> = _generationDoneFlow.asSharedFlow()

    // 前台状态管理
    private val _isForeground = MutableStateFlow(false)
    val isForeground: StateFlow<Boolean> = _isForeground.asStateFlow()

    private val lifecycleObserver = LifecycleEventObserver { _, event ->
        when (event) {
            Lifecycle.Event.ON_START -> _isForeground.value = true
            Lifecycle.Event.ON_STOP -> {
                _isForeground.value = false
                // A user leaving the app does not cancel AppScope generation. Flush the latest
                // in-memory stream state while the process is still alive so returning to the
                // conversation (or an imminent process kill) never falls behind the UI.
                appScope.launch(Dispatchers.IO) {
                    runCatching { flushStreamingPersistence() }
                        .onFailure { Log.w(TAG, "flushStreamingPersistence on stop failed", it) }
                }
            }
            else -> {}
        }
    }

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(lifecycleObserver)
    }

    fun cleanup() = runCatching {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(lifecycleObserver)
        messageDeleteBarriers.clear()
        sessions.keys.forEach { AgentOverlay.clearPending(context, it) }
        sessions.values.forEach { it.cleanup() }
        sessions.clear()
        sessionMutexes.clear()
        compactionMutexes.clear()
        persistenceMutexes.clear()
        pendingStreamingPersistence.clear()
        lastStreamingPersistAt.clear()
    }.onFailure {
        // Don't let a teardown hiccup escape, but don't swallow it silently either —
        // a failure here can leave the lifecycle observer registered (slow leak).
        Log.w(TAG, "cleanup failed", it)
    }

    // ---- Session 管理 ----

    private fun getOrCreateSession(conversationId: Uuid): ConversationSession {
        var created = false
        val session = sessions.computeIfAbsent(conversationId) { id ->
            created = true
            val settings = settingsStore.settingsFlow.value
            val assistantId = settings.withAssistantInLibrary(botMode = false).getCurrentAssistant().id
            ConversationSession(
                id = id,
                // A first send can queue before initializeConversation applies the preset.
                initial = Conversation.ofId(id = id, assistantId = assistantId)
                    .copy(agentModeEnabled = settings.agentModeForNewChat(assistantId)),
                scope = appScope,
                onIdle = { removeSession(it) },
                onGenerationFinished = { id, cause ->
                    val session = sessions[id]
                    messageDeleteBarriers.remove(id)
                    if (cause != null && cause !is ChannelTurnCancelled) session?.messageQueue?.pause()
                    if (session != null &&
                        PendingToolInteractions.hasPendingTools(session.state.value.currentMessages)
                    ) {
                        session.messageQueue.failReplyWaiters(context.getString(R.string.chat_page_voice_tool_approval))
                    }
                    appScope.launch { dispatchNextQueuedMessage(id) }
                },
            )
        }
        // Bump only after the session is in the map. A bump inside computeIfAbsent
        // runs before the insert, so collectors snapshot a missing session and stay
        // on flowOf(null) until some later bump.
        if (created) {
            _sessionsVersion.value++
            Log.i(TAG, "createSession: $conversationId (total: ${sessions.size})")
        }
        return session
    }

    private fun removeSession(conversationId: Uuid) {
        val session = sessions[conversationId] ?: return
        if (session.isInUse) {
            Log.d(TAG, "removeSession: skipped $conversationId (still in use)")
            return
        }
        if (sessions.remove(conversationId, session)) {
            session.cleanup()
            // Evict the per-conversation mutex so it doesn't accumulate forever.
            // dropSession() already removes it; removeSession() (idle eviction path)
            // was previously missing this cleanup, causing a slow leak on heavy-use
            // sessions where many conversations cycle in and out of memory.
            sessionMutexes.remove(conversationId)
            compactionMutexes.remove(conversationId)
            if (!pendingStreamingPersistence.containsKey(conversationId)) {
                persistenceMutexes.remove(conversationId)
                lastStreamingPersistAt.remove(conversationId)
            }
            _sessionsVersion.value++
            Log.i(TAG, "removeSession: $conversationId (remaining: ${sessions.size})")
        }
    }

    /**
     * Force-drop the in-memory session for [conversationId] regardless of refcount /
     * generation status. Used by /new in TelegramBotService to make sure a straggler
     * coroutine writing back to the session can't resurrect the conversation after the
     * user reset it. Safe to call when no session exists — no-op.
     */
    fun dropSession(conversationId: Uuid) {
        clearAutoCompactionFailure(conversationId)
        AgentOverlay.clearPending(context, conversationId)
        val session = sessions.remove(conversationId)
        if (session == null) return
        session.cleanup()
        sessionMutexes.remove(conversationId)
        compactionMutexes.remove(conversationId)
        pendingStreamingPersistence.remove(conversationId)
        lastStreamingPersistAt.remove(conversationId)
        messageDeleteBarriers.remove(conversationId)
        persistenceMutexes.remove(conversationId)
        _sessionsVersion.value++
        Log.i(TAG, "dropSession: $conversationId (remaining: ${sessions.size})")
    }

    // ---- 引用管理 ----

    fun addConversationReference(conversationId: Uuid) {
        getOrCreateSession(conversationId).acquire()
    }

    fun removeConversationReference(conversationId: Uuid) {
        sessions[conversationId]?.release()
    }

    private fun launchWithConversationReference(
        conversationId: Uuid,
        block: suspend () -> Unit
    ): Job = appScope.launch {
        addConversationReference(conversationId)
        try {
            block()
        } finally {
            removeConversationReference(conversationId)
        }
    }

    /**
     * Like [launchWithConversationReference], but goes through [auxJobs] so launching this
     * [kind] for [conversationId] again cancels-and-replaces the previous one, and a new main
     * generation can cancel every aux job for that conversation via [AuxJobRegistry.cancelAll].
     */
    private fun launchAuxJob(
        conversationId: Uuid,
        kind: AuxJobKind,
        block: suspend () -> Unit,
    ): Job = auxJobs.launch(appScope, conversationId, kind) {
        addConversationReference(conversationId)
        try {
            block()
        } finally {
            removeConversationReference(conversationId)
        }
    }

    // ---- 对话状态访问 ----

    fun getConversationFlow(conversationId: Uuid): StateFlow<Conversation> {
        return getOrCreateSession(conversationId).state
    }

    fun getGenerationJobStateFlow(conversationId: Uuid): Flow<Job?> {
        // Follow the CURRENT session instead of the one that happened to exist when the page
        // subscribed. A session is evicted when it goes idle and a fresh one is created on the
        // next send, so a snapshot taken at ViewModel creation could either miss that new job
        // (no spinner, no stop button) or keep reporting an evicted session's job — which is how
        // the "工作中…" footer stayed up over an already finished reply. Only an active job
        // counts as this turn even before start(); a finished job still in the slot does not.
        return _sessionsVersion.flatMapLatest {
            val jobFlow = sessions[conversationId]?.generationJob ?: return@flatMapLatest flowOf<Job?>(null)
            // setJob publishes a LAZY job, then calls start(). StateFlow does not
            // emit again when isActive flips, so filtering on isActive drops the only
            // emission: the chat page never shows cancel / streaming until it
            // resubscribes (leave the conversation and come back). A not-yet-started
            // job is still this turn. A job that already finished, but whose
            // completion callback has not cleared the slot, must not pin the indicator.
            jobFlow.map { job -> job?.takeUnless { it.isCompleted } }
        }
    }

    fun getProcessingStatusFlow(conversationId: Uuid): StateFlow<String?> {
        return getOrCreateSession(conversationId).processingStatus
    }

    fun getConversationJobs(): Flow<Map<Uuid, Job?>> {
        return _sessionsVersion.flatMapLatest {
            val currentSessions = sessions.values.toList()
            if (currentSessions.isEmpty()) {
                flowOf(emptyMap())
            } else {
                combine(currentSessions.map { s ->
                    s.generationJob.map { job -> s.id to job }
                }) { pairs ->
                    pairs.filter { it.second != null }.toMap()
                }
            }
        }
    }

    /**
     * Whether [conversationId] has a generation running right now. Same source of truth the chat
     * page reads; exposed for surfaces (the floating chat box) that only know about jobs they
     * watched start themselves, and would otherwise treat a turn begun before they opened as idle.
     */
    fun hasActiveUpdateBlockingWork(): Boolean =
        foregroundWorkTracker.activeCount > 0 || sessions.values.any { it.isGenerating }

    fun isGenerating(conversationId: Uuid): Boolean =
        sessions[conversationId]?.isGenerating == true

    private fun launchGenerationJob(
        conversationId: Uuid,
        keepAliveInBackground: Boolean = true,
        block: suspend () -> Unit,
    ): Job {
        if (!keepAliveInBackground) return appScope.launch(start = CoroutineStart.LAZY) { block() }

        val releaseForegroundWork = foregroundWorkTracker.acquire()
        GenerationDiagnostics.sendPath("job_launch")
        return appScope.launch(start = CoroutineStart.LAZY) {
            try {
                GenerationDiagnostics.sendPath("job_started")
                awaitForegroundWorkReady()
                GenerationDiagnostics.sendPath("job_foreground_ready")
                block()
            } finally {
                releaseForegroundWork()
                GenerationDiagnostics.sendPath("job_released")
            }
        }
    }


    // ---- 初始化对话 ----

    suspend fun initializeConversation(
        conversationId: Uuid,
        isTemporary: Boolean = false,
        selectAssistant: Boolean = true,
        freshLaunch: Boolean = false,
    ) {
        val session = getOrCreateSession(conversationId) // 确保 session 存在
        // Only the route which generated this ID may skip disk hydration. Restored
        // routes, explicit IDs and all other callers retain the normal lookup.
        val conversation = if (freshLaunch) null else conversationRepo.getConversationById(conversationId)
        if (conversation != null) {
            // Never replace a live in-memory conversation with the on-disk snapshot.
            //
            // With several conversations open at once the disk copy lags behind: a turn that is
            // still streaming is persisted on a throttle (persistStreamingStateIfDue) and a turn
            // that just finished may not have been written yet. Overwriting the session here made
            // the chat page / edge-bar chat box show stale (or empty) content, and with two
            // conversations replying the newest one could be replaced by the older snapshot —
            // "the second one finishes but shows the first one's output".
            //
            // Only hydrate a session we have no content for (same contract as ensureHydrated).
            // A send is queued before its lazy generation job starts; do not replace that
            // session with the on-disk snapshot or the assistant preset while initialization
            // is racing the first send.
            val inMemory = session.state.value
            val hasPendingWork = session.messageQueue.state.value.messages.isNotEmpty() ||
                session.submittingMessage != null ||
                session.isGenerating
            if (inMemory.messageNodes.isEmpty() && !hasPendingWork) {
                updateConversation(conversationId, conversation)
            } else if (inMemory.assistantId != conversation.assistantId) {
                // Keep the live content but still follow the stored assistant binding.
                updateConversationState(conversationId) { it.copy(assistantId = conversation.assistantId) }
            }
            if (selectAssistant && settingsStore.settingsFlow.value.isInActiveLibrary(conversation.assistantId)) {
                settingsStore.updateAssistant(conversation.assistantId)
            }
        } else {
            // A send can race this asynchronous initialization for a brand-new conversation.
            // Do not replace a session that already has content or queued/in-flight work with
            // the assistant preset computed from the stale empty snapshot.
            if (session.state.value.messageNodes.isNotEmpty() ||
                session.messageQueue.state.value.messages.isNotEmpty() ||
                session.submittingMessage != null ||
                session.isGenerating
            ) return
            // 新建对话, 并添加预设消息
            val currentSettings = settingsStore.settingsFlowRaw.first()
            val assistant = currentSettings.withAssistantInLibrary(botMode = false).getCurrentAssistant()
            val newConversation = Conversation.ofId(
                id = conversationId,
                assistantId = assistant.id,
                newConversation = true,
                isTemporary = isTemporary,
            ).copy(agentModeEnabled = currentSettings.agentModeForNewChat(assistant.id))
                .updateCurrentMessages(assistant.presetMessages)
            updateConversation(conversationId, newConversation)
        }
    }

    private class ChannelTurnCancelled : CancellationException()

    // ---- 发送消息 ----

    fun getMessageQueueFlow(conversationId: Uuid): StateFlow<MessageQueueState> =
        getOrCreateSession(conversationId).messageQueue.state

    fun removeQueuedMessage(conversationId: Uuid, messageId: Uuid) {
        sessions[conversationId]?.messageQueue?.remove(messageId)?.let(::cleanupQueuedAttachments)
        dispatchNextQueuedMessage(conversationId)
    }

    fun beginEditQueuedMessage(conversationId: Uuid, messageId: Uuid): QueuedMessage? =
        sessions[conversationId]?.messageQueue?.beginEdit(messageId)

    fun finishEditQueuedMessage(
        conversationId: Uuid,
        messageId: Uuid,
        parts: List<UIMessagePart>? = null
    ) {
        sessions[conversationId]?.messageQueue?.finishEdit(messageId, parts)
            ?.let(::cleanupQueuedAttachments)
        dispatchNextQueuedMessage(conversationId)
    }

    private fun cleanupQueuedAttachments(previous: QueuedMessage) {
        val candidates = previous.parts.localFileUrls()
        if (candidates.isEmpty()) return
        appScope.launch {
            try {
                // 未打开的会话及未选中的分支也可能引用同一附件。
                val persistedReferences =
                    candidates.filter { conversationRepo.hasFileReference(it) }.toSet()
                // 数据库查询挂起期间队列可能已推进，删除前重新读取内存引用。
                val currentSessions = sessions.values.toList()
                val unusedFiles = unreferencedQueuedAttachmentUrls(
                    previous = previous,
                    conversations = currentSessions.map { it.state.value },
                    pendingMessages = currentSessions.flatMap {
                        it.messageQueue.state.value.messages + listOfNotNull(it.submittingMessage)
                    },
                ) - persistedReferences
                if (unusedFiles.isNotEmpty()) {
                    filesManager.deleteChatFiles(unusedFiles.map { it.toUri() })
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // 无法确认引用时保留文件，避免误删。
                Log.w(TAG, "Failed to clean queued attachments", e)
            }
        }
    }

    fun resumeMessageQueue(conversationId: Uuid) {
        sessions[conversationId]?.messageQueue?.resume()
        dispatchNextQueuedMessage(conversationId)
    }

    fun sendMessage(
        conversationId: Uuid,
        content: List<UIMessagePart>,
        answer: Boolean = true,
        reasoningOverride: ReasoningLevel? = null,
    ) {
        if (content.isEmptyInputMessage()) return
        FunctionalDiagnostics.event("message.enqueue")
        GenerationDiagnostics.sendPath("enqueue_begin", "parts=${content.size}")
        val session = getOrCreateSession(conversationId)
        synchronized(session) {
            GenerationDiagnostics.sendPath("session_lock_acquired")
            if (session.messageQueue.state.value.messages.isEmpty()) session.messageQueue.resume()
            session.messageQueue.enqueue(content, answer, reasoningOverride = reasoningOverride.takeIf { answer })
            GenerationDiagnostics.sendPath("enqueued", "queued=${session.messageQueue.state.value.messages.size}")
            dispatchNextQueuedMessage(conversationId)
        }
        GenerationDiagnostics.sendPath("enqueue_end")
    }

    /**
     * 生成中插话：把用户消息并入**当前回合**的下一次模型请求，而不是排到本轮结束之后。
     *
     * 与 [sendMessage] 的区别：生成中 [sendMessage] 会进入 MessageQueue，必须等整个
     * turn 结束才派发；插话由 GenerationLoop 在下一次模型请求前消费，模型能立刻看到
     * 新指令并调整方向。
     *
     * @return 已暂存插话的消息 id，可在被消费前撤销；null 表示当前没有进行中的生成
     * （空闲或正在等待工具审批），调用方应保留草稿并提示用户。
     */
    fun interjectMessage(conversationId: Uuid, content: List<UIMessagePart>): Uuid? {
        if (content.isEmptyInputMessage()) return null
        val session = getOrCreateSession(conversationId)
        // 空闲或只剩待审批工具时没有可插话的回合：交给调用方提示，不静默吞掉输入。
        if (!session.isGenerating) return null
        // 同步入队：调用方拿到 id 时消息一定已经在队列里，不会出现
        // “返回成功但异步入队失败、草稿已清空”的窗口。
        val settings = settingsStore.settingsFlow.value
        val conversation = session.state.value
        val assistant = AssistantResolver.forConversation(
            settings = settings,
            conversationAssistantId = conversation.assistantId,
        ).assistant
        val parts = try {
            preprocessUserInputParts(content, assistant)
        } catch (e: Exception) {
            // 预处理（正则替换等）失败：返回 null 让调用方保留草稿。
            Log.w(TAG, "interjectMessage preprocess failed", e)
            addError(
                error = e,
                conversationId = conversationId,
                title = context.getString(R.string.error_title_send_message),
            )
            return null
        }
        val steerMessage = UIMessage(role = MessageRole.USER, parts = parts)
        ConversationSteers.push(
            conversationId = conversationId,
            message = steerMessage,
            originalContent = content,
        )
        return steerMessage.id
    }

    /** 撤销一条尚未并入生成的插话。 */
    fun cancelInterject(conversationId: Uuid, messageId: Uuid): Boolean =
        ConversationSteers.remove(conversationId, messageId)

    /** 插话已被生成消费后，UI 不应继续展示撤销入口。 */
    fun hasPendingInterject(conversationId: Uuid, messageId: Uuid): Boolean =
        ConversationSteers.contains(conversationId, messageId)

    /**
     * 当前会话可撤销的插话。状态属于 [ConversationSteers]（进程级），
     * 不随 ChatVM 销毁，因此切换对话再回来时撤销入口仍在。
     */
    fun pendingInterjectFlow(conversationId: Uuid): Flow<ConversationSteers.UndoInterject?> =
        ConversationSteers.undoByConv
            .map { it[conversationId] }
            .distinctUntilChanged()

    /** 给 VM 初始化用的当前值；避免新建 StateFlow 时先发一帧 null 收起撤销入口。 */
    fun currentPendingInterject(conversationId: Uuid): ConversationSteers.UndoInterject? =
        ConversationSteers.undoByConv.value[conversationId]

    /** Enqueue immediately; the result belongs to this item even after edits or later turns. */
    fun enqueueVoiceMessage(
        conversationId: Uuid,
        text: String,
    ): Deferred<String?> {
        val session = getOrCreateSession(conversationId)
        val reply = CompletableDeferred<String?>()
        synchronized(session) {
            check(text.isNotBlank()) { context.getString(R.string.chat_page_voice_empty) }
            check(!session.messageQueue.state.value.paused || session.messageQueue.state.value.messages.isEmpty()) {
                context.getString(R.string.chat_page_voice_resume_queue)
            }
            check(!PendingToolInteractions.hasPendingTools(session.state.value.currentMessages)) { context.getString(R.string.chat_page_voice_tools_before_resume) }
            if (session.messageQueue.state.value.messages.isEmpty()) session.messageQueue.resume()
            session.messageQueue.enqueue(
                listOf(UIMessagePart.Text(text)),
                reply = reply,
            )
            dispatchNextQueuedMessage(conversationId)
        }
        return reply
    }

    private fun dispatchNextQueuedMessage(conversationId: Uuid): Job? {
        val session = sessions[conversationId] ?: return null
        synchronized(session) {
            // A pending tool approval is still part of the current turn.
            val activeJob = session.getJob()
            val pendingTools = activeJob == null &&
                PendingToolInteractions.pendingFromNodes(session.state.value.messageNodes).isNotEmpty()
            if (activeJob != null || pendingTools) {
                GenerationDiagnostics.sendPath(
                    "dispatch_blocked",
                    "job_present=${activeJob != null} job_active=${activeJob?.isActive} " +
                        "job_completed=${activeJob?.isCompleted} pending_tools=$pendingTools " +
                        "queued=${session.messageQueue.state.value.messages.size}",
                )
                return null
            }
            val next = session.messageQueue.takeNext()
            if (next == null) {
                GenerationDiagnostics.sendPath("dispatch_empty")
                return null
            }
            session.submittingMessage = next
            GenerationDiagnostics.sendPath("dispatch_start", "answer=${next.answer}")
            return sendQueuedMessage(session, next)
        }
    }

    private fun sendQueuedMessage(
        session: ConversationSession,
        queued: QueuedMessage,
        preserveInput: Boolean = false,
    ): Job {
        val conversationId = session.id
        val content = queued.parts
        val answer = queued.answer
        val diagnosticInstance = System.identityHashCode(queued)
        val diagnosticStart = SystemClock.elapsedRealtime()
        FunctionalDiagnostics.event("message.dispatch", diagnosticInstance)
        var diagnosticFailed = false
        val job = launchGenerationJob(
            conversationId = conversationId,
            keepAliveInBackground = answer,
        ) {
            try {
                GenerationDiagnostics.sendPath("job_body_start")
                session.pendingReasoningOverride.clear()
                finishInterruptedPendingTools(conversationId)
                GenerationDiagnostics.sendPath("interrupted_tools_done")

                // The chat screen can be recreated before its asynchronous initialization
                // finishes. Load the durable conversation before taking the snapshot used for
                // the new user message, otherwise that message can be appended to an empty
                // in-memory session and visually replace the recovered history.
                ensureHydrated(conversationId)
                val hydratedConversation = session.state.value
                GenerationDiagnostics.sendPath("hydrated", "nodes=${hydratedConversation.messageNodes.size}")
                // Resolve the assistant from the conversation's own assistantId, not the
                // global current-assistant pointer — otherwise switching assistants mid-
                // generation makes one conversation preprocess input with another's config.
                val settings = settingsStore.settingsFlow.first()
                val assistant = AssistantResolver.forConversation(
                    settings = settings,
                    conversationAssistantId = hydratedConversation.assistantId,
                ).assistant
                if (assistant.isBot) error(context.getString(R.string.bot_mode_retired))
                val processedContent = if (preserveInput) {
                    content
                } else {
                    preprocessUserInputParts(content, assistant)
                }
                GenerationDiagnostics.sendPath("input_preprocessed")

                // A cross-topic delivery may have landed while this turn waited for archive state.
                val currentConversation = hydratedConversation
                // 添加消息到列表
                val withUser = currentConversation.copy(
                    messageNodes = currentConversation.messageNodes + UIMessage(
                        id = Uuid.random(),
                        role = MessageRole.USER,
                        parts = processedContent,
                    ).toMessageNode(),
                )
                GenerationDiagnostics.sendPath("user_message_save_begin")
                saveSubmittedMessage(conversationId, withUser)
                GenerationDiagnostics.sendPath("user_message_saved")
                session.submittingMessage = null

                // Phase 16 — fast-path router. If the assistant has it enabled and the user's
                // message matches a deterministic intent, run the matching tool and inject the
                // result as a synthetic assistant message — skipping the LLM entirely.
                // Conservative: any match failure (tool throws, no result) falls back to the
                // normal LLM path. Headless conversations and non-text messages are skipped.
                val routedHandled = if (answer && queued.reasoningOverride == null)
                    tryFastPathRoute(conversationId, processedContent, withUser, assistant)
                else false

                // 开始补全 — only if router didn't handle the turn
                if (answer && !routedHandled) {
                    GenerationDiagnostics.sendPath("generation_begin", "routed=$routedHandled")
                    handleMessageComplete(
                        conversationId,
                        onStarted = queued.onGenerationStarted,
                        reasoningOverride = queued.reasoningOverride,
                    )
                    GenerationDiagnostics.sendPath("generation_end")
                }

                queued.reply?.completeWith(runCatching {
                    val messages = session.state.value.currentMessages
                    check(!session.messageQueue.state.value.paused) { context.getString(R.string.chat_page_voice_generation_failed) }
                    check(!PendingToolInteractions.hasPendingTools(messages)) {
                        context.getString(R.string.chat_page_voice_tool_approval)
                    }
                    val previousIds = currentConversation.currentMessages.map { it.id }.toSet()
                    messages.filter { it.id !in previousIds && it.role == MessageRole.ASSISTANT }
                        .joinToString("\n") { it.toText() }
                })
                // Voice owns playback, including when its observer has already left the page.
                // The ordinary autoplay collector must not read a late voice reply again.
                if (queued.reply == null && pendingCurrentToolIds(session).isEmpty()) {
                    _generationDoneFlow.emit(conversationId)
                }
            } catch (e: Exception) {
                diagnosticFailed = true
                FunctionalDiagnostics.event(if (e is CancellationException) "message.cancelled" else "message.failed", diagnosticInstance)
                queued.reply?.completeExceptionally(e)
                if (e is CancellationException) throw e
                Log.w(TAG, "Message submission failed: ${e.javaClass.simpleName}")
                session.messageQueue.pause()
                addError(e, conversationId, title = context.getString(R.string.error_title_send_message))
            }
        }
        job.invokeOnCompletion { cause ->
            val outcome = when {
                cause is CancellationException -> "message.jobCancelled"
                cause != null || diagnosticFailed -> "message.jobFailed"
                else -> "message.jobFinished"
            }
            FunctionalDiagnostics.event(outcome, diagnosticInstance, SystemClock.elapsedRealtime() - diagnosticStart)
            GenerationDiagnostics.sendPath("job_end", "outcome=$outcome")
            if (cause != null) queued.reply?.completeExceptionally(cause)
            synchronized(session) {
                if (session.submittingMessage?.id == queued.id) session.submittingMessage = null
            }
        }
        // A fresh main generation makes any in-flight title/suggestion request for this
        // conversation redundant, and letting it keep running alongside the new request just
        // adds a second concurrent connection to the same server (see AuxJobRegistry kdoc).
        auxJobs.cancelAll(conversationId)
        session.setJob(job)
        return job
    }

    /**
     * Phase 16 — fast-path router entry. Returns `true` if the router successfully handled
     * the turn (synthesised an assistant message and stored it) so the caller knows to skip
     * the normal LLM dispatch. Returns `false` to fall through.
     */
    private suspend fun tryFastPathRoute(
        conversationId: Uuid,
        userParts: List<UIMessagePart>,
        afterUserSave: com.clma.app.data.model.Conversation,
        assistant: Assistant,
    ): Boolean {
        // Headless paths (cron / sub-agent / external-automation / workflow) must always go
        // through the LLM — the fast-path is a per-user-turn optimisation, not a system-flow.
        if (com.clma.app.data.ai.tools.HeadlessConversations.isHeadless(conversationId)) return false
        // 聊天模式仍可走快路径，但只允许白名单工具（见下方 match 后的检查）。

        // assistant is resolved from the conversation's own assistantId by the caller — do NOT
        // re-read the global getCurrentAssistant() here or a mid-turn assistant switch makes the
        // router read fastPathRouterEnabled / localTools off the wrong assistant.
        if (!assistant.fastPathRouterEnabled) return false
        val userText = userParts.filterIsInstance<UIMessagePart.Text>().joinToString(" ") { it.text }.trim()
        if (userText.isBlank()) return false

        val match = com.clma.app.skills.FastPathRouter.route(userText) ?: return false

        // Tool list construction is non-trivial on assistants with many enabled categories
        // (allocates a fresh List<Tool> each call). Defer until AFTER a router match so the
        // common no-match path stays at a single regex scan + an early return.
        // Fast-path is gated on !isHeadless above; pass the caller context so any tools the
        // router fires inherit the right assistant id (workflows / sub-agents / etc).
        com.clma.app.subagent.SubAgentDispatchProfileRules
            .setLiveDispatchProfile(settingsStore.settingsFlow.first().subAgentDispatchProfile)
        val tools = ToolSurfaceResolver.resolve(
            localTools = localTools,
            assistant = assistant,
            context = ToolSurfaceResolver.fastPathContext(
                assistant, conversationId, isDelegatedConversation = afterUserSave.isDelegatedConversation,
            ),
        )
        val tool = tools.firstOrNull { it.name == match.toolName } ?: run {
            android.util.Log.d("FastPathRouter", "matched intent=${match.intent} but tool=${match.toolName} not registered for assistant; falling through")
            return false
        }

        if (com.clma.app.connectors.ConnectorWriteApproval.requiresApproval(tool.name)) return false
        // Bot turns use the generation path for both profile instructions and tool approval.
        if (assistant.isBot) return false
        // 聊天模式快路径：只执行白名单工具，其余回落 LLM。
        if (!afterUserSave.agentModeEnabled && !ChatModeTools.isAllowed(tool.name)) return false

        // Defence-in-depth — even though v1's intent set is read-only, run HARDLINE here so
        // that adding a side-effecting intent later (e.g. "set brightness 50%") can't bypass
        // the floor by routing around the LLM-tool-call path that normally enforces it.
        val hardlineReason = com.clma.app.data.ai.tools.HardlineCommandGuard
            .checkTool(match.toolName, match.args.toString())
        if (hardlineReason != null) {
            android.util.Log.w("FastPathRouter", "hardline-blocked intent=${match.intent} tool=${match.toolName}: $hardlineReason; falling through to LLM")
            return false
        }

        val rendered: String = try {
            val out = tool.execute(match.args)
            val rawText = out.filterIsInstance<UIMessagePart.Text>().joinToString("\n") { it.text }
            val parsed = runCatching {
                kotlinx.serialization.json.Json.parseToJsonElement(rawText).jsonObject
            }.getOrNull()
            val formatted = if (match.format != null && parsed != null) {
                runCatching { match.format.invoke(parsed) }
                    .onFailure { Log.w("FastPathRouter", "formatter for intent=${match.intent} threw; falling back to raw text", it) }
                    .getOrNull()
            } else null
            // Fall back to raw text if formatter throws or produces nothing.
            formatted?.takeIf { it.isNotBlank() } ?: rawText
        } catch (t: Throwable) {
            android.util.Log.w("FastPathRouter", "tool ${match.toolName} threw, falling back to LLM", t)
            com.clma.app.skills.FastPathRouterLog.record(
                com.clma.app.skills.FastPathRouterLog.Entry(
                    whenMs = System.currentTimeMillis(),
                    intent = match.intent,
                    toolName = match.toolName,
                    userText = userText.take(120),
                    resultPreview = "tool threw: ${t.message?.take(80)}",
                    skippedLlm = false,
                )
            )
            return false
        }

        // Inject synthetic assistant message into the conversation.
        val withAssistant = afterUserSave.copy(
            messageNodes = afterUserSave.messageNodes + UIMessage(
                role = MessageRole.ASSISTANT,
                parts = listOf(UIMessagePart.Text(rendered)),
            ).toMessageNode(),
        )
        saveConversation(conversationId, withAssistant)
        com.clma.app.skills.FastPathRouterLog.record(
            com.clma.app.skills.FastPathRouterLog.Entry(
                whenMs = System.currentTimeMillis(),
                intent = match.intent,
                toolName = match.toolName,
                userText = userText.take(120),
                resultPreview = rendered.take(200),
                skippedLlm = true,
            )
        )
        return true
    }

    private fun preprocessUserInputParts(
        parts: List<UIMessagePart>,
        assistant: Assistant,
    ): List<UIMessagePart> {
        return parts.map { part ->
            when (part) {
                is UIMessagePart.Text -> {
                    part.copy(
                        text = part.text.replaceRegexes(
                            assistant = assistant,
                            scope = AssistantAffectScope.USER,
                            visual = false
                        )
                    )
                }

                else -> part
            }
        }
    }

    // ---- 重新生成消息 ----

    fun regenerateAtMessage(
        conversationId: Uuid,
        message: UIMessage,
        regenerateAssistantMsg: Boolean = true
    ) = synchronized(getOrCreateSession(conversationId)) {
        val session = getOrCreateSession(conversationId)
        val previousJob = session.getJob()

        val releaseForegroundWork = foregroundWorkTracker.acquire()
        val job = appScope.launch {
            try {
                awaitForegroundWorkReady()
                previousJob?.join()
                val conversation = session.state.value

                // Locate the message's node up front. indexOf returns -1 when the node is no
                // longer in the conversation (e.g. it was edited or removed between the tap and
                // here). Both branches index off this: the USER branch would subList(0, 0) and
                // silently wipe the conversation, and the regenerate branch builds `0..<-1`,
                // whose endInclusive is -2, which handleMessageComplete turns into
                // subList(0, -1) and crashes ("fromIndex(0) > toIndex(-1)"). Bail on not-found.
                val node = conversation.getMessageNodeByMessage(message)
                val indexAt = conversation.messageNodes.indexOf(node)
                if (indexAt < 0) {
                    Log.w(TAG, "regenerateAtMessage: node for message ${message.id} not in conversation; skipping")
                    return@launch
                }
                val bot = settingsStore.settingsFlow.value.assistants.any {
                    it.isBot && it.id == conversation.assistantId
                }
                if (bot) error(context.getString(R.string.bot_mode_retired))
                if (message.role == MessageRole.USER) {
                    // 如果是用户消息，则截止到当前消息
                    val newConversation = conversation.copy(
                        messageNodes = conversation.messageNodes.subList(0, indexAt + 1)
                    )
                    clearCompactionIfPrefixChanged(
                        conversationId,
                        before = conversation.messageNodes,
                        after = newConversation.messageNodes,
                        reason = "regenerate from user message",
                    )
                    saveConversation(conversationId, newConversation)
                    handleMessageComplete(conversationId)
                } else {
                    if (regenerateAssistantMsg) {
                        clearCompactionIfPrefixChanged(
                            conversationId,
                            before = conversation.messageNodes,
                            after = conversation.messageNodes.take(indexAt),
                            reason = "regenerate assistant message",
                        )
                        handleMessageComplete(conversationId, messageRange = 0..<indexAt)
                    } else {
                        saveConversation(conversationId, conversation)
                    }
                }

                _generationDoneFlow.emit(conversationId)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                session.messageQueue.pause()
                addError(e, conversationId, title = context.getString(R.string.error_title_regenerate_message))
            } finally {
                releaseForegroundWork()
            }
        }

        // Same reasoning as sendQueuedMessage: a regenerate is a fresh main generation, so
        // drop any in-flight title/suggestion request for this conversation instead of
        // racing it against the regenerate.
        auxJobs.cancelAll(conversationId)
        session.setJob(job)
    }

    // ---- 处理工具调用审批 ----

    /** Scope of an "approve" decision. Once = this single tool call only. ChatScope =
     *  every future call of the same tool name in this conversation (until /new).
     *  Legacy BotScope requests are rejected. */
    enum class ApprovalScope { Once, ChatScope, BotScope }


    fun handleToolApproval(
        conversationId: Uuid,
        toolCallId: String,
        approved: Boolean,
        reason: String = "",
        answer: String? = null,
        scope: ApprovalScope = ApprovalScope.Once,
        toolName: String? = null,
    ): Job? {
        val session = getOrCreateSession(conversationId)
        val convMutex = mutexFor(conversationId)
        if (scope == ApprovalScope.BotScope) return null

        // Capture the preceding job before registering the lazy approval job as its successor.
        val priorGenerationJob = session.getJob()

        // Commit the "allow for this chat" grant on a NonCancellable scope BEFORE the
        // cancellable mutation block: a rapid second tap would otherwise cancel the first job
        // and silently drop the in-memory grant while the user believes they granted it.
        if (approved && toolName != null && scope == ApprovalScope.ChatScope &&
            !RetiredChatToolIds.requiresHistoricalConfirmation(toolName) &&
            !com.clma.app.connectors.ConnectorWriteApproval.requiresApproval(toolName)
        ) {
            appScope.launch(NonCancellable) {
                runCatching {
                    // A chat grant now also covers the default-ask floor and mcp__* tools, so
                    // only grant the tool the approved call actually is: `toolName` arrives
                    // from the caller (in-app card, Telegram, web API) and must match the tool
                    // call being approved in THIS conversation. Read-only hydration is safe
                    // outside the mutex (it only fills an empty in-memory session from disk).
                    ensureHydrated(conversationId)
                    val conversation = session.state.value
                    if (settingsStore.settingsFlow.value.assistants.any { it.id == conversation.assistantId && it.isBot }) {
                        return@runCatching
                    }
                    val matchesCall = conversation.currentMessages.any { message ->
                        message.getTools().any { it.toolCallId == toolCallId && it.toolName == toolName }
                    }
                    if (matchesCall) {
                        com.clma.app.data.ai.tools
                            .ToolApprovalAllowList.grantForChat(conversationId, toolName)
                    } else {
                        Log.w(TAG, "ignoring chat grant for '$toolName': not the tool of call $toolCallId")
                    }
                }.onFailure { Log.w(TAG, "approval grant write failed", it) }
            }
        }

        val releaseForegroundWork = foregroundWorkTracker.acquire()
        val job = appScope.launch(start = CoroutineStart.LAZY) {
            // Only an approval that actually changed a card may resume generation.
            var applied = false
            try {
                awaitForegroundWorkReady()
                afterPreviousGeneration(priorGenerationJob) {
                    convMutex.withLock {
                        // Restore persisted approval cards before mutating the conversation.
                        ensureHydrated(conversationId)
                        val conversation = session.state.value
                        if (settingsStore.settingsFlow.value.assistants.any { it.id == conversation.assistantId && it.isBot }) {
                            return@withLock
                        }
                        // Ignore double taps and stale approvals for completed or inactive tools.
                        val pendingCall = PendingToolInteractions.pendingTools(conversation.currentMessages)
                            .firstOrNull { it.toolCallId == toolCallId } ?: return@withLock
                        if (RetiredChatToolIds.requiresHistoricalConfirmation(pendingCall.toolName)) return@withLock
                        if (com.clma.app.connectors.ConnectorWriteApproval.requiresApproval(pendingCall.toolName)) {
                            if (answer != null || (approved && scope != ApprovalScope.Once) ||
                                com.clma.app.data.ai.tools.HeadlessConversations.isHeadless(conversationId)
                            ) return@withLock
                            if (approved) {
                                com.clma.app.connectors.ConnectorWriteApproval.approveOnce(
                                    conversationId.toString(), toolCallId, pendingCall.toolName, pendingCall.inputAsJson(),
                                )
                            }
                        }
                        val newApprovalState = when {
                            answer != null -> ToolApprovalState.Answered(answer)
                            approved -> ToolApprovalState.Approved
                            else -> ToolApprovalState.Denied(reason)
                        }

                        // Update the tool approval state on the SPECIFIC tool that was
                        // approved (already confirmed Pending above).
                        val updatedNodes = conversation.messageNodes.map { node ->
                            node.copy(
                                messages = node.messages.map { msg ->
                                    msg.copy(
                                        parts = msg.parts.map { part ->
                                            if (part is UIMessagePart.Tool && part.toolCallId == toolCallId) {
                                                part.copy(approvalState = newApprovalState)
                                            } else part
                                        }
                                    )
                                }
                            )
                        }
                        val updatedConversation = conversation.copy(messageNodes = updatedNodes)
                        applied = saveConversation(conversationId, updatedConversation)
                    }
                }
                // Outside the mutex: kick off the resume generation if no tools remain pending.
                // (handleMessageComplete is a long-running flow collect; holding the mutex
                // through generation would block every subsequent state mutation for the turn.)
                if (applied) {
                    val remaining = pendingCurrentToolIds(session)
                    val reasoningOverride = session.pendingReasoningOverride.onDecision(
                        toolCallId = toolCallId,
                        accepted = approved || answer != null,
                        remaining = remaining,
                    )
                    if (remaining.isEmpty()) {
                        handleMessageComplete(conversationId, reasoningOverride = reasoningOverride)
                        // The resumed generation may ask again. In that case it has
                        // paused, not finished, and must not trigger reply autoplay.
                        if (pendingCurrentToolIds(session).isEmpty()) {
                            _generationDoneFlow.emit(conversationId)
                        }
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                session.messageQueue.pause()
                addError(e, conversationId, title = context.getString(R.string.error_title_tool_approval))
            } finally {
                releaseForegroundWork()
            }
        }

        session.setJob(job, cancelPrevious = false)
        return job
    }

    /** Outcome of [rerunTool]. [Failure.message] is a short, non-localized diagnostic
     *  meant to be interpolated into a localized wrapper string in the UI, matching
     *  DirectModeActionRunner.StepResult.Failed's error strings. */
    sealed class RerunToolResult {
        data object Success : RerunToolResult()
        data class Failure(val message: String) : RerunToolResult()
    }

    /**
     * Re-executes the already-executed [UIMessagePart.Tool] identified by [toolCallId] in
     * [conversationId] and replaces its output in place. Modeled on the two existing
     * outside-the-generation-loop precedents: tryFastPathRoute's tool lookup + execute
     * above, and DirectModeActionRunner's guard + 60s timeout wrapping.
     *
     * Refuses while a generation job is active for the conversation so this can't race the
     * normal loop's own read-modify-write of the same message (same class of race
     * handleToolApproval's priorGenerationJob comment documents).
     *
     * Runs on [appScope] rather than the caller's coroutine - like sendMessage,
     * handleToolApproval, and regenerateAtMessage - so the up-to-60s tool.execute() and the
     * persist step below survive the caller (the sheet's button scope) being cancelled by a
     * dismiss/navigate-away instead of losing the result silently.
     */
    suspend fun rerunTool(conversationId: Uuid, toolCallId: String): RerunToolResult =
        appScope.async { rerunToolInternal(conversationId, toolCallId) }.await()

    private suspend fun rerunToolInternal(conversationId: Uuid, toolCallId: String): RerunToolResult {
        val session = getOrCreateSession(conversationId)
        if (session.isGenerating) {
            return RerunToolResult.Failure("a generation is already running for this conversation")
        }
        // Pin the session for the rest of this function. handleToolApproval keeps its
        // session alive across its own async work by setting the generation job
        // (isGenerating implies isInUse); rerunTool must NOT do that - setting a job would
        // flip `loading`/`isGenerating` for the whole conversation just because a tool is
        // being re-run, hiding regenerate buttons and other rerun buttons for no reason.
        // acquire()/release() pins the same way addConversationReference does (refCount),
        // without touching isGenerating. Without this, the 5s idle-eviction timer
        // (ConversationSession.IDLE_TIMEOUT_MS) can remove the session out from under the
        // up-to-60s tool.execute() below the moment the user navigates away (that drops
        // ChatVM's reference), and the write-back at the end would silently land in a
        // freshly-recreated blank session instead. The fallback below still covers the
        // remaining edge case where the session is gone anyway (e.g. dropSession(), which
        // explicitly ignores refcount).
        session.acquire()
        try {
            // Only the fast lookup/validation below runs under the mutex - matching the
            // class doc's "persist boundaries only" contract. tool.execute() (up to 60s)
            // below runs UNLOCKED so a concurrent handleToolApproval/stopGeneration on this
            // conversation doesn't block on this rerun.
            val (toolPart, tool) = mutexFor(conversationId).withLock {
                // Re-resolve the session under the lock instead of trusting `session`
                // pinned above: dropSession() (e.g. /new) removes it from the map
                // regardless of refcount, so a racing caller could have dropped it and
                // had a fresh session recreated for the same conversationId while we
                // waited for this lock. Checking/reading through the stale object would
                // miss a generation that started on the replacement session.
                val liveSession = getOrCreateSession(conversationId)
                if (liveSession.isGenerating) {
                    return RerunToolResult.Failure("a generation is already running for this conversation")
                }

                ensureHydrated(conversationId)
                val conversation = liveSession.state.value
                if (settingsStore.settingsFlow.value.assistants.any { it.id == conversation.assistantId && it.isBot }) {
                    return RerunToolResult.Failure(context.getString(R.string.bot_mode_retired))
                }
                val toolPart = findToolCallPart(conversation, toolCallId)
                    ?: return RerunToolResult.Failure("tool call not found")
                if (com.clma.app.connectors.ConnectorWriteApproval.requiresApproval(toolPart.toolName)) {
                    return RerunToolResult.Failure("connector_explicit_approval_required: request and approve a new call")
                }
                if (!toolPart.isExecuted) {
                    return RerunToolResult.Failure("tool has not completed its first run yet")
                }

                val hardlineReason = com.clma.app.data.ai.tools.HardlineCommandGuard
                    .checkTool(toolPart.toolName, toolPart.input)
                if (hardlineReason != null) {
                    return RerunToolResult.Failure("blocked: $hardlineReason")
                }

                val settings = settingsStore.settingsFlow.first()
                val assistant = AssistantResolver.forConversation(settings, conversation.assistantId).assistant
                val toolName = toolPart.toolName
                if (toolName == RetiredChatToolIds.WORKING_FOLDER) {
                    return RerunToolResult.Failure("working_folder_read_requires_new_call")
                }
                if (RetiredChatToolIds.requiresHistoricalConfirmation(toolName)) {
                    return RerunToolResult.Failure(context.getString(R.string.bot_confirmed_approval_required))
                }
                val model = resolveGenerationModel(settings, conversation)
                    ?: return RerunToolResult.Failure("no chat model selected")

                val tools = buildToolsForRerun(assistant, conversationId, conversation, model, settings)
                val tool = tools.firstOrNull { it.name == toolPart.toolName }
                    ?: return RerunToolResult.Failure("tool '${toolPart.toolName}' is not available")

                toolPart to tool
            }

            val startedAt = System.currentTimeMillis()
            val output = try {
                withTimeoutOrNull(60_000L) { tool.execute(toolPart.inputAsJson()) }
                    ?: return RerunToolResult.Failure("timed out after 60s")
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Log.w(TAG, "rerunTool: tool=${toolPart.toolName} threw", t)
                return RerunToolResult.Failure("${t::class.simpleName}: ${t.message.orEmpty()}".take(500))
            }

            // Apply against the LATEST state, not the pre-execute snapshot captured above -
            // sendMessage/handleToolApproval etc. can mutate the conversation during the
            // up-to-60s tool.execute() call. updateConversationState's atomic
            // StateFlow.update re-applies replaceToolCallPart against whatever is current
            // at write time, so a concurrent write in the meantime isn't silently reverted
            // the way overwriting with this function's stale `conversation` snapshot would.
            var applied = false
            val toolReplacer: (UIMessagePart.Tool) -> UIMessagePart.Tool = {
                applied = true
                it.copy(output = output, executionStartedAt = startedAt)
            }
            val sessionStillTracked = mutexFor(conversationId).withLock {
                if (!sessions.containsKey(conversationId)) return@withLock false
                val before = getConversationFlow(conversationId).value
                updateConversationState(conversationId) { current ->
                    replaceToolCallPart(current, toolCallId, toolReplacer)
                }
                val after = getConversationFlow(conversationId).value
                if (applied) {
                    clearCompactionIfPrefixChanged(conversationId, before.messageNodes, after.messageNodes, "tool rerun")
                }
                true
            }
            if (sessionStillTracked) {
                if (!applied) {
                    return RerunToolResult.Failure("tool call not found")
                }
                // Re-resolve the session rather than reading through `session` pinned at
                // the top of this function: updateConversationState() above applied the
                // update to whatever session is CURRENTLY in the map, which can be a
                // different object than `session` if dropSession() replaced it
                // mid-execute. Saving the old object's state here would silently revert
                // the update just made.
                saveConversation(conversationId, getOrCreateSession(conversationId).state.value)
            } else {
                // The session is gone despite the pin above (e.g. an explicit
                // dropSession() elsewhere ignores refcount). updateConversationState
                // would silently recreate a blank one and drop this result into it, so
                // instead apply straight to the repository-loaded conversation and
                // persist it there - mirrors renameConversation's sync-memory-then-persist
                // rule - so a completed re-run is never discarded.
                val stored = conversationRepo.getConversationById(conversationId)
                    ?: return RerunToolResult.Failure("conversation no longer exists")
                val updated = replaceToolCallPart(stored, toolCallId, toolReplacer)
                if (!applied) {
                    return RerunToolResult.Failure("tool call not found")
                }
                clearCompactionIfPrefixChanged(conversationId, stored.messageNodes, updated.messageNodes, "tool rerun")
                saveConversation(conversationId, updated)
            }
            return RerunToolResult.Success
        } finally {
            session.release()
        }
    }

    /**
     * Builds the tool list available to [assistant] in [conversationId]/[conversation] for
     * [rerunTool], outside the generation loop. Mirrors the components handleMessageComplete's
     * inline tool assembly uses (local tools, workspace tools, skill tools, namespaced MCP
     * tools) rather than duplicating that list literal. Unlike that inline assembly, an
     * MCP server with an invalid name is simply skipped here (no addError/abort - a rerun
     * targeting such a tool just reports "not available" like any other missing tool, since
     * this path never sends tool schemas to a model).
     */
    private suspend fun buildToolsForRerun(
        assistant: Assistant,
        conversationId: Uuid,
        conversation: Conversation,
        model: Model,
        settings: Settings,
    ): List<Tool> {
        // P2-04 — a sub-agent run may carry its OWN tool surface ([SubAgentSurface]). For every
        // other conversation this is the `assistant` argument itself.
        val surfaceAssistant = com.clma.app.subagent.SubAgentSurface
            .assistantFor(conversationId) ?: assistant
        // P2-05 — same assembly as the chat path (so the two can never drift), but with
        // allowCatalog = false: a rerun executes a tool that was already chosen, it never shows
        // schemas to a model, so it gets the full direct surface and can address any tool.
        val surface = assembleChatToolSurface(
            surfaceAssistant = surfaceAssistant,
            conversationId = conversationId,
            conversation = conversation,
            model = model,
            settings = settings,
            includeSearchTools = surfaceAssistant.enableWebSearch,
            includeCompactionTools = false,
            allowCatalog = false,
            mcpScope = if (surfaceAssistant === assistant) null else surfaceAssistant,
            abortOnInvalidMcpNames = false,
        ) ?: return emptyList() // unreachable: it only returns null when abort is requested
        // T-09 / (8) is already applied inside the helper (the frozen sub-agent surface gates
        // both the direct list and, when catalogued, the catalog itself).
        return surface.tools()
    }

    /**
     * Chat-mode surface: only [ChatModeTools.ALLOWED_TOOL_NAMES], each still gated by its
     * normal enable conditions. Always DIRECT (no progressive catalog / MCP / workspace /
     * cold memory / skills / tool_output_read).
     */
    private suspend fun updateProgressFromTool(
        conversationId: Uuid,
        goal: String,
        done: String,
        inProgress: String,
        next: String,
        facts: String,
    ): String = when (val result = com.clma.app.data.ai.tools.progressUpdate(
        goal, done, inProgress, next, facts,
    )) {
        is com.clma.app.data.ai.tools.ProgressUpdate.Accepted -> {
            conversationRepo.saveConversationProgress(conversationId, result.progress.text)
            com.clma.app.data.ai.tools.progressResultJson(
                ok = true,
                chars = result.progress.text.length,
                note = "",
            )
        }
        is com.clma.app.data.ai.tools.ProgressUpdate.Rejected ->
            com.clma.app.data.ai.tools.progressResultJson(
                ok = false,
                chars = result.length,
                note = when (result.reason) {
                    com.clma.app.data.ai.tools.ProgressRejection.EMPTY -> "empty progress card"
                    com.clma.app.data.ai.tools.ProgressRejection.TOO_LONG ->
                        "progress card exceeds ${com.clma.app.data.ai.tools.ConversationProgress.MAX_CHARS} characters"
                },
            )
    }

    /** Independent, text-only request. No assistant tools, raw transcript, or memory injection. */
    internal suspend fun generateHandoffDraft(source: Conversation, focus: String): HandoffDraft {
        val settings = settingsStore.settingsFlow.first { !it.init }
        val model = settings.findModelById(source.chatModelId)?.takeIf { settings.canReceiveHandoff(it.id) }
            ?: error(context.getString(R.string.chat_handoff_model_unavailable))
        val provider = model.findProvider(settings.providers)?.takeIf { it.enabled }
            ?: error(context.getString(R.string.chat_handoff_model_unavailable))
        val handler = providerManager.getProviderByType(provider)
        val stored = storedCompaction(source)
        val evidence = withContext(Dispatchers.Default) { ConversationHandoff.evidence(source, stored) }
        val contextLength = compactionContextLength(settings, model)

        suspend fun writeDraft(smaller: Boolean): String {
            val request = withContext(Dispatchers.Default) { evidence.request(contextLength, focus, smaller) }
            val result = withTimeoutOrNull(90_000L) {
                withContext(Dispatchers.IO + UsageCallContext(UsagePurpose.HANDOFF, conversationId = source.id.toString())) {
                    handler.generateText(
                        providerSetting = provider,
                        messages = request.messages,
                        params = TextGenerationParams(
                            model = model.copy(tools = emptySet()),
                            maxTokens = request.maxOutputTokens,
                            customHeaders = model.customHeaders,
                            textToolCallParsing = false,
                        ),
                    )
                }
            } ?: error(context.getString(R.string.chat_handoff_failed))
            return result.requireCompleteCompactionText()
        }

        val text = try {
            writeDraft(smaller = false)
        } catch (e: Exception) {
            if (e is CancellationException || !(e.isContextLimitError() || e.isRequestTooLarge())) throw e
            // Some gateways advertise larger windows than they accept. Retry only once with
            // fewer excerpts; never work around it by forwarding the unbounded old transcript.
            writeDraft(smaller = true)
        }
        return checkNotNull(ConversationHandoff.generatedDraft(null, text)) { context.getString(R.string.chat_handoff_failed) }
    }

    internal fun handoffDrafts(conversationId: Uuid): StateFlow<HandoffDraft?> =
        getOrCreateSession(conversationId).handoffDraft.asStateFlow()

    internal fun dismissHandoffDraft(conversationId: Uuid, draft: HandoffDraft) {
        sessions[conversationId]?.handoffDraft?.compareAndSet(draft, null)
    }

    private fun canOfferHandoff(conversation: Conversation): Boolean =
        ConversationHandoff.canOfferDraft(conversation, HeadlessConversations.isHeadless(conversation.id))

    private fun handoffTool(conversationId: Uuid): Tool = buildHandoffTool { draft ->
        getOrCreateSession(conversationId).handoffDraft.value = draft
    }

    internal suspend fun createHandoffConversation(
        source: Conversation, draft: HandoffDraft, workspaceId: Uuid?, modelId: Uuid?, send: Boolean,
    ): Uuid {
        check(canOfferHandoff(source))
        val settings = settingsStore.settingsFlow.first { !it.init }
        val assistant = checkNotNull(AssistantResolver.byId(settings, source.assistantId)) {
            context.getString(R.string.chat_handoff_assistant_unavailable)
        }
        if (send) check(settings.canReceiveHandoff(modelId)) {
            context.getString(R.string.chat_handoff_model_unavailable)
        }
        val target = ConversationHandoff.newConversation(
            source, draft, keepWorkspaceCwd = workspaceId != null && assistant.workspaceId == workspaceId,
            modelId = modelId,
        )
        val first = if (send) {
            val parts = preprocessUserInputParts(listOf(UIMessagePart.Text(draft.body)), assistant)
            check(!parts.isEmptyInputMessage())
            UIMessage(role = MessageRole.USER, parts = parts)
        } else null
        val newChat = if (first == null) target else target.copy(messageNodes = listOf(first.toMessageNode()))
        // Persist the user turn atomically with the chat. Retry generation, never replay a navigation event.
        withContext(NonCancellable + Dispatchers.IO) {
            conversationRepo.insertConversation(newChat, updateSearchIndex = false)
            if (first == null) {
                com.clma.app.data.chat.ChatDrafts(context).save(newChat.id, draft.body)
            } else {
                try {
                    updateConversation(newChat.id, newChat)
                    regenerateAtMessage(newChat.id, first)
                } catch (e: Exception) {
                    // The chat already exists. Open it for retry rather than creating a duplicate.
                    addError(e, newChat.id, title = context.getString(R.string.error_title_send_message))
                }
            }
        }
        return newChat.id
    }

    private suspend fun assembleChatModeToolSurface(
        surfaceAssistant: Assistant,
        conversationId: Uuid,
        conversation: Conversation,
        model: Model,
        settings: Settings,
        includeSearchTools: Boolean,
        includeCompactionTools: Boolean,
    ): ChatToolSurface {
        com.clma.app.subagent.SubAgentDispatchProfileRules
            .setLiveDispatchProfile(settings.subAgentDispatchProfile)
        val localContext = ToolSurfaceResolver.chatContext(
            assistant = surfaceAssistant,
            conversationId = conversationId,
            model = model,
            isHeadless = com.clma.app.data.ai.tools.HeadlessConversations.isHeadless(conversationId),
            isDelegatedConversation = getConversationFlow(conversationId).value.isDelegatedConversation,
            appPlaybook = coldMemoryPlaybookReader(surfaceAssistant),
        )
        val localToolsFull = ToolSurfaceResolver.resolve(
            localTools = localTools,
            assistant = surfaceAssistant,
            context = localContext,
        )
        val fixedTools = buildList {
            if (includeSearchTools) {
                addAll(createSearchTools(settings))
            }
            // Local groups (TimeInfo / AskUser / Tts / Clipboard / ImageGeneration / VideoGeneration /
            // CostGuards / web_fetch|web_extract) — filter to the allowlist after resolve so
            // disabled LocalToolOption groups still stay off.
            addAll(ChatModeTools.filterTools(localToolsFull))
            if (surfaceAssistant.enableRecentChatsReference) {
                addAll(
                    ChatModeTools.filterTools(
                        createConversationTools(conversationRepo, surfaceAssistant.id) {
                            settingsStore.settingsFlow.value.libraryScopeOf(surfaceAssistant.id)
                        },
                    )
                )
            }
            add(
                com.clma.app.data.ai.tools.createCurrentConversationSearchTool(
                    conversationRepo = conversationRepo,
                    conversationId = conversationId,
                )
            )
            add(
                com.clma.app.data.ai.tools.createConversationImageTool(
                    context = context,
                    modelCanSeeImages = localContext.modelCanSeeImages,
                    messages = { conversationRepo.getConversationById(conversationId)?.currentMessages.orEmpty() },
                )
            )
            add(
                com.clma.app.data.ai.tools.createConversationAttachmentTool(
                    messages = { conversationRepo.getConversationById(conversationId)?.currentMessages.orEmpty() },
                )
            )
            if (includeCompactionTools && surfaceAssistant.enableCompactContextTool) {
                addAll(
                    ChatModeTools.filterTools(
                        buildCompactionTools(
                            onCompact = { instructions ->
                                compactConversationFromTool(
                                    conversationId = conversationId,
                                    conversation = getConversationFlow(conversationId).value,
                                    settings = settings,
                                    model = model,
                                    instructions = instructions,
                                )
                            },
                        )
                    )
                )
            }
            if (settings.enableConversationProgress) {
                add(buildProgressTool { goal, done, inProgress, next, facts ->
                    updateProgressFromTool(conversationId, goal, done, inProgress, next, facts)
                })
            }
            if (canOfferHandoff(conversation)) add(handoffTool(conversationId))
        }
        // Final allowlist pass (belt-and-suspenders) so a future assembly addition cannot leak.
        val allowed = ChatModeTools.filterTools(fixedTools)
        return ChatToolSurface(
            fixed = com.clma.app.subagent.SubAgentSurface.apply(
                conversationId = conversationId,
                tools = allowed,
            ).let { ChatModeTools.filterTools(it) },
        )
    }

    /**
     * P2-05 (chat half) — the ONE place a chat turn's tool surface is assembled.
     *
     * ## What changed
     *
     * [ToolSurfaceMode.PROGRESSIVE_CATALOG] used to catalogue the MCP half only, so ~180 local
     * tools were injected in full on every request no matter what the switch said: the mode
     * could shrink a remote-heavy surface but never the one an on-device assistant actually
     * carries. Local tools are now split by [LocalToolOption] group — [CORE_LOCAL_TOOL_GROUPS]
     * and the group-less always-on tools stay directly attached, every other group enters the
     * same catalog as the MCP tools.
     *
     * ## Why two resolutions
     *
     * [ToolSurfaceResolver.resolve] produces the tool *objects* and is canonical: several tools
     * close over `knownToolNamesProvider = { tools.map { it.name } }`, so they must see the full
     * list. [ToolSurfaceResolver.resolveByGroup] only attributes names to groups. Both are cheap
     * (the factory builds one group at a time) and this runs once per turn, not per step — the
     * per-step part is [ChatToolSurface.tools], which just re-reads the activation set.
     *
     * @param includeSearchTools `web_search` family: chat suppresses it when native search is active;
     *   rerun checks `assistant.enableWebSearch` because it runs an already selected local tool.
     * @param includeCompactionTools `compact_context`; chat only, the rerun path never had it.
     * @param allowCatalog false for paths that execute tools without ever showing schemas
     *   (rerun/regenerate): they get the full direct surface so a rerun can address any tool.
     * @param mcpScope null = resolve MCP against the global current assistant (inherited
     *   sub-agent), non-null = against that assistant's own servers (P2-04).
     * @param abortOnInvalidMcpNames when true, a server name outside `[A-Za-z0-9]+` is reported
     *   via [addError] and this returns null so the caller aborts the turn.
     * @param lastUserText what the user actually asked for this turn. Empty means "no guess": the
     *   surface then carries exactly the always-on tools plus what the model opened itself.
     */
    private suspend fun assembleChatToolSurface(
        surfaceAssistant: Assistant,
        conversationId: Uuid,
        conversation: Conversation,
        model: Model,
        settings: Settings,
        includeSearchTools: Boolean,
        includeCompactionTools: Boolean,
        allowCatalog: Boolean,
        mcpScope: Assistant?,
        abortOnInvalidMcpNames: Boolean,
        lastUserText: String = "",
    ): ChatToolSurface? {
        // 聊天模式：只保留 ChatModeTools 白名单里的工具（搜索 / 热记忆 / 时间 /
        // ask_user / TTS / 剪贴板 / 图视频生成 / 会话检索 / 压缩 / token 用量），且仍受各自原有
        // 开关约束；不走 progressive catalog，不装 MCP / workspace / 冷记忆 / skills 等。
        // Agent 模式（默认）保持历史全量行为。
        if (!conversation.agentModeEnabled) {
            return assembleChatModeToolSurface(
                surfaceAssistant = surfaceAssistant,
                conversationId = conversationId,
                conversation = conversation,
                model = model,
                settings = settings,
                includeSearchTools = includeSearchTools,
                includeCompactionTools = includeCompactionTools,
            )
        }
        // Synchronise the live dispatch profile before tool resolution so subagent_dispatch is
        // registered when the profile != NEVER. generateText used to be the missing third call
        // site (fast-path and buildToolsForRerun already do this).
        com.clma.app.subagent.SubAgentDispatchProfileRules
            .setLiveDispatchProfile(settings.subAgentDispatchProfile)
        val localContext = ToolSurfaceResolver.chatContext(
            assistant = surfaceAssistant,
            conversationId = conversationId,
            model = model,
            isHeadless = com.clma.app.data.ai.tools.HeadlessConversations.isHeadless(conversationId),
            isDelegatedConversation = getConversationFlow(conversationId).value.isDelegatedConversation,
            appPlaybook = coldMemoryPlaybookReader(surfaceAssistant),
        )
        // The tool objects the model will actually receive.
        val localToolsFull = ToolSurfaceResolver.resolve(
            localTools = localTools,
            assistant = surfaceAssistant,
            context = localContext,
        )
        // name -> group, used ONLY for attribution (see the doc comment).
        val groupOfTool: Map<String, LocalToolOption> = if (allowCatalog) {
            ToolSurfaceResolver.groupIndex(
                ToolSurfaceResolver.resolveByGroup(
                    localTools = localTools,
                    assistant = surfaceAssistant,
                    context = localContext,
                ),
            )
        } else {
            emptyMap()
        }

        val fixedTools = buildList {
            if (includeSearchTools) {
                addAll(createSearchTools(settings))
            }
            if (allowCatalog) {
                // A tool with no attributable group is attached directly rather than catalogued:
                // losing callability is worse than a slightly larger request.
                addAll(
                    localToolsFull.filter { tool ->
                        val group = groupOfTool[tool.name]
                        group == null || group in CORE_LOCAL_TOOL_GROUPS
                    }
                )
            } else {
                addAll(localToolsFull)
            }
            // Same gate as legacy ChatToolFactory: only when the assistant opted into recent-chat reference.
            if (surfaceAssistant.enableRecentChatsReference) {
                addAll(createConversationTools(conversationRepo, surfaceAssistant.id) {
                    settingsStore.settingsFlow.value.libraryScopeOf(surfaceAssistant.id)
                })
            }
            addAll(
                createWorkspaceToolsIfReady(
                    surfaceAssistant.workspaceId?.toString(),
                    conversation.workspaceCwd,
                )
            )
            // T-06 / (7) - cold memory (Markdown knowledge base). Same on both build paths so a
            // regenerate sees the surface the first pass had.
            addAll(createColdMemoryToolsIfConfigured(surfaceAssistant))
            // Fidelity Trio: spilled output reader & current conversation search (SQLite FTS5)
            add(com.clma.app.data.ai.tools.createToolOutputReadTool(context))
            add(
                com.clma.app.data.ai.tools.createCurrentConversationSearchTool(
                    conversationRepo = conversationRepo,
                    conversationId = conversationId,
                )
            )
            if (surfaceAssistant.enabledSkills.isNotEmpty()) {
                addAll(
                    createSkillTools(
                        enabledSkills = surfaceAssistant.enabledSkills,
                        allSkills = skillManager.listSkills(),
                        skillManager = skillManager,
                        disabledSkills = SkillGroupRules.disabledSkillNames(settings.skillGroups),
                    )
                )
            }
            add(
                com.clma.app.data.ai.tools.createConversationImageTool(
                    context = context,
                    modelCanSeeImages = localContext.modelCanSeeImages,
                    messages = { conversationRepo.getConversationById(conversationId)?.currentMessages.orEmpty() },
                )
            )
            add(
                com.clma.app.data.ai.tools.createConversationAttachmentTool(
                    messages = { conversationRepo.getConversationById(conversationId)?.currentMessages.orEmpty() },
                )
            )
            if (includeCompactionTools && surfaceAssistant.enableCompactContextTool) {
                // T-02 / ② - model-initiated compaction. Reuses the manual compress pipeline
                // end-to-end (see compactConversationFromTool) instead of re-implementing
                // summarisation. Default OFF: with the flag unset the tool list is byte-for-byte
                // what it was before this change.
                addAll(
                    buildCompactionTools(
                        onCompact = { instructions ->
                            compactConversationFromTool(
                                conversationId = conversationId,
                                conversation = getConversationFlow(conversationId).value,
                                settings = settings,
                                model = model,
                                instructions = instructions,
                            )
                        },
                    )
                )
            }
            if (settings.enableConversationProgress) {
                add(buildProgressTool { goal, done, inProgress, next, facts ->
                    updateProgressFromTool(conversationId, goal, done, inProgress, next, facts)
                })
            }
            if (canOfferHandoff(conversation)) add(handoffTool(conversationId))
        }

        val allMcpTools = when {
            mcpScope != null -> mcpManager.getAllAvailableTools(mcpScope)
            else -> mcpManager.getAllAvailableTools()
        }.filter { it.third.modelVisible }

        // Upstream name validation: a server name that isn't pure English+digits would produce an
        // invalid `mcp__<name>__tool` surface, so surface it as an error rather than emit a tool
        // the model can't address.
        val invalidMcpNames = allMcpTools
            .map { it.second }
            .distinct()
            .filter { name -> name.isEmpty() || !name.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' } }
        if (invalidMcpNames.isNotEmpty() && abortOnInvalidMcpNames && allowCatalog) {
            sessions[conversationId]?.messageQueue?.pause()
            addError(
                error = IllegalStateException(
                    context.getString(
                        R.string.error_mcp_invalid_server_name,
                        invalidMcpNames.joinToString(", "),
                    )
                ),
                conversationId = conversationId,
            )
            return null
        }

        if (!allowCatalog) {
            // Direct mode and reruns use the same filtered MCP definitions as the catalog.
            val mcpTools = allMcpTools.map { (serverId, serverName, tool) ->
                buildMcpTool(serverId, serverName, tool)
            }
            // T-09 / (8) — a sub-agent conversation sees its frozen, headless-safe surface;
            // every other conversation gets this exact list back by reference.
            return ChatToolSurface(
                fixed = com.clma.app.subagent.SubAgentSurface.apply(
                    conversationId = conversationId,
                    tools = fixedTools + mcpTools,
                ),
            )
        }

        val catalogEntries = buildList {
                localToolsFull.forEach { tool ->
                    val group = groupOfTool[tool.name] ?: return@forEach
                    if (group in CORE_LOCAL_TOOL_GROUPS) return@forEach
                    add(
                        ToolCatalogEntry(
                            name = tool.name,
                            summary = LocalToolPalette.summarize(tool),
                            source = ToolCatalogSource.LOCAL,
                            tool = tool,
                            // The group is what the model-facing tool_search description lists,
                            // so the model knows which capability areas exist without being told
                            // every tool name.
                            group = catalogCategoryKey(group),
                        )
                    )
                }
                allMcpTools.forEach { (serverId, serverName, tool) ->
                    add(
                        ToolCatalogEntry(
                            name = com.clma.app.data.ai.mcp.buildMcpToolName(
                                serverId = serverId,
                                serverName = serverName,
                                toolName = tool.name,
                            ),
                            summary = mcpCatalogSummary(tool),
                            source = ToolCatalogSource.MCP,
                            tool = buildMcpTool(serverId, serverName, tool),
                        )
                    )
                }
            }
        // T-09 / (8) — the frozen sub-agent surface has to gate the catalog too, not just the
        // fixed prefix: a floor-denied tool that stays activatable would let a headless child
        // reach a call that can never be approved. With no freeze record `apply` is an identity.
        val gatedTools = com.clma.app.subagent.SubAgentSurface
            .apply(conversationId = conversationId, tools = catalogEntries.map { it.tool })
        val gatedNames = gatedTools.mapTo(HashSet()) { it.name }
        val catalog = ToolCatalog(catalogEntries.filter { it.name in gatedNames })
        val activation = toolActivationFor(conversationId)
        // Drop names that left the surface since the last turn (MCP server disconnected, a local
        // group switched off) so a stale activation can never inject a schema that no longer
        // exists (which would 400 the request).
        activation.retain(catalog.entries.mapTo(mutableSetOf()) { it.name })
        // What this turn gets without asking: what the model opened on purpose plus what the
        // user's own words matched lexically. Screen automation must not have to discover
        // `take_screenshot` before it can see the screen. Ranking is pure text matching over the
        // name/summary/source, so there is no index to warm and nothing to wait for.
        val ranked = if (lastUserText.isNotBlank()) {
            catalog.matchAll(lastUserText).map { it.name }
        } else {
            emptyList()
        }
        return ChatToolSurface(
            fixed = com.clma.app.subagent.SubAgentSurface
                .apply(conversationId = conversationId, tools = fixedTools),
            catalog = catalog,
            activation = activation,
            rankedNames = ranked,
        )
    }

    // ---- 处理消息补全 ----

    private fun pendingCurrentToolIds(session: ConversationSession): Set<String> =
        PendingToolInteractions.pendingTools(session.state.value.currentMessages)
            .mapTo(mutableSetOf()) { it.toolCallId }

    private suspend fun handleMessageComplete(
        conversationId: Uuid,
        messageRange: ClosedRange<Int>? = null,
        onStarted: (() -> Unit)? = null,
        reasoningOverride: ReasoningLevel? = null,
    ) {
        val session = getOrCreateSession(conversationId)
        session.pendingReasoningOverride.clear()
        val alreadyPending = if (reasoningOverride != null) pendingCurrentToolIds(session) else emptySet()
        onStarted?.invoke()
        generateTurn(conversationId, messageRange, reasoningOverride = reasoningOverride)
        if (reasoningOverride != null) {
            session.pendingReasoningOverride.await(
                reasoningOverride,
                pendingCurrentToolIds(session) - alreadyPending,
            )
        }
    }

    private suspend fun generateTurn(
        conversationId: Uuid,
        messageRange: ClosedRange<Int>? = null,
        allowContextRetry: Boolean = true,
        // Model routing: when non-null, use this model instead of the
        // conversation/assistant/settings default. Set during a routed
        // fallback after the original model failed.
        overrideModelId: Uuid? = null,
        // Model routing: the set of model ids already tried (original +
        // previously-routed). Prevents infinite routing loops.
        routeAttempts: Set<Uuid> = emptySet(),
        // Model routing: when true, append a synthetic user instruction so the
        // (routed) model continues from the partial assistant text left by the
        // failed generation, instead of starting over.
        continuationFromPartial: Boolean = false,
        previewRequest: (suspend (List<UIMessage>, RequestTokenEstimate) -> Unit)? = null,
        reasoningOverride: ReasoningLevel? = null,
    ) {
        com.clma.common.android.Logging.log(TAG, "handleMessageComplete triggered for conversation: $conversationId")
        // A generation is one "turn" for read_window_tree's snapshot: within it a re-read can be
        // answered with "unchanged" or a delta, but a diff never spans two turns — so a model
        // coming back to a screen (possibly after a compaction) always gets the whole tree.
        if (previewRequest == null) com.clma.app.data.ai.tools.local.TreeSnapshotCache.clear()
        val storedSettings = settingsStore.settingsFlow.first()
        GenerationDiagnostics.sendPath("turn_settings_loaded")
        // Resolve the assistant from this conversation's own assistantId — the global
        // current-assistant pointer can have moved if the user switched assistants while
        // this generation was queued (multi-assistant crosstalk). Everything downstream
        // (model, memories, tools, sender name) keys off this resolved assistant.
        val initialConversation = getConversationFlow(conversationId).value
        val assistant = AssistantResolver.forConversation(
            settings = storedSettings,
            conversationAssistantId = initialConversation.assistantId,
        ).assistant
        if (assistant.isBot) error(context.getString(R.string.bot_mode_retired))
        val settings = storedSettings
        val scheduledModelId = ScheduledJobModelPins[conversationId]
        val (model, resolvedProvider) = runCatching {
            val model = if (scheduledModelId != null) {
                settings.scheduledJobModel(scheduledModelId)
                    ?: error(context.getString(R.string.scheduled_job_model_unavailable))
            } else resolveGenerationModel(
                settings, initialConversation, overrideModelId,
            )
                ?: throw IllegalStateException(
                    "No chat model selected. Pick one in Settings → Default models, or send /model in Telegram."
                )
            // Defence against an upstream-Settings bug where disabling all providers can leave
            // the assistant's chatModelId pointing at a model whose provider has enabled=false:
            // the model lookup walks every provider regardless of state, so without this gate
            // inference fires (and bills) against the "disabled" provider's API key. Surface
            // the disabled state clearly instead of silently spending tokens.
            val resolvedProvider = model.findProvider(settings.providers)
            if (resolvedProvider == null) {
                throw IllegalStateException(
                    "Selected model '${model.displayName.ifBlank { model.modelId }}' has no matching provider. " +
                        "Pick a different model in Settings or with /model."
                )
            }
            if (!resolvedProvider.enabled) {
                throw IllegalStateException(
                    "Provider '${resolvedProvider.name}' is disabled — refusing to send. " +
                        "Re-enable it in Settings → Providers, or pick a different model with /model."
                )
            }
            model to resolvedProvider
        }.getOrThrow()

        val senderName = if (assistant.useAssistantAvatar) {
            assistant.name.ifEmpty { context.getString(R.string.assistant_page_default_assistant) }
        } else {
            model.displayName
        }
        val useExternalWebSearch = shouldUseExternalWebSearch(assistant, model, resolvedProvider)

        val generationResult = runCatching {
            // reset suggestions
            if (previewRequest == null) {
                updateConversation(conversationId, initialConversation.copy(chatSuggestions = emptyList()))
            }

            // Tools the assistant has enabled that this model will never see. The gate lives in
            // the provider (the `tools` array is only emitted for a model marked as supporting
            // them), so the request goes out with no tools at all and the model has to improvise —
            // which is how you end up with raw tool-call markup in the chat bubble and nothing
            // pointing at the model setting three screens away. The old condition only looked at
            // MCP servers and external web search, so an assistant whose tools are all on-device
            // got no warning at all.
            //
            // Deliberately once per conversation: Assistant.localTools defaults to time_info, so
            // nearly every assistant has something to advertise, and an unguarded warning would
            // fire on every single turn.
            if (previewRequest == null && !model.abilities.contains(ModelAbility.TOOL)) {
                val advertisesTools = useExternalWebSearch || mcpManager.getAllAvailableTools().isNotEmpty() ||
                    assistant.localTools.isNotEmpty()
                if (advertisesTools && toolUnavailableWarned.add(conversationId)) {
                    addError(
                        IllegalStateException(context.getString(R.string.tools_warning)),
                        conversationId,
                        title = context.getString(R.string.error_title_tool_unavailable)
                    )
                }
            }

            // check invalid messages
            if (previewRequest == null) checkInvalidMessages(conversationId)
            val conversation = getConversationFlow(conversationId).value

            try {
                chatToolFactory.validateMcpServerNames()
            } catch (error: InvalidMcpServerNamesException) {
                sessions[conversationId]?.messageQueue?.pause()
                addError(
                    error = IllegalStateException(
                        context.getString(
                            R.string.error_mcp_invalid_server_name,
                            error.names.joinToString(", "),
                        )
                    ),
                    conversationId = conversationId,
                )
                return
            }

            // start generating
            val session = getOrCreateSession(conversationId)
            // One automatic rewrite per turn. A second summary in the same tool loop replaces
            // the prefix the provider just cached, so the next steps pay a full cache miss.
            // A real context-limit failure still compacts again (allowContextRetry).
            var compactedAutomaticallyThisTurn = false
            GenerationDiagnostics.sendPath("prepare_messages_begin")
            var compactedMessageView = if (messageRange == null) {
                prepareMessagesForGeneration(
                    conversation = conversation,
                    settings = settings,
                    assistant = assistant,
                    model = model,
                    processingStatus = session.processingStatus,
                )
            } else {
                // Regenerating an assistant message: request the compacted view clipped to this
                // range so the request matches what a normal turn would have sent, instead of
                // the full raw history (RC1). loadCompactedMessageView validates the stored
                // compaction exactly as on the normal path.
                ContextCompactionView.buildForRange(
                    conversation = conversation,
                    compaction = loadCompactedMessageView(conversation, settings, model).compaction,
                    endExclusive = messageRange.endInclusive + 1,
                )
            }
            val messagesForGeneration = if (messageRange != null) {
                compactedMessageView?.messages
                    ?: conversation.currentMessages.subList(
                        messageRange.start,
                        messageRange.endInclusive + 1,
                    )
            } else {
                compactedMessageView!!.messages
            }
            GenerationDiagnostics.sendPath("prepare_messages_done", "messages=${messagesForGeneration.size}")
            // P3-03 — what the user actually asked for. It decides which tools this turn is handed
            // without the model having to go looking for them, which is the difference between
            // progressive mode being usable and being one round trip away from every tool. The
            // last *user* message, not the last message: after a tool call the newest message is a
            // result, and the intent still lives in the request it answered.
            val lastUserText = messagesForGeneration
                .lastOrNull { it.role == MessageRole.USER }
                ?.toText()
                .orEmpty()
            // P2-05 — one surface per turn, assembled once and re-snapshotted per step (see
            // ChatToolSurface). A malformed MCP server name aborts the turn here, exactly as the
            // inline assembly used to.
            val surfaceAssistant = com.clma.app.subagent.SubAgentSurface
                .assistantFor(conversationId) ?: assistant
            GenerationDiagnostics.sendPath("tool_surface_begin")
            val toolSurface = assembleChatToolSurface(
                surfaceAssistant = surfaceAssistant,
                conversationId = conversationId,
                conversation = conversation,
                model = model,
                settings = settings,
                includeSearchTools = useExternalWebSearch,
                includeCompactionTools = true,
                allowCatalog = surfaceAssistant.toolSurfaceMode == ToolSurfaceMode.PROGRESSIVE_CATALOG,
                mcpScope = if (surfaceAssistant === assistant) null else surfaceAssistant,
                abortOnInvalidMcpNames = true,
                lastUserText = lastUserText,
            ) ?: return

            // 聊天模式保留 provider 内置 Search / UrlContext / ImageGeneration，去掉其它内置工具。
            val generationModel = if (conversation.agentModeEnabled) model else model.copy(tools = ChatModeTools.filterBuiltIns(model.tools))

            val progressPrompt = if (settings.enableConversationProgress && !conversation.isTemporary) {
                conversationRepo.getConversationProgress(conversation.id)
                    ?.let { com.clma.app.data.ai.tools.conversationProgressPrompt(it) }
                    .orEmpty()
            } else ""
            GenerationDiagnostics.sendPath("tool_surface_done")
            var sawFirstChunk = false
            val generationFlow = generationLoop.generateText(
                settings = settings,
                model = generationModel,
                reasoningOverride = reasoningOverride?.let { level ->
                    val supported = chatReasoningLevels(resolvedProvider, generationModel)
                    if (supported.size > 1) nearestSupportedReasoningLevel(level, supported) else null
                },
                processingStatus = if (previewRequest == null) session.processingStatus else MutableStateFlow(null),
                // Per-conversation tool-step cap: a sub-agent run registers its `max_trips`
                // here for exactly its own lifetime (see ConversationToolStepLimits); every
                // other conversation falls through to the global default, read live so a
                // settings change applies to the next turn.
                maxSteps = (com.clma.app.data.ai.limits.ConversationToolStepLimits
                    .get(conversation.id)
                    ?: com.clma.app.data.ai.limits.ToolRuntimeLimits.maxToolSteps),
                systemAddendum = com.clma.app.data.ai.tools.ConversationSystemAddendum.get(conversationId),
                coldMemoryIndex = readColdMemoryIndexPrompt(surfaceAssistant),
                progressPrompt = progressPrompt,
                recordBotTrace = !conversation.isTemporary,
                isToolAutoApproved = { toolName ->
                    val snapshot = toolApprovalPreferences.snapshot()
                    com.clma.app.data.ai.tools.ToolApprovalPolicy.shouldAutoApprove(
                        toolName = toolName,
                        blacklist = snapshot.blacklist,
                        mode = snapshot.mode,
                        headless = com.clma.app.data.ai.tools.HeadlessConversations
                            .shouldAutoApprove(conversationId),
                        allowedForChat = com.clma.app.data.ai.tools.ToolApprovalAllowList
                            .isAllowedForChat(conversationId, toolName),
                        floorWaived = snapshot.floorWaived,
                        mcpRequireApproval = snapshot.mcpRequireApproval,
                    )
                },
                requestTokenBudget = session.requestTokenBudgetFor(model.id),
                onProjectedRequest = if (previewRequest != null || messageRange != null ||
                    !settings.enableAutoCompaction
                ) null else {
                    { generatedMessages, projectedMessages, estimate, bytes ->
                        val latestConversation = session.state.value
                        val entry = if (generatedMessages.lastOrNull()?.getTools()?.any { it.isExecuted } == true) {
                            CompactionEntry.AFTER_TOOL
                        } else {
                            CompactionEntry.PRE_SEND
                        }
                        val policy = settings.automaticCompactionPolicy(model, assistant.maxTokens)
                        val trigger = policy.triggerTokens
                        val overTokens = trigger != null && estimate.inputTokens >= trigger
                        val overBytes = bytes > PreSendContextGuard.defaultMaxRequestBytes()
                        val circuitOpen = isAutoCompactionCircuitBroken(conversationId)
                        val hasOlder = automaticCompactionTailStart(
                            latestConversation.messageNodes.size, latestConversation.currentMessages,
                        ) > (compactedMessageView?.rawTailStartIndex ?: 0)
                        val shouldCompact = (overTokens || overBytes) && hasOlder &&
                            !compactedAutomaticallyThisTurn && !circuitOpen
                        GenerationDiagnostics.compactionDecision(
                            entry, policy, estimate.inputTokens, estimate.providerUsage,
                            shouldCompact,
                            reason = when {
                                circuitOpen -> CompactionReason.CIRCUIT_OPEN
                                compactedAutomaticallyThisTurn && (overTokens || overBytes) ->
                                    CompactionReason.ALREADY_COMPACTED_THIS_TURN
                                overBytes -> CompactionReason.BYTE_LIMIT
                                trigger == null -> CompactionReason.NO_THRESHOLD
                                !hasOlder -> CompactionReason.NO_OLDER_RAW
                                entry == CompactionEntry.PRE_SEND &&
                                    generatedMessages.lastOrNull()?.role != MessageRole.USER && !overTokens ->
                                    CompactionReason.NO_NEW_USER_TURN
                                entry == CompactionEntry.AFTER_TOOL && estimate.providerUsage == null ->
                                    CompactionReason.NO_PROMPT_USAGE
                                else -> CompactionReason.TOKEN_THRESHOLD
                            },
                            link = currentCoroutineContext()[GenerationDiagnosticStep],
                            hasOlderRawMessages = hasOlder,
                            isEstimated = estimate.isEstimated,
                        )
                        if (!shouldCompact) {
                            null
                        } else {
                            val compacted = prepareMessagesForGeneration(
                                conversation = latestConversation,
                                settings = settings,
                                assistant = assistant,
                                model = model,
                                processingStatus = session.processingStatus,
                                force = true,
                                triggerTokens = if (overBytes) null else trigger,
                                forcedCompactionReason = when {
                                    overBytes -> CompactionReason.BYTE_LIMIT
                                    entry == CompactionEntry.AFTER_TOOL -> CompactionReason.AFTER_TOOL_THRESHOLD
                                    else -> CompactionReason.TOKEN_THRESHOLD
                                },
                                projectedMessages = projectedMessages,
                            )
                            compacted.newlyCreatedAutoCompaction?.let { compaction ->
                                compactedAutomaticallyThisTurn = true
                                generatedMessages.lastOrNull { it.role == MessageRole.ASSISTANT }?.let {
                                    attachAutomaticCompactionPresentation(conversationId, it.id, compaction, compacted.newlyCreatedAutoCompactionTool)
                                }
                                compactedMessageView = compacted
                                compacted.messages
                            }
                        }
                    }
                },
                onBeforeModelRequest = {
                    awaitForegroundWorkReady()
                },
                // 插话：生成期间由 ChatInput 直接投递到 ConversationSteers。
                // hasPendingSteer 在每收到一个 chunk 时检查，用于提前结束当前 step；
                // drainSteerMessages 只在真正要发起下一次模型请求前调用（见 GenerationLoop），
                // 避免在工具恢复路径上把待执行的工具挤掉。
                hasPendingSteer = { ConversationSteers.pendingCount(conversationId) > 0 },
                drainSteerMessages = { ConversationSteers.drain(conversationId) },
                messages = messagesForGeneration,
                assistant = assistant,
                conversationId = conversationId,
                conversationSystemPrompt = conversation.customSystemPrompt,
                conversationModeInjectionIds = conversation.modeInjectionIds,
                conversationLorebookIds = conversation.lorebookIds,
                workspaceCwd = conversation.workspaceCwd,
                memories = memoryRepository.getMemoriesOfAssistant(assistant.memoryScopeId()),
                inputTransformers = buildList {
                    addAll(inputTransformers)
                    add(templateTransformer)
                    add(workspaceReminderTransformer)
                    // Off is a no-op and does not copy the message list.
                    add(PrecisionObservationMaskTransformer)
                },
                outputTransformers = outputTransformers,
                // P2-05 — a snapshot plus a per-step provider: `tools` is what the first request
                // of this turn sends, `toolsProvider` is re-read before every later step so a
                // `tool_open` result is honoured inside the SAME turn instead of costing the
                // model another user round-trip.
                tools = toolSurface.tools(),
                toolsProvider = { toolSurface.tools() },
                // Chat mode: GenerationLoop also injects memory_tool; restrict the combined
                // list so nothing outside the allowlist reaches the model / tool prompts.
                allowedToolNames = if (conversation.agentModeEnabled) null else ChatModeTools.ALLOWED_TOOL_NAMES,
                // A catalogued-but-not-activated call is answered with the real schema instead of
                // a bare tool_not_found (see GenerationLoop).
                unloadedToolSchema = { name -> toolSurface.schemaForUnloadedTool(name) },
                continuationFromPartial = continuationFromPartial,
                previewRequest = previewRequest,
            )
            if (previewRequest != null) {
                generationFlow.collect()
                return@runCatching
            }
            generationFlow.onCompletion { completionCause ->
                // 本轮结束时仍有未消费的插话（通常是最后一个 chunk 之后才到）：
                // 正常结束就转成普通排队消息，onGenerationFinished 会自动派发，不丢输入；
                // 被取消（用户停止 / 任务被替换）则丢弃，与 stopGeneration 的语义一致。
                if (completionCause == null) {
                    ConversationSteers.drain(conversationId).forEach { leftover ->
                        getOrCreateSession(conversationId).messageQueue.enqueue(leftover.parts)
                    }
                } else {
                    ConversationSteers.clear(conversationId)
                }
                // 取消 Live Update 通知
                cancelLiveUpdateNotification(conversationId)

                // 可能被取消了，或者意外结束，兜底更新
                var updatedConversation = getConversationFlow(conversationId).value.copy(
                    messageNodes = getConversationFlow(conversationId).value.messageNodes.map { node ->
                        node.copy(messages = node.messages.map { it.finishReasoning() })
                    },
                    updateAt = Instant.now()
                )
                updateConversation(conversationId, updatedConversation)
                // The stream may end because it is waiting for approval, because the user
                // stopped it, or because transport failed. All three cases must leave the latest
                // partial assistant message and tool calls on disk.
                markStreamingPersistence(conversationId)
                // onCompletion also runs for cancellation. Keep this final write alive after a
                // user presses Stop so a cancelled job cannot discard its last partial chunk.
                val persistenceSession = getOrCreateSession(conversationId)
                persistenceSession.acquirePersistence()
                persistGenerationCompletion(
                    scope = appScope,
                    onFinished = { persistenceSession.releasePersistence() },
                ) {
                    persistStreamingStateNow(conversationId, updateSearchIndex = true)
                }

                // A Pending tool is an intentional pause, not a completed response. Surface the
                // approval request when the UI is backgrounded so the foreground-service chip
                // disappearing is not mistaken for the turn finishing. Transport failures and
                // cancellation are reported by their existing error paths and must not emit a
                // misleading completion notification here.
                if (
                    completionCause == null &&
                    !isForeground.value &&
                    settings.displaySetting.enableNotificationOnMessageGeneration &&
                    // Bot routine runs post their own result / approval notification.
                    !com.clma.app.data.ai.tools.HeadlessConversations.canParkForApproval(conversationId)
                ) {
                    val pendingTool = PendingToolInteractions
                        .pendingTools(updatedConversation.currentMessages).lastOrNull()
                    if (pendingTool != null) {
                        sendToolApprovalRequiredNotification(
                            conversationId = conversationId,
                            senderName = senderName,
                            pendingTool = pendingTool,
                        )
                    } else {
                        sendGenerationDoneNotification(conversationId, senderName)
                    }
                }
            }.collect { chunk ->
                when (chunk) {
                    is GenerationChunk.AwaitMessagesApplied -> {
                        GenerationDiagnostics.sendPath("await_ack_received")
                        chunk.applied.complete(Unit)
                    }
                    is GenerationChunk.Messages -> {
                        if (!sawFirstChunk) {
                            sawFirstChunk = true
                            GenerationDiagnostics.sendPath("first_chunk", "messages=${chunk.messages.size}")
                        }
                        val currentConversation = getConversationFlow(conversationId).value
                        val generatedMessages = chunk.messages
                        val updatedConversation = if (compactedMessageView?.compaction != null) {
                            ContextCompactionView.mergeGeneratedMessages(
                                conversation = currentConversation,
                                view = compactedMessageView,
                                generatedMessages = generatedMessages,
                            )
                        } else {
                            currentConversation.updateCurrentMessages(generatedMessages)
                        }
                        updateConversation(conversationId, updatedConversation, checkFiles = false)
                        markStreamingPersistence(conversationId)
                        surfaceDocumentTruncations(conversationId)
                        persistStreamingStateIfDue(conversationId)

                        // Persist immediately when a tool transitions to "execution
                        // started but no output yet" — this writes the executionStartedAt
                        // breadcrumb to disk so a process kill mid-execute leaves a clear
                        // signal for the next replay (see GenerationLoop.kt's replay
                        // safety pass: Approved + executionStartedAt + empty → Denied
                        // interrupted_unknown_outcome). Without this, the marker stays in
                        // memory only and replay can't distinguish "freshly approved,
                        // never tried" from "interrupted mid-execute" → silent re-run.
                        val needsImmediatePersist = chunk.messages.lastOrNull()?.parts?.any { p ->
                            p is UIMessagePart.Tool &&
                                p.executionStartedAt != null &&
                                p.output.isEmpty() &&
                                p.approvalState is ToolApprovalState.Approved
                        } ?: false
                        if (needsImmediatePersist) {
                            persistStreamingStateNow(conversationId)
                        }

                        // 如果应用不在前台，发送 Live Update 通知
                        if (!isForeground.value &&
                            settings.displaySetting.enableNotificationOnMessageGeneration &&
                            settings.displaySetting.enableLiveUpdateNotification
                        ) {
                            sendLiveUpdateNotification(conversationId, chunk.messages, senderName)
                        }
                    }
                }
            }
        }

        if (previewRequest != null) {
            generationResult.getOrThrow()
            return
        }
        val generationFailure = generationResult.exceptionOrNull()
        // A failed request emits no message chunk, so check here as well.
        surfaceDocumentTruncations(conversationId)
        // Screen-automation experience memory: whatever the agent just did to an app is written
        // to that app's cold-memory playbook here, by the host — the model never has to remember
        // to do it. Best-effort and no-op unless cold memory is configured.
        flushAutomationPlaybook(assistant)
        val lastMessage = getConversationFlow(conversationId).value.currentMessages.lastOrNull()
        // A tool round normally ends with an ASSISTANT message containing executed
        // tool calls. That message is still a valid point for a context-limit retry:
        // compact the conversation and retry after the tool results have been stored.
        val canRetryAfterContextLimit =
            lastMessage?.role != MessageRole.ASSISTANT ||
                lastMessage.getTools().any { it.isExecuted }
        if (
            allowContextRetry &&
            messageRange == null &&
            settings.enableAutoCompaction &&
            generationFailure != null &&
            // Out of memory while building the request is the same problem seen from the
            // client side: the history is too big. Compact once and retry once.
            (generationFailure.isContextLimitError() || generationFailure.isRequestTooLarge()) &&
            canRetryAfterContextLimit
        ) {
            // Some providers omit context_length metadata or reject requests because their
            // system/tool schema overhead is larger than the local estimate. Force one
            // compaction pass and retry the same user turn once before surfacing the provider
            // error. The partial-output guard above prevents duplicating an already-streamed
            // assistant response.
            val session = getOrCreateSession(conversationId)
            val forcedView = runCatching {
                prepareMessagesForGeneration(
                    conversation = getConversationFlow(conversationId).value,
                    settings = settings,
                    assistant = assistant,
                    model = model,
                    processingStatus = session.processingStatus,
                    force = true,
                    recoverFromOverflow = true,
                )
            }.onFailure {
                currentCoroutineContext().ensureActive()
                if (it is CancellationException && it !is TimeoutCancellationException) throw it
                Log.w(TAG, "Context-limit retry compaction failed: ${it.javaClass.simpleName}")
            }.getOrNull()
            val retryCompaction = forcedView?.newlyCreatedAutoCompaction
            if (retryCompaction != null) {
                retryCompaction.let { compaction ->
                    getConversationFlow(conversationId).value.currentMessages
                        .lastOrNull { it.role == MessageRole.ASSISTANT }
                        ?.let { sourceMessage ->
                            attachAutomaticCompactionPresentation(
                                conversationId = conversationId,
                                messageId = sourceMessage.id,
                                compaction = compaction,
                                tool = forcedView?.newlyCreatedAutoCompactionTool,
                            )
                        }
                }
                generateTurn(
                    conversationId = conversationId,
                    messageRange = null,
                    allowContextRetry = false,
                    reasoningOverride = reasoningOverride,
                )
                return
            }
        }

        // Retry status is transient. Clear it before surfacing the final result so a failed
        // stream does not leave the conversation stuck on “retrying” after the error card appears.
        getOrCreateSession(conversationId).processingStatus.value = null

        // Model routing: if the generation failed (not a cancellation, and
        // context-limit retry already had its chance above), try to route to
        // the next usable model in the user's favourites list. The original
        // model enters a 5-minute cooldown; it is silently restored on the
        // next user turn because routing only overrides this single attempt.
        // The autoModelRouting setting gates the whole path, including cooldown.
        if (
            scheduledModelId == null && settings.autoModelRouting &&
            messageRange == null &&
            generationFailure != null &&
            generationFailure !is CancellationException &&
            generationFailure !is LocalCompactionException &&
            // Another model gets the same oversized request and runs out of memory the same way.
            // A local context-window miss must compact and retry this model, never a billed route.
            !generationFailure.isRequestTooLarge() &&
            !generationFailure.isContextLimitError()
        ) {
            val routeExclude = routeAttempts + model.id
            val routedModel = modelRouter.nextRouteCandidate(
                favorites = settings.favoriteModels,
                findModel = { id -> settings.findModelById(id) },
                isUsable = { m ->
                    m.id != DEFAULT_AUTO_MODEL_ID &&
                        m.findProvider(settings.providers)?.enabled == true
                },
                exclude = routeExclude,
            )
            if (routedModel != null) {
                modelRouter.putCooldown(model.id)
                Log.i(
                    TAG,
                    "handleMessageComplete: routing from '${model.displayName}' to " +
                        "'${routedModel.displayName}' (tried ${routeExclude.size} model(s))",
                )
                // If the failed generation left a partial assistant reply, ask
                // the new model to continue from it instead of starting over.
                val lastMsg = getConversationFlow(conversationId).value.currentMessages.lastOrNull()
                val needsContinuation = lastMsg != null &&
                    lastMsg.role == MessageRole.ASSISTANT &&
                    lastMsg.parts.none { it is UIMessagePart.ToolCall } &&
                    lastMsg.parts.any { it is UIMessagePart.Text && it.text.isNotBlank() }
                getOrCreateSession(conversationId).processingStatus.value =
                    context.getString(
                        R.string.chat_page_model_routing,
                        routedModel.displayName.ifBlank { routedModel.modelId },
                    )
                generateTurn(
                    conversationId = conversationId,
                    messageRange = null,
                    allowContextRetry = false,
                    overrideModelId = routedModel.id,
                    routeAttempts = routeExclude,
                    continuationFromPartial = needsContinuation,
                    reasoningOverride = reasoningOverride,
                )
                return
            }
        }

        generationResult.onFailure {
            if (it is CancellationException) throw it
            sessions[conversationId]?.messageQueue?.pause()

            // 取消 Live Update 通知
            cancelLiveUpdateNotification(conversationId)

            // Persist the in-memory snapshot so the Auto/Pending → Denied transitions
            // GenerationLoop did inside its try/catch (the "generation_failed" recovery
            // path) survive a process restart. Without this, the failure path only
            // updates memory and the persisted DB row keeps the stale Pending state
            // forever — replay would re-run the loop against unrecoverable shape.
            runCatching {
                // A failed turn is always "stalled" (see isStalledTurn) - surface the continue
                // chip via the same chatSuggestions field generateSuggestion writes, so
                // ChatSuggestionsRow shows it even when enableSuggestion is off.
                // Too large for memory: a plain "继续" would rebuild the same request, so offer
                // "压缩后继续" (compressAndContinue) instead.
                val suggestion = if (it.isRequestTooLarge()) {
                    R.string.chat_suggestion_compress_continue
                } else {
                    R.string.chat_suggestion_continue
                }
                val final = getConversationFlow(conversationId).value.copy(
                    chatSuggestions = listOf(context.getString(suggestion))
                )
                saveConversation(conversationId, final)
            }.onFailure { saveErr ->
                Log.w(TAG, "handleMessageComplete: failure-path save failed: ${saveErr.javaClass.simpleName}")
            }

            addError(it, conversationId, title = context.getString(R.string.error_title_generation))
            Logging.log(TAG, "handleMessageComplete failed: ${it.javaClass.simpleName}")
        }.onSuccess {
            val finalConversation = getConversationFlow(conversationId).value

            if (isStalledTurn(succeeded = true, lastMessage = finalConversation.currentMessages.lastOrNull())) {
                // A stalled success (reasoning/tool-only turn) needs a way forward, not topic
                // suggestions - set the continue chip directly and skip generateSuggestion.
                saveConversation(
                    conversationId,
                    finalConversation.copy(
                        chatSuggestions = listOf(context.getString(R.string.chat_suggestion_continue))
                    )
                )
            } else {
                saveConversation(conversationId, finalConversation)
                launchAuxJob(conversationId, AuxJobKind.SUGGESTION) {
                    generateSuggestion(conversationId, finalConversation)
                }
            }

            launchAuxJob(conversationId, AuxJobKind.TITLE) {
                generateTitle(conversationId, finalConversation)
            }

        }
    }

    private suspend fun createWorkspaceToolsIfReady(workspaceId: String?, cwd: String? = null): List<Tool> {
        if (workspaceId.isNullOrBlank()) return emptyList()
        val workspace = workspaceRepository.getById(workspaceId) ?: return emptyList()
        if (workspace.shellStatus != WorkspaceShellStatus.READY.name) {
            Log.d(
                TAG,
                "createWorkspaceToolsIfReady: skip workspace tools, workspace=$workspaceId, status=${workspace.shellStatus}"
            )
            return emptyList()
        }
        return createWorkspaceTools(workspaceId, workspaceRepository, cwd) { cloudTextMasking.maskToolText(it) }
    }

    private fun assistantColdMemoryDirectory(assistant: Assistant): Pair<File, String>? {
        val relative = ColdMemoryRules.normalizeDir(assistant.coldMemoryDir ?: "memory") ?: return null
        val root = File(context.filesDir.canonicalFile, "assistant_memory/${assistant.id}")
        if (assistant.isBot) require(root.canonicalFile == root) { "Invalid Bot cold memory scope" }
        val directory = File(root, relative).canonicalFile
        require(directory.toPath().startsWith(root.canonicalFile.toPath()))
        return directory to relative
    }

    private suspend fun coldMemoryStore(assistant: Assistant): AssistantColdMemoryStore? =
        withContext(Dispatchers.IO) {
            if (assistant.isBot) return@withContext null
            val (directory, relative) = assistantColdMemoryDirectory(assistant) ?: return@withContext null
            if (File(directory, ".migrated").isFile) {
                return@withContext AssistantColdMemoryStore(directory, null, memoryRepository.history, "${assistant.id}/$relative")
            }
            // Resolve the old workspace only for the non-destructive, one-time copy.
            val workspace = assistant.workspaceId?.toString()?.let { workspaceRepository.getById(it) }
                ?: workspaceRepository.getAll().firstOrNull()
            val legacy = workspace?.let {
                val files = File(context.filesDir, "workspaces/${it.root}/files").canonicalFile
                File(files, relative).canonicalFile.takeIf { candidate ->
                    candidate.toPath().startsWith(files.toPath())
                }
            }
            AssistantColdMemoryStore(directory, legacy, memoryRepository.history, "${assistant.id}/$relative")
        }

    /** Cold memory is independent of workspace binding and rootfs readiness. */
    private suspend fun createColdMemoryToolsIfConfigured(assistant: Assistant): List<Tool> {
        if (!assistant.coldMemoryEnabled) return emptyList()
        val store = coldMemoryStore(assistant) ?: return emptyList()

        suspend fun readFile(path: String): String? = try {
            withContext(Dispatchers.IO) { store.readText(path) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "coldMemory: cannot read '$path': ${e.message}")
            null
        }

        val tools = buildColdMemoryTools(
            dirLabel = "assistant-memory/${assistant.id}",
            listDocs = {
                try {
                    withContext(Dispatchers.IO) { store.listFiles() }
                        .map { ColdMemoryDoc(it.name, it.length()) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.d(TAG, "coldMemory: cannot list assistant memory: ${e.message}")
                    emptyList()
                }
            },
            readDoc = { name -> readFile(name) },
            writeDoc = { name, content, append ->
                val path = name
                val text = if (append) {
                    readFile(path).orEmpty() + content
                } else {
                    content
                }
                withContext(Dispatchers.IO) { store.writeText(path, text) }
                ColdMemoryWriteResult(
                    fileName = name,
                    mode = if (append) "append" else "overwrite",
                    totalChars = text.length,
                )
            },
            deleteDoc = { name ->
                val path = name
                try {
                    withContext(Dispatchers.IO) { store.delete(path) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.d(TAG, "coldMemory: cannot delete '$path': ${e.message}")
                    false
                }
            },
        ).toMutableList()

        // Reuse unchanged chunks within this tool set, but always read a fresh snapshot. The call
        // lists the directory, reads the Markdown files and scores them with BM25 on the spot, so
        // a note is searchable the instant it is written. An unreadable directory is reported by
        // the envelope rather than thrown, so the model still knows to fall back to memory_index.
        val retrieval = ColdMemoryLexicalSearch.Session()
        tools += buildMemorySearchTool(
            dirLabel = "assistant-memory/${assistant.id}",
            search = { query, limit ->
                try {
                    val documents = withContext(Dispatchers.IO) { store.listFiles() }
                        .mapNotNull { file ->
                            readFile(file.name)?.let { text ->
                                ColdMemoryLexicalSearch.Document(name = file.name, text = text)
                            }
                        }
                    retrieval.search(documents, query, limit)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.d(TAG, "coldMemorySearch: cannot read assistant memory: ${e.message}")
                    ColdMemorySearchOutcome(
                        available = false,
                        note = "the knowledge base could not be read: ${e.message ?: "unknown error"}",
                    )
                }
            },
        )
        return tools
    }

    /**
     * Screen-automation experience memory — the READ half of the per-app playbook.
     *
     * Returns a reader for one app's cold-memory playbook document (`app-<package>.md`), or `null`
     * when cold memory is off / unconfigured, in which case the screen tools add nothing. It
     * resolves the directory exactly like [createColdMemoryToolsIfConfigured], so a playbook is
     * always read from the same place the agent's `memory_write` persists it.
     */
    private suspend fun coldMemoryPlaybookReader(assistant: Assistant): (suspend (String) -> String?)? {
        if (!assistant.coldMemoryEnabled) return null
        val store = coldMemoryStore(assistant) ?: return null

        return { fileName ->
            try {
                withContext(Dispatchers.IO) { store.readText(fileName) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A missing (or unreadable) playbook is simply "no note yet".
                Log.d(TAG, "appPlaybook: cannot read '$fileName': ${e.message}")
                null
            }
        }
    }

    /**
     * Screen-automation experience memory — the WRITE half, and the **host** does it.
     *
     * The screen tools fed [AutomationRecorder] with what actually happened this turn (how the
     * app was entered, which selectors resolved, which missed). Here that is merged into the
     * app's cold-memory playbook, so recall works even on a model running without deep thinking
     * that never remembers to write anything itself. The observations live in a delimited block
     * ([AppPlaybookFile]), so prose the agent adds through `memory_write` is preserved untouched.
     *
     * Best-effort: failures are logged and swallowed, and it is a no-op unless cold memory is
     * configured. Observation state is drained first, so a retried turn cannot double-write.
     */
    private suspend fun flushAutomationPlaybook(assistant: Assistant) {
        val snapshots = AutomationRecorder.drain()
        if (snapshots.isEmpty()) return
        if (!assistant.coldMemoryEnabled) return
        val store = coldMemoryStore(assistant) ?: return

        for (snapshot in snapshots) {
            val fileName = AppPlaybookRules.fileNameFor(snapshot.packageName) ?: continue
            val path = fileName
            runCatching {
                val existing = runCatching { withContext(Dispatchers.IO) { store.readText(path) } }
                    .getOrNull()
                    .orEmpty()
                val (prose, oldLines) = AppPlaybookFile.split(existing)
                withContext(Dispatchers.IO) {
                    store.writeText(path, AppPlaybookFile.render(prose, AppPlaybookFile.mergeLines(oldLines, snapshot.lines)))
                }
            }.onFailure { e ->
                Log.d(TAG, "flushAutomationPlaybook($fileName) failed: ${e.message}")
            }
        }
    }

    private suspend fun readColdMemoryIndexPrompt(assistant: Assistant): String? {
        if (!assistant.coldMemoryEnabled) return null
        val store = coldMemoryStore(assistant) ?: return null
        val indexPath = ColdMemoryRules.INDEX_FILE_NAME
        val indexContent = try {
            withContext(Dispatchers.IO) { store.readText(indexPath) }?.trim()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return null
        if (indexContent.isEmpty()) return null

        return com.clma.app.data.memory.MemoryPromptRenderer.coldIndex(
            indexContent, ColdMemoryRules.PROMPT_INDEX_MAX_CHARS,
        )
    }

    // ---- 检查无效消息 ----

    private suspend fun checkInvalidMessages(conversationId: Uuid) {
        val conversation = getConversationFlow(conversationId).value
        var messagesNodes = conversation.messageNodes

        // Close unresolved Auto/Pending tools left by a killed process, but keep the assistant
        // message itself. Removing the whole node here made the recovered tool call disappear as
        // soon as the user sent a follow-up message, and the next request then appeared to have
        // no trace of the interrupted turn. Approved/Denied/Answered tools remain resumable and
        // are handled by GenerationLoop's normal replay path.
        messagesNodes = messagesNodes.map { node ->
            val currentMessage = node.currentMessage
            val hasUnresumableTool = currentMessage.getTools().any {
                !it.isExecuted && !it.approvalState.canResumeToolExecution()
            }
            if (!hasUnresumableTool) {
                node
            } else {
                val repairedMessage = currentMessage.finishPendingTools(::cancelToolByRecovery)
                node.copy(
                    messages = node.messages.map { message ->
                        if (message.id == currentMessage.id) repairedMessage else message
                    }
                )
            }
        }

        // 更新index
        messagesNodes = messagesNodes.map { node ->
            if (node.messages.isNotEmpty() && node.selectIndex !in node.messages.indices) {
                node.copy(selectIndex = 0)
            } else {
                node
            }
        }

        // 移除无效消息
        messagesNodes = messagesNodes.filter { it.messages.isNotEmpty() }

        if (messagesNodes != conversation.messageNodes) {
            clearCompactionIfPrefixChanged(
                conversationId,
                before = conversation.messageNodes,
                after = messagesNodes,
                reason = "invalid message repair",
            )
            // Persist the repair before the model request starts. If the process is killed again
            // during the continuation, the historical tool call remains visible and replayable.
            saveConversation(conversationId, conversation.copy(messageNodes = messagesNodes))
        }
    }

    private fun cancelToolByUser(tool: UIMessagePart.Tool): UIMessagePart.Tool {
        return tool.copy(
            output = listOf(
                UIMessagePart.Text(
                    """{"status":"cancelled","error":"Generation cancelled by user before tool execution completed."}"""
                )
            )
        )
    }

    private fun cancelToolByRecovery(tool: UIMessagePart.Tool): UIMessagePart.Tool {
        return tool.copy(
            output = listOf(
                UIMessagePart.Text(
                    """{"status":"interrupted","error":"The previous generation ended before this tool completed. No tool execution was resumed automatically."}"""
                )
            ),
            approvalState = ToolApprovalState.Denied(
                "Previous generation interrupted before tool execution completed"
            )
        )
    }

    private suspend fun finishInterruptedPendingTools(conversationId: Uuid) {
        val currentConversation = getConversationFlow(conversationId).value
        val lastNode = currentConversation.messageNodes.lastOrNull() ?: return
        val lastMessage = lastNode.currentMessage
        val updatedMessage = lastMessage.finishPendingTools(::cancelToolByUser)
        if (updatedMessage == lastMessage) {
            return
        }

        // The newest user send can interrupt only the latest generation. Keep every older
        // node byte-for-byte intact so historical pending/failed tool records are not
        // rewritten as if the user cancelled them now.
        val updatedConversation = currentConversation.copy(
            messageNodes = currentConversation.messageNodes.dropLast(1) + lastNode.copy(
                messages = lastNode.messages.map { message ->
                    if (message.id == lastMessage.id) updatedMessage else message
                }
            )
        )
        saveConversation(conversationId, updatedConversation)
    }

    // ---- 生成标题 ----

    suspend fun generateTitle(
        conversationId: Uuid,
        conversation: Conversation,
        force: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val shouldGenerate = when {
            force -> true
            conversation.title.isBlank() -> true
            else -> false
        }
        if (!shouldGenerate) return@withContext

        val fallback = titleFallbackFrom(conversation.currentMessages)

        suspend fun applyTitle(title: String?) {
            if (title.isNullOrBlank()) return
            // 生成完，conversation可能不是最新了，因此需要重新获取
            if (conversation.isTemporary) {
                val current = sessions[conversationId]?.state?.value ?: conversation
                if (shouldWriteTitle(force, current.title)) {
                    updateConversationState(conversationId) { it.copy(title = title) }
                }
                return
            }
            conversationRepo.getConversationById(conversation.id)?.let {
                if (shouldWriteTitle(force, it.title)) {
                    saveConversation(conversationId, it.copy(title = title))
                }
            }
        }

        applyTitle(fallback)
    }

    // ---- 生成建议 ----

    suspend fun generateSuggestion(
        conversationId: Uuid,
        conversation: Conversation,
    ) = withContext(Dispatchers.IO) {
        // 建议属于辅助任务，不再调用模型消耗 Token；静态快捷建议由 stalled / failure 路径提供。
        null
    }

    // ---- 压缩对话历史 ----

    private suspend fun prepareMessagesForGeneration(
        conversation: Conversation,
        settings: Settings,
        assistant: Assistant,
        model: Model,
        processingStatus: MutableStateFlow<String?>,
        force: Boolean = false,
        recoverFromOverflow: Boolean = false,
        forcedCompactionReason: CompactionReason = CompactionReason.CONTEXT_LIMIT,
        triggerTokens: Int? = null,
        projectedMessages: List<UIMessage>? = null,
        idleView: CompactedMessageView? = null,
    ): CompactedMessageView {
        var view = loadCompactedMessageView(conversation, settings, model)
        if (!settings.enableAutoCompaction && view.compaction?.isAuto == true) {
            view = ContextCompactionView.build(conversation, null)
        }

        if (!force || !settings.enableAutoCompaction) {
            val oversizedMedia = PreSendContextGuard.oversizedMedia(view.messages, ::localFileSize)
            if (oversizedMedia != null) {
                GenerationDiagnostics.compactionDecision(
                    CompactionEntry.PRE_SEND, settings.automaticCompactionPolicy(model, assistant.maxTokens),
                    null, null, false, CompactionReason.MEDIA_LIMIT,
                )
                throw MediaTooLargeException(oversizedMedia.fileName, oversizedMedia.sizeBytes)
            }
            return view
        }
        if (isAutoCompactionCircuitBroken(conversation.id)) {
            reportSkippedCompaction(conversation.id, settings, true, forcedCompactionReason,
                CompactionOutcomeReason.CIRCUIT_OPEN, projectedMessages ?: view.messages, showCard = false)
            return view
        }

        processingStatus.value = context.getString(R.string.chat_page_compressing)
        try {
            var newlyCreatedAutoCompaction: ConversationCompaction? = null
            var newlyCreatedAutoCompactionTool: UIMessagePart.Tool? = null
            val compaction = compactionMutexFor(conversation.id).withLock {
                val latestConversation = getConversationFlow(conversation.id).value
                view = loadCompactedMessageView(latestConversation, settings, model)
                if (isAutoCompactionCircuitBroken(conversation.id)) {
                    reportSkippedCompaction(conversation.id, settings, true, forcedCompactionReason,
                        CompactionOutcomeReason.CIRCUIT_OPEN, projectedMessages ?: view.messages, showCard = false)
                    return@withLock view.compaction
                }
                if (idleView != null && (sessions[conversation.id]?.isGenerating != false ||
                        idleView != view || latestConversation.currentMessages != conversation.currentMessages)
                ) {
                    reportSkippedCompaction(conversation.id, settings, true, forcedCompactionReason,
                        CompactionOutcomeReason.IDLE_VIEW_CHANGED, view.messages, showCard = false)
                    return@withLock view.compaction
                }
                val previous = view.compaction
                if (previous != null) {
                    val compactedAt = ContextCompactionView.summaryMessage(previous).createdAt
                    val newMessages = latestConversation.currentMessages.count { it.createdAt > compactedAt }
                    if (!CompactionQuality.hasEnoughGrowth(newMessages)) {
                        reportSkippedCompaction(conversation.id, settings, true, forcedCompactionReason,
                            CompactionOutcomeReason.NO_NEW_GROWTH, projectedMessages ?: view.messages,
                            showCard = projectedMessages != null)
                        return@withLock previous
                    }
                }
                val policy = settings.automaticCompactionPolicy(model, assistant.maxTokens)
                val targetTokens = policy.targetTokens
                val maxTailTokens = ContextCompactionPlanner.maxTailTokens(
                    triggerTokens = policy.triggerTokens,
                    targetTokens = targetTokens,
                    enablePrecisionCompaction = settings.enablePrecisionCompaction,
                )
                Log.i(
                    TAG,
                    "Auto compaction starting for ${conversation.id}: " +
                        "reason=$forcedCompactionReason, modelContext=${model.contextLength}",
                )
                val created = try {
                    createAutomaticCompaction(
                        conversation = latestConversation,
                        currentView = view,
                        settings = settings,
                        chatModel = model,
                        targetTokens = targetTokens,
                        keepRecentToolCalls = if (recoverFromOverflow) 0 else settings.autoCompactionKeepRecentToolCalls,
                        maxTailTokens = maxTailTokens,
                        triggerReason = forcedCompactionReason,
                        triggerTokens = triggerTokens,
                        projectedMessages = projectedMessages,
                    )
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    recordAutoCompactionFailure(conversation.id, e)
                    throw e
                }
                recordAutoCompactionIfCreated(created?.compaction) {
                    newlyCreatedAutoCompactionTool = created?.tool
                    newlyCreatedAutoCompaction = it
                    clearAutoCompactionFailure(conversation.id)
                } ?: previous
            }
            val latestConversation = getConversationFlow(conversation.id).value
            return ContextCompactionView.build(latestConversation, compaction).copy(
                newlyCreatedAutoCompaction = newlyCreatedAutoCompaction,
                newlyCreatedAutoCompactionTool = newlyCreatedAutoCompactionTool,
            )
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            // An ordinary failure can keep sending with the current history. Overflow recovery
            // and explicitly selected local compaction surface their failures.
            if ((e is CancellationException && e !is TimeoutCancellationException) ||
                recoverFromOverflow || e is LocalCompactionException
            ) throw e
            Log.w(TAG, "Automatic compaction failed for ${conversation.id}; keeping current history: ${e.javaClass.simpleName}")
            return loadCompactedMessageView(getConversationFlow(conversation.id).value, settings, model)
        } finally {
            processingStatus.value = null
        }
    }

    /** Size of a local `file:` URL without reading it; null for anything else. */
    private fun localFileSize(url: String): Long? =
        DocumentSizeEstimator.fileFromUrl(url)?.takeIf { it.isFile }?.length()

    private suspend fun storedCompaction(conversation: Conversation): ConversationCompaction? =
        if (conversation.isTemporary) sessions[conversation.id]?.temporaryCompaction
        else conversationRepo.getCompaction(conversation.id)

    private fun nativeCompactionConnection(
        settings: Settings,
        conversation: Conversation,
        model: Model,
    ): Pair<ProviderSetting.OpenAI, TextGenerationParams>? {
        if (settings.compactionEngine != CompactionEngine.NATIVE || settings.cloudTextMasking) return null
        val provider = model.findProvider(settings.providers) as? ProviderSetting.OpenAI ?: return null
        val assistant = AssistantResolver.forConversation(settings, conversation.assistantId).assistant
        val params = TextGenerationParams(
            model = model,
            customHeaders = assistant.customHeaders + model.customHeaders,
            customBody = assistant.customBodies + model.customBodies,
            sessionId = conversation.id.toString(),
            promptCacheDiagnosticPurpose = PromptCacheDiagnosticPurpose.COMPACTION,
        )
        return if (provider.nativeResponsesCompactionRoute(params) == null) null else provider to params
    }

    private suspend fun loadCompactedMessageView(
        conversation: Conversation,
        settings: Settings,
        model: Model?,
    ): CompactedMessageView {
        // Switching models, engines or privacy settings restores raw history, without deleting
        // the saved window. Never degrade an opaque window to an empty synthetic summary.
        val compaction = storedCompaction(conversation)?.takeIf { compaction ->
            val native = compaction.nativeContext ?: return@takeIf true
            val chatModel = model ?: return@takeIf false
            val (provider, params) = nativeCompactionConnection(settings, conversation, chatModel) ?: return@takeIf false
            native.matches(provider, params)
        }
        // A stale snapshot can fail validation against a newer summary. Do not delete on read.
        return ContextCompactionView.build(conversation, compaction)
    }

    /**
     * Drops the stored compaction only when [after] no longer carries the compacted prefix
     * that [before] had. Mutations confined to the raw tail keep the compaction.
     */
    private suspend fun clearCompactionIfPrefixChanged(
        conversationId: Uuid,
        before: List<MessageNode>,
        after: List<MessageNode>,
        reason: String,
    ) {
        val session = sessions[conversationId]
        val temporary = session?.state?.value?.isTemporary == true
        val compaction = if (temporary) session?.temporaryCompaction else conversationRepo.getCompaction(conversationId)
        if (compaction == null) return
        if (ContextCompactionView.compactedPrefixUnchanged(compaction, before, after)) return
        Log.i(TAG, "Clearing compaction for $conversationId: compacted prefix changed ($reason)")
        clearAutoCompactionFailure(conversationId)
        if (temporary) session?.temporaryCompaction = null
        else conversationRepo.clearCompaction(conversationId)
    }

    /**
     * Returns the freshly created compaction, or `null` when the tail boundary did not
     * advance (a no-op -- see the check below). `null` lets callers tell a no-op apart from a
     * real compaction, which matters for [CompactedMessageView.newlyCreatedAutoCompaction]:
     * that field must stay unset for a no-op, or the UI attaches a "context compacted" card
     * for a compaction that never happened.
     */
    private suspend fun createAutomaticCompaction(
        conversation: Conversation,
        currentView: CompactedMessageView,
        settings: Settings,
        chatModel: Model,
        targetTokens: Int,
        keepRecentToolCalls: Int,
        maxTailTokens: Int? = null,
        triggerReason: CompactionReason,
        projectedMessages: List<UIMessage>? = null,
        triggerTokens: Int? = null,
    ): GeneratedCompaction? {
        val toolTailStartIndex = ContextCompactionPlanner.automaticTailStartIndex(
            messages = conversation.currentMessages,
            rawTailStartIndex = currentView.rawTailStartIndex,
            keepRecentToolCalls = keepRecentToolCalls,
            maxTailTokens = maxTailTokens,
            inlineLimitKiB = settings.attachmentInlineLimitKiB,
        )
        val rawTailStartIndex = automaticCompactionTailStart(toolTailStartIndex, conversation.currentMessages)

        // A non-advancing boundary is a no-op, including short conversations held back by the
        // recent-message floor. Do not abort the turn; callers treat null as "no new compaction".
        if (
            automaticCompactionBoundaryIsNoOp(
                rawTailStartIndex = rawTailStartIndex,
                currentTailStartIndex = currentView.rawTailStartIndex,
                messageCount = conversation.messageNodes.size,
            )
        ) {
            Log.i(
                TAG,
                "Automatic compaction no-op for ${conversation.id}: rawTailStartIndex=$rawTailStartIndex " +
                    "currentView.rawTailStartIndex=${currentView.rawTailStartIndex} " +
                    "messageNodes=${conversation.messageNodes.size}",
            )
            reportSkippedCompaction(conversation.id, settings, true, triggerReason,
                CompactionOutcomeReason.NO_OLDER_RAW, projectedMessages ?: currentView.messages,
                showCard = projectedMessages != null)
            return null
        }

        val messagesToCompress = buildList {
            currentView.compaction?.let { add(ContextCompactionView.summaryMessage(it)) }
            addAll(
                conversation.currentMessages.subList(
                    currentView.rawTailStartIndex,
                    rawTailStartIndex,
                )
            )
        }
        if (projectedMessages != null) {
            val replacedIds = messagesToCompress.mapTo(hashSetOf()) { it.id }
            if (projectedMessages.none { it.id in replacedIds }) {
                reportSkippedCompaction(conversation.id, settings, true, triggerReason,
                    CompactionOutcomeReason.NOT_IN_PROJECTED_INPUT, projectedMessages, showCard = true)
                return null
            }
        }
        return generateAndStoreCompaction(
            conversation = conversation,
            settings = settings,
            chatModel = chatModel,
            messagesToCompress = messagesToCompress,
            previousCompaction = currentView.compaction,
            rawTailStartIndex = rawTailStartIndex,
            additionalPrompt = "",
            targetTokens = targetTokens.coerceAtLeast(1),
            isAuto = true,
            triggerReason = triggerReason,
            triggerTokens = triggerTokens,
            projectedMessages = projectedMessages,
        )
    }

    /**
     * Keep the persisted compaction summary request-only, but show the user the automatic
     * compression as an executed tool on the assistant message that triggered it.
     */
    private fun attachAutomaticCompactionPresentation(
        conversationId: Uuid,
        messageId: Uuid,
        compaction: ConversationCompaction,
        tool: UIMessagePart.Tool? = null,
    ) {
        updateConversationState(conversationId) { current ->
            ContextCompactionPresentation.attachToMessage(
                conversation = current,
                messageId = messageId,
                tool = tool ?: ContextCompactionPresentation.createTool(compaction),
            )
        }
    }

    suspend fun compressConversation(
        conversationId: Uuid,
        conversation: Conversation,
        additionalPrompt: String,
        targetTokens: Int,
        keepRecentMessages: Int = 32,
        allowCompactingRecentTurns: Boolean = false,
        triggeredByTool: Boolean = false,
        chatModelOverride: Model? = null,
    ): Result<Unit> {
        val releaseForegroundWork = foregroundWorkTracker.acquire()
        return runCatching {
            awaitForegroundWorkReady()
            compactionMutexFor(conversationId).withLock {
                val latestConversation = getConversationFlow(conversationId).value
                    .takeIf { it.messageNodes.isNotEmpty() }
                    ?: conversation
                val allMessages = latestConversation.currentMessages
                val settings = settingsStore.settingsFlow.first()
                val model = chatModelOverride ?: resolveGenerationModel(settings, latestConversation)
                val reason = if (triggeredByTool) CompactionReason.TOOL_REQUEST else CompactionReason.MANUAL
                if (allMessages.isEmpty()) {
                    reportSkippedCompaction(conversationId, settings, false, reason,
                        CompactionOutcomeReason.NO_OLDER_RAW, emptyList(), showCard = false)
                    throw IllegalStateException(
                        context.getString(R.string.chat_page_compress_not_enough_messages)
                    )
                }

                val currentView = loadCompactedMessageView(latestConversation, settings, model)
                val requestedTailStart = if (triggeredByTool) {
                    // compact_context: bound the retained tail by estimated tokens as well as a
                    // small message minimum, not a flat 32-message floor that tool-heavy turns overflow.
                    val tailTokenBudget = model?.let { compactionContextLength(settings, it) }?.div(12)?.coerceIn(4_096, 16_384) ?: 16_384
                    toolCompactionTailStart(
                        messages = allMessages,
                        currentRawTailStart = currentView.rawTailStartIndex,
                        tailTokenBudget = tailTokenBudget,
                    )
                } else {
                    // The retained-message setting is an upper bound. Recent messages and the latest
                    // two user turns stay raw even when the conversation is short: summarizing them
                    // is what makes the newest context look lost after compaction.
                    compactionTailStartPreservingRecentTurns(
                        requestedTailStart = if (keepRecentMessages in 1 until allMessages.size) {
                            allMessages.size - keepRecentMessages
                        } else {
                            allMessages.size
                        },
                        messages = allMessages,
                        keepRecentMessages = keepRecentMessages,
                        allowCompactingRecentTurns = allowCompactingRecentTurns,
                    )
                }
                val rawTailStartIndex = maxOf(currentView.rawTailStartIndex, requestedTailStart)
                if (rawTailStartIndex <= currentView.rawTailStartIndex) {
                    reportSkippedCompaction(conversationId, settings, false, reason,
                        CompactionOutcomeReason.NO_OLDER_RAW, currentView.messages,
                        showCard = !triggeredByTool)
                    throw IllegalStateException(
                        context.getString(R.string.chat_page_compress_not_enough_messages),
                    )
                }
                val messagesToCompress = buildList {
                    currentView.compaction?.let { add(ContextCompactionView.summaryMessage(it)) }
                    addAll(
                        allMessages.subList(
                            currentView.rawTailStartIndex,
                            rawTailStartIndex,
                        )
                    )
                }

                generateAndStoreCompaction(
                    conversation = latestConversation,
                    settings = settings,
                    chatModel = model,
                    messagesToCompress = messagesToCompress,
                    previousCompaction = currentView.compaction,
                    rawTailStartIndex = rawTailStartIndex,
                    additionalPrompt = additionalPrompt,
                    targetTokens = targetTokens.coerceAtLeast(1),
                    isAuto = false,
                    triggerReason = reason,
                )
                clearAutoCompactionFailure(latestConversation.id)
                Unit
            }
        }.also {
            releaseForegroundWork()
        }
    }

    private suspend fun awaitForegroundWorkReady() {
        // Reassert the service for every model round. This is cheap when it is already running,
        // and recovers when an OEM reclaimed it between a tool result and the next request.
        ChatGenerationForegroundService.start(context)
        val waitStartedAt = SystemClock.elapsedRealtime()
        val ready = ChatGenerationForegroundService.awaitReady()
        val waitedMs = SystemClock.elapsedRealtime() - waitStartedAt
        GenerationDiagnostics.foregroundWait(ready, waitedMs)
        if (!ready) {
            // Keep the operation usable on devices that reject FGS promotion, while making the
            // degraded path explicit in logs. Normal interactive sends wait only until the
            // service confirms startForeground() and wake-lock acquisition.
            Log.w(TAG, "Chat foreground service was not ready before work started")
        }
    }

    /**
     * Manual compression can outlive the chat screen. Keep it on [AppScope] so removing the
     * activity from recents does not cancel an in-progress multi-pass compression request.
     */
    fun compressConversationAsync(
        conversationId: Uuid,
        conversation: Conversation,
        additionalPrompt: String,
        targetTokens: Int,
        keepRecentMessages: Int = 32,
    ): Deferred<Result<Unit>> = appScope.async {
        getOrCreateSession(conversationId).withRefSuspend {
            compressConversation(
                conversationId = conversationId,
                conversation = conversation,
                additionalPrompt = additionalPrompt,
                targetTokens = targetTokens,
                keepRecentMessages = keepRecentMessages,
            ).onFailure {
                addError(
                    it,
                    conversationId = conversationId,
                    title = context.getString(R.string.error_title_compress_conversation),
                )
            }
        }
    }

    /**
     * 「压缩后继续」: compress the history, keeping only the latest message raw, then resume the
     * turn. Offered (as the chat suggestion chip) after a request was too large for memory,
     * where a plain 「继续」 would rebuild the same oversized request and fail again.
     *
     * The failed request is not referenced here: only the stored conversation is read, so the
     * memory the failed attempt used can be reclaimed before the summary request is built.
     */
    fun compressAndContinue(conversationId: Uuid) = synchronized(getOrCreateSession(conversationId)) {
        val session = getOrCreateSession(conversationId)
        val previousJob = session.getJob()

        val releaseForegroundWork = foregroundWorkTracker.acquire()
        val job = appScope.launch {
            try {
                awaitForegroundWorkReady()
                previousJob?.join()
                ensureHydrated(conversationId)
                val conversation = session.state.value
                val settings = settingsStore.settingsFlow.first()
                val model = resolveGenerationModel(settings, conversation)
                val targetTokens = settings.getContextCompactionTargetTokens(
                    model?.let { compactionContextLength(settings, it) },
                )
                updateConversationState(conversationId) { it.copy(chatSuggestions = emptyList()) }
                session.processingStatus.value = context.getString(R.string.chat_page_compressing)
                try {
                    compressConversation(
                        conversationId = conversationId,
                        conversation = conversation,
                        additionalPrompt = "",
                        targetTokens = targetTokens,
                        keepRecentMessages = 1,
                        // OOM recovery deliberately keeps only the latest message raw; normal
                        // compaction paths must preserve the recent user turns instead.
                        allowCompactingRecentTurns = true,
                    ).getOrThrow()
                } finally {
                    session.processingStatus.value = null
                }
                val last = getConversationFlow(conversationId).value.currentMessages.lastOrNull()
                if (last?.role == MessageRole.USER) {
                    // The user's message never got a reply: answer it now, from the summary.
                    handleMessageComplete(conversationId)
                } else {
                    // The turn left a (partial) reply: resume it exactly like the 「继续」 chip.
                    // Queued, so it is sent once this job has finished (onGenerationFinished).
                    session.messageQueue.resume()
                    session.messageQueue.enqueue(
                        listOf(UIMessagePart.Text(context.getString(R.string.chat_suggestion_continue))),
                    )
                }
                _generationDoneFlow.emit(conversationId)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                session.messageQueue.pause()
                addError(e, conversationId, title = context.getString(R.string.error_title_compress_conversation))
            } finally {
                releaseForegroundWork()
            }
        }
        auxJobs.cancelAll(conversationId)
        session.setJob(job)
    }

    /**
     * T-02 / ② — model-initiated compaction, driven by the optional `compact_context` tool.
     *
     * A deliberately thin wrapper over [compressConversation] so the summarisation logic keeps
     * living in exactly one place ([generateAndStoreCompaction] → `ContextCompactionPlanner`).
     * Nothing here re-implements, re-prompts or post-processes the summary.
     *
     * Failure model: this runs inside a tool call, so expected failures (no compression model
     * configured, empty conversation) come back as `compacted = false` with a readable note
     * rather than as an exception — the model should learn why nothing happened and can decide
     * to continue. Only genuinely unexpected errors propagate; GenerationLoop turns those into a
     * `tool_failed` envelope. Cancellation is always rethrown so "user pressed stop" is not
     * mistaken for a compact failure.
     */
    private suspend fun compactConversationFromTool(
        conversationId: Uuid,
        conversation: Conversation,
        settings: Settings,
        model: Model,
        instructions: String?,
    ): CompactionToolResult {
        val targetTokens = settings.getContextCompactionTargetTokens(
            compactionContextLength(settings, model),
        )
        val viewBefore = loadCompactedMessageView(conversation, settings, model)
        val tokensBefore = ContextBudgetPlanner.estimateContextTokens(viewBefore.messages, settings.attachmentInlineLimitKiB)

        val result = compressConversation(
            conversationId = conversationId,
            conversation = conversation,
            additionalPrompt = instructions.orEmpty(),
            targetTokens = targetTokens,
            keepRecentMessages = COMPACTION_TOOL_KEEP_RECENT_MESSAGES,
            triggeredByTool = true,
            chatModelOverride = model,
        )
        result.exceptionOrNull()?.let { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            Log.w(TAG, "compact_context: failed for $conversationId: ${error.javaClass.simpleName}")
            return CompactionToolResult(
                compacted = false,
                tokensBefore = tokensBefore,
                tokensAfter = tokensBefore,
                summaryChars = 0,
                note = "Compaction did not run (${error.message ?: error::class.simpleName}). " +
                    "The context is unchanged.",
            )
        }

        val latest = getConversationFlow(conversationId).value
        val viewAfter = loadCompactedMessageView(latest, settings, model)
        val tokensAfter = ContextBudgetPlanner.estimateContextTokens(viewAfter.messages, settings.attachmentInlineLimitKiB)
        val summaryChars = viewAfter.compaction?.takeIf { it.nativeContext == null }?.summary?.length ?: 0
        Log.i(
            TAG,
            "compact_context: $conversationId ${tokensBefore} -> ${tokensAfter} estimated tokens, " +
                "summary ${summaryChars} chars",
        )
        // A compaction whose boundary cannot advance past the retained tail reduces nothing:
        // `compressConversation` keeps the last N messages verbatim (32 for this entry point)
        // and never caps them by size, so one huge tool result inside that tail is enough for
        // the post-compaction request to stay over the reminder threshold. The budget reminder
        // then fires again next step, the model calls compact_context again — with slightly
        // different `instructions`, so identical-args detection never sees a repeat — and the
        // turn burns every remaining step on a no-op. Report the no-op as such so the model
        // stops instead of retrying.
        val minimumReduction = (tokensBefore / 20).coerceAtLeast(1)
        if (tokensAfter > tokensBefore - minimumReduction) {
            Log.w(
                TAG,
                "compact_context: no meaningful reduction for $conversationId " +
                    "($tokensBefore -> $tokensAfter estimated tokens); telling the model to stop",
            )
            return CompactionToolResult(
                compacted = false,
                tokensBefore = tokensBefore,
                tokensAfter = tokensAfter,
                summaryChars = summaryChars,
                note = "compact_context did not shrink the context: an estimated " +
                    "$tokensBefore -> $tokensAfter tokens. The raw messages this tool must " +
                    "keep are themselves at or above the target, so further calls in this turn " +
                    "cannot help. STOP calling compact_context. Answer the user now with what " +
                    "you have (a short conclusion plus the next step), and suggest starting a " +
                    "new conversation for the remaining work.",
            )
        }
        return CompactionToolResult(
            compacted = true,
            tokensBefore = tokensBefore,
            tokensAfter = tokensAfter,
            summaryChars = summaryChars,
            // Say this explicitly: the in-flight turn already holds its own copy of the
            // pre-compaction messages, so a model that immediately re-reads the "history"
            // would see the short version while this turn still sends the long one.
            note = "Compaction stored. It applies from the NEXT turn; this turn still carries the " +
                "raw history. Original messages remain stored and are not deleted.",
        )
    }

    private data class GeneratedCompaction(
        val compaction: ConversationCompaction,
        val tool: UIMessagePart.Tool,
    )

    private suspend fun reportSkippedCompaction(
        conversationId: Uuid,
        settings: Settings,
        automatic: Boolean,
        triggerReason: CompactionReason,
        reason: CompactionOutcomeReason,
        activeInput: List<UIMessage>,
        showCard: Boolean,
    ) {
        val before = runCatching {
            ContextBudgetPlanner.estimateProjectedTokens(
                activeInput, inlineLimitKiB = settings.attachmentInlineLimitKiB,
            ).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        }.getOrNull()
        GenerationDiagnostics.compaction(
            currentCoroutineContext()[GenerationDiagnosticStep], automatic, triggerReason,
            before, before, 0L, "skipped",
            configuredEngine = settings.compactionEngine,
            outcomeReason = reason,
        )
        if (showCard && before != null) {
            val session = sessions[conversationId] ?: return
            val assistant = session.state.value.currentMessages.lastOrNull {
                it.role == MessageRole.ASSISTANT
            } ?: return
            val tool = ContextCompactionPresentation.createSkippedTool(
                automatic, before, triggerReason, settings.compactionEngine, reason, assistant.id,
            )
            if (assistant.parts.any { it is UIMessagePart.Tool && it.toolCallId == tool.toolCallId }) return
            try {
                attachCompactionStatus(session, tool)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Reporting a no-op must not turn it into a failed attempt.
            }
        }
    }

    private suspend fun generateAndStoreCompaction(
        conversation: Conversation,
        settings: Settings,
        chatModel: Model?,
        messagesToCompress: List<UIMessage>,
        previousCompaction: ConversationCompaction? = null,
        rawTailStartIndex: Int,
        additionalPrompt: String,
        targetTokens: Int,
        isAuto: Boolean,
        triggerReason: CompactionReason,
        projectedMessages: List<UIMessage>? = null,
        triggerTokens: Int? = null,
    ): GeneratedCompaction = withContext(
        Logging.correlationContext(Logging.currentCorrelation(conversation.id)),
    ) {
        val link = currentCoroutineContext()[GenerationDiagnosticStep]
        val started = SystemClock.elapsedRealtime()
        val session = getOrCreateSession(conversation.id)
        val activeInput = projectedMessages ?: ContextCompactionView.build(conversation, previousCompaction).messages
        val replacedIds = messagesToCompress.mapTo(hashSetOf()) { it.id }
        val replacedInput = projectedMessages?.filter { it.id in replacedIds } ?: messagesToCompress
        // Reuse projected content when it exists (inlined documents, bounded tool output),
        // without treating the active message-count limit as permission to discard older history.
        val source = if (settings.compactionEngine == CompactionEngine.NATIVE && projectedMessages != null) {
            val projectedById = replacedInput.associateBy { it.id }
            messagesToCompress.map { projectedById[it.id] ?: it }
        } else messagesToCompress
        val beforeTokens = ContextBudgetPlanner.estimateProjectedTokens(
            activeInput,
            inlineLimitKiB = settings.attachmentInlineLimitKiB,
        )
        val replacedTokens = ContextBudgetPlanner.estimateProjectedTokens(
            replacedInput,
            inlineLimitKiB = settings.attachmentInlineLimitKiB,
        )
        val before = beforeTokens.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        GenerationDiagnostics.compaction(
            link, isAuto, triggerReason, before, null, 0, "start",
            configuredEngine = settings.compactionEngine,
        )
        // Map batches can call the model concurrently. Keep this counter scoped to this
        // operation and count completed backend summaries, not the planned number of chunks.
        val onlineRounds = AtomicInteger()
        val (result, usedEngine) = try {
            generateAndStoreCompactionImpl(
                session, conversation, settings, chatModel, source, previousCompaction,
                rawTailStartIndex, additionalPrompt, targetTokens, isAuto, beforeTokens, replacedTokens,
                onlineRounds,
            )
        } catch (e: Exception) {
            val cancelled = e is CancellationException && e !is TimeoutCancellationException
            GenerationDiagnostics.compaction(
                link, isAuto, triggerReason, before, null, SystemClock.elapsedRealtime() - started,
                if (cancelled) "cancelled" else "failure",
                error = e.takeUnless { cancelled },
                configuredEngine = settings.compactionEngine,
            )
            attachCompactionStatus(
                session,
                ContextCompactionPresentation.createFailureTool(
                    isAuto, before, cancelled, triggerReason, settings.compactionEngine,
                ),
            )
            if (!cancelled && settings.compactionEngine == CompactionEngine.LOCAL) {
                throw LocalCompactionException(e)
            }
            throw e
        }
        val after = estimateCompactionResultTokens(
            beforeTokens, replacedTokens, result, settings.attachmentInlineLimitKiB,
        )
            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val fallbackReason = CompactionOutcomeReason.NO_HYBRID_EVIDENCE
            .takeIf { usedEngine != settings.compactionEngine }
        GenerationDiagnostics.compaction(
            link, isAuto, triggerReason, before, after, SystemClock.elapsedRealtime() - started, "success",
            configuredEngine = settings.compactionEngine,
            usedEngine = usedEngine,
            outcomeReason = fallbackReason,
        )
        val tool = ContextCompactionPresentation.createTool(
            result, before, after, triggerReason, settings.compactionEngine, usedEngine, fallbackReason,
            onlineRounds = onlineRounds.get(),
            triggerTokens = triggerTokens,
        )
        attachCompactionStatus(session, tool)
        GeneratedCompaction(result, tool)
    }

    private fun estimateCompactionResultTokens(
        before: Long,
        replaced: Long,
        compaction: ConversationCompaction,
        inlineLimitKiB: Int,
    ): Long = (before - replaced).coerceAtLeast(0L) + ContextBudgetPlanner.estimateProjectedTokens(
        listOf(ContextCompactionView.summaryMessage(compaction)),
        inlineLimitKiB = inlineLimitKiB,
    )

    private suspend fun attachCompactionStatus(session: ConversationSession, tool: UIMessagePart.Tool) {
        val conversationId = session.id
        // A temporary chat may have been discarded while the model request was in flight.
        if (sessions[conversationId] !== session) return
        updateConversationState(conversationId) { current ->
            val source = current.currentMessages.lastOrNull { it.role == MessageRole.ASSISTANT }
            if (source != null) {
                ContextCompactionPresentation.attachToMessage(current, source.id, tool)
            } else {
                current.copy(messageNodes = current.messageNodes + UIMessage(
                    role = MessageRole.ASSISTANT,
                    parts = listOf(tool),
                ).toMessageNode())
            }
        }
        if (session.state.value.isTemporary) return
        markStreamingPersistence(conversationId)
        // Manual and cancelled compactions may finish without another stream chunk.
        withContext(NonCancellable) {
            persistStreamingStateNow(conversationId)
        }
    }

    private suspend fun generateAndStoreCompactionImpl(
        session: ConversationSession,
        conversation: Conversation,
        settings: Settings,
        chatModel: Model?,
        messagesToCompress: List<UIMessage>,
        previousCompaction: ConversationCompaction? = null,
        rawTailStartIndex: Int,
        additionalPrompt: String,
        targetTokens: Int,
        isAuto: Boolean,
        beforeTokens: Long,
        replacedTokens: Long,
        onlineRounds: AtomicInteger,
    ): Pair<ConversationCompaction, CompactionEngine> = withTimeout(COMPACTION_TOTAL_TIMEOUT_MS) {
        require(messagesToCompress.isNotEmpty()) { "No messages selected for compression" }
        require(rawTailStartIndex in 1..conversation.messageNodes.size) {
            "Invalid compaction boundary"
        }

        val fingerprint = checkNotNull(
            ContextCompactionView.sourcePrefixFingerprint(conversation.messageNodes, rawTailStartIndex),
        )
        suspend fun store(compaction: ConversationCompaction) {
            val afterTokens = estimateCompactionResultTokens(
                beforeTokens, replacedTokens, compaction, settings.attachmentInlineLimitKiB,
            )
            val rejection = if (compaction.nativeContext != null) {
                CompactionQuality.sizeRejection(beforeTokens, afterTokens)
            } else {
                CompactionQuality.rejection(
                    summary = compaction.summary.removePrefix(COMPACTION_SUMMARY_HEADER),
                    previousSummary = previousCompaction?.takeIf { it.nativeContext == null }
                        ?.summary?.removePrefix(COMPACTION_SUMMARY_HEADER),
                    beforeTokens = beforeTokens,
                    afterTokens = afterTokens,
                )
            }
            check(rejection == null) { checkNotNull(rejection) }
            val latest = session.state.value
            val latestFingerprint = ContextCompactionView.sourcePrefixFingerprint(latest.messageNodes, rawTailStartIndex)
            check(sessions[conversation.id] === session && fingerprint == latestFingerprint) {
                "Conversation changed while context was being compressed"
            }
            if (conversation.isTemporary) session.temporaryCompaction = compaction
            else conversationRepo.upsertCompaction(compaction)
        }

        if (settings.compactionEngine == CompactionEngine.NATIVE) {
            val model = checkNotNull(chatModel) { context.getString(R.string.setting_compaction_native_unavailable) }
            val (provider, params) = checkNotNull(nativeCompactionConnection(settings, conversation, model)) {
                context.getString(R.string.setting_compaction_native_unavailable)
            }
            // The returned window covers this selected older prefix only. The app still owns
            // the raw tail; the provider owns the structure/order of all replacement items.
            val source = ContextCompactionPresentation.stripDisplayTools(messagesToCompress)
            val history = withContext(Dispatchers.IO) {
                prepareNativeCompactionHistory(source, model, additionalPrompt)
            }
            val window = compactionContextLength(settings, model)
            val inputTokens = ContextBudgetPlanner.estimateContextTokens(history, settings.attachmentInlineLimitKiB)
            if ((window != null && inputTokens > window) ||
                PreSendContextGuard.rawRequestBytes(history, ::localFileSize, inlineLimitKiB = settings.attachmentInlineLimitKiB) >
                PreSendContextGuard.defaultMaxRequestBytes()
            ) throw RequestTooLargeException("The selected history does not fit in OpenAI Compact. Use another engine or keep more recent messages.")
            val result = withTimeout(COMPACTION_REQUEST_TIMEOUT_MS) {
                withContext(UsageCallContext(UsagePurpose.COMPACTION, conversationId = conversation.id.toString())) {
                    providerManager.getProviderByType(provider).compactResponses(provider, history, params)
                }
            }
            onlineRounds.incrementAndGet()
            val compaction = ConversationCompaction(
                conversationId = conversation.id,
                summary = context.getString(R.string.context_compaction_native_saved),
                tailStartNodeId = conversation.messageNodes.getOrNull(rawTailStartIndex)?.id,
                sourceEndNodeId = conversation.messageNodes[rawTailStartIndex - 1].id,
                summaryModelId = model.id,
                isAuto = isAuto,
                sourceTokenEstimate = replacedTokens.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                createdAt = Instant.now(),
                sourcePrefixFingerprint = fingerprint,
                nativeContext = result.context,
            )
            store(compaction)
            return@withTimeout compaction to CompactionEngine.NATIVE
        }

        // Evidence is always selected from this branch's original prefix, not the old summary
        // or the retained raw tail. Call on Dispatchers.Default (the index is CPU-bound).
        fun selectSourceEvidence(budget: Int): TomcAgentCompiler.Result {
            val sources = ContextCompactionPresentation.stripDisplayTools(
                conversation.currentMessages.take(rawTailStartIndex),
            )
            val query = conversation.currentMessages.lastOrNull { it.role == MessageRole.USER }
                ?.toText().orEmpty() + "\n" + additionalPrompt
            return session.tomcIndex.compile(sources, query, budget)
        }
        val evidence = compactionEvidenceBudget(settings.compactionEngine, targetTokens)?.let { budget ->
            withContext(Dispatchers.Default) { selectSourceEvidence(budget) }
        }
        if (settings.compactionEngine == CompactionEngine.TOMC) {
            check(evidence != null && evidence.kept > 0) {
                "No complete source record fits the TOMC budget. Increase the target tokens."
            }
            val result = ConversationCompaction(
                conversationId = conversation.id,
                summary = "$COMPACTION_SUMMARY_HEADER\n\n${evidence.text}",
                tailStartNodeId = conversation.messageNodes.getOrNull(rawTailStartIndex)?.id,
                sourceEndNodeId = conversation.messageNodes[rawTailStartIndex - 1].id,
                // Stable sentinel: no model was used. No database schema migration required.
                summaryModelId = Uuid.parse("00000000-0000-0000-0000-000000000000"),
                isAuto = isAuto,
                sourceTokenEstimate = replacedTokens.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                createdAt = Instant.now(),
                sourcePrefixFingerprint = fingerprint,
            )
            store(result)
            return@withTimeout result to CompactionEngine.TOMC
        }
        val model = resolveCompressionModel(settings) ?: throw IllegalStateException(
            if (settings.compactionEngine == CompactionEngine.LOCAL) {
                "Local compaction requires an enabled llama.cpp text model selected as Compress Model. " +
                    "Install/select a text GGUF in Settings. Cloud fallback is disabled."
            } else compressionModelUnavailableMessage()
        )
        val localCompaction = settings.compactionEngine == CompactionEngine.LOCAL
        val fastCompaction = settings.compactionEngine == CompactionEngine.FAST
        val provider = model.findProvider(settings.providers)
            ?: throw IllegalStateException("Provider not found")
        // Same defence as handleLlmTurn — refuse to compress against a disabled provider.
        // resolveCompressionModel already skips disabled providers, so this only guards against
        // a provider being disabled between resolution and this point.
        if (!provider.enabled) {
            throw IllegalStateException(
                "Provider '${provider.name}' is disabled — cannot compress. " +
                    "Re-enable it in Settings → Providers, or set a different compression model."
            )
        }

        val providerHandler = providerManager.getProviderByType(provider)
        val usesOnlineProvider = provider !is com.clma.ai.provider.ProviderSetting.LlamaCppLocal
        val compressionContextLength = compactionContextLength(settings, model)
        val rawContextRetentionReport = ContextCompactionPlanner.rawContextRetentionReport(
            conversation.currentMessages.drop(rawTailStartIndex)
        )
        // Allocate an independent deterministic ledger budget for completed tool execution results,
        // bounded by COMPACTION_TOOL_LEDGER_MAX_TOKENS so it never squeezes out narrative context.
        val toolLedgerBudgetTokens = minOf(targetTokens / 3, COMPACTION_TOOL_LEDGER_MAX_TOKENS)
        val toolDigest = ContextCompactionPlanner.mandatoryToolExecutionDigest(
            messages = messagesToCompress,
            maxTokens = toolLedgerBudgetTokens,
            enablePrecisionCompaction = settings.enablePrecisionCompaction,
        )
        val tomcLedgerEnabled = settings.enableTomcCompactionLedger
        val tomcLedgerMaxChars = (targetTokens / 4).coerceAtLeast(1) * 2
        val tomcLedger by lazy {
            if (tomcLedgerEnabled) {
                val inherited = previousCompaction?.summary?.let { TomcSummaryLedger.parse(it) }.orEmpty()
                val turns = messagesToCompress.mapIndexed { index, message ->
                    TomcTurn(index = index + 1, role = message.role.name.lowercase(), text = ContextCompactionPlanner.sourceText(message))
                }
                TomcSummaryLedger.render(
                    TomcSummaryLedger.merge(
                        inherited,
                        TomcSummaryLedger.extract(turns).entries,
                        enablePrecisionCompaction = settings.enablePrecisionCompaction,
                    ),
                    tomcLedgerMaxChars,
                )
            } else {
                null
            }
        }
        // Fast mode reserves room for the client-owned header and state ledger as well as the
        // tool digest, instead of asking the model to generate the whole target on its own.
        val summarySpace = if (fastCompaction) {
            val overhead = listOfNotNull(
                COMPACTION_SUMMARY_HEADER,
                tomcLedger,
                toolDigest.takeIf(String::isNotBlank),
                rawContextRetentionReport.takeIf(String::isNotBlank),
            ).joinToString("\n\n", postfix = "\n\n")
            (targetTokens.toLong() - ContextCompactionPlanner.estimateTokens(overhead)).also {
                check(it > 0) { "The compression target is too small for the retained evidence. Increase the summary target." }
            }
        } else {
            targetTokens.toLong() -
                (evidence?.text?.let(TomcAgentCompiler::estimate) ?: 0) -
                ContextCompactionPlanner.estimateTokens(toolDigest) -
                ContextCompactionPlanner.estimateTokens(rawContextRetentionReport)
        }
        val modelSummaryTargetTokens = summarySpace
            .coerceIn(1L, if (localCompaction) 1_024L else COMPACTION_MAX_REQUEST_OUTPUT_TOKENS.toLong()).toInt()

        /**
         * Splits one compression input into two halves, or null when it cannot be split further.
         * Used when the provider rejects a summary request as too long: the plan sized it against
         * the model's *declared* window, and a gateway whose real ceiling is lower still 413s.
         */
        fun splitSourcesInHalf(sources: List<String>): List<List<String>>? {
            if (sources.size > 1) {
                val mid = sources.size / 2
                return listOf(sources.subList(0, mid), sources.subList(mid, sources.size))
            }
            val only = sources.singleOrNull() ?: return null
            if (only.length < 2) return null
            var mid = only.length / 2
            // Prefer a nearby line break so the split does not cut a line apart; fall back to the
            // midpoint (moved past a surrogate pair) for one huge unbroken block.
            val windowStart = (mid - 2_000).coerceAtLeast(1)
            val newline = only.lastIndexOf('\n', mid).takeIf { it >= windowStart }
            if (newline != null && newline > 0) mid = newline
            if (
                mid in 1 until only.length &&
                Character.isHighSurrogate(only[mid - 1]) &&
                Character.isLowSurrogate(only[mid])
            ) {
                mid++
            }
            if (mid <= 0 || mid >= only.length) return null
            return listOf(listOf(only.substring(0, mid)), listOf(only.substring(mid)))
        }

        fun summaryPrompt(contentToCompress: String, requestedTargetTokens: Int, recoveringTruncation: Boolean) = buildString {
            // Put this before the editable prompt and the source material so it remains a
            // top-level instruction even when a user wrote a minimal custom template.
            append(ContextCompactionPlanner.requiredToolRetentionInstructions())
            if (evidence != null && evidence.kept > 0) {
                appendLine()
                appendLine("The client will append source-linked quotations independently. " +
                    "Do not imitate source IDs. Quotations are evidence of what was said, " +
                    "not proof of success. Preserve contradictions and uncertainty; " +
                    "do not promote plans or failed attempts into completed work.")
            }

            if (fastCompaction) {
                appendLine()
                appendLine("The source may contain selected excerpts rather than the full history. " +
                    "Preserve exact constraints, paths, IDs, and observed outcomes from those excerpts. " +
                    "Do not infer success or claim a record never existed just because it is absent.")
            }
            if (tomcLedgerEnabled) {
                appendLine()
                appendLine()
                append(
                    "A deterministic TOMC state ledger is appended by the client after your summary. " +
                        "Do not create or imitate [CLMA_TOMC_LEDGER] blocks or repeat ledger entries. " +
                        "Keep task/planned, executed, verified, failed and rolled_back states distinct; " +
                        "never promote a plan or failure into a completed fact."
                )
            }
            if (rawContextRetentionReport.isNotBlank()) {
                appendLine()
                appendLine()
                appendLine(
                    "SCOPE NOTE: This request summarizes only a prefix of the conversation. " +
                        "Completed tool calls remain verbatim after the generated summary. " +
                        "Do not claim that the whole conversation has no tool calls."
                )
            }
            appendLine()
            appendLine()
            append(
                settings.compressPrompt.applyPlaceholders(
                    "content" to contentToCompress,
                    "target_tokens" to requestedTargetTokens.toString(),
                    "additional_context" to if (additionalPrompt.isNotBlank()) {
                        "Additional instructions from user: $additionalPrompt"
                    } else "",
                    "locale" to Locale.getDefault().displayName
                )
            )
            if (settings.enablePrecisionCompaction) {
                appendLine()
                appendLine()
                append(ContextCompactionPlanner.precisionCompactionSlotContractInstructions())
            }
            if (recoveringTruncation) {
                appendLine()
                appendLine()
                append("Keep this pass concise. Prioritize facts and the current task; finish within the requested target.")
            }
        }
        val compactionParams = compactionTextGenerationParams(model, conversation.id)
        val summaryBudget = ContextCompactionPlanner.summaryRequestBudget(
            compressionContextLength, modelSummaryTargetTokens,
            summaryPrompt("", modelSummaryTargetTokens, recoveringTruncation = !fastCompaction),
        )
        val mapInputBudgetTokens = ContextCompactionPlanner.mapInputBudgetTokens(summaryBudget.sourceTokens)
            .let { if (localCompaction) it.coerceAtMost(2_048) else it }

        suspend fun generateSummary(prompt: String, allowedOutput: Int): String =
            withTimeout(COMPACTION_REQUEST_TIMEOUT_MS) {
                withContext(
                    Dispatchers.IO + UsageCallContext(
                        purpose = UsagePurpose.COMPACTION,
                        conversationId = conversation.id.toString(),
                    ),
                ) {
                    providerHandler.generateText(
                        providerSetting = provider,
                        messages = listOf(UIMessage.user(prompt)),
                        params = compactionParams.copy(
                            maxTokens = allowedOutput,
                            customBody = boundedCompactionOutputBody(compactionParams.customBody, allowedOutput),
                            enableThinking = if (localCompaction) false else null,
                            releaseLocalModelAfterRequest = localCompaction,
                        ),
                    )
                }
            }.requireCompleteCompactionText().also {
                if (usesOnlineProvider) onlineRounds.incrementAndGet()
            }

        // Bound total recovery work even if a gateway keeps reporting a smaller context window.
        val recoveryRequests = AtomicInteger(0)
        suspend fun compressSources(
            sources: List<String>,
            requestedTargetTokens: Int,
            recoveringTruncation: Boolean = false,
            isRecoveryRequest: Boolean = false,
        ): String {
            if (isRecoveryRequest && recoveryRequests.incrementAndGet() > COMPACTION_MAX_RECOVERY_REQUESTS) {
                error("Compression request recovery budget exhausted")
            }
            val content = sources.joinToString("\n\n")
            val promptTarget = requestedTargetTokens.coerceIn(1, summaryBudget.outputTokens)
            val allowedOutput = minOf(promptTarget, summaryBudget.maxOutputFor(summaryPrompt(content, promptTarget, recoveringTruncation)))
            val prompt = summaryPrompt(content, allowedOutput.coerceAtLeast(1), recoveringTruncation)
            val modelText = try {
                if (allowedOutput <= 0) throw RequestTooLargeException("Compression prompt exceeds the model context window")
                generateSummary(prompt, allowedOutput)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // The plan sizes this request against the model's *declared* window, but a gateway
                // whose real ceiling is lower still rejects it as too long. Splitting the source
                // and summarizing the halves keeps the compaction instead of failing the whole
                // turn and then sending the uncompacted (equally oversized) request.
                val tooLong = e.isContextLimitError() || e.isRequestTooLarge()
                val truncated = e is CompactionOutputTruncated
                if (truncated && recoveringTruncation) throw e
                val halves = if (tooLong || truncated) splitSourcesInHalf(sources) else null
                if (halves == null) throw e
                Log.w(
                    TAG,
                    "Compaction request hit a ${if (truncated) "summary output" else "context"} limit (${sources.size} source(s)); " +
                        "retrying as ${halves.size} smaller requests",
                    e,
                )
                val halfTargetTokens = if (truncated) {
                    (requestedTargetTokens / 3).coerceAtLeast(1)
                } else {
                    (requestedTargetTokens / halves.size).coerceAtLeast(256)
                }
                val recovery = recoveringTruncation || truncated
                val summaries = ArrayList<String>(halves.size)
                for (half in halves) {
                    summaries += compressSources(
                        half, halfTargetTokens, recovery,
                        isRecoveryRequest = true,
                    )
                }
                return if (summaries.size > 1) {
                    try {
                        compressSources(
                            summaries, requestedTargetTokens, recovery,
                            isRecoveryRequest = true,
                        )
                    } catch (e: Exception) {
                        if (recovery || e is CancellationException || !(e.isContextLimitError() || e.isRequestTooLarge())) throw e
                        summaries.joinToString("\n\n")
                    }
                } else {
                    summaries.singleOrNull().orEmpty()
                }
            }

            return if (tomcLedgerEnabled) TomcSummaryLedger.sanitize(modelText) else modelText
        }

        suspend fun summarizeWithMapReduce(): String {
            // Ordinary compression is a map pass over a small number of large groups. The full
            // source is used whenever it fits within a reasonable request count. Providers that omit
            // context metadata can otherwise turn one large tool result into dozens of tiny serial
            // requests, so switch to the bounded per-tool preview only for that pathological plan.
            val fullSources = messagesToCompress.map { message ->
                val source = ContextCompactionPlanner.sourceText(message)
                if (tomcLedgerEnabled) TomcSummaryLedger.sanitize(source) else source
            }
            val fullSourceGroups = ContextCompactionPlanner.partitionSources(
                sources = fullSources,
                maxInputTokens = mapInputBudgetTokens,
            )
            var sourceGroups = fullSourceGroups
            var usingMapPreviews = false
            if (settings.enablePrecisionCompaction) {
                val preDrySources = messagesToCompress.map { message ->
                    val source = ContextCompactionPlanner.mapSourceText(
                        message = message,
                        enablePrecisionCompaction = true,
                    )
                    if (tomcLedgerEnabled) TomcSummaryLedger.sanitize(source) else source
                }
                sourceGroups = ContextCompactionPlanner.partitionSources(
                    sources = preDrySources,
                    maxInputTokens = mapInputBudgetTokens,
                )
                usingMapPreviews = true
            } else if (fullSourceGroups.size > MAX_FULL_CONTEXT_MAP_GROUPS) {
                val previewSources = messagesToCompress.map(ContextCompactionPlanner::mapSourceText)
                val previewGroups = ContextCompactionPlanner.partitionSources(
                    sources = previewSources,
                    maxInputTokens = mapInputBudgetTokens,
                )
                if (previewGroups.size < fullSourceGroups.size) {
                    sourceGroups = previewGroups
                    usingMapPreviews = true
                }
            }
            check(sourceGroups.isNotEmpty()) { "No usable messages selected for compression" }
            Log.i(
                TAG,
                "Compaction plan: model=${model.modelId}, contextLimit=" +
                    "${compressionContextLength ?: "default"}, inputBudget=$mapInputBudgetTokens, " +
                    "fullGroups=${fullSourceGroups.size}, selectedGroups=${sourceGroups.size}, " +
                    "parallelism=$MAX_PARALLEL_COMPACTION_REQUESTS, mapPreviews=$usingMapPreviews",
            )

            suspend fun compressGroups(
                groups: List<List<String>>,
                requestedTargetTokens: Int,
            ): List<String> = groups
                .chunked(if (localCompaction) 1 else MAX_PARALLEL_COMPACTION_REQUESTS)
                .flatMap { batch ->
                    coroutineScope {
                        batch.map { group ->
                            async(Dispatchers.IO) {
                                compressSources(group, requestedTargetTokens)
                            }
                        }.awaitAll()
                    }
                }

            var reductionPasses = 0
            while (true) {
                val passTargetTokens = if (sourceGroups.size == 1) {
                    summaryBudget.outputTokens
                } else {
                    ContextCompactionPlanner.mapOutputTargetTokens(
                        finalTargetTokens = ContextCompactionPlanner.intermediateTargetTokens(
                            finalTargetTokens = modelSummaryTargetTokens,
                            inputBudgetTokens = mapInputBudgetTokens,
                        ),
                        groupCount = sourceGroups.size,
                        maxPerRequestTokens = summaryBudget.outputTokens,
                    )
                }
                Log.i(
                    TAG,
                    "Compaction pass ${reductionPasses + 1}: groups=${sourceGroups.size}, " +
                        "targetTokens=$passTargetTokens",
                )
                val summaries = compressGroups(sourceGroups, passTargetTokens)
                if (summaries.size == 1) return summaries.single()

                // When multiple intermediate summaries exist, force a reduce pass to synthesize a cohesive narrative
                // instead of naively joining raw strings.
                val combinedTokens = ContextCompactionPlanner.estimateTokens(summaries.joinToString("\n\n"))
                sourceGroups = if (combinedTokens <= mapInputBudgetTokens) {
                    listOf(summaries)
                } else {
                    ContextCompactionPlanner.partitionSources(
                        sources = summaries,
                        maxInputTokens = mapInputBudgetTokens,
                    )
                }
                reductionPasses++
                check(reductionPasses <= 12) {
                    "Compression model did not reduce the conversation enough to merge its summaries"
                }
            }
        }

        val summaryText = if (fastCompaction) {
            ContextCompactionPlanner.summarizeFast(
                budget = summaryBudget,
                previewSources = messagesToCompress.asSequence().map { message ->
                    val source = ContextCompactionPlanner.mapSourceText(message, settings.enablePrecisionCompaction)
                    if (tomcLedgerEnabled) TomcSummaryLedger.sanitize(source) else source
                },
                selectEvidence = { budget -> selectSourceEvidence(budget).takeIf { it.kept > 0 }?.text.orEmpty() },
                renderPrompt = { source, output -> summaryPrompt(source, output, recoveringTruncation = false) },
                generate = { request ->
                    GenerationDiagnostics.fastCompactionRequest(request)
                    generateSummary(request.prompt, request.outputTokens)
                },
            )
        } else summarizeWithMapReduce()
        val formattedSummary = if (summaryText.startsWith(COMPACTION_SUMMARY_HEADER)) {
            summaryText
        } else {
            "$COMPACTION_SUMMARY_HEADER\n\n$summaryText"
        }
        val modelSummary = if (tomcLedgerEnabled) TomcSummaryLedger.sanitize(formattedSummary) else formattedSummary
        val summaryBody = modelSummary.removePrefix(COMPACTION_SUMMARY_HEADER)
        check(summaryBody.isNotBlank()) { "Empty model compaction summary" }
        check(!CompactionQuality.hasRepeatedContent(summaryBody)) { "Repetitive model compaction summary" }
        val compaction = ConversationCompaction(
            conversationId = conversation.id,
            summary = listOfNotNull(
                modelSummary,
                evidence?.takeIf { it.kept > 0 }?.text,
                tomcLedger,
                toolDigest.takeIf { it.isNotBlank() },
                rawContextRetentionReport.takeIf { it.isNotBlank() },
            )
                .joinToString("\n\n"),
            tailStartNodeId = conversation.messageNodes.getOrNull(rawTailStartIndex)?.id,
            sourceEndNodeId = conversation.messageNodes[rawTailStartIndex - 1].id,
            summaryModelId = model.id,
            isAuto = isAuto,
            sourceTokenEstimate = replacedTokens.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            createdAt = Instant.now(),
            sourcePrefixFingerprint = fingerprint,
        )
        if (fastCompaction) {
            check(ContextCompactionPlanner.estimateTokens(compaction.summary) <= targetTokens) {
                "The fast summary exceeded its target. Increase the summary target or choose another engine."
            }
        }
        store(compaction)
        compaction to completedCompactionEngine(settings.compactionEngine, evidence?.kept?.let { it > 0 } == true)
    }

    // ---- 通知 ----

    private fun sendGenerationDoneNotification(conversationId: Uuid, senderName: String) {
        // 先取消 Live Update 通知
        cancelLiveUpdateNotification(conversationId)

        val conversation = getConversationFlow(conversationId).value
        context.sendNotification(
            channelId = CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID,
            notificationId = 1
        ) {
            title = senderName
            content = conversation.currentMessages.lastOrNull()?.toText()?.take(50)?.trim() ?: ""
            autoCancel = true
            useDefaults = true
            category = NotificationCompat.CATEGORY_MESSAGE
            contentIntent = getPendingIntent(context, conversationId)
        }
    }

    private fun sendToolApprovalRequiredNotification(
        conversationId: Uuid,
        senderName: String,
        pendingTool: UIMessagePart.Tool,
    ) {
        val toolName = pendingTool.toolName
            .removePrefix("mcp__")
            .substringAfter("__", missingDelimiterValue = pendingTool.toolName.removePrefix("mcp__"))
        context.sendNotification(
            channelId = CHAT_COMPLETED_NOTIFICATION_CHANNEL_ID,
            notificationId = 1,
        ) {
            title = senderName
            content = "${context.getString(R.string.setting_mcp_page_needs_approval)}: $toolName"
            autoCancel = true
            useDefaults = true
            category = NotificationCompat.CATEGORY_MESSAGE
            contentIntent = getPendingIntent(context, conversationId)
        }
    }

    private fun getLiveUpdateNotificationId(conversationId: Uuid): Int {
        // +10000 keeps this space clear of the other fixed notification ids this app uses
        // (generation-done = 1; WebServerService FGS = 2001; MediaPlaybackService FGS = 7001;
        // TelegramBotService FGS = 0xA1B2 = 41394): the sequence would need >31,394 concurrently
        // tracked conversations to reach the nearest of those, which never happens in practice.
        return notificationSequenceFor(conversationId) + 10000
    }

    private fun sendLiveUpdateNotification(
        conversationId: Uuid,
        messages: List<UIMessage>,
        senderName: String
    ) {
        val lastMessage = messages.lastOrNull() ?: return
        val parts = lastMessage.parts

        // 确定当前状态
        val (chipText, statusText, contentText) = determineNotificationContent(parts)

        context.sendNotification(
            channelId = CHAT_LIVE_UPDATE_NOTIFICATION_CHANNEL_ID,
            notificationId = getLiveUpdateNotificationId(conversationId)
        ) {
            title = senderName
            content = contentText
            subText = statusText
            ongoing = true
            onlyAlertOnce = true
            category = NotificationCompat.CATEGORY_PROGRESS
            useBigTextStyle = true
            contentIntent = getPendingIntent(context, conversationId)
            requestPromotedOngoing = true
            shortCriticalText = chipText
            // Edge-bar fallback: progress + a 停止 action that reaches stopGeneration.
            indeterminateProgress = true
            actions = listOf(
                GenerationStopReceiver.stopAction(
                    context,
                    conversationId,
                    requestCode = notificationSequenceFor(conversationId) + 2_000_001,
                )
            )
        }
    }

    private fun determineNotificationContent(parts: List<UIMessagePart>): Triple<String, String, String> {
        // 检查最近的 part 来确定状态
        val lastReasoning = parts.filterIsInstance<UIMessagePart.Reasoning>().lastOrNull()
        val lastTool = parts.filterIsInstance<UIMessagePart.Tool>().lastOrNull()
        val lastText = parts.filterIsInstance<UIMessagePart.Text>().lastOrNull()

        return when {
            // 正在执行工具
            lastTool != null && !lastTool.isExecuted -> {
                // MCP tools are exposed as `mcp__<serverSlug>_<serverName>__<toolName>`; strip
                // both the prefix and the server segment so the notification shows the bare tool
                // name. Non-MCP tool names (no `mcp__` prefix) fall through unchanged via the
                // missingDelimiterValue, instead of being truncated at an embedded `__`.
                val toolName = lastTool.toolName
                    .removePrefix("mcp__")
                    .substringAfter("__", missingDelimiterValue = lastTool.toolName.removePrefix("mcp__"))
                Triple(
                    context.getString(R.string.notification_live_update_chip_tool),
                    context.getString(R.string.notification_live_update_tool, toolName),
                    lastTool.input.take(100)
                )
            }
            // 正在思考（Reasoning 未结束）
            lastReasoning != null && lastReasoning.finishedAt == null -> {
                Triple(
                    context.getString(R.string.notification_live_update_chip_thinking),
                    context.getString(R.string.notification_live_update_thinking),
                    lastReasoning.reasoning.takeLast(200)
                )
            }
            // 正在写回复
            lastText != null -> {
                Triple(
                    context.getString(R.string.notification_live_update_chip_writing),
                    context.getString(R.string.notification_live_update_writing),
                    lastText.text.takeLast(200)
                )
            }
            // 默认状态
            else -> {
                Triple(
                    context.getString(R.string.notification_live_update_chip_writing),
                    context.getString(R.string.notification_live_update_title),
                    ""
                )
            }
        }
    }

    private fun cancelLiveUpdateNotification(conversationId: Uuid) {
        context.cancelNotification(getLiveUpdateNotificationId(conversationId))
    }

    private fun getPendingIntent(context: Context, conversationId: Uuid): PendingIntent {
        val intent = Intent(context, RouteActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("conversationId", conversationId.toString())
        }
        return PendingIntent.getActivity(
            context,
            // +1_000_000 keeps this request-code space clear of NotificationTool.kt's own
            // per-conversation sequence (also small ints starting at 1): both target the same
            // RouteActivity with no action/data/categories set, so those intents are
            // Intent.filterEquals-equal aside from extras, meaning the request code is the only
            // thing that tells two PendingIntents apart. Sharing a small-int range would risk a
            // notification-tool PendingIntent for one conversation overwriting a chat
            // PendingIntent for a different one via FLAG_UPDATE_CURRENT.
            notificationSequenceFor(conversationId) + 1_000_000,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    // ---- 对话状态更新 ----

    private fun updateConversation(
        conversationId: Uuid,
        conversation: Conversation,
        checkFiles: Boolean = true,
    ) {
        if (conversation.id != conversationId) return
        val session = getOrCreateSession(conversationId)
        // 流式热路径（每个 token 一次）跳过附件扫描：chunk 只追加/更新当前消息，
        // 不会移除附件，而 checkFilesDelete 要遍历全部消息的 parts 才能算出差集。
        // 用户编辑、删除、收藏走 updateConversationState，那里的扫描原样保留。
        if (checkFiles) checkFilesDelete(conversation, session.state.value)
        session.state.value = conversation
        AgentOverlay.updatePending(context, conversationId, conversation.messageNodes)
    }

    fun updateConversationState(conversationId: Uuid, update: (Conversation) -> Conversation) {
        // Atomic compare-and-set via StateFlow.update so two concurrent writers can't
        // race on read-modify-write (each reading the SAME pre-state and overwriting
        // each other). Also routes through checkFilesDelete so attached files keep
        // being garbage-collected when removed from the conversation.
        val session = getOrCreateSession(conversationId)
        session.state.update { current ->
            val next = update(current)
            if (next.id != conversationId) current
            else {
                checkFilesDelete(next, current)
                next
            }
        }
        AgentOverlay.updatePending(context, conversationId, session.state.value.messageNodes)
    }

    /**
     * 让一条子智能体会话独立出来：内存态和数据库同时清掉父对话关联与 delegated 标记。
     * 与 [moveConversationToFolder] 同理：若该会话有活跃 session，必须先同步内存态，否则后续整对象保存
     * 会把旧 parentConversationId / isDelegatedConversation 写回去。消息节点不动。
     */
    suspend fun detachSubAgentConversation(conversationId: Uuid, clearFolder: Boolean = false) {
        if (sessions.containsKey(conversationId)) {
            updateConversationState(conversationId) { it.detachedFromParent(clearFolder) }
        }
        conversationRepo.detachSubAgentConversation(conversationId, clearFolder)
    }

    /**
     * 移动会话到文件夹（folderId 为 null 表示移出到未归类）。
     *
     * 若该会话当前有活跃 session（正在查看或后台生成），先同步内存态再落库：
     * 否则仅改数据库 folder_id，而内存里那份 Conversation 仍是旧 folderId，
     * 后续任意 saveConversation(id, state.value) 会用整对象把 folder_id 覆盖回旧值，导致移动丢失。
     * 先改内存可确保这段窗口内的整对象保存也带上新 folderId。
     */
    suspend fun moveConversationToFolder(conversationId: Uuid, folderId: Uuid?) {
        if (sessions.containsKey(conversationId)) {
            updateConversationState(conversationId) { it.copy(folderId = folderId) }
        }
        conversationRepo.updateConversationFolderId(conversationId, folderId)
    }

    /**
     * 批量移动会话到文件夹（folderId 为 null 表示移出到未归类）。
     * 与 [moveConversationToFolder] 相同：先同步活跃 session 内存态，再批量落库，
     * 避免后续整对象保存把 folder_id 覆盖回旧值。
     */
    suspend fun moveConversationsToFolder(conversationIds: Collection<Uuid>, folderId: Uuid?) {
        val ids = conversationIds.distinct()
        if (ids.isEmpty()) return
        ids.forEach { conversationId ->
            if (sessions.containsKey(conversationId)) {
                updateConversationState(conversationId) { it.copy(folderId = folderId) }
            }
        }
        conversationRepo.updateConversationsFolderId(ids, folderId)
    }

    /**
     * 批量把会话移到另一个助手。
     *
     * 文件夹是按助手划分的，换助手后旧文件夹在新助手下不可见，所以一并清空 folderId
     * （与单条移动一致）。活跃 session 先同步内存态，避免整对象保存把 assistantId 写回去。
     * 同时清掉「本对话允许」的工具授权：新助手能用到的工具面可能完全不同。
     */
    suspend fun moveConversationsToAssistant(conversationIds: Collection<Uuid>, targetAssistantId: Uuid) {
        val ids = conversationIds.distinct()
        if (ids.isEmpty()) return
        ids.forEach { conversationId ->
            if (sessions.containsKey(conversationId)) {
                updateConversationState(conversationId) {
                    it.copy(assistantId = targetAssistantId, folderId = null)
                }
            }
        }
        ids.forEach { conversationId ->
            val full = conversationRepo.getConversationById(conversationId) ?: return@forEach
            com.clma.app.data.ai.tools.ToolApprovalAllowList.clearChat(conversationId)
            conversationRepo.updateConversation(
                full.copy(assistantId = targetAssistantId, folderId = null)
            )
        }
    }

    /**
     * 已删除会话的墓碑。进程内有效：阻止生成收尾、生命周期刷盘把刚删掉的会话又 insert 回来。
     * 进程重启后 session 本来就是空的，不需要持久化。
     */
    private val deletedConversationIds = ConcurrentHashMap.newKeySet<Uuid>()

    /**
     * Message-delete barriers prevent a cancelled/stuck generation from publishing an older
     * snapshot after the user has deleted a message. The barrier is released by the generation
     * completion callback; the explicit delete snapshot is the only write allowed while active.
     */
    private val messageDeleteBarriers = ConcurrentHashMap.newKeySet<Uuid>()

    /**
     * 批量删除会话。先记墓碑并停掉生成，再丢掉内存 session，最后在持久化锁里删库，
     * 避免进行中的 save 把行写回来。文件和搜索索引走 [ConversationRepository.deleteConversation]。
     */
    suspend fun deleteConversations(conversationIds: Collection<Uuid>) =
        deleteConversationsInternal(conversationIds, preserveSharedFiles = false)

    private suspend fun deleteConversationsInternal(
        conversationIds: Collection<Uuid>,
        preserveSharedFiles: Boolean,
    ) {
        val ids = conversationIds.distinct()
        if (ids.isEmpty()) return
        deletedConversationIds.addAll(ids)
        ids.forEach { id ->
            if (sessions[id]?.isGenerating == true) {
                runCatching { stopGeneration(id) }
                    .onFailure { Log.w(TAG, "stop before batch delete failed for $id", it) }
            }
            dropSession(id)
        }
        ids.forEach { id ->
            persistenceMutexFor(id).withLock {
                val conversation = conversationRepo.getConversationById(id) ?: return@withLock
                conversationRepo.deleteConversation(conversation, preserveSharedFiles)
            }
        }
    }

    /**
     * 重命名会话。若该会话当前有活跃 session，先同步内存态再落库：
     * 否则仅改数据库标题，内存里那份 Conversation 仍是旧标题，
     * 后续任意 saveConversation(id, state.value) 会用整对象把标题覆盖回旧值，导致重命名丢失。
     */
    suspend fun renameConversation(conversationId: Uuid, title: String) {
        if (sessions.containsKey(conversationId)) {
            updateConversationState(conversationId) { it.copy(title = title) }
            if (sessions[conversationId]?.state?.value?.isTemporary == true) return
        }
        conversationRepo.renameConversation(conversationId, title)
    }

    /**
     * 设置当前会话的 Agent / 聊天模式。
     *
     * `true` = Agent（默认，带工具）；`false` = 聊天（不向模型发送任何工具定义）。
     * 与 [renameConversation] 相同：先同步活跃 session 内存态，再落库，避免后续整对象保存覆盖。
     * 临时会话也记住助手偏好，但不保存会话本身。
     */
    suspend fun setAgentModeEnabled(conversationId: Uuid, enabled: Boolean) {
        val session = sessions[conversationId]
        if (session != null) {
            updateConversationState(conversationId) { it.copy(agentModeEnabled = enabled) }
            val current = session.state.value
            settingsStore.update { it.withAgentMode(current.assistantId, enabled) }
            if (!current.isTemporary) saveConversation(conversationId, session.state.value)
        } else {
            val existing = conversationRepo.getConversationById(conversationId) ?: return
            settingsStore.update { it.withAgentMode(existing.assistantId, enabled) }
            conversationRepo.updateConversation(existing.copy(agentModeEnabled = enabled))
        }
    }

    /**
     * 文件夹内是否存在正在生成回复的会话。
     * 仅活跃 session 可能在生成；内存态 folderId 为权威（移动会先同步内存态）。
     */
    fun hasGeneratingConversationInFolder(folderId: Uuid): Boolean {
        return sessions.values.any { it.isGenerating && it.state.value.folderId == folderId }
    }

    /**
     * 删除文件夹（folder_id 归属会被清空，会话本身保留）。
     *
     * 先把内存中归属该文件夹的活跃 session folderId 置空，再删库：
     * 否则 clearFolder 只改了数据库，而活跃 session 内存态仍指向该文件夹，
     * 后续整对象保存会写回一个已被删除的 folder_id，导致会话在列表中悬空。
     */
    suspend fun deleteFolder(folderId: Uuid) {
        sessions.values
            .filter { it.state.value.folderId == folderId }
            .forEach { updateConversationState(it.id) { c -> c.copy(folderId = null) } }
        folderRepository.deleteFolder(folderId)
    }

    private fun checkFilesDelete(newConversation: Conversation, oldConversation: Conversation) {
        val session = sessions[newConversation.id]
        val queuedFiles = (session?.messageQueue?.state?.value?.messages.orEmpty() +
                listOfNotNull(session?.submittingMessage))
            .flatMap { it.parts }.localFileUrls().map { it.toUri() }
        val newFiles = newConversation.files + queuedFiles
        val oldFiles = oldConversation.files
        val deletedFiles = oldFiles.filter { file ->
            newFiles.none { it == file }
        }
        if (deletedFiles.isNotEmpty()) {
            filesManager.deleteChatFiles(deletedFiles)
            Log.w(TAG, "checkFilesDelete: $deletedFiles")
        }
    }

    private fun markStreamingPersistence(conversationId: Uuid) {
        pendingStreamingPersistence[conversationId] = streamingPersistenceSequence.incrementAndGet()
    }

    /** Persist a stream snapshot at most twice per second while keeping the collector ordered. */
    private suspend fun persistStreamingStateIfDue(conversationId: Uuid) {
        val now = SystemClock.elapsedRealtime()
        val last = lastStreamingPersistAt[conversationId]
        if (last == null || now - last >= STREAMING_PERSIST_INTERVAL_MS) {
            persistStreamingStateNow(conversationId)
        }
    }

    /**
     * Persist the newest in-memory state. The snapshot is read while the persistence mutex is
     * held, so a user edit/approval racing with a stream flush cannot be overwritten by an older
     * chunk. A failed write leaves the dirty marker in place for the next chunk or lifecycle flush.
     */
    private suspend fun persistStreamingStateNow(
        conversationId: Uuid,
        updateSearchIndex: Boolean = false,
        incremental: Boolean = true,
    ) {
        val observedMarker = pendingStreamingPersistence[conversationId] ?: return
        val persisted = runCatching {
            persistenceMutexFor(conversationId).withLock {
                persistConversationSnapshot(
                    conversationId = conversationId,
                    conversation = getConversationFlow(conversationId).value,
                    updateSearchIndex = updateSearchIndex,
                    incremental = incremental,
                )
            }
        }.onFailure {
            if (it is CancellationException) throw it
            Log.w(TAG, "persistStreamingStateNow failed for $conversationId", it)
        }.getOrDefault(false)

        if (persisted) {
            lastStreamingPersistAt[conversationId] = SystemClock.elapsedRealtime()
            // Keep a marker that arrived while the transaction was running.
            pendingStreamingPersistence.remove(conversationId, observedMarker)
        }
    }

    private suspend fun flushStreamingPersistence() {
        val ids = buildSet {
            addAll(pendingStreamingPersistence.keys)
            sessions.values
                .filter { it.isGenerating }
                .mapTo(this) { it.id }
        }
        ids.forEach { persistStreamingStateNow(it) }
    }

    // Publish after the authoritative commit, before rebuilding the derived index. Keep
    // the mutex through indexing so a later save cannot be indexed out of order.
    private suspend fun saveSubmittedMessage(id: Uuid, snapshot: Conversation) {
        if (snapshot.isTemporary) {
            updateConversation(id, snapshot.copy())
            return
        }
        persistenceMutexFor(id).withLock {
            if (!persistConversationSnapshot(id, snapshot, updateSearchIndex = false, incremental = true)) return@withLock
            updateConversation(id, snapshot)
            GenerationDiagnostics.sendPath("user_message_published")
            try {
                conversationRepo.indexSavedConversation(snapshot)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // An index failure must not make a committed send look retryable.
                Log.w(TAG, "Search indexing failed after message commit for $id", e)
            }
        }
    }

    suspend fun saveConversation(
        conversationId: Uuid,
        conversation: Conversation,
        allowEmptySnapshot: Boolean = false,
    ): Boolean {
        if (conversation.isTemporary) {
            updateConversation(conversationId, conversation.copy())
            return true
        }
        return persistenceMutexFor(conversationId).withLock {
            val updatedConversation = conversation.copy()
            if (!persistConversationSnapshot(
                    conversationId,
                    updatedConversation,
                    allowEmptySnapshot = allowEmptySnapshot,
                )) return@withLock false
            updateConversation(conversationId, updatedConversation)
            true
        }
    }

    /** Room write shared by explicit saves and stream snapshots. Caller holds the persistence mutex. */
    private suspend fun persistConversationSnapshot(
        conversationId: Uuid,
        conversation: Conversation,
        updateSearchIndex: Boolean = true,
        allowEmptySnapshot: Boolean = false,
        incremental: Boolean = false,
    ): Boolean {
        if (conversation.isTemporary) return false
        if (conversation.id in deletedConversationIds) return false
        if (conversation.id in messageDeleteBarriers && !allowEmptySnapshot) return false
        val exists = conversationRepo.existsConversationById(conversation.id)
        if (!exists && conversation.title.isBlank() && conversation.messageNodes.isEmpty()) {
            return false // 新会话且为空时不保存
        }
        // Refuse to overwrite a non-empty stored row with an empty in-memory snapshot.
        // This is the silent-data-loss guard: handleToolApproval / stopGeneration / etc.
        // could be called against an unhydrated session (post-restart), build an empty
        // updatedConversation, and call saveConversation. Without this guard we'd wipe
        // the Pending tool the user was trying to approve.
        if (exists && conversation.messageNodes.isEmpty() && !allowEmptySnapshot) {
            val storedHasContent = runCatching {
                conversationRepo.getConversationById(conversation.id)?.messageNodes?.isNotEmpty() == true
            }.getOrDefault(false)
            if (storedHasContent) {
                Log.w(TAG, "saveConversation: refusing to overwrite non-empty $conversationId with empty snapshot — likely an unhydrated session")
                return false
            }
        }

        if (!exists) {
            conversationRepo.insertConversation(
                conversation = conversation,
                updateSearchIndex = updateSearchIndex,
            )
        } else if (incremental) {
            conversationRepo.updateConversationNodes(
                conversation = conversation,
                updateSearchIndex = updateSearchIndex,
            )
        } else {
            conversationRepo.updateConversation(
                conversation = conversation,
                updateSearchIndex = updateSearchIndex,
            )
        }

        // Saving is deliberately side-effect-free: deletes/branch changes must not start
        // unrelated queued requests (which can be especially harmful while offline).
        return true
    }

    // ---- 翻译消息 ----

    fun translateMessage(
        conversationId: Uuid,
        message: UIMessage,
        targetLanguage: Locale
    ) {
        appScope.launch(Dispatchers.IO) {
            try {
                val settings = settingsStore.settingsFlow.first()

                val messageText = message.parts.filterIsInstance<UIMessagePart.Text>()
                    .joinToString("\n\n") { it.text }
                    .trim()

                if (messageText.isBlank()) return@launch

                // Set loading state for translation
                val loadingText = context.getString(R.string.translating)
                updateTranslationField(conversationId, message.id, loadingText)

                translationHandler.translateText(
                    settings = settings,
                    sourceText = messageText,
                    targetLanguage = targetLanguage
                ) { translatedText ->
                    // Update translation field in real-time
                    updateTranslationField(conversationId, message.id, translatedText)
                }.collect { /* Final translation already handled in onStreamUpdate */ }

                // Save the conversation after translation is complete
                saveConversation(conversationId, getConversationFlow(conversationId).value)
            } catch (e: Exception) {
                // Clear translation field on error
                clearTranslationField(conversationId, message.id)
                addError(e, conversationId, title = context.getString(R.string.error_title_translate_message))
            }
        }
    }

    private fun updateTranslationField(
        conversationId: Uuid,
        messageId: Uuid,
        translationText: String
    ) {
        val currentConversation = getConversationFlow(conversationId).value
        val updatedNodes = currentConversation.messageNodes.map { node ->
            if (node.messages.any { it.id == messageId }) {
                val updatedMessages = node.messages.map { msg ->
                    if (msg.id == messageId) {
                        msg.copy(translation = translationText)
                    } else {
                        msg
                    }
                }
                node.copy(messages = updatedMessages)
            } else {
                node
            }
        }

        updateConversation(conversationId, currentConversation.copy(messageNodes = updatedNodes))
    }

    // ---- 消息操作 ----

    suspend fun editMessage(
        conversationId: Uuid,
        messageId: Uuid,
        parts: List<UIMessagePart>
    ) {
        if (parts.isEmptyInputMessage()) return

        val currentConversation = getConversationFlow(conversationId).value
        val settings = settingsStore.settingsFlow.first()
        val assistant = AssistantResolver.forConversation(
            settings = settings,
            conversationAssistantId = currentConversation.assistantId,
        ).assistant
        val processedParts = preprocessUserInputParts(parts, assistant)
        var edited = false

        val updatedNodes = currentConversation.messageNodes.map { node ->
            if (!node.messages.any { it.id == messageId }) {
                return@map node
            }
            edited = true

            node.copy(
                messages = node.messages + UIMessage(
                    role = node.role,
                    parts = processedParts,
                ),
                selectIndex = node.messages.size
            )
        }

        if (!edited) return

        clearCompactionIfPrefixChanged(
            conversationId,
            before = currentConversation.messageNodes,
            after = updatedNodes,
            reason = "edit message",
        )
        saveConversation(conversationId, currentConversation.copy(messageNodes = updatedNodes))
    }

    suspend fun forkConversationAtMessage(
        conversationId: Uuid,
        messageId: Uuid
    ): Conversation {
        val currentConversation = getConversationFlow(conversationId).value
        val targetNodeIndex = currentConversation.messageNodes.indexOfFirst { node ->
            node.messages.any { it.id == messageId }
        }
        if (targetNodeIndex == -1) {
            throw NotFoundException("Message not found")
        }

        val copiedNodes = currentConversation.messageNodes
            .subList(0, targetNodeIndex + 1)
            .map { node ->
                node.copy(
                    id = Uuid.random(),
                    messages = node.messages.map { message ->
                        message.copy(
                            parts = message.parts.map { part ->
                                part.copyWithForkedFileUrl()
                            }
                        )
                    }
                )
            }

        val forkConversation = createForkConversation(currentConversation, copiedNodes)

        saveConversation(forkConversation.id, forkConversation)
        return forkConversation
    }

    suspend fun selectMessageNode(
        conversationId: Uuid,
        nodeId: Uuid,
        selectIndex: Int
    ) {
        val currentConversation = getConversationFlow(conversationId).value
        val targetNode = currentConversation.messageNodes.firstOrNull { it.id == nodeId }
            ?: throw NotFoundException("Message node not found")

        if (selectIndex !in targetNode.messages.indices) {
            throw BadRequestException("Invalid selectIndex")
        }

        if (targetNode.selectIndex == selectIndex) {
            return
        }

        val updatedNodes = currentConversation.messageNodes.map { node ->
            if (node.id == nodeId) {
                node.copy(selectIndex = selectIndex)
            } else {
                node
            }
        }

        clearCompactionIfPrefixChanged(
            conversationId,
            before = currentConversation.messageNodes,
            after = updatedNodes,
            reason = "select branch",
        )
        saveConversation(conversationId, currentConversation.copy(messageNodes = updatedNodes))
    }

    suspend fun deleteMessage(
        conversationId: Uuid,
        messageId: Uuid,
        failIfMissing: Boolean = true,
    ) {
        // Establish the barrier before cancelling. A provider may ignore cancellation and still
        // deliver a final chunk; that chunk must not overwrite the post-delete snapshot.
        val hadGeneration = sessions[conversationId]?.isGenerating == true
        if (hadGeneration) messageDeleteBarriers.add(conversationId)
        if (hadGeneration) {
            withTimeoutOrNull(2_000L) {
                runCatching { stopGeneration(conversationId) }
            }
        }
        val currentConversation = getConversationFlow(conversationId).value
        val updatedConversation = buildConversationAfterMessageDelete(currentConversation, messageId)

        if (updatedConversation == null) {
            if (hadGeneration) messageDeleteBarriers.remove(conversationId)
            if (failIfMissing) {
                throw NotFoundException("Message not found")
            }
            return
        }

        clearCompactionIfPrefixChanged(
            conversationId,
            before = currentConversation.messageNodes,
            after = updatedConversation.messageNodes,
            reason = "delete message",
        )
        saveConversation(conversationId, updatedConversation, allowEmptySnapshot = true)
        if (!hadGeneration) messageDeleteBarriers.remove(conversationId)
    }

    suspend fun deleteMessage(
        conversationId: Uuid,
        message: UIMessage,
    ) {
        deleteMessage(conversationId, message.id, failIfMissing = false)
    }

    private fun buildConversationAfterMessageDelete(
        conversation: Conversation,
        messageId: Uuid,
    ): Conversation? {
        val targetNodeIndex = conversation.messageNodes.indexOfFirst { node ->
            node.messages.any { it.id == messageId }
        }
        if (targetNodeIndex == -1) {
            return null
        }

        val updatedNodes = conversation.messageNodes.mapIndexedNotNull { index, node ->
            if (index != targetNodeIndex) {
                return@mapIndexedNotNull node
            }

            val nextMessages = node.messages.filterNot { it.id == messageId }
            if (nextMessages.isEmpty()) {
                return@mapIndexedNotNull null
            }

            val nextSelectIndex = node.selectIndex.coerceAtMost(nextMessages.lastIndex)
            node.copy(
                messages = nextMessages,
                selectIndex = nextSelectIndex,
            )
        }

        return conversation.copy(messageNodes = updatedNodes)
    }

    private suspend fun UIMessagePart.copyWithForkedFileUrl(): UIMessagePart {
        suspend fun copyLocalFileIfNeeded(url: String): String {
            if (!url.startsWith("file:")) return url
            val copied = filesManager.createChatFilesByContents(listOf(url.toUri())).firstOrNull()
            return copied?.toString() ?: url
        }

        return when (this) {
            is UIMessagePart.Image -> copy(url = copyLocalFileIfNeeded(url))
            is UIMessagePart.Document -> copy(url = copyLocalFileIfNeeded(url))
            is UIMessagePart.Video -> copy(url = copyLocalFileIfNeeded(url))
            is UIMessagePart.Audio -> copy(url = copyLocalFileIfNeeded(url))
            else -> this
        }
    }

    fun clearTranslationField(conversationId: Uuid, messageId: Uuid) {
        val currentConversation = getConversationFlow(conversationId).value
        val updatedNodes = currentConversation.messageNodes.map { node ->
            if (node.messages.any { it.id == messageId }) {
                val updatedMessages = node.messages.map { msg ->
                    if (msg.id == messageId) {
                        msg.copy(translation = null)
                    } else {
                        msg
                    }
                }
                node.copy(messages = updatedMessages)
            } else {
                node
            }
        }

        updateConversation(conversationId, currentConversation.copy(messageNodes = updatedNodes))
    }

    // 停止当前会话生成任务（不清理会话缓存）
    suspend fun stopGeneration(conversationId: Uuid) {
        val diagnosticStart = SystemClock.elapsedRealtime()
        // 用户主动停止：未消费的插话一并丢弃，避免下一轮突然冒出来。
        ConversationSteers.clear(conversationId)
        // Cancel BEFORE the mutex so the cancelled coroutines can drain their own writes
        // (which may try to acquire the same mutex via their save path). Also pause the
        // message queue so nothing auto-dispatches into the conversation we're stopping.
        val session = getOrCreateSession(conversationId)
        val diagnosticInstance = System.identityHashCode(session)
        FunctionalDiagnostics.event("stop.begin", diagnosticInstance)
        val jobs = synchronized(session) {
            session.messageQueue.pause()
            session.cancelJobs()
        }
        jobs.forEach { it.join() }
        session.pendingReasoningOverride.clear()
        val convMutex = mutexFor(conversationId)
        convMutex.withLock {
            // Hydrate from disk so we mark Pending tools cancelled even when the user
            // hits /stop after a process restart (sessions map is empty post-restart;
            // the old code returned early on the !sessions[id]?.getJob() check, leaving
            // the persisted Pending tool stranded forever).
            ensureHydrated(conversationId)

            val currentConversation = getConversationFlow(conversationId).value
            // Walk EVERY node, not just the last — Pending tools can appear on a non-last
            // node after branching / regenerate. finishPendingTools is now scoped to
            // tools that are NOT already in a terminal state, so a hardline-blocked
            // Denied tool keeps its original reason rather than being relabeled as
            // "cancelled by user".
            var changed = false
            val updatedNodes = currentConversation.messageNodes.map { node ->
                node.copy(
                    messages = node.messages.map { msg ->
                        val updated = msg.finishPendingTools(::cancelToolByUser)
                        if (updated !== msg) changed = true
                        updated
                    }
                )
            }
            if (!changed) return@withLock

            val updatedConversation = currentConversation.copy(messageNodes = updatedNodes)
            saveConversation(conversationId, updatedConversation)
        }
        FunctionalDiagnostics.event("stop.finished", diagnosticInstance, SystemClock.elapsedRealtime() - diagnosticStart)
    }
}
