package com.clma.tts.provider.providers

import com.clma.common.http.SseEvent
import com.clma.tts.model.AudioFormat
import com.clma.tts.provider.TTSProviderException
import com.clma.tts.provider.TTSProviderSetting
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.Request
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import kotlin.uuid.Uuid

/** Behaviour spec for the streaming / structured-reply speech vendors. */
class StreamingVendorCallsTest {
    private fun Request.jsonBody(): JsonElement {
        val sink = Buffer()
        body!!.writeTo(sink)
        return Json.parseToJsonElement(sink.readUtf8())
    }

    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)
    private fun b64(vararg bytes: Byte): String = Base64.getEncoder().encodeToString(bytes)
    private fun event(data: String) = SseEvent.Event(id = null, type = null, data = data)

    // Gemini

    @Test
    fun gemini_request_shape() {
        val call = geminiSpeechCall(TTSProviderSetting.Gemini(apiKey = "g", baseUrl = "https://x/v1beta", model = "tts-m", voiceName = "Puck"), "hi")
        assertEquals("https://x/v1beta/models/tts-m:generateContent", call.url.toString())
        assertEquals("g", call.header("x-goog-api-key"))
        assertEquals(
            json(
                """{"contents":[{"parts":[{"text":"hi"}]}],
                "generationConfig":{"responseModalities":["AUDIO"],
                "speechConfig":{"voiceConfig":{"prebuiltVoiceConfig":{"voiceName":"Puck"}}}},"model":"tts-m"}"""
            ),
            call.jsonBody(),
        )
    }

    @Test
    fun gemini_reply_decoding() {
        val reply = """{"candidates":[{"content":{"parts":[{"inlineData":{"mimeType":"audio/L16","data":"${b64(1, 2, 3)}"}}]}}]}"""
        assertArrayEquals(byteArrayOf(1, 2, 3), geminiPcm(reply))
        assertThrows(Exception::class.java) { geminiPcm("""{"candidates":[]}""") }
        assertThrows(Exception::class.java) { geminiPcm("""{"candidates":[{"content":{"parts":[]}}]}""") }
    }

    // MiniMax

    @Test
    fun minimax_request_shape() {
        val call = miniMaxSpeechCall(TTSProviderSetting.MiniMax(apiKey = "m", voiceId = "v1", speed = 1.25f), "hi")
        assertEquals("https://api.minimaxi.com/v1/t2a_v2", call.url.toString())
        assertEquals("Bearer m", call.header("Authorization"))
        assertEquals(
            json(
                """{"model":"speech-2.8-hd","text":"hi","stream":true,"output_format":"hex",
                "stream_options":{"exclude_aggregated_audio":true},"voice_setting":{"voice_id":"v1","speed":1.25}}"""
            ),
            call.jsonBody(),
        )
    }

    @Test
    fun hex_decoding() {
        assertArrayEquals(byteArrayOf(0x0a, 0xff.toByte(), 0x10), hexToBytes("0aFF 10"))
        assertArrayEquals(byteArrayOf(), hexToBytes(""))
        assertThrows(IllegalArgumentException::class.java) { hexToBytes("abc") }
    }

    @Test
    fun minimax_stream_emits_mp3_then_terminal() {
        val decoder = MiniMaxStreamDecoder()
        assertNull(decoder.accept(SseEvent.Open))
        val first = decoder.accept(event("""{"data":{"audio":"0102","status":1,"ced":""}}"""))!!
        assertArrayEquals(byteArrayOf(1, 2), first.data)
        assertEquals(AudioFormat.MP3, first.format)
        assertEquals(32000, first.sampleRate)
        assertFalse(first.isLast)
        val last = decoder.accept(SseEvent.Closed)!!
        assertTrue(last.isLast)
        assertEquals(0, last.data.size)
    }

    @Test
    fun minimax_stream_without_audio_ends_silently() {
        assertNull(MiniMaxStreamDecoder().accept(SseEvent.Closed))
    }

    @Test
    fun minimax_failure_keeps_status() {
        val error = assertThrows(TTSProviderException::class.java) {
            val response = okhttp3.Response.Builder()
                .request(Request.Builder().url("https://h/").build())
                .protocol(okhttp3.Protocol.HTTP_1_1).code(429).message("slow down").build()
            MiniMaxStreamDecoder().accept(SseEvent.Failure(null, response))
        }
        assertEquals(429, error.statusCode)
        assertEquals("MiniMax TTS streaming failed: HTTP 429", error.message)
    }

    // Qwen

    @Test
    fun qwen_request_shape_and_guards() {
        val setting = TTSProviderSetting.Qwen(apiKey = "q", baseUrl = "https://ws.example/api/v1/", voice = "v", format = "mp3", sampleRate = 16000)
        val call = qwenSpeechCall(setting, "hi")
        assertEquals("https://ws.example/api/v1/services/audio/tts/SpeechSynthesizer", call.url.toString())
        assertEquals("Bearer q", call.header("Authorization"))
        assertEquals("enable", call.header("X-DashScope-SSE"))
        assertEquals(
            json("""{"model":"qwen-audio-3.1-tts-flash","input":{"text":"hi","voice":"v","format":"mp3","sample_rate":16000}}"""),
            call.jsonBody(),
        )
        assertThrows(IllegalArgumentException::class.java) { qwenSpeechCall(TTSProviderSetting.Qwen(), "hi") }
        assertThrows(IllegalArgumentException::class.java) {
            qwenSpeechCall(setting.copy(model = "qwen3-tts-flash"), "hi")
        }
    }

    @Test
    fun sse_line_grouping() {
        val lines = sequenceOf("event: x", "data: {\"a\":", "data:1}", "", "", ": comment", "data: tail")
        assertEquals(listOf("{\"a\":1}", "tail"), sseDataBlocks(lines).toList())
    }

    @Test
    fun qwen_chunk_parsing() {
        val setting = TTSProviderSetting.Qwen(format = "pcm", sampleRate = 22050)
        val mid = qwenChunk("""{"output":{"audio":{"data":"${b64(7)}"},"finish_reason":"null"}}""", setting)!!
        assertArrayEquals(byteArrayOf(7), mid.data)
        assertEquals(AudioFormat.PCM, mid.format)
        assertEquals(22050, mid.sampleRate)
        assertFalse(mid.isLast)
        val end = qwenChunk("""{"output":{"audio":{"data":"${b64(8)}"},"finish_reason":"stop"}}""", setting)!!
        assertTrue(end.isLast)
        assertNull(qwenChunk("""{"output":{"finish_reason":"stop"}}""", setting))
        assertEquals(AudioFormat.WAV, qwenChunk("""{"output":{"audio":{"data":"${b64(1)}"}}}""", setting.copy(format = "wav"))!!.format)
        assertEquals(AudioFormat.WAV, qwenChunk("""{"output":{"audio":{"data":"${b64(1)}"}}}""", setting.copy(format = "flac"))!!.format)
    }

    // Step

    @Test
    fun step_request_shape() {
        val call = stepSpeechCall(TTSProviderSetting.Step(apiKey = "s", baseUrl = "https://api.stepfun.com/", instruction = "calm"), "hi")
        assertEquals("https://api.stepfun.com/v1/audio/speech", call.url.toString())
        assertEquals("Bearer s", call.header("Authorization"))
        assertEquals("application/octet-stream", call.header("Accept"))
        assertEquals(
            json(
                """{"model":"step-tts-mini","input":"hi","voice":"elegantgentle-female","responseFormat":"mp3",
                "speed":1.0,"volume":1.0,"sampleRate":24000,"instruction":"calm"}"""
            ),
            call.jsonBody(),
        )
        val plain = stepSpeechCall(TTSProviderSetting.Step(instruction = " "), "hi").jsonBody().toString()
        assertFalse(plain.contains("instruction"))
    }

    @Test
    fun step_format_mapping() {
        assertEquals(AudioFormat.WAV, stepAudioFormat("wav"))
        assertEquals(AudioFormat.OGG, stepAudioFormat("OGG"))
        assertEquals(AudioFormat.AAC, stepAudioFormat("aac"))
        assertEquals(AudioFormat.OPUS, stepAudioFormat("opus"))
        assertEquals(AudioFormat.PCM, stepAudioFormat("pcm"))
        assertEquals(AudioFormat.MP3, stepAudioFormat("flac"))
    }

    // MiMo

    @Test
    fun mimo_request_shape() {
        val call = miMoSpeechCall(TTSProviderSetting.MiMo(apiKey = "k", voice = "v"), "hi")
        assertEquals("https://api.xiaomimimo.com/v1/chat/completions", call.url.toString())
        assertEquals("k", call.header("api-key"))
        assertEquals(
            json(
                """{"model":"mimo-v2.5-tts","messages":[{"role":"assistant","content":"hi"}],
                "audio":{"format":"pcm16","voice":"v"},"stream":true}"""
            ),
            call.jsonBody(),
        )
    }

    // Volcengine

    @Test
    fun volcengine_request_shape_and_guards() {
        val id = Uuid.parse("00000000-0000-0000-0000-00000000000a")
        val setting = TTSProviderSetting.Volcengine(id = id, apiKey = " key ", baseUrl = " https://v.example/ ", resourceId = " r ", speaker = " sp ", speechRate = 300)
        val call = buildVolcengineTTSRequest(setting, "hi")
        assertEquals("https://v.example/api/v3/tts/unidirectional/sse", call.url.toString())
        assertEquals("text/event-stream", call.header("Accept"))
        assertEquals("r", call.header("X-Api-Resource-Id"))
        assertEquals("key", call.header("X-Api-Key"))
        assertNotNull(Uuid.parse(call.header("X-Api-Request-Id")!!))
        assertEquals(
            json(
                """{"user":{"uid":"$id"},"req_params":{"text":"hi","speaker":"sp",
                "audio_params":{"format":"mp3","speech_rate":100}}}"""
            ),
            call.jsonBody(),
        )
        assertThrows(IllegalArgumentException::class.java) { buildVolcengineTTSRequest(setting.copy(apiKey = ""), "hi") }
        assertThrows(IllegalArgumentException::class.java) { buildVolcengineTTSRequest(setting, " ") }
        assertThrows(IllegalArgumentException::class.java) { buildVolcengineTTSRequest(setting.copy(resourceId = ""), "hi") }
        assertThrows(IllegalArgumentException::class.java) { buildVolcengineTTSRequest(setting.copy(speaker = ""), "hi") }
    }

    @Test
    fun volcengine_stream_rules() {
        val p = VolcengineTTSStreamProcessor()
        assertNull(p.accept(SseEvent.Open))
        assertNull(p.accept(event("""{"code":0,"message":"","data":null}""")))
        val audio = p.accept(event("""{"code":0,"data":"${b64(4, 5)}"}"""))!!
        assertArrayEquals(byteArrayOf(4, 5), audio.data)
        assertEquals(AudioFormat.MP3, audio.format)
        assertFalse(audio.isLast)
        val done = p.accept(event("""{"code":20000000,"message":"ok"}"""))!!
        assertTrue(done.isLast)

        assertThrows(IllegalStateException::class.java) {
            VolcengineTTSStreamProcessor().accept(event("""{"code":20000000}"""))
        }
        assertThrows(IllegalStateException::class.java) {
            VolcengineTTSStreamProcessor().accept(event("""{"code":45000001,"message":"bad"}"""))
        }
        assertThrows(IllegalStateException::class.java) { VolcengineTTSStreamProcessor().accept(SseEvent.Closed) }
        val net = assertThrows(TTSProviderException::class.java) {
            VolcengineTTSStreamProcessor().accept(SseEvent.Failure(RuntimeException("x"), null))
        }
        assertEquals(503, net.statusCode)
    }

    private fun VolcengineTTSStreamProcessor.accept(e: SseEvent) = process(e)
}
