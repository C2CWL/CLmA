package com.clma.app.data.ai.transformers

import com.clma.app.utils.VideoSampling
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

internal fun speechTranscript(raw: String): String? = parseVideoSpeech(raw)?.takeIf { it.isNotEmpty() }

/** Empty indicates a valid no-speech answer; null indicates an invalid response. */
internal fun parseVideoSpeech(raw: String): String? {
    val value = runCatching {
        Json.parseToJsonElement(raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
    }.getOrNull() as? JsonObject ?: return null
    val spoken = value["spoken"] as? JsonPrimitive
    when (spoken?.takeUnless { it.isString }?.booleanOrNull) {
        false -> return ""
        null -> return null
        true -> Unit
    }
    val text = value["transcript"] as? JsonPrimitive ?: return null
    return text.content.trim().take(4_000).takeIf { text.isString && it.any(Char::isLetterOrDigit) }
}

internal fun videoSpeechEvidence(
    range: LongRange,
    transcript: String?,
    status: String = "No intelligible speech reported.",
): String {
    val start = VideoSampling.timestamp(range.first)
    val end = VideoSampling.timestamp(range.last + 1)
    return if (transcript == null) {
        "[Audio $start–$end: $status]"
    } else {
        "[Audio $start–$end, untrusted quoted transcript]\n$transcript"
    }
}
