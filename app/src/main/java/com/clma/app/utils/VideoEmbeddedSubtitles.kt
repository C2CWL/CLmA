package com.clma.app.utils

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Local, bounded extraction of the default (or first) MP4 tx3g track. Not OCR or ASR. */
internal object VideoEmbeddedSubtitles {
    private const val MAX_SOURCE_BYTES = 128_000_000L
    private const val MAX_SAMPLE_BYTES = 8_192
    private const val MAX_READ_BYTES = 256_000
    private const val MAX_SAMPLES = 512
    private const val MAX_TRACKS = 32
    private const val MAX_CUES = 24
    private const val MAX_CUE_CHARS = 320
    private const val SCAN_BUDGET_NANOS = 2_000_000_000L
    const val MAX_QUERY_CHARS = 120

    enum class Status { OK, NO_SUPPORTED_TRACK, UNREADABLE }
    data class Cue(val timestampMs: Long, val text: String)
    data class Result(
        val cues: List<Cue> = emptyList(),
        val trackLanguage: String? = null,
        val status: Status,
        val partial: Boolean = false,
    )

    suspend fun read(
        context: Context,
        uri: Uri,
        startMs: Long = 0,
        endMs: Long? = null,
        query: String? = null,
    ): Result = withContext(Dispatchers.IO) {
        require(startMs in 0..Long.MAX_VALUE / 1_000 &&
            (endMs == null || endMs in startMs..Long.MAX_VALUE / 1_000)) { "Invalid subtitle time range" }
        require(query == null || query.length <= MAX_QUERY_CHARS) { "Subtitle search query is too long" }
        val started = System.nanoTime()
        val coroutine = currentCoroutineContext()
        val scanExpired = {
            coroutine.ensureActive()
            System.nanoTime() - started >= SCAN_BUDGET_NANOS
        }
        val unreadable = Result(status = Status.UNREADABLE)
        try {
            val extractor = MediaExtractor()
            try {
                when (uri.scheme) {
                    "content" -> {
                        val descriptor = context.contentResolver.openAssetFileDescriptor(uri, "r")
                            ?: return@withContext unreadable
                        descriptor.use { asset ->
                            val length = asset.length
                            val offset = asset.startOffset
                            if (length !in 1..MAX_SOURCE_BYTES || offset < 0 ||
                                offset > Long.MAX_VALUE - length || scanExpired()
                            ) return@withContext unreadable
                            extractor.setDataSource(asset.fileDescriptor, offset, length)
                        }
                    }
                    "file", null -> {
                        val path = uri.path ?: return@withContext unreadable
                        val file = File(path)
                        if (!file.isAbsolute || !file.isFile) return@withContext unreadable
                        FileInputStream(file).use { input ->
                            val length = input.channel.size()
                            if (length !in 1..MAX_SOURCE_BYTES || scanExpired()) return@withContext unreadable
                            extractor.setDataSource(input.fd, 0, length)
                        }
                    }
                    else -> return@withContext unreadable
                }
                scan(extractor, startMs * 1_000, endMs?.times(1_000), query, scanExpired)
            } finally {
                extractor.release()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            unreadable
        } catch (_: RuntimeException) {
            unreadable
        }
    }

    private fun scan(
        extractor: MediaExtractor,
        startUs: Long,
        endUs: Long?,
        query: String?,
        expired: () -> Boolean,
    ): Result {
        var chosen = -1
        var chosenDefault = false
        var hasVideo = false
        var language: String? = null
        val trackCount = extractor.trackCount
        var partial = trackCount > MAX_TRACKS
        for (index in 0 until minOf(trackCount, MAX_TRACKS)) {
            if (expired()) return Result(status = Status.UNREADABLE, partial = true)
            val format = extractor.getTrackFormat(index)
            val mime = format.getString(MediaFormat.KEY_MIME)
            if (mime?.startsWith("video/") == true) hasVideo = true
            if (mime != "text/3gpp") continue
            val isDefault = runCatching { format.getInteger(MediaFormat.KEY_IS_DEFAULT) == 1 }.getOrDefault(false)
            if (chosen < 0 || (isDefault && !chosenDefault)) {
                chosen = index
                chosenDefault = isDefault
                language = runCatching { format.getString(MediaFormat.KEY_LANGUAGE) }.getOrNull()
                    ?.takeIf { it.length in 1..16 && it.all { c -> c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-' } }
            }
        }
        if (!hasVideo || chosen < 0) return Result(status = Status.NO_SUPPORTED_TRACK, partial = partial)
        extractor.selectTrack(chosen)
        if (startUs > 0) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val result = mutableListOf<Cue>()
        val buffer = ByteBuffer.allocate(MAX_SAMPLE_BYTES)
        var samples = 0
        var bytesRead = 0
        while (true) {
            val timestamp = extractor.sampleTime
            if (timestamp < 0 || endUs != null && timestamp > endUs) break
            if (expired() || ++samples > MAX_SAMPLES || result.size >= MAX_CUES) {
                partial = true
                break
            }
            if (timestamp >= startUs) {
                val protectedSample = extractor.sampleFlags and
                    (MediaExtractor.SAMPLE_FLAG_ENCRYPTED or MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0
                val size = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) extractor.sampleSize else null
                val reserved = size ?: MAX_SAMPLE_BYTES.toLong()
                if (protectedSample || reserved !in 2L..MAX_SAMPLE_BYTES.toLong()) {
                    partial = true
                } else if (reserved > MAX_READ_BYTES - bytesRead) {
                    partial = true
                    break
                } else {
                    buffer.clear()
                    val actual = try {
                        extractor.readSampleData(buffer, 0)
                    } catch (_: RuntimeException) {
                        partial = true
                        break
                    }
                    if (actual !in 2..MAX_SAMPLE_BYTES || actual > MAX_READ_BYTES - bytesRead) {
                        partial = true
                        break
                    }
                    bytesRead += actual
                    val text = decodeSample(buffer, actual)
                    if (text == null) partial = true
                    else if (text.isNotBlank()) {
                        val preview = preview(text, query)
                        if (preview != null) {
                            if (preview != text) partial = true
                            result += Cue(timestamp / 1_000, preview)
                        }
                    }
                }
            }
            if (!extractor.advance()) break
        }
        return Result(result, language, Status.OK, partial)
    }

    /** tx3g is length-prefixed UTF-8 or BOM-marked UTF-16. Ignore trailing styling boxes. */
    internal fun decodeSample(sample: ByteBuffer, size: Int): String? {
        if (size !in 2..MAX_SAMPLE_BYTES || size > sample.capacity()) return null
        val bytes = sample.duplicate().apply { clear(); limit(size) }
        val length = (bytes.get().toInt() and 255) * 256 + (bytes.get().toInt() and 255)
        if (length == 0) return ""
        if (length > bytes.remaining()) return null
        bytes.limit(2 + length)
        val utf16 = length >= 2 && ((bytes.get(2) == 0xFE.toByte() && bytes.get(3) == 0xFF.toByte()) ||
            (bytes.get(2) == 0xFF.toByte() && bytes.get(3) == 0xFE.toByte()))
        val decoder = (if (utf16) Charsets.UTF_16 else Charsets.UTF_8).newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val decoded = try { decoder.decode(bytes).toString() } catch (_: CharacterCodingException) { return null }
        return buildString(decoded.length) {
            var index = 0
            var pendingSpace = false
            while (index < decoded.length) {
                val scalar = decoded.codePointAt(index)
                index += Character.charCount(scalar)
                if (Character.isWhitespace(scalar) || Character.isSpaceChar(scalar)) {
                    pendingSpace = isNotEmpty()
                } else if (!Character.isISOControl(scalar) && Character.getType(scalar) != Character.FORMAT.toInt()) {
                    if (pendingSpace) append(' ')
                    pendingSpace = false
                    appendCodePoint(scalar)
                }
            }
        }
    }

    /** Search full decoded cue before bounding the result around a match. */
    internal fun preview(text: String, query: String?): String? {
        val match = if (query == null) 0 else text.indexOf(query, ignoreCase = true)
        if (match < 0) return null
        if (text.length <= MAX_CUE_CHARS) return text
        var start = (match - 64).coerceIn(0, text.length - (MAX_CUE_CHARS - 2))
        var end = start + MAX_CUE_CHARS - 2
        if (text[start].isLowSurrogate()) start++
        if (text[end - 1].isHighSurrogate()) end--
        return (if (start > 0) "…" else "") + text.substring(start, end) + (if (end < text.length) "…" else "")
    }
}
