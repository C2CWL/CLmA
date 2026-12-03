package com.clma.app.utils

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.Log
import com.clma.app.data.model.MediaReadingSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.ByteArrayOutputStream
import java.io.File

object VideoFrameExtractor {
    const val MAX_FRAMES_PER_REQUEST = VideoSampling.MAX_FRAMES
    private const val MAX_FRAME_EDGE = 1280
    private const val PROBE_EDGE = 32
    private const val PROBE_WINDOW_US = 20_000_000L

    data class ExtractedFrame(val imageUrl: String, val timestampText: String)

    internal fun durationUs(context: Context, url: String): Long? =
        withVideo(context, url) { it.durationUs() }

    /** Android returns the nearest decoded frame. Labels describe seek positions. */
    suspend fun extract(
        context: Context,
        url: String,
        maxFrames: Int = MAX_FRAMES_PER_REQUEST,
        detail: LongRange? = null,
        settings: MediaReadingSettings = MediaReadingSettings(),
        directory: File? = null,
    ): List<ExtractedFrame> {
        if (maxFrames < 1) return emptyList()
        return withVideo(context, url) { retriever ->
            val duration = retriever.durationUs() ?: return@withVideo emptyList()
            val range = (detail?.first ?: 0L)..minOf(detail?.last ?: duration - 1, duration - 1)
            if (range.isEmpty()) return@withVideo emptyList()
            val dimensions = retriever.dimensions()
            val count = minOf(maxFrames, if (detail == null) {
                VideoSampling.overviewCount(duration / 1_000)
            } else VideoSampling.DETAIL_FRAMES)
            val windows = VideoSampling.segments(range.first, range.last + 1, PROBE_WINDOW_US, minOf(count, 4))
            val probes = windows.flatMap { window ->
                VideoSampling.times(window, (count * 5 / windows.size).coerceIn(5, 30))
            }.distinct()
            val samples = probes.mapNotNull { time ->
                currentCoroutineContext().ensureActive()
                val bitmap = retriever.frame(time, PROBE_EDGE, dimensions) ?: return@mapNotNull null
                try {
                    val thumbnail = Bitmap.createScaledBitmap(bitmap, PROBE_EDGE, PROBE_EDGE, true)
                    try {
                        val pixels = IntArray(PROBE_EDGE * PROBE_EDGE)
                        thumbnail.getPixels(pixels, 0, PROBE_EDGE, 0, 0, PROBE_EDGE, PROBE_EDGE)
                        VideoSampling.Sample(time, pixels)
                    } finally {
                        if (thumbnail !== bitmap) thumbnail.recycle()
                    }
                } finally {
                    bitmap.recycle()
                }
            }
            val times = VideoSampling.select(samples, count, settings.sceneThreshold, settings.similarityThreshold)
            times.mapNotNull { time ->
                currentCoroutineContext().ensureActive()
                val frame = retriever.frame(time, MAX_FRAME_EDGE, dimensions) ?: return@mapNotNull null
                try {
                    val imageUrl = if (directory == null) {
                        val buffer = ByteArrayOutputStream()
                        check(frame.compress(Bitmap.CompressFormat.JPEG, 85, buffer))
                        "data:image/jpeg;base64," + Base64.encodeToString(buffer.toByteArray(), Base64.NO_WRAP)
                    } else {
                        val file = File.createTempFile("frame-", ".jpg", directory)
                        file.outputStream().use { check(frame.compress(Bitmap.CompressFormat.JPEG, 85, it)) }
                        Uri.fromFile(file).toString()
                    }
                    ExtractedFrame(imageUrl, "[Video frame near ${VideoSampling.timestamp(time)}]")
                } finally {
                    frame.recycle()
                }
            }
        }.orEmpty()
    }

    private inline fun <T> withVideo(context: Context, url: String, read: (MediaMetadataRetriever) -> T): T? {
        val retriever = MediaMetadataRetriever()
        return try {
            val uri = Uri.parse(url)
            when (uri.scheme) {
                "content" -> retriever.setDataSource(context, uri)
                "file" -> retriever.setDataSource(requireNotNull(uri.path))
                null -> retriever.setDataSource(url)
                else -> return null
            }
            read(retriever)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            Log.w("VideoFrameExtractor", "Video decoding failed", error)
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun MediaMetadataRetriever.durationUs(): Long? =
        extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            ?.takeIf { it in 1..(Long.MAX_VALUE / 1_000) }?.times(1_000)

    private fun MediaMetadataRetriever.dimensions(): Pair<Int, Int> {
        val width = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: MAX_FRAME_EDGE
        val height = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: MAX_FRAME_EDGE
        val rotated = extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) in setOf("90", "270")
        return if (rotated) height to width else width to height
    }

    private fun MediaMetadataRetriever.frame(time: Long, edge: Int, dimensions: Pair<Int, Int>): Bitmap? {
        val (width, height) = dimensions
        val ratio = minOf(1.0, edge.toDouble() / maxOf(width, height, 1))
        val scaledWidth = (width * ratio).toInt().coerceAtLeast(1)
        val scaledHeight = (height * ratio).toInt().coerceAtLeast(1)
        val option = MediaMetadataRetriever.OPTION_CLOSEST
        if (Build.VERSION.SDK_INT >= 27) {
            return getScaledFrameAtTime(time, option, scaledWidth, scaledHeight)
        }
        val bitmap = getFrameAtTime(time, option) ?: return null
        val scaled = Bitmap.createScaledBitmap(bitmap, scaledWidth, scaledHeight, true)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }
}
