package com.clma.app.data.ai

import androidx.collection.LruCache
import com.clma.ai.core.MessageRole
import com.clma.ai.provider.TOOL_OUTPUT_PROJECTION_MARKER
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.ai.tools.toolOutputPreview
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.security.MessageDigest
import kotlin.uuid.Uuid

/** Request-only projection adapted from moxw (AGPL-3.0, 81bbb7e). */
internal class MicroCompaction {
    data class Projection(val messages: List<UIMessage>, val newResults: Int)
    data class RecentOutputPressure(val reductionTokens: Long, val reductionBytes: Long = 0L)

    private data class Key(val messageId: Uuid, val part: Int, val callId: String)
    private data class Saved(val digest: String, val file: String, val notice: String)
    private data class Slot(val message: Int, val part: Int, val tool: UIMessagePart.Tool, val key: Key)

    // The originals stay in chat history. Keep only digests and references in memory.
    private val saved = LruCache<Key, Saved>(512)

    @Synchronized
    fun project(
        messages: List<UIMessage>,
        inputBudget: Long?,
        isReadable: (String) -> Boolean = { true },
        recoverFromOverflow: Boolean = false,
        trimPriorTurnOutputs: Boolean = false,
        thresholdReached: Boolean = false,
        recentOutputPressure: RecentOutputPressure? = null,
        redactPreview: ((String) -> String)? = null,
        spill: (String, String) -> String?,
    ): Projection {
        val slots = buildList {
            messages.forEachIndexed { m, message ->
                message.parts.forEachIndexed { p, part ->
                    if (part is UIMessagePart.Tool && part.isExecuted) {
                        add(Slot(m, p, part, Key(message.id, p, part.toolCallId)))
                    }
                }
            }
        }
        if (slots.isEmpty()) return Projection(messages, 0)

        val replacements = mutableMapOf<Int, MutableMap<Int, UIMessagePart.Tool>>()
        fun replace(slot: Slot, notice: String) {
            replacements.getOrPut(slot.message) { mutableMapOf() }[slot.part] =
                slot.tool.copy(output = listOf(UIMessagePart.Text(notice)))
        }
        fun applyReplacements(): List<UIMessage> = if (replacements.isEmpty()) messages else
            messages.mapIndexed { m, message ->
                val parts = replacements[m] ?: return@mapIndexed message
                message.copy(parts = message.parts.mapIndexed { p, part -> parts[p] ?: part })
            }

        // A giant recent result already projected at the threshold must stay projected on
        // later steps, even while it is still among the most recent tool calls.
        val unprojected = slots.filter { slot ->
            val previous = saved[slot.key]
            val text = if (previous != null) eligibleText(slot.tool) else null
            if (previous != null && text != null && digest(text) == previous.digest && isReadable(previous.file)) {
                replace(slot, previous.notice)
                false
            } else true
        }
        val projected = applyReplacements()
        if (unprojected.isEmpty()) return Projection(projected, 0)
        val underPressure = recoverFromOverflow || thresholdReached || recentOutputPressure != null || (inputBudget != null &&
            ContextBudgetPlanner.estimateContextTokens(projected).toLong() >= inputBudget)
        val recent = if (recoverFromOverflow) emptySet() else slots.takeLast(KEEP_RECENT).toSet()
        val older = unprojected.filterNot { it in recent }
        val candidates = if (underPressure) {
            older
        } else if (trimPriorTurnOutputs) {
            val userIndex = messages.indexOfLast { it.role == MessageRole.USER && !it.isSynthetic }
            older.takeWhile { it.message < userIndex }
        } else {
            return Projection(projected, 0)
        }
        val eligible = candidates.mapNotNull { slot ->
            val text = eligibleText(slot.tool) ?: return@mapNotNull null
            val tokens = ContextBudgetPlanner.estimateTextTokens(text)
            if (tokens < MIN_RESULT_TOKENS) null else Triple(slot, text, tokens)
        }
        if (!underPressure && eligible.sumOf { (_, _, tokens) -> tokens } < MIN_PRIOR_TURN_OUTPUT_TOKENS) {
            return Projection(projected, 0)
        }

        // Rewrite eligible history as a batch. Early trimming happens at a user-turn boundary,
        // never one result at a time as it leaves the recent tail in a warm tool loop.
        var newResults = 0
        var estimatedReduction = 0L
        var estimatedBytesSaved = 0L
        fun stillOverBudget() = recentOutputPressure?.let {
            estimatedReduction < it.reductionTokens || estimatedBytesSaved < it.reductionBytes
        } ?: true
        fun saveAndReplace(slot: Slot, text: String, tokens: Long, preview: String = "") {
            val digest = digest(text)
            val file = spill("micro-$digest", text) ?: return
            if (!isReadable(file)) return
            val notice = "$TOOL_OUTPUT_PROJECTION_MARKER Saved tool result (~$tokens tokens). " +
                "Read its saved text with tool_output_read(file = \"$file\", offset = 1, limit = 200, max_chars = 2000)." +
                if (preview.isBlank()) "" else "\nPreview:\n$preview"
            val tokensSaved = tokens - ContextBudgetPlanner.estimateTextTokens(notice)
            if (tokensSaved <= 0) return
            estimatedBytesSaved += (PreSendContextGuard.utf8Bytes(text) - PreSendContextGuard.utf8Bytes(notice))
                .coerceAtLeast(0L)
            estimatedReduction += tokensSaved
            saved.put(slot.key, Saved(digest, file, notice))
            replace(slot, notice)
            newResults++
        }
        for ((slot, text, tokens) in eligible) {
            if (!stillOverBudget()) break
            saveAndReplace(slot, text, tokens)
        }

        // Leave the recent tail intact unless older results cannot close the deficit. A batch
        // of medium results can be as expensive as one giant result. Save the biggest first,
        // keep a bounded preview and stop as soon as there is enough estimated headroom.
        if (recentOutputPressure != null && redactPreview != null && stillOverBudget()) {
            val candidatesBySize = unprojected.asSequence().filter { it in recent }.mapNotNull { slot ->
                val text = eligibleText(slot.tool) ?: return@mapNotNull null
                val tokens = ContextBudgetPlanner.estimateTextTokens(text)
                if (tokens < MIN_RESULT_TOKENS) null else Triple(slot, text, tokens)
            }.sortedByDescending { it.third }
            for ((slot, text, tokens) in candidatesBySize) {
                if (!stillOverBudget()) break
                val preview = toolOutputPreview(redactPreview(text), MAX_RECENT_PREVIEW_CHARS)
                saveAndReplace(slot, text, tokens, preview)
            }
        }
        return Projection(if (newResults == 0) projected else applyReplacements(), newResults)
    }

