package com.clma.tts.controller

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.clma.tts.model.PlaybackState
import com.clma.tts.model.PlaybackStatus
import com.clma.tts.model.TTSResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val POSITION_TICK_MS = 100L

/**
 * Plays synthesized clips from memory with ExoPlayer and reports progress as [PlaybackState].
 * [play] suspends until the clip ends, fails with the player error, or is cancelled (which stops
 * playback). While playing, position is refreshed every 100 ms.
 */
class AudioPlayer(context: Context) {
    private val exo = ExoPlayer.Builder(context).build()
    private val ui = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ticker: Job? = null

    private val state = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = state.asStateFlow()

    fun pause() = exo.pause()
    fun resume() = exo.play()
    fun stop() = exo.stop()
    fun clear() = exo.clearMediaItems()
    fun release() = exo.release()
    fun seekBy(ms: Long) = exo.seekTo(exo.currentPosition + ms)

    fun setSpeed(speed: Float) {
        exo.playbackParameters = PlaybackParameters(speed)
        state.update { it.copy(speed = speed) }
    }

    @OptIn(UnstableApi::class)
    suspend fun play(response: TTSResponse) {
        val clip = response.containerAudioBytes()
        suspendCancellableCoroutine<Unit> { cont ->
            val source = ProgressiveMediaSource.Factory(DataSource.Factory { ByteArrayDataSource(clip) })
                .createMediaSource(MediaItem.fromUri(Uri.EMPTY))
            exo.setMediaSource(source)
            exo.prepare()
            exo.play()
            state.update {
                it.copy(
                    status = PlaybackStatus.Buffering,
                    positionMs = 0L,
                    durationMs = response.duration?.let { seconds -> (seconds * 1000).toLong() } ?: it.durationMs,
                )
            }

            val watcher = object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    when (playbackState) {
                        Player.STATE_IDLE -> {
                            stopTicker()
                            state.update { it.copy(status = PlaybackStatus.Idle) }
                        }
                        Player.STATE_BUFFERING -> {
                            stopTicker()
                            state.update { it.copy(status = PlaybackStatus.Buffering) }
                        }
                        Player.STATE_READY -> {
                            val playing = exo.isPlaying
                            state.update {
                                it.copy(
                                    status = if (playing) PlaybackStatus.Playing else PlaybackStatus.Paused,
                                    durationMs = knownDuration(it.durationMs),
                                    positionMs = exo.currentPosition,
                                )
                            }
                            followPosition(playing)
                        }
                        Player.STATE_ENDED -> {
                            stopTicker()
                            state.update {
                                it.copy(
                                    status = PlaybackStatus.Ended,
                                    positionMs = maxOf(exo.duration, it.positionMs),
                                    durationMs = knownDuration(it.durationMs),
                                )
                            }
                            exo.removeListener(this)
                            if (cont.isActive) cont.resume(Unit)
                        }
                    }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    state.update { it.copy(status = if (isPlaying) PlaybackStatus.Playing else PlaybackStatus.Paused) }
                    followPosition(isPlaying)
                }

                override fun onPlayerError(error: PlaybackException) {
                    exo.removeListener(this)
                    stopTicker()
                    state.update { it.copy(status = PlaybackStatus.Error, errorMessage = error.message) }
                    if (cont.isActive) cont.resumeWithException(error)
                }
            }
            exo.addListener(watcher)
            cont.invokeOnCancellation {
                exo.removeListener(watcher)
                exo.stop()
                stopTicker()
            }
        }
    }

    private fun knownDuration(fallback: Long): Long = exo.duration.takeIf { it > 0 } ?: fallback

    private fun followPosition(playing: Boolean) {
        if (!playing) {
            stopTicker()
            return
        }
        if (ticker?.isActive == true) return
        ticker = ui.launch {
            while (isActive) {
                state.update { it.copy(positionMs = exo.currentPosition, durationMs = knownDuration(it.durationMs)) }
                delay(POSITION_TICK_MS)
            }
        }
    }

    private fun stopTicker() {
        ticker?.cancel()
        ticker = null
    }
}
