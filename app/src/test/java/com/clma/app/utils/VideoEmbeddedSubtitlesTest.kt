package com.clma.app.utils

import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoEmbeddedSubtitlesTest {
    private fun decode(bytes: ByteArray, vararg suffix: Byte): String? {
        val encoded = ByteBuffer.allocate(2 + bytes.size + suffix.size)
            .putShort(bytes.size.toShort()).put(bytes).put(suffix)
        return VideoEmbeddedSubtitles.decodeSample(encoded, encoded.capacity())
    }

    @Test
    fun `decodes multilingual text and ignores styling and control bytes`() {
        assertEquals("你好 world 😀", decode(" 你好\u202E\n  world 😀".toByteArray(), 1, 2, 3))
        assertEquals("한국어", decode("한국어".toByteArray(Charsets.UTF_16)))
    }

    @Test
    fun `clear cues and malformed samples are different`() {
        assertEquals("", decode(byteArrayOf()))
        assertNull(VideoEmbeddedSubtitles.decodeSample(ByteBuffer.wrap(byteArrayOf(0, 4, 65)), 3))
        assertNull(decode(byteArrayOf(0xC0.toByte(), 0xAF.toByte())))
    }

    @Test
    fun `search matches before truncating and preserves Unicode pairs`() {
        val text = "🚀".repeat(260) + " Some MATCH text " + "🚀".repeat(260)
        val excerpt = requireNotNull(VideoEmbeddedSubtitles.preview(text, "match"))
        assertTrue(excerpt.contains("MATCH"))
        assertTrue(excerpt.length <= 320)
        assertTrue(excerpt.startsWith("…"))
        assertTrue(excerpt.endsWith("…"))
        assertFalse(excerpt.trim('…').first().isLowSurrogate())
        assertFalse(excerpt.trim('…').last().isHighSurrogate())
        assertNull(VideoEmbeddedSubtitles.preview(text, "absent"))
    }
}
