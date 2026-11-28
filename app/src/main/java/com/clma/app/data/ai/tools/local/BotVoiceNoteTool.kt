// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/host/reply-voice-notes.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.ai.tools.local

import android.content.Context
import android.net.Uri
import com.clma.ai.core.InputSchema
import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import com.clma.app.R
import com.clma.app.data.files.FileFolders
import com.clma.app.utils.stripMarkdown
import com.clma.tts.controller.TtsChunk
import com.clma.tts.controller.TtsSynthesizer
import com.clma.tts.controller.containerAudioBytes
import com.clma.tts.model.AudioFormat
import com.clma.tts.provider.TTSProviderSetting
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

internal const val BOT_VOICE_NOTE_TOOL = "send_voice_note"

internal fun botVoiceNoteTool(
    context: Context,
    synthesizer: TtsSynthesizer,
    provider: TTSProviderSetting,
): Tool = Tool(
    name = BOT_VOICE_NOTE_TOOL,
    description = "Attach a playable voice note to this reply using the configured speech provider. " +
        "Supply up to 1000 characters of plain text and also include the result in your written reply.",
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("text", buildJsonObject { put("type", "string") })
            },
            required = listOf("text"),
        )
    },
    execute = { arguments ->
        val text = arguments.jsonObject["text"]?.jsonPrimitive?.contentOrNull.orEmpty().stripMarkdown().trim()
        require(text.isNotBlank() && text.length <= 1000) {
            context.getString(R.string.bot_voice_note_text_length)
        }
        val clip = synthesizer.synthesize(provider, TtsChunk(index = 0, text = text))
        check(clip.audioData.isNotEmpty()) { context.getString(R.string.bot_voice_note_empty_audio) }
        val extension = when (clip.format) {
            AudioFormat.PCM -> "wav"
            AudioFormat.OPUS -> "ogg"
            else -> clip.format.name.lowercase(Locale.ROOT)
        }
        val name = "voice-${UUID.randomUUID()}.$extension"
        val file = File(context.filesDir, "${FileFolders.TOOL_OUTPUTS}/$name")
        withContext(Dispatchers.IO) {
            file.parentFile?.mkdirs()
            try {
                file.writeBytes(clip.containerAudioBytes())
            } catch (e: Exception) {
                file.delete()
                throw e
            }
        }
        listOf(
            UIMessagePart.Text("""{"success":true}"""),
            UIMessagePart.Document(Uri.fromFile(file).toString(), name, if (extension == "mp3") "audio/mpeg" else "audio/$extension"),
        )
    },
)
