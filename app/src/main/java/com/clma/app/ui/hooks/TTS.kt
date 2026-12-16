package com.clma.app.ui.hooks

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.datastore.getSelectedTTSProvider
import com.clma.app.utils.stripMarkdown
import com.clma.tts.controller.TtsController
import com.clma.tts.model.PlaybackState
import com.clma.tts.provider.TTSManager
import com.clma.tts.provider.TTSProviderSetting
import kotlinx.coroutines.flow.StateFlow
import org.koin.compose.koinInject
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

private const val TTS_LOG_TAG = "CustomTtsState"

/** Creates the app-wide TTS state and keeps it bound to the selected provider and speed. */
@Composable
fun rememberCustomTtsState(): CustomTtsState {
    val context = LocalContext.current
    val settingsStore = koinInject<SettingsStore>()
    val settings by settingsStore.settingsFlow.collectAsStateWithLifecycle()

    val ttsState = remember { CustomTtsStateImpl(context.applicationContext) }

    DisposableEffect(
        settings.selectedTTSProviderId,
        settings.ttsProviders,
        settings.defaultTTSPlaybackSpeed,
    ) {
        ttsState.updateProvider(settings.getSelectedTTSProvider())
        ttsState.setSpeed(settings.defaultTTSPlaybackSpeed)
        onDispose { }
    }

    DisposableEffect(ttsState) {
        onDispose { ttsState.cleanup() }
    }

    return ttsState
}

/** Playback controls for reading messages aloud with the user-configured TTS provider. */
interface CustomTtsState {
    val isAvailable: StateFlow<Boolean>
    val isSpeaking: StateFlow<Boolean>
    val error: StateFlow<String?>
    val currentChunk: StateFlow<Int>
    val totalChunks: StateFlow<Int>
    val playbackState: StateFlow<PlaybackState>

    /** Reads [text] aloud (Markdown markup removed first). Long texts are split into chunks. */
    fun speak(text: String, flushCalled: Boolean = true)

    fun stop()

    fun pause()

    fun resume()

    fun skipNext()

    fun fastForward(ms: Long = 5_000)

    fun setSpeed(speed: Float)

    fun cleanup()
}

private class CustomTtsStateImpl(
    context: Context,
) : CustomTtsState, KoinComponent {

    private val ttsManager: TTSManager by inject()
    private val controller: TtsController by lazy { TtsController(context, ttsManager) }

    override val isAvailable: StateFlow<Boolean> get() = controller.isAvailable
    override val isSpeaking: StateFlow<Boolean> get() = controller.isSpeaking
    override val error: StateFlow<String?> get() = controller.error
    override val currentChunk: StateFlow<Int> get() = controller.currentChunk
    override val totalChunks: StateFlow<Int> get() = controller.totalChunks
    override val playbackState: StateFlow<PlaybackState> get() = controller.playbackState

    fun updateProvider(provider: TTSProviderSetting?) {
        controller.setProvider(provider)
    }

    override fun speak(text: String, flushCalled: Boolean) {
        controller.speak(text.stripMarkdown(), flushCalled)
    }

    override fun stop() = controller.stop()

    override fun pause() {
        controller.pause()
        Log.d(TTS_LOG_TAG, "TTS paused")
    }

    override fun resume() {
        controller.resume()
        Log.d(TTS_LOG_TAG, "TTS resumed")
    }

    override fun skipNext() = controller.skipNext()

    override fun fastForward(ms: Long) = controller.fastForward(ms)

    override fun setSpeed(speed: Float) = controller.setSpeed(speed)

    override fun cleanup() {
        controller.dispose()
    }
}
