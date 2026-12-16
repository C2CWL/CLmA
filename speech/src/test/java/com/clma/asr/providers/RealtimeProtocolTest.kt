package com.clma.asr.providers

import com.clma.asr.ASRProviderSetting
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class RealtimeProtocolTest {
    @Test
    fun endpoint_gets_transcription_intent_when_missing() {
        assertEquals("wss://h/v1/realtime?intent=transcription", openAIRealtimeEndpoint(" wss://h/v1/realtime/ "))
        assertEquals("wss://h/rt?x=1&intent=transcription", openAIRealtimeEndpoint("wss://h/rt?x=1"))
        assertEquals("wss://h/rt?intent=transcription", openAIRealtimeEndpoint("wss://h/rt?intent=transcription"))
        assertEquals("wss://h/rt?model=m", openAIRealtimeEndpoint("wss://h/rt?model=m"))
    }

    @Test
    fun session_update_shape() {
        val full = openAIRealtimeSessionUpdate(
            ASRProviderSetting.OpenAIRealtime(language = "zh", prompt = "p", sampleRate = 16000, vadThreshold = 0.25f)
        )
        assertEquals(
            Json.parseToJsonElement(
                """{"type":"session.update","session":{"type":"transcription","audio":{"input":{
                "format":{"type":"audio/pcm","rate":16000},
                "transcription":{"model":"gpt-4o-transcribe","language":"zh","prompt":"p"},
                "noise_reduction":{"type":"near_field"},
                "turn_detection":{"type":"server_vad","threshold":0.25,"prefix_padding_ms":300,"silence_duration_ms":500}}}}}"""
            ),
            full,
        )
        val bare = openAIRealtimeSessionUpdate(ASRProviderSetting.OpenAIRealtime()).toString()
        assertTrue(!bare.contains("language") && !bare.contains("prompt"))
    }

    @Test
    fun events_are_classified() {
        assertNull(parseRealtimeEvent("not json"))
        assertEquals(RealtimeEvent.SpeechStarted("a"), parseRealtimeEvent("""{"type":"input_audio_buffer.speech_started","item_id":"a"}"""))
        assertEquals(RealtimeEvent.SpeechStopped(""), parseRealtimeEvent("""{"type":"input_audio_buffer.speech_stopped"}"""))
        assertEquals(
            RealtimeEvent.Delta("default", "hi"),
            parseRealtimeEvent("""{"type":"conversation.item.input_audio_transcription.delta","delta":"hi"}"""),
        )
        assertEquals(
            RealtimeEvent.Completed("b", "done"),
            parseRealtimeEvent("""{"type":"conversation.item.input_audio_transcription.completed","item_id":"b","transcript":" done "}"""),
        )
        assertEquals(
            RealtimeEvent.TranscriptionFailed("c", "bad audio"),
            parseRealtimeEvent("""{"type":"conversation.item.input_audio_transcription.failed","item_id":"c","error":{"message":"bad audio"}}"""),
        )
        assertEquals(RealtimeEvent.ServerError("ASR realtime error"), parseRealtimeEvent("""{"type":"error"}"""))
        assertEquals(
            RealtimeEvent.Preview("d", "你好世"),
            parseRealtimeEvent("""{"type":"conversation.item.input_audio_transcription.text","item_id":"d","text":"你好","stash":"世"}"""),
        )
        assertEquals(RealtimeEvent.SessionFinished, parseRealtimeEvent("""{"type":"session.finished"}"""))
        assertTrue(parseRealtimeEvent("""{"type":"session.created"}""") is RealtimeEvent.Other)
    }

    @Test
    fun audio_append_encodes_only_the_read_part() {
        val event = Json.parseToJsonElement(realtimeAudioAppend(byteArrayOf(1, 2, 3, 4), 2)).toString()
        val expected = Base64.getEncoder().encodeToString(byteArrayOf(1, 2))
        assertEquals("""{"type":"input_audio_buffer.append","audio":"$expected"}""", event)
        val tagged = realtimeAudioAppend(byteArrayOf(1, 2), 2, eventId = "evt_1")
        assertEquals("""{"event_id":"evt_1","type":"input_audio_buffer.append","audio":"$expected"}""", tagged)
    }

    @Test
    fun transcript_book_joins_finished_then_drafts() {
        val book = RealtimeTranscriptBook()
        assertEquals("he", book.addDelta("1", "he"))
        assertEquals("hello", book.addDelta("1", "llo"))
        assertEquals("hello wor", book.addDelta("2", "wor"))
        assertEquals("Hello. wor", book.complete("1", "Hello."))
        assertEquals("Hello.", book.complete("2", ""))
        assertEquals("Hello. draft", book.setDraft("3", "draft"))
        assertEquals("Hello. preview", book.setDraft("3", "preview"))
        assertEquals("Hello.", book.dropDraft("3"))
        book.reset()
        assertEquals("", book.complete("x", ""))
    }
}
