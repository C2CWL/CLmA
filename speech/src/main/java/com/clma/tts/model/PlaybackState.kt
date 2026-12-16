package com.clma.tts.model

/** Coarse playback phase shown by the app's read-aloud controls. */
enum class PlaybackStatus { Idle, Buffering, Playing, Paused, Ended, Error }

/**
 * Snapshot of read-aloud playback. [currentChunkIndex] counts from 1 (0 = nothing started yet)
 * and matches the controller's currentChunk flow; [totalChunks] is how many pieces remain
 * including the current one.
 */
data class PlaybackState(
    val status: PlaybackStatus = PlaybackStatus.Idle,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1.0f,
    val currentChunkIndex: Int = 0,
    val totalChunks: Int = 0,
    val errorMessage: String? = null,
)
