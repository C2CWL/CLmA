package com.clma.tts.provider.providers

import com.clma.tts.model.AudioChunk
import com.clma.tts.model.AudioFormat
import com.clma.tts.model.TTSResponse
import com.clma.tts.provider.TTSProviderException
import com.clma.tts.provider.TTSProviderSetting
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.Request
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Behaviour spec for the one-shot HTTP speech vendors: exact URL, headers and JSON body. */
class SimpleVendorCallsTest {
    private fun Request.jsonBody(): JsonElement {
        val sink = Buffer()
        body!!.writeTo(sink)
        return Json.parseToJsonElement(sink.readUtf8())
    }

    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

    @Test
    fun openai_posts_mp3_request_to_audio_speech() {
        val call = openAISpeechCall(
            TTSProviderSetting.OpenAI(apiKey = "sk-1", baseUrl = "https://h/v1", model = "m", voice = "v"),
            "hi",
        )
        assertEquals("POST", call.method)
        assertEquals("https://h/v1/audio/speech", call.url.toString())
        assertEquals("Bearer sk-1", call.header("Authorization"))
        assertEquals("application/json; charset=utf-8", call.body!!.contentType().toString())
        assertEquals(json("""{"model":"m","input":"hi","voice":"v","response_format":"mp3"}"""), call.jsonBody())
    }

    @Test
    fun groq_asks_for_wav() {
        val call = groqSpeechCall(TTSProviderSetting.Groq(apiKey = "g", baseUrl = "https://g/v1"), "yo")
        assertEquals("https://g/v1/audio/speech", call.url.toString())
        assertEquals("Bearer g", call.header("Authorization"))
        assertEquals(
            json("""{"model":"canopylabs/orpheus-v1-english","input":"yo","voice":"austin","response_format":"wav"}"""),
            call.jsonBody(),
        )
    }

    @Test
    fun xai_sends_voice_and_language() {
        val call = xaiSpeechCall(TTSProviderSetting.XAI(apiKey = "x", voiceId = "ara", language = "zh"), "t")
        assertEquals("https://api.x.ai/v1/tts", call.url.toString())
        assertEquals("Bearer x", call.header("Authorization"))
        assertEquals(json("""{"text":"t","voice_id":"ara","language":"zh"}"""), call.jsonBody())
    }

    @Test
    fun elevenlabs_uses_key_header_and_voice_in_path() {
        val call = elevenLabsSpeechCall(
            TTSProviderSetting.ElevenLabs(apiKey = "e", voiceId = "VOICE", model = "eleven_x", stability = 0.25f, similarityBoost = 0.5f),
            "t",
        )
        assertEquals("https://api.elevenlabs.io/v1/text-to-speech/VOICE?output_format=mp3_44100_128", call.url.toString())
        assertEquals("e", call.header("xi-api-key"))
        assertNull(call.header("Authorization"))
        assertEquals(
            json("""{"text":"t","model_id":"eleven_x","voice_settings":{"stability":0.25,"similarity_boost":0.5}}"""),
            call.jsonBody(),
        )
    }

    @Test
    fun fish_audio_sends_model_header_and_full_options() {
        val call = fishAudioSpeechCall(
            TTSProviderSetting.FishAudio(apiKey = "f", model = "s1", referenceId = "ref", temperature = 0.5f, topP = 0.25f, speed = 1.5f, format = "wav"),
            "t",
        )
        assertEquals("https://api.fish.audio/v1/tts", call.url.toString())
        assertEquals("Bearer f", call.header("Authorization"))
        assertEquals("s1", call.header("model"))
        assertEquals(
            json(
                """{"text":"t","reference_id":"ref","format":"wav","temperature":0.5,"top_p":0.25,
                "prosody":{"speed":1.5},"chunk_length":300,"normalize":true,"latency":"normal"}"""
            ),
            call.jsonBody(),
        )
    }

    @Test
    fun fish_audio_omits_blank_reference_id() {
        val body = fishAudioSpeechCall(TTSProviderSetting.FishAudio(referenceId = "  "), "t").jsonBody().toString()
        assertFalse(body.contains("reference_id"))
    }

    @Test
    fun fish_audio_format_mapping() {
        assertEquals(AudioFormat.MP3, fishAudioFormat("mp3"))
        assertEquals(AudioFormat.WAV, fishAudioFormat("WAV"))
        assertEquals(AudioFormat.PCM, fishAudioFormat("pcm"))
        assertEquals(AudioFormat.OPUS, fishAudioFormat("Opus"))
        assertEquals(AudioFormat.MP3, fishAudioFormat("flac"))
    }

    @Test
    fun retryable_statuses() {
        fun retry(code: Int) = TTSProviderException("x", code).isRetryable
        assertTrue(retry(408))
        assertTrue(retry(429))
        assertTrue(retry(500))
        assertTrue(retry(503))
        assertTrue(retry(599))
        assertFalse(retry(400))
        assertFalse(retry(401))
        assertFalse(retry(404))
        assertFalse(retry(600))
        assertFalse(retry(200))
    }

    @Test
    fun audio_value_equality_is_by_content() {
        val a = AudioChunk(byteArrayOf(1, 2), AudioFormat.PCM, 24000, isLast = true)
        val b = AudioChunk(byteArrayOf(1, 2), AudioFormat.PCM, 24000, isLast = true)
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, b.copy(isLast = false))
        assertNotEquals(a, b.copy(data = byteArrayOf(1, 3)))

        val r1 = TTSResponse(byteArrayOf(5), AudioFormat.MP3, duration = 1.5f)
        val r2 = TTSResponse(byteArrayOf(5), AudioFormat.MP3, duration = 1.5f)
        assertEquals(r1, r2)
        assertEquals(r1.hashCode(), r2.hashCode())
        assertNotEquals(r1, r2.copy(format = AudioFormat.WAV))
    }
}
