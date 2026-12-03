package com.clma.app.data.model

import kotlinx.serialization.Serializable
import kotlin.uuid.Uuid

@Serializable
data class MediaReadingSettings(
    val maxFrames: Int = 12,
    val sceneThreshold: Int = 12,
    val similarityThreshold: Int = 4,
    val transcribe: Boolean = true,
    val maxAudioSegments: Int = 1,
    val timeoutSeconds: Int = 60,
    val autoLocalVision: Boolean = false,
    val visionModelFile: String? = null,
    val videoVisionModelId: Uuid? = null,
    val audioModelId: Uuid? = null,
) {
    internal fun bounded() = copy(
        maxFrames = maxFrames.coerceIn(1, 12),
        sceneThreshold = sceneThreshold.coerceIn(1, 50),
        similarityThreshold = similarityThreshold.coerceIn(0, 50),
        maxAudioSegments = maxAudioSegments.coerceIn(1, 6),
        timeoutSeconds = timeoutSeconds.coerceIn(10, 180),
    )
}
