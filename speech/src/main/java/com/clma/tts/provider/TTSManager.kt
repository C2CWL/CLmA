package com.clma.tts.provider

import android.content.Context
import com.clma.tts.model.AudioChunk
import com.clma.tts.model.TTSRequest
import com.clma.tts.provider.providers.ElevenLabsTTSProvider
import com.clma.tts.provider.providers.FishAudioTTSProvider
import com.clma.tts.provider.providers.GeminiTTSProvider
import com.clma.tts.provider.providers.GroqTTSProvider
import com.clma.tts.provider.providers.MiMoTTSProvider
import com.clma.tts.provider.providers.MiniMaxTTSProvider
import com.clma.tts.provider.providers.OpenAITTSProvider
import com.clma.tts.provider.providers.QwenTTSProvider
import com.clma.tts.provider.providers.StepTTSProvider
import com.clma.tts.provider.providers.SystemTTSProvider
import com.clma.tts.provider.providers.VolcengineTTSProvider
import com.clma.tts.provider.providers.XAITTSProvider
import kotlinx.coroutines.flow.Flow

/** Routes a speech request to the vendor implementation matching the setting's type. */
class TTSManager(private val context: Context) {
    private val system by lazy { SystemTTSProvider() }
    private val gemini by lazy { GeminiTTSProvider() }
    private val miniMax by lazy { MiniMaxTTSProvider() }
    private val qwen by lazy { QwenTTSProvider() }
    private val miMo by lazy { MiMoTTSProvider() }
    private val step by lazy { StepTTSProvider() }
    private val volcengine by lazy { VolcengineTTSProvider() }
    private val openAI = OpenAITTSProvider()
    private val groq = GroqTTSProvider()
    private val xai = XAITTSProvider()
    private val elevenLabs = ElevenLabsTTSProvider()
    private val fishAudio = FishAudioTTSProvider()

    fun generateSpeech(
        providerSetting: TTSProviderSetting,
        request: TTSRequest,
    ): Flow<AudioChunk> = when (val s = providerSetting) {
        is TTSProviderSetting.SystemTTS -> system.generateSpeech(context, s, request)
        is TTSProviderSetting.OpenAI -> openAI.generateSpeech(context, s, request)
        is TTSProviderSetting.Groq -> groq.generateSpeech(context, s, request)
        is TTSProviderSetting.XAI -> xai.generateSpeech(context, s, request)
        is TTSProviderSetting.ElevenLabs -> elevenLabs.generateSpeech(context, s, request)
        is TTSProviderSetting.FishAudio -> fishAudio.generateSpeech(context, s, request)
        is TTSProviderSetting.Gemini -> gemini.generateSpeech(context, s, request)
        is TTSProviderSetting.MiniMax -> miniMax.generateSpeech(context, s, request)
        is TTSProviderSetting.Qwen -> qwen.generateSpeech(context, s, request)
        is TTSProviderSetting.MiMo -> miMo.generateSpeech(context, s, request)
        is TTSProviderSetting.Step -> step.generateSpeech(context, s, request)
        is TTSProviderSetting.Volcengine -> volcengine.generateSpeech(context, s, request)
    }
}
