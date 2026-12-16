package com.clma.asr.providers

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Base64

// Pieces shared by engines that speak the OpenAI Realtime transcription event protocol.

/** A server event of the realtime transcription protocol, reduced to what CLmA uses. */
internal sealed interface RealtimeEvent {
    data class SpeechStarted(val itemId: String) : RealtimeEvent
    data class SpeechStopped(val itemId: String) : RealtimeEvent
    data class Delta(val itemId: String, val text: String) : RealtimeEvent
    data class Completed(val itemId: String, val transcript: String) : RealtimeEvent
    /** Live preview: confirmed [text] plus not-yet-stable tail; replaces the item's draft. */
    data class Preview(val itemId: String, val text: String) : RealtimeEvent
    /** Recognition of one item failed; the session itself may continue. */
    data class TranscriptionFailed(val itemId: String, val message: String) : RealtimeEvent
    /** Protocol-level error for the whole session. */
    data class ServerError(val message: String) : RealtimeEvent
    /** The server finished the session after a session.finish request. */
    data object SessionFinished : RealtimeEvent
    data class Other(val type: String, val raw: JsonObject) : RealtimeEvent
}

/**
 * Parses one text frame; null when it is not a JSON object. Missing item ids become "" for VAD
 * events and "default" for transcript events; the completed transcript is trimmed.
 */
internal fun parseRealtimeEvent(frame: String): RealtimeEvent? {
    val root = runCatching { Json.parseToJsonElement(frame) as? JsonObject }.getOrNull() ?: return null
    fun text(key: String, obj: JsonObject = root): String? =
        (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    fun errorMessage(fallback: String): String =
        (root["error"] as? JsonObject)?.let { text("message", it) } ?: fallback
    return when (val type = text("type").orEmpty()) {
        "input_audio_buffer.speech_started" -> RealtimeEvent.SpeechStarted(text("item_id").orEmpty())
        "input_audio_buffer.speech_stopped" -> RealtimeEvent.SpeechStopped(text("item_id").orEmpty())
        "conversation.item.input_audio_transcription.delta" ->
            RealtimeEvent.Delta(text("item_id") ?: "default", text("delta").orEmpty())
        "conversation.item.input_audio_transcription.completed" ->
            RealtimeEvent.Completed(text("item_id") ?: "default", text("transcript").orEmpty().trim())
        "conversation.item.input_audio_transcription.text" ->
            RealtimeEvent.Preview(text("item_id") ?: "default", text("text").orEmpty() + text("stash").orEmpty())
        "conversation.item.input_audio_transcription.failed" ->
            RealtimeEvent.TranscriptionFailed(text("item_id") ?: "default", errorMessage("ASR transcription failed"))
        "error" -> RealtimeEvent.ServerError(errorMessage("ASR realtime error"))
        "session.finished" -> RealtimeEvent.SessionFinished
        else -> RealtimeEvent.Other(type, root)
    }
}

/** input_audio_buffer.append carrying the first [length] bytes of [pcm] as base64. */
internal fun realtimeAudioAppend(pcm: ByteArray, length: Int, eventId: String? = null): String = buildJsonObject {
    if (eventId != null) put("event_id", eventId)
    put("type", "input_audio_buffer.append")
    put("audio", Base64.getEncoder().encodeToString(pcm.copyOf(length)))
}.toString()

/**
 * Running transcript: finished utterances in arrival order, then in-progress drafts in the order
 * they started, blank parts skipped, joined with single spaces.
 */
internal class RealtimeTranscriptBook {
    private val finished = mutableListOf<String>()
    private val drafts = LinkedHashMap<String, String>()

    @Synchronized
    fun reset() {
        finished.clear()
        drafts.clear()
    }

    @Synchronized
    fun addDelta(itemId: String, delta: String): String {
        drafts[itemId] = drafts[itemId].orEmpty() + delta
        return joined()
    }

    @Synchronized
    fun setDraft(itemId: String, text: String): String {
        drafts[itemId] = text
        return joined()
    }

    @Synchronized
    fun dropDraft(itemId: String): String {
        drafts.remove(itemId)
        return joined()
    }

    @Synchronized
    fun complete(itemId: String, transcript: String): String {
        drafts.remove(itemId)
        if (transcript.isNotEmpty()) finished += transcript
        return joined()
    }

    private fun joined(): String = (finished + drafts.values).filter { it.isNotBlank() }.joinToString(" ")
}
