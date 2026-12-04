package com.clma.ai.provider.providers.openai

import com.clma.ai.core.TokenUsage
import com.clma.ai.provider.CONTEXT_BUDGET_REMINDER_PREFIX
import com.clma.ai.provider.PromptCacheDiagnosticPurpose
import com.clma.ai.provider.PromptCacheSystemSection
import com.clma.ai.provider.TOOL_OUTPUT_PROJECTION_MARKER
import com.clma.ai.util.json
import com.clma.common.android.Logging
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.encodeToStream

/**
 * Opt-in for wire diagnostics. The choice is persisted by :app and restored on startup;
 * the tracker itself is process-local, so request series never span restarts.
 * No raw request content or identifiers go to the diagnostic log.
 */
object PromptCacheDiagnostics {
    private const val TAG = "PromptCachePrefix"
    @Volatile private var tracker: PromptCachePrefixTracker? = null

    fun isEnabled(): Boolean = tracker != null

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        if (enabled == isEnabled()) return
        tracker = if (enabled) PromptCachePrefixTracker() else null
    }

    internal fun begin(
        sessionId: String?,
        providerId: String,
        endpoint: String,
        body: JsonObject,
        streaming: Boolean,
        purpose: PromptCacheDiagnosticPurpose,
        systemSections: Map<PromptCacheSystemSection, String>?,
        layout: PromptCacheRequestLayout = PromptCacheRequestLayout.CHAT_COMPLETIONS,
        firstTurn: Boolean? = null,
    ): RequestTrace? {
        val active = tracker ?: return null
        if (sessionId == null) return null // No reliable conversation to compare against.
        val sample = active.record(sessionId, providerId, endpoint, body, purpose, systemSections, layout, firstTurn)
        if (tracker !== active) return null
        Logging.log(TAG, "request=${sample.id} series=${sample.series} purpose=${purpose.name.lowercase()} " +
            "stream=$streaming ${sample.fields}")
        return RequestTrace { usage ->
            if (tracker === active) Logging.log(TAG, "request=${sample.id} ${formatCacheUsage(usage)}")
        }
    }

    internal class RequestTrace(val reportUsage: (TokenUsage?) -> Unit)
}

// These labels avoid the log redactor’s credential-field pattern (e.g. *token*=…).
internal fun formatCacheUsage(usage: TokenUsage?): String = if (usage == null) {
    "usage=unreported"
} else {
    val hit = usage.cachedTokens.takeIf { usage.cachedTokensReported }
    val coverageInTenths = hit?.takeIf { it >= 0 && usage.promptTokens > 0 }
        ?.let { it.toLong() * 1_000 / usage.promptTokens }
    val coverage = coverageInTenths?.let { "${it / 10}.${it % 10}" } ?: "unreported"
    "input=${usage.promptTokens} " +
        "cacheHit=${hit ?: "unreported"} " +
        "cacheMiss=${usage.cacheMissTokens ?: "unreported"} " +
        "cacheCoveragePct=$coverage output=${usage.completionTokens} " +
        "cacheWrite=${usage.cacheWriteTokens ?: "unreported"}"
}

internal enum class PromptCacheRequestLayout { CHAT_COMPLETIONS, RESPONSES }

