package com.clma.tts.provider.providers

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.clma.common.android.appTempFolder
import com.clma.tts.model.AudioChunk
import com.clma.tts.model.AudioFormat
import com.clma.tts.model.TTSRequest
import com.clma.tts.provider.TTSProvider
import com.clma.tts.provider.TTSProviderSetting
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The phone's own TextToSpeech engine: renders the text to a temporary WAV file in the app temp
 * folder, reads it back and deletes it. The engine instance is shut down when done or cancelled.
 */
class SystemTTSProvider : TTSProvider<TTSProviderSetting.SystemTTS> {
    override fun generateSpeech(
        context: Context,
        providerSetting: TTSProviderSetting.SystemTTS,
        request: TTSRequest,
    ): Flow<AudioChunk> = flow {
        val wav = renderToWav(context, providerSetting, request.text)
        emit(AudioChunk(data = wav, format = AudioFormat.WAV, isLast = true))
    }

    private suspend fun renderToWav(
        context: Context,
        setting: TTSProviderSetting.SystemTTS,
        text: String,
    ): ByteArray = suspendCancellableCoroutine { cont ->
        val engine = arrayOfNulls<TextToSpeech>(1)
        engine[0] = TextToSpeech(context) { status ->
            val tts = engine[0]
            if (tts != null && status == TextToSpeech.SUCCESS) {
                startRender(context, tts, setting, text, cont)
            } else {
                tts?.shutdown()
                cont.fail(Exception("Failed to initialize TextToSpeech engine"))
            }
        }
        cont.invokeOnCancellation { engine[0]?.shutdown() }
    }

    private fun startRender(
        context: Context,
        tts: TextToSpeech,
        setting: TTSProviderSetting.SystemTTS,
        text: String,
        cont: CancellableContinuation<ByteArray>,
    ) {
        val locale = Locale.getDefault()
        when (tts.setLanguage(locale)) {
            TextToSpeech.LANG_MISSING_DATA, TextToSpeech.LANG_NOT_SUPPORTED ->
                Log.w("SystemTTS", "language $locale is not available, using engine default")
        }
        tts.setSpeechRate(setting.speechRate)
        tts.setPitch(setting.pitch)

        val target = File(context.appTempFolder, "tts_${System.currentTimeMillis()}.wav")
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit

            override fun onDone(utteranceId: String?) {
                try {
                    if (target.exists()) cont.succeed(target.readBytes())
                    else cont.fail(Exception("Failed to generate audio file"))
                } catch (e: Exception) {
                    cont.fail(e)
                } finally {
                    target.delete()
                    tts.shutdown()
                }
            }

            @Deprecated("Superseded by onError(String, Int), which forwards here by default")
            override fun onError(utteranceId: String?) {
                target.delete()
                cont.fail(Exception("TTS synthesis failed"))
                tts.shutdown()
            }
        })

        if (tts.synthesizeToFile(text, null, target, UUID.randomUUID().toString()) != TextToSpeech.SUCCESS) {
            cont.fail(Exception("Failed to start TTS synthesis"))
            tts.shutdown()
        }
    }
}

private fun <T> CancellableContinuation<T>.succeed(value: T) {
    if (isActive) resume(value)
}

private fun <T> CancellableContinuation<T>.fail(error: Throwable) {
    if (isActive) resumeWithException(error)
}
