package com.clma.app.ui.hooks

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.datastore.getSelectedASRProvider
import com.clma.asr.ASRController
import com.clma.asr.ASRProviderSetting
import com.clma.asr.ASRState
import com.clma.asr.providers.DashScopeASRController
import com.clma.asr.providers.DashScopeStreamingASRController
import com.clma.asr.providers.MiMoASRController
import com.clma.asr.providers.OpenAIRealtimeASRController
import com.clma.asr.providers.StepASRController
import com.clma.asr.providers.VolcengineASRController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient
import org.koin.compose.koinInject

/** Creates the speech-recognition state and swaps its controller when the selected provider changes. */
@Composable
fun rememberCustomAsrState(): CustomAsrState {
    val context = LocalContext.current
    val settingsStore = koinInject<SettingsStore>()
    val httpClient = koinInject<OkHttpClient>()
    val settings by settingsStore.settingsFlow.collectAsStateWithLifecycle()

    val asrState = remember { CustomAsrStateImpl(context.applicationContext, httpClient) }

    DisposableEffect(settings.selectedASRProviderId, settings.asrProviders) {
        asrState.updateProvider(settings.getSelectedASRProvider())
        onDispose { }
    }

    DisposableEffect(asrState) {
        onDispose { asrState.cleanup() }
    }

    return asrState
}

interface CustomAsrState {
    val state: StateFlow<ASRState>
    fun start(onTranscriptChange: (String) -> Unit)
    fun stop()
    fun cleanup()
}

private class CustomAsrStateImpl(
    private val context: Context,
    private val httpClient: OkHttpClient,
) : CustomAsrState {
    private var controller: ASRController? = null
    private val noProviderState = MutableStateFlow(ASRState())

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        .setAcceptsDelayedFocusGain(false)
        .build()

    override val state: StateFlow<ASRState>
        get() = controller?.state ?: noProviderState

    fun updateProvider(provider: ASRProviderSetting?) {
        controller?.dispose()
        controller = provider?.toControllerOrNull()
        if (controller == null) noProviderState.value = ASRState()
    }

    /** Recording only starts when exclusive transient audio focus could be obtained. */
    override fun start(onTranscriptChange: (String) -> Unit) {
        val focus = audioManager.requestAudioFocus(focusRequest)
        if (focus == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            controller?.start(onTranscriptChange)
        }
    }

    override fun stop() {
        controller?.stop()
        releaseFocus()
    }

    override fun cleanup() {
        controller?.dispose()
        controller = null
        releaseFocus()
    }

    private fun releaseFocus() {
        audioManager.abandonAudioFocusRequest(focusRequest)
    }

    /** Builds the controller for [this] provider, or null when its API key is missing. */
    private fun ASRProviderSetting.toControllerOrNull(): ASRController? = when (this) {
        is ASRProviderSetting.OpenAIRealtime ->
            if (apiKey.isBlank()) null else OpenAIRealtimeASRController(context, httpClient, this)

        is ASRProviderSetting.DashScope ->
            if (apiKey.isBlank()) null else DashScopeASRController(context, httpClient, this)

        is ASRProviderSetting.Volcengine ->
            if (apiKey.isBlank()) null else VolcengineASRController(context, httpClient, this)

        is ASRProviderSetting.MiMo ->
            if (apiKey.isBlank()) null else MiMoASRController(context, httpClient, this)

        is ASRProviderSetting.Step ->
            if (apiKey.isBlank()) null else StepASRController(context, httpClient, this)

        is ASRProviderSetting.DashScopeStreaming ->
            if (apiKey.isBlank()) null else DashScopeStreamingASRController(context, httpClient, this)
    }
}