internal class PromptCachePrefixTracker(
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private companion object {
        const val MAX_SERIES = 24
        const val MAX_MESSAGES = 1024
        // Not all gateways fold these fields into the model prompt, so compare them separately.
        val OPTIONS = setOf("prompt_cache_key", "prompt_cache_retention", "provider", "response_format",
            "tool_choice", "parallel_tool_calls", "functions", "function_call", "service_tier",
            "reasoning_effort", "temperature", "top_p", "max_tokens", "max_completion_tokens", "max_output_tokens")
        val RESPONSES_OPTIONS = OPTIONS + setOf("text", "previous_response_id", "conversation",
            "reasoning", "include", "truncation")
    }

    private val key = SecretKeySpec(ByteArray(32).also { SecureRandom().nextBytes(it) }, "HmacSHA256")
    // Access order keeps active conversations available when older entries are evicted.
    private val previous = LinkedHashMap<Scope, Entry>(MAX_SERIES, 0.75f, true)
    // First attempts only: do not compare a fresh chat with somebody else's tool continuation.
    private val firstTurns = LinkedHashMap<Route, FirstTurnEntry>(MAX_SERIES, 0.75f, true)
    private var serial = 0L

    internal data class Sample(val id: String, val series: String, val fields: String)
    private data class Scope(val session: String, val route: Route)
    private data class Route(
        val provider: String,
        val endpoint: String,
        val model: Fingerprint?,
        val purpose: PromptCacheDiagnosticPurpose,
        val layout: PromptCacheRequestLayout,
    )
    private data class Fingerprint(val hash: String, val bytes: Long)
    private data class MessageFingerprint(
        val wire: Fingerprint,
        val role: String,
        val toolCall: Fingerprint?,
        val projectedToolOutput: Boolean,
        val contextBudgetReminder: Boolean,
    )
    private data class Snapshot(
        val messages: List<MessageFingerprint>,
        val systemSections: Map<PromptCacheSystemSection, Fingerprint>?,
        val messageCount: Int?,
        val tools: Fingerprint?,
        val instructions: Fingerprint?,
        val options: Map<String, Fingerprint>,
        val toolCount: Int?,
    )
    private data class FirstTurnEntry(val session: String, val first: Entry, val atMs: Long)
    private data class Entry(val id: String, val series: String, val snapshot: Snapshot)

    fun record(
        session: String,
        provider: String,
        endpoint: String,
        body: JsonObject,
        purpose: PromptCacheDiagnosticPurpose,
        systemSections: Map<PromptCacheSystemSection, String>? = null,
        layout: PromptCacheRequestLayout = PromptCacheRequestLayout.CHAT_COMPLETIONS,
        firstTurn: Boolean? = null,
    ): Sample {
        val mac = Mac.getInstance("HmacSHA256").apply { init(key) }
        val responses = layout == PromptCacheRequestLayout.RESPONSES
        val scope = Scope(session, Route(provider, endpoint, body["model"]?.let { fingerprint(it, mac) }, purpose, layout))
        val messages = if (responses) {
            when (val input = body["input"]) {
                is JsonArray -> input
                is JsonPrimitive -> input.takeIf { it.isString }?.let { JsonArray(listOf(it)) }
                else -> null
            }
        } else body["messages"] as? JsonArray
        val options = if (responses) RESPONSES_OPTIONS else OPTIONS
        val current = Snapshot(
            messages = messages.orEmpty().asSequence().take(MAX_MESSAGES).map { element ->
                messageFingerprint(element, mac, responses)
            }.toList(),
            systemSections = systemSections?.mapValues { (_, text) -> fingerprint(JsonPrimitive(text), mac) },
            messageCount = messages?.size,
            tools = body["tools"]?.let { fingerprint(it, mac) },
            instructions = if (responses) body["instructions"]?.let { fingerprint(it, mac) } else null,
            options = body.filterKeys { it in options }.mapValues { (_, value) -> fingerprint(value, mac) },
            toolCount = (body["tools"] as? JsonArray)?.size,
        )
        return compareAndStore(scope, current, firstTurn)
    }

    private fun messageFingerprint(element: JsonElement, mac: Mac, responses: Boolean): MessageFingerprint {
        val obj = element as? JsonObject
        val type = if (responses) (obj?.get("type") as? JsonPrimitive)?.contentOrNull else null
        val role = when (type) {
            "function_call_output" -> "tool"
            "function_call", "reasoning" -> "assistant"
            else -> when (val value = (obj?.get("role") as? JsonPrimitive)?.contentOrNull) {
                "system", "developer", "user", "assistant", "tool" -> value
                else -> if (responses && element is JsonPrimitive && element.isString) "user" else "other"
            }
        }
        val toolCall = if (role == "tool") {
            obj?.get(if (responses) "call_id" else "tool_call_id")?.let { fingerprint(it, mac) }
        } else null
        val content = if (type == "function_call_output") obj?.get("output") else obj?.get("content")
        val text = ((content ?: element) as? JsonPrimitive)?.contentOrNull
        val projected = role == "tool" && text != null && (
            text.startsWith("$TOOL_OUTPUT_PROJECTION_MARKER Older result (") ||
                text.startsWith("$TOOL_OUTPUT_PROJECTION_MARKER Saved tool result (")
            )
        // Signature on the final wire body, not proof of who authored the text.
        val reminder = role == "user" && text != null &&
            text.startsWith(CONTEXT_BUDGET_REMINDER_PREFIX) && text.endsWith("</context_reminder>")
        return MessageFingerprint(fingerprint(element, mac), role, toolCall, projected, reminder)
    }

    private fun changedSystemInputs(old: Snapshot, current: Snapshot): String {
        val oldInputs = old.systemSections ?: return "unavailable"
        val newInputs = current.systemSections ?: return "unavailable"
        return PromptCacheSystemSection.entries.filter { oldInputs[it] != newInputs[it] }
            .joinToString(",") { it.name.lowercase() }.ifEmpty { "none" }
    }

    @Synchronized
    private fun compareAndStore(scope: Scope, current: Snapshot, firstTurn: Boolean?): Sample {
        val prior = previous[scope]
        val responses = scope.route.layout == PromptCacheRequestLayout.RESPONSES
        // A first request has no same-session predecessor. Compare static blocks with the last
        // observed chat on this local route, without joining the series or comparing user content.
        val firstResponsesChat = responses && prior == null && scope.route.purpose == PromptCacheDiagnosticPurpose.CHAT
        val reference = if (firstResponsesChat) {
            previous.entries.lastOrNull { it.key.route == scope.route }?.value
        } else null
        // Random prefix prevents unrelated sessions in retained logs from sharing request IDs.
        val id = "$runId-${++serial}"
        val series = prior?.series ?: id
        val entry = Entry(id, series, current)
        previous[scope] = entry
        if (previous.size > MAX_SERIES) previous.entries.iterator().apply { next(); remove() }
        val firstTurnFields = firstSeenChatFields(scope, entry, prior, firstTurn)
        val old = prior?.snapshot
        val toolsChanged = old?.let { it.tools != current.tools }
        val optionsChanged = old?.let { it.options != current.options }
        val comparison = if (old?.messageCount == null || current.messageCount == null) {
            "prefixMessages=unavailable firstChangedMessage=unavailable"
        } else {
            val limit = minOf(old.messages.size, current.messages.size)
            var common = 0
            while (common < limit && old.messages[common].wire == current.messages[common].wire) common++
            val prefixBytes = current.messages.take(common).sumOf { it.wire.bytes }
            val firstChanged = when {
                common < limit -> "$common"
                common == minOf(old.messageCount, current.messageCount) ->
                    if (old.messageCount == current.messageCount) "none" else "$common"
                else -> "beyond_limit"
            }
            val changeKind = when {
                common < limit -> "rewrite"
                firstChanged == "beyond_limit" -> "unknown"
                old.messageCount < current.messageCount -> "append"
                old.messageCount > current.messageCount -> "truncate"
                else -> "identical"
            }
            val before = old.messages.getOrNull(common)
            val after = current.messages.getOrNull(common)
            val source = if (changeKind == "rewrite" && before != null && after != null) {
                buildString {
                    append(" oldRole=${before.role} newRole=${after.role}")
                    if (!responses && common == 0 && before.role == "system" && after.role == "system") {
                        append(" systemInputsChanged=${changedSystemInputs(old, current)}")
                    }
                    if (before.toolCall != null && before.toolCall == after.toolCall) {
                        val projection = when {
                            !before.projectedToolOutput && after.projectedToolOutput -> "added"
                            before.projectedToolOutput && !after.projectedToolOutput -> "removed"
                            else -> "unchanged"
                        }
                        append(" toolProjection=$projection")
                    }
                }
            } else ""
            val reminderSource = if (before?.contextBudgetReminder == true || after?.contextBudgetReminder == true) {
                " contextBudgetReminderAtChange=" + when {
                    before?.contextBudgetReminder == true && after?.contextBudgetReminder == true -> "both"
                    before?.contextBudgetReminder == true -> "old"
                    else -> "new"
                }
            } else ""
            "prefixMessages=$common prefixMessageBytes=$prefixBytes firstChangedMessage=$firstChanged " +
                "change=$changeKind oldMessageHash=${before?.wire?.hash ?: "-"} " +
                "newMessageHash=${after?.wire?.hash ?: "-"}$source$reminderSource"
        }
        val responseFields = if (responses) buildString {
            val baseline = old ?: reference?.snapshot
            append(" layout=responses instructionsBytes=${current.instructions?.bytes ?: 0}")
            append(" toolsBytes=${current.tools?.bytes ?: 0}")
            append(" measuredItems=${current.messages.size}")
            append(" inputItemBytes=${current.messages.sumOf { it.wire.bytes }}")
            append(" userItemBytes=${current.messages.sumOf { if (it.role == "user") it.wire.bytes else 0L }}")
            val sections = current.systemSections?.entries?.joinToString(",") { (name, fingerprint) ->
                "${name.name.lowercase()}:${fingerprint.bytes}"
            }
            append(" systemInputBytes=${sections?.ifEmpty { "none" } ?: "unavailable"}")
            append(" instructionsChanged=${baseline?.let { it.instructions != current.instructions } ?: "unknown"}")
            if (baseline != null) append(" systemInputsChanged=${changedSystemInputs(baseline, current)}")
            if (firstResponsesChat) {
                append(" reference=${reference?.id ?: "none"}")
                reference?.snapshot?.let {
                    append(" referenceToolsChanged=${it.tools != current.tools}")
                    append(" referenceOptionsChanged=${it.options != current.options}")
                }
            }
        } else ""
        return Sample(id, series,
            "previous=${prior?.id ?: "none"} messages=${current.messageCount ?: "unavailable"} " +
                "toolsChanged=${toolsChanged ?: "unknown"} optionsChanged=${optionsChanged ?: "unknown"} $comparison$responseFields$firstTurnFields")
    }

    private fun MessageFingerprint.isSystem(): Boolean = role == "system" || role == "developer"

    private fun firstSeenChatFields(scope: Scope, entry: Entry, prior: Entry?, firstTurn: Boolean?): String {
        if (scope.route.purpose != PromptCacheDiagnosticPurpose.CHAT || prior != null) return ""
        val current = entry.snapshot
        val messages = current.messages
        val leading = messages.takeWhile { it.isSystem() }
        val tail = messages.drop(leading.size).filter { it.isSystem() }
        val stage = when (firstTurn) {
            true -> "opening_turn"
            false -> "first_seen_not_opening"
            null -> "first_seen_unknown"
        }
        val tick = nowMs()
        // The key is process-local and includes provider, actual URL, wire model, and API layout.
        // Never compare across unrelated routes or join conversation request series.
        val ref = if (firstTurn == true) firstTurns[scope.route]?.takeUnless { it.session == scope.session } else null
        if (firstTurn == true) {
            firstTurns[scope.route] = FirstTurnEntry(scope.session, entry, tick)
            if (firstTurns.size > MAX_SERIES) firstTurns.entries.iterator().apply { next(); remove() }
        }
        val old = ref?.first?.snapshot
        return buildString {
            append(" firstChatStage=$stage firstRef=${ref?.first?.id ?: "none"}")
            append(" wireLeadSystemBytes=${leading.sumOf { it.wire.bytes }} wireTailSystemBytes=${tail.sumOf { it.wire.bytes }}")
            append(" wireInputBytes=${messages.sumOf { it.wire.bytes }} wireUserBytes=${messages.sumOf { if (it.role == "user") it.wire.bytes else 0L }}")
            append(" wireUsers=${messages.count { it.role == "user" }} wireAssistants=${messages.count { it.role == "assistant" }}")
            append(" wireToolResults=${messages.count { it.role == "tool" }} wireMeasuredItems=${messages.size}")
            append(" wireTools=${current.toolCount ?: if (current.tools == null) "0" else "unavailable"}")
            append(" wireToolBytes=${current.tools?.bytes ?: 0} wireInstructionsBytes=${current.instructions?.bytes ?: 0}")
            append(" cacheRoutingHint=${if ("prompt_cache_key" in current.options) "present" else "absent"}")
            val sections = current.systemSections?.entries?.joinToString(",") { (part, value) ->
                "${part.name.lowercase()}:${value.bytes}"
            }
            append(" wireSystemSections=${sections?.ifEmpty { "none" } ?: "unavailable"}")
            if (ref != null && old != null) {
                append(" firstRefAgeMs=${(tick - ref.atMs).coerceAtLeast(0L)}")
                val oldLead = old.messages.takeWhile { it.isSystem() }
                val oldTail = old.messages.drop(oldLead.size).filter { it.isSystem() }
                append(" firstRefLeadingSystemChanged=${oldLead.map { it.wire } != leading.map { it.wire }}")
                append(" firstRefTailSystemChanged=${oldTail.map { it.wire } != tail.map { it.wire }}")
                append(" firstRefInstructionsChanged=${old.instructions != current.instructions}")
                append(" firstRefSystemInputsChanged=${changedSystemInputs(old, current)}")
                append(" firstRefToolsChanged=${old.tools != current.tools}")
                val optionNames = (old.options.keys + current.options.keys).sorted()
                    .filter { old.options[it] != current.options[it] }
                append(" firstRefOptionFields=${optionNames.joinToString(",").ifEmpty { "none" }}")
                if (old.messageCount != null && current.messageCount != null) {
                    val limit = minOf(old.messages.size, messages.size)
                    val diff = (0 until limit).firstOrNull { old.messages[it].wire != messages[it].wire }
                    val common = diff ?: limit
                    val firstDiff = when {
                        diff != null || old.messages.size != messages.size -> common.toString()
                        old.messageCount > common || current.messageCount > common -> "beyond_limit"
                        else -> "none"
                    }
                    append(" firstRefCommonWireItems=$common firstRefFirstWireChange=$firstDiff")
                    append(" firstRefChangeRoles=${old.messages.getOrNull(common)?.role ?: "-"}:${messages.getOrNull(common)?.role ?: "-"}")
                } else {
                    append(" firstRefCommonWireItems=unavailable firstRefFirstWireChange=unavailable")
                }
            }
        }
    }

    private val runId = Random.nextLong().toULong().toString(16)

    @OptIn(ExperimentalSerializationApi::class)
    private fun fingerprint(element: JsonElement, mac: Mac): Fingerprint {
        var bytes = 0L
        val sink = object : OutputStream() {
            override fun write(b: Int) {
                mac.update(b.toByte())
                bytes++
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                mac.update(b, off, len)
                bytes += len
            }
        }
        // Encode with the same JSON format as the HTTP body, without copying large attachments.
        json.encodeToStream(JsonElement.serializer(), element, sink)
        return Fingerprint(mac.doFinal().toHexString(), bytes)
    }
}
