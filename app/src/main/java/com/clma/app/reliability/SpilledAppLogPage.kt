package com.clma.app.reliability

import com.clma.app.data.ai.ContextCompactionPlanner
import com.clma.app.data.ai.tools.truncateToolResult
import com.clma.app.data.secrets.SecretVaultRegistry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val INLINE_LOG_PREVIEW_TOKENS = 480

/** Spill an already redacted log page before it enters chat history. Keep its live-log cursor. */
internal fun spillAppLogPage(
    response: String,
    file: String,
    maxTokens: Int?,
    spill: (String) -> Boolean,
): String? {
    val page = runCatching { Json.parseToJsonElement(response) as? JsonObject }.getOrNull() ?: return null
    val decodedText = (page["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
    // Decoding JSON can expose a value that did not match the serialized-text redactor.
    val text = SecretVaultRegistry.redact(decodedText)
    // A lower configured per-result budget still goes through the existing generic gate,
    // which also accounts for the response envelope and any additional parts.
    if (maxTokens != null && maxTokens in 1..INLINE_LOG_PREVIEW_TOKENS) return null
    val preview = truncateToolResult(text, INLINE_LOG_PREVIEW_TOKENS)
    if (!preview.truncated) return null
    val rendered = buildJsonObject {
        page.forEach { (key, value) -> put(key, if (key == "text") JsonPrimitive(preview.text) else value) }
        put("spilled_file", file)
        put("notice", "Full output saved to: /tool_outputs/$file. The text is a preview of this page. " +
            "Use tool_output_read with file, pattern, and max_chars=2000 to inspect it; " +
            "next_start_index continues the live log after this page.")
    }.toString()
    // Avoid replacing a barely-over-limit result with a larger envelope, or bypassing
    // a configured budget due to JSON escaping and the additional spill metadata.
    val proposedTokens = ContextCompactionPlanner.estimateTokens(rendered)
    val originalTokens = ContextCompactionPlanner.estimateTokens(response)
    if (proposedTokens >= originalTokens || (maxTokens != null && maxTokens > 0 && proposedTokens > maxTokens)) {
        return null
    }
    return rendered.takeIf { spill(text) }
}
