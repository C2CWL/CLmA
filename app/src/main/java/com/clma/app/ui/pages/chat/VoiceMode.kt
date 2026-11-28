package com.clma.app.ui.pages.chat

import com.clma.app.R
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import com.clma.ai.ui.UIMessagePart
import com.clma.asr.ASRController
import com.clma.asr.ASRProviderSetting
import com.clma.asr.providers.DashScopeASRController
import com.clma.asr.providers.VolcengineASRController
import com.clma.asr.providers.OpenAIRealtimeASRController
import com.clma.app.data.model.isBot
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.getSelectedASRProvider
import com.clma.app.data.datastore.getSelectedTTSProvider
import com.clma.app.ui.components.ui.permission.PermissionManager
import com.clma.app.ui.components.ui.permission.PermissionRecordAudio
import com.clma.app.ui.components.ui.permission.rememberPermissionState
import com.clma.app.ui.context.LocalASRState
import com.clma.app.ui.context.LocalTTSState
import com.clma.app.ui.context.LocalToaster
import com.clma.app.utils.extractQuotedContentAsText
import com.clma.app.utils.removeBracketedContent
import com.clma.app.utils.stripMarkdown
import okhttp3.OkHttpClient
import org.koin.compose.koinInject

/** Lives above adaptive drawer branches, so resizing does not recreate the voice session. */
@Composable
fun rememberVoiceModeStarter(vm: ChatVM, settings: Settings): () -> Unit {
    val conversation by vm.conversation.collectAsStateWithLifecycle()
    val bot = settings.assistants.firstOrNull { it.id == conversation.assistantId && it.isBot }
    return rememberVoiceModeStarter(
        voice = vm.voiceSession,
        settings = settings,
        botCall = bot != null,
        createBotCall = { bot?.let { vm.createBotVoiceCall(it.id, it.name) } },
        blockedByChat = {
            when {
                vm.currentChatModel.value == null -> R.string.chat_page_voice_select_model
                vm.messageQueue.value.paused && vm.messageQueue.value.messages.isNotEmpty() ->
                    R.string.chat_page_voice_resume_queue
                bot == null && vm.conversation.value.currentMessages.any { message ->
                    message.parts.any { it is UIMessagePart.Tool && it.isPending }
                } -> R.string.chat_page_voice_pending_tools
                else -> null
            }
        },
    )
}

@Composable
internal fun rememberVoiceModeStarter(
    voice: VoiceSessionController,
    settings: Settings,
    botCall: Boolean,
    createBotCall: () -> BotVoiceCall?,
    blockedByChat: () -> Int? = { null },
): () -> Unit {
    val context = LocalContext.current.applicationContext
    val client = koinInject<OkHttpClient>()
    val asr = LocalASRState.current
    val tts = LocalTTSState.current
    val toaster = LocalToaster.current
    val permission = rememberPermissionState(PermissionRecordAudio)
    PermissionManager(permission)
    val state by voice.state.collectAsStateWithLifecycle()
    val provider = settings.getSelectedASRProvider()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(voice, lifecycleOwner, provider, settings.getSelectedTTSProvider(), botCall) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) voice.stop()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            voice.stop()
        }
    }

    val start: () -> Unit = {
        val chatBlock = blockedByChat()
        val blocked = when {
            provider == null -> R.string.chat_page_voice_configure_asr
            !provider.supportsServerVadVoiceMode -> R.string.chat_page_voice_unsupported_asr
            chatBlock == R.string.chat_page_voice_select_model -> R.string.chat_page_voice_select_model
            asr.state.value.isRecording -> R.string.chat_page_voice_finish_dictation
            botCall && !tts.isAvailable.value -> R.string.bot_voice_configure_tts
            else -> chatBlock
        }
        when {
            blocked != null -> toaster.show(message = context.getString(blocked))
            !permission.allRequiredPermissionsGranted -> permission.requestPermissions()
            else -> {
                val call = createBotCall()
                if (!botCall || call != null) voice.start(
                    createAsr = { createVoiceAsr(context, client, checkNotNull(provider)) },
                    speak = if (tts.isAvailable.value) {
                        { reply ->
                            var text = reply
                            if (call == null && settings.displaySetting.ttsOnlyReadQuoted) {
                                text = text.extractQuotedContentAsText() ?: text
                            }
                            if (call == null && settings.displaySetting.ttsOnlyReadOutsideBrackets) {
                                text = text.removeBracketedContent() ?: text
                            }
                            text = text.stripMarkdown()
                            if (text.isNotBlank()) {
                                tts.speak(text)
                                // playbackState.Ended is also emitted between chunks. isSpeaking
                                // remains true until the entire synthesis/playback queue finishes.
                                combine(tts.isSpeaking, tts.error) { speaking, error ->
                                    check(error == null) { error.orEmpty() }
                                    !speaking
                                }.first { it }
                            }
                        }
                    } else null,
                    stopSpeaking = tts::stop,
                    botTurn = call?.let { it::turn },
                )
            }
        }
    }

    if (state.isActive) {
        val view = LocalView.current
        DisposableEffect(view) {
            val previous = view.keepScreenOn
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = previous }
        }
    }
    return start
}

private fun createVoiceAsr(context: Context, client: OkHttpClient, provider: ASRProviderSetting): ASRController {
    val delegate = when (provider) {
        is ASRProviderSetting.OpenAIRealtime -> {
            check(provider.apiKey.isNotBlank()) { context.getString(R.string.chat_page_voice_configure_key) }
            OpenAIRealtimeASRController(context, client, provider)
        }
        is ASRProviderSetting.DashScope -> {
            check(provider.apiKey.isNotBlank()) { context.getString(R.string.chat_page_voice_configure_key) }
            DashScopeASRController(context, client, provider)
        }
        is ASRProviderSetting.Volcengine -> {
            check(provider.apiKey.isNotBlank()) { context.getString(R.string.chat_page_voice_configure_key) }
            VolcengineASRController(context, client, provider)
        }
        else -> error(context.getString(R.string.chat_page_voice_no_endpointing))
    }
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build())
        .build()
    return object : ASRController by delegate {
        override fun start(onTranscriptChange: (String) -> Unit) {
            check(audioManager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                "Unable to acquire audio focus for the microphone. Try again later."
            }
            delegate.start(onTranscriptChange)
        }

        override fun dispose() {
            try { delegate.dispose() } finally { audioManager.abandonAudioFocusRequest(focus) }
        }
    }
}
