package com.clma.tts.controller

import com.clma.tts.model.AudioFormat
import com.clma.tts.model.TTSResponse
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TextChunkerSpecTest {
    private fun texts(max: Int, input: String) = TextChunker(max).split(input).map { it.text }

    @Test
    fun blank_text_gives_nothing() {
        assertTrue(TextChunker().split("  \n\n ").isEmpty())
    }

    @Test
    fun short_text_is_one_piece() {
        assertEquals(listOf("你好。世界！"), texts(150, "你好。世界！"))
    }

    @Test
    fun paragraphs_never_merge() {
        assertEquals(listOf("a.", "b."), texts(150, "a.\n\nb."))
    }

    @Test
    fun clauses_pack_greedily_up_to_the_limit() {
        assertEquals(listOf("ab,cd,", "efghij."), texts(8, "ab,cd,efghij."))
        assertEquals(listOf("abc,", "de,", "fgh."), texts(5, "abc,de,fgh."))
    }

    @Test
    fun overlong_clause_stands_alone() {
        assertEquals(listOf("abcdef"), texts(3, "abcdef"))
    }

    @Test
    fun clauses_are_trimmed_and_line_breaks_cut() {
        assertEquals(listOf("hi ,there"), texts(150, "  hi ,  there "))
        assertEquals(listOf("ab"), texts(150, "a\nb"))
    }

    @Test
    fun pieces_are_numbered_with_distinct_ids() {
        val chunks = TextChunker(2).split("一。二。三。")
        assertEquals(listOf(0, 1, 2), chunks.map { it.index })
        assertEquals(3, chunks.map { it.id }.toSet().size)
    }

    @Test
    fun pcm_gets_a_wav_header() {
        val wav = TTSResponse(byteArrayOf(1, 2, 3, 4), AudioFormat.PCM, sampleRate = 16000).containerAudioBytes()
        assertEquals(48, wav.size)
        val head = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals(40, head.getInt(4))
        assertEquals("WAVEfmt ", String(wav, 8, 8, Charsets.US_ASCII))
        assertEquals(16, head.getInt(16))
        assertEquals(1, head.getShort(20).toInt())
        assertEquals(1, head.getShort(22).toInt())
        assertEquals(16000, head.getInt(24))
        assertEquals(32000, head.getInt(28))
        assertEquals(2, head.getShort(32).toInt())
        assertEquals(16, head.getShort(34).toInt())
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
        assertEquals(4, head.getInt(40))
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), wav.copyOfRange(44, 48))
    }

    @Test
    fun pcm_without_rate_assumes_24k_and_other_formats_pass_through() {
        val wav = TTSResponse(byteArrayOf(), AudioFormat.PCM).containerAudioBytes()
        assertEquals(24000, ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN).getInt(24))
        val mp3 = byteArrayOf(9, 9)
        assertSame(mp3, TTSResponse(mp3, AudioFormat.MP3).containerAudioBytes())
    }
}
