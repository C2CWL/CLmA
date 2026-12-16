package com.clma.tts.provider.providers

import android.content.Context
import com.clma.tts.model.AudioChunk
import com.clma.tts.model.AudioFormat
import com.clma.tts.model.TTSRequest
import com.clma.tts.provider.TTSProvider
import com.clma.tts.provider.TTSProviderSetting
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import okhttp3.Request

/** Groq's OpenAI-compatible speech endpoint; always asks for WAV. */
class GroqTTSProvider : TTSProvider<TTSProviderSetting.Groq> {
    override fun generateSpeech(
        context: Context,
        providerSetting: TTSProviderSetting.Groq,
        request: TTSRequest,
    ): Flow<AudioChunk> = flow {
        val clip = downloadClip(groqSpeechCall(providerSetting, request.text), "Groq TTS", "GroqTTS")
        emit(AudioChunk(data = clip, format = AudioFormat.WAV, isLast = true))
    }
}

internal fun groqSpeechCall(setting: TTSProviderSetting.Groq, text: String): Request =
    openAICompatibleSpeechCall(setting.baseUrl, setting.apiKey, setting.model, setting.voice, text, "wav")