    private fun eligibleText(tool: UIMessagePart.Tool): String? {
        val parts = tool.output.filterIsInstance<UIMessagePart.Text>()
        if (parts.size != tool.output.size || parts.any { part ->
            val text = part.text.trimStart()
            text.startsWith(TOOL_OUTPUT_PROJECTION_MARKER) || text.startsWith("[Tool output truncated") ||
                (text.startsWith('{') && runCatching {
                    (Json.parseToJsonElement(text) as? JsonObject)?.let {
                        "error" in it || "spilled_file" in it
                    } == true
                }.getOrDefault(false))
        }) return null
        return parts.joinToString("\n") { it.text }
    }

    private fun digest(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        .take(24).joinToString("") { "%02x".format(it) }

    companion object {
        fun requestPressure(
            tokens: Int, bytes: Long, trigger: Int?, inputCapacity: Int?, maxBytes: Long,
        ): RecentOutputPressure? {
            val target = when {
                trigger != null && tokens >= trigger -> trigger
                PreSendContextGuard.projectedLimitExceeded(tokens, inputCapacity) -> inputCapacity
                else -> null
            }
            val tokenDeficit = target?.let { tokens.toLong() - it + 1 } ?: 0L
            val byteDeficit = (bytes - maxBytes).coerceAtLeast(0L)
            return if (tokenDeficit > 0 || byteDeficit > 0) RecentOutputPressure(tokenDeficit, byteDeficit) else null
        }

        private const val KEEP_RECENT = 6
        private const val MAX_RECENT_PREVIEW_CHARS = 600
        private const val MIN_RESULT_TOKENS = 600L
        // Small reductions aren't worth rewriting a potentially warm prefix at a turn boundary.
        private const val MIN_PRIOR_TURN_OUTPUT_TOKENS = 16_000L

        // Leave room for tool schemas and estimation error, as well as an explicit
        // output allowance when configured. Unknown windows must not trigger a batch.
        fun inputBudget(contextLength: Int?, maxOutputTokens: Int?): Long? = contextLength
            ?.takeIf { it > 0 }
            ?.toLong()
            ?.let { minOf(it * 80 / 100, it - (maxOutputTokens ?: 0).coerceAtLeast(0)).coerceAtLeast(1) }
    }
}
