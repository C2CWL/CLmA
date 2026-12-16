package com.clma.tts.controller

import android.content.Context
import android.util.Log
import com.clma.tts.model.PlaybackState
import com.clma.tts.model.PlaybackStatus
import com.clma.tts.model.TTSResponse
import com.clma.tts.provider.TTSManager
import com.clma.tts.provider.TTSProviderSetting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

private const val LOG_TAG = "TtsController"
private const val SYNTHESIS_ATTEMPTS = 2
private const val LOOKAHEAD = 2
private const val GAP_BETWEEN_CHUNKS_MS = 120L
private const val PAUSE_POLL_MS = 80L
private const val NO_PROVIDER = "No TTS provider selected"

/**
 * Read-aloud engine used by the app.
 *
 * Text is cut into chunks, chunks are played strictly in order, and the next [LOOKAHEAD] chunks
 * are synthesized in the background while the current one plays. A failed synthesis is retried
 * once; if it still fails the error is published and that chunk is skipped. Each chunk's audio is
 * dropped from memory once it has been played.
 */
class TtsController(
    context: Context,
    private val ttsManager: TTSManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val chunker = TextChunker(maxChunkLength = 160)
    private val synthesizer = TtsSynthesizer(ttsManager)
    private val player = AudioPlayer(context)

    private var provider: TTSProviderSetting? = null
    private var worker: Job? = null
    private var paused = false

    /** Chunks still waiting to be played, in order. */
    private val pending = ConcurrentLinkedQueue<TtsChunk>()
    /** Every chunk of the current session; list position equals [TtsChunk.index]. */
    private val session = mutableListOf<TtsChunk>()
    private val clips = ConcurrentHashMap<UUID, Deferred<TTSResponse>>()

    private val _isAvailable = MutableStateFlow(false)
    val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    /** 1-based number of the chunk being handled; 0 before the first one. */
    private val _currentChunk = MutableStateFlow(0)
    val currentChunk: StateFlow<Int> = _currentChunk.asStateFlow()

    /** Chunks left, counting the current one. */
    private val _totalChunks = MutableStateFlow(0)
    val totalChunks: StateFlow<Int> = _totalChunks.asStateFlow()

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    init {
        // The player's own state plus chunk progress; always Idle while no engine is selected.
        scope.launch {
            player.playbackState.collectLatest { fromPlayer ->
                _playbackState.value = fromPlayer.copy(
                    status = if (_isAvailable.value) fromPlayer.status else PlaybackStatus.Idle,
                    currentChunkIndex = _currentChunk.value,
                    totalChunks = _totalChunks.value,
                )
            }
        }
    }

    /** Selects the speech engine; null disables read-aloud and stops anything playing. */
    fun setProvider(provider: TTSProviderSetting?) {
        this.provider = provider
        _isAvailable.value = provider != null
        if (provider == null) stop()
    }

    /**
     * Speaks [text]. With [flush] the current session is discarded first; without it the new
     * chunks are appended after whatever is still queued.
     */
    fun speak(text: String, flush: Boolean = true) {
        if (text.isBlank()) return
        if (provider == null) {
            _error.value = NO_PROVIDER
            return
        }
        val fresh = chunker.split(text)
        if (fresh.isEmpty()) return

        val added = if (flush) {
            stop()
            fresh
        } else {
            val offset = session.size.takeIf { it > 0 }?.let { session.last().index + 1 } ?: 0
            fresh.map { it.copy(index = it.index + offset) }
        }
        session += added
        pending += added

        _totalChunks.value = pending.size
        _error.value = null
        _playbackState.update {
            it.copy(
                status = PlaybackStatus.Buffering,
                currentChunkIndex = _currentChunk.value,
                totalChunks = _totalChunks.value,
            )
        }
        if (worker?.isActive != true) startWorker()
    }

    fun pause() {
        paused = true
        player.pause()
        _playbackState.update { it.copy(status = PlaybackStatus.Paused) }
    }

    fun resume() {
        paused = false
        player.resume()
        _playbackState.update { it.copy(status = PlaybackStatus.Playing) }
    }

    /** Seeks forward inside the clip that is playing. */
    fun fastForward(ms: Long = 5_000) = player.seekBy(ms)

    fun setSpeed(speed: Float) = player.setSpeed(speed)

    /** Drops the next queued chunk without interrupting the one playing now. */
    fun skipNext() {
        val dropped = pending.poll() ?: return
        clips.remove(dropped.id)
        _totalChunks.value = pending.size
    }

    /** Stops playback and forgets the whole session. The selected engine stays. */
    fun stop() {
        worker?.cancel()
        player.stop()
        player.clear()
        paused = false
        pending.clear()
        session.clear()
        clips.values.forEach { it.cancel(CancellationException("Stopped")) }
        clips.clear()
        _isSpeaking.value = false
        _currentChunk.value = 0
        _totalChunks.value = 0
        _playbackState.value = PlaybackState(status = PlaybackStatus.Idle)
    }

    /** Stops and releases the player; the controller cannot be used afterwards. */
    fun dispose() {
        stop()
        scope.cancel()
        player.release()
    }

    private fun startWorker() {
        val engine = provider ?: run {
            _error.value = NO_PROVIDER
            return
        }
        worker = scope.launch {
            _isSpeaking.value = true
            var finished = _currentChunk.value
            try {
                while (isActive) {
                    if (paused) {
                        delay(PAUSE_POLL_MS)
                        continue
                    }
                    val chunk = pending.poll() ?: break
                    showProgress(current = finished + 1, remaining = pending.size + 1)
                    prefetchAfter(chunk.index, engine)
                    val clip = clipFor(chunk, engine)
                    if (clip != null) {
                        playOnce(chunk, clip)
                        if (pending.isNotEmpty()) delay(GAP_BETWEEN_CHUNKS_MS)
                    }
                    finished++
                }
            } finally {
                _isSpeaking.value = false
                if (pending.isEmpty()) _playbackState.update { it.copy(status = PlaybackStatus.Ended) }
            }
        }
    }

    private fun showProgress(current: Int, remaining: Int) {
        _currentChunk.value = current
        _totalChunks.value = remaining
        _playbackState.update { it.copy(currentChunkIndex = current, totalChunks = remaining) }
    }

    /** The chunk's audio, or null (with the error published) when synthesis kept failing. */
    private suspend fun clipFor(chunk: TtsChunk, engine: TTSProviderSetting): TTSResponse? = try {
        awaitWithRetry(clips, chunk.id, SYNTHESIS_ATTEMPTS) { synthesisOf(chunk, engine) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(LOG_TAG, "Synthesis error", e)
        _error.value = e.message ?: "TTS synthesis error"
        null
    }

    private suspend fun playOnce(chunk: TtsChunk, clip: TTSResponse) {
        try {
            player.play(clip)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(LOG_TAG, "Playback error", e)
            _error.value = e.message ?: "Audio playback error"
        } finally {
            clips.remove(chunk.id)
        }
    }

    /** Starts background synthesis for the next few chunks; failures surface later via [clipFor]. */
    private fun prefetchAfter(index: Int, engine: TTSProviderSetting) {
        val upcoming = session.subList(
            (index + 1).coerceAtMost(session.size),
            (index + 1 + LOOKAHEAD).coerceAtMost(session.size),
        ).toList()
        for (chunk in upcoming) clips.computeIfAbsent(chunk.id) { synthesisOf(chunk, engine) }
    }

    private fun synthesisOf(chunk: TtsChunk, engine: TTSProviderSetting): Deferred<TTSResponse> =
        scope.async(Dispatchers.IO) { synthesizer.synthesize(engine, chunk) }
}
