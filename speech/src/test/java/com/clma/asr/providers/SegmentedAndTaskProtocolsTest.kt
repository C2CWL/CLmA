package com.clma.asr.providers

import com.clma.asr.ASRProviderSetting
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.Base64

class SegmentedAndTaskProtocolsTest {
    private fun Request.jsonBody(): JsonObject {
        val sink = Buffer()
        body!!.writeTo(sink)
        return Json.parseToJsonElement(sink.readUtf8()).jsonObject
    }

    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

    // DashScope realtime

    @Test
    fun dashscope_endpoint() {
        assertEquals(
            "wss://dashscope.aliyuncs.com/api-ws/v1/realtime?model=qwen3-asr-flash-realtime",
            dashScopeRealtimeEndpoint(ASRProviderSetting.DashScope()),
        )
        assertEquals(
            "wss://h/api-ws/v1/realtime?model=m",
            dashScopeRealtimeEndpoint(ASRProviderSetting.DashScope(websocketUrl = " wss://h/api-ws/v1/inference/ ", model = "m")),
        )
        assertEquals("wss://h/x?a=1&model=m", dashScopeRealtimeEndpoint(ASRProviderSetting.DashScope(websocketUrl = "wss://h/x?a=1", model = "m")))
        assertEquals("wss://h/x?model=z", dashScopeRealtimeEndpoint(ASRProviderSetting.DashScope(websocketUrl = "wss://h/x?model=z")))
    }

    @Test
    fun dashscope_session_messages() {
        assertEquals(
            json(
                """{"event_id":"evt_session_update","type":"session.update","session":{"input_audio_format":"pcm",
                "sample_rate":16000,"input_audio_transcription":{"language":"zh"},
                "turn_detection":{"type":"server_vad","threshold":0.0,"silence_duration_ms":400}}}"""
            ),
            dashScopeSessionUpdate(ASRProviderSetting.DashScope(language = "zh")),
        )
        val noLang = dashScopeSessionUpdate(ASRProviderSetting.DashScope())
        assertEquals(json("{}"), noLang["session"]!!.jsonObject["input_audio_transcription"])
        val finish = dashScopeSessionFinish()
        assertEquals("session.finish", finish["type"]!!.jsonPrimitive.content)
        assertTrue(finish["event_id"]!!.jsonPrimitive.content.startsWith("evt_session_finish_"))
    }

    // DashScope streaming (task protocol)

    @Test
    fun fun_asr_commands() {
        val run = funAsrRunTask(ASRProviderSetting.DashScopeStreaming(model = " m ", language = " zh ", keepDialect = true, sampleRate = 8000), "T1")
        assertEquals(
            json(
                """{"header":{"action":"run-task","task_id":"T1","streaming":"duplex"},
                "payload":{"task_group":"audio","task":"asr","function":"recognition","model":"m",
                "parameters":{"format":"pcm","sample_rate":8000,"language_hints":["zh"],"keep_dialect":true},"input":{}}}"""
            ),
            run,
        )
        val plain = funAsrRunTask(ASRProviderSetting.DashScopeStreaming(), "T").toString()
        assertFalse(plain.contains("language_hints") || plain.contains("keep_dialect"))
        assertEquals(
            json("""{"header":{"action":"finish-task","task_id":"T2","streaming":"duplex"},"payload":{"input":{}}}"""),
            funAsrFinishTask("T2"),
        )
    }

    @Test
    fun fun_asr_events() {
        assertNull(parseFunAsrEvent("nope"))
        assertEquals(FunAsrEvent.Ignored, parseFunAsrEvent("{}"))
        assertEquals(FunAsrEvent.Started, parseFunAsrEvent("""{"header":{"event":"task-started"}}"""))
        assertEquals(FunAsrEvent.Finished, parseFunAsrEvent("""{"header":{"event":"task-finished"}}"""))
        assertEquals(
            FunAsrEvent.Sentence(3, "你好", final = false),
            parseFunAsrEvent("""{"header":{"event":"result-generated"},"payload":{"output":{"sentence":{"sentence_id":3,"text":"你好"}}}}"""),
        )
        assertEquals(
            FunAsrEvent.Sentence(0, "完", final = true),
            parseFunAsrEvent("""{"header":{"event":"result-generated"},"payload":{"output":{"sentence":{"text":"完","sentence_end":true}}}}"""),
        )
        assertEquals(
            FunAsrEvent.Ignored,
            parseFunAsrEvent("""{"header":{"event":"result-generated"},"payload":{"output":{"sentence":{"heartbeat":true}}}}"""),
        )
        assertEquals(FunAsrEvent.Failed("bad key"), parseFunAsrEvent("""{"header":{"event":"task-failed","error_message":"bad key"}}"""))
        assertEquals(FunAsrEvent.Failed("E42"), parseFunAsrEvent("""{"header":{"event":"task-failed","error_code":"E42"}}"""))
        assertEquals(FunAsrEvent.Failed("ASR task failed"), parseFunAsrEvent("""{"header":{"event":"task-failed"}}"""))
    }

    // Segmenting

    @Test
    fun segment_buffer_cuts_by_size_and_time() {
        var now = 1_000L
        val bySize = SegmentBuffer(segmentMs = 0, maxBytes = 4) { now }
        assertFalse(bySize.append(byteArrayOf(1, 2, 3), 3))
        assertTrue(bySize.append(byteArrayOf(4, 5), 1))
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), bySize.drain())
        assertNull(bySize.drain())

        val byTime = SegmentBuffer(segmentMs = 500, maxBytes = 100) { now }
        assertFalse(byTime.append(byteArrayOf(1), 1))
        now += 499
        assertFalse(byTime.append(byteArrayOf(2), 1))
        now += 1
        assertTrue(byTime.append(byteArrayOf(3), 1))
        assertArrayEquals(byteArrayOf(1, 2, 3), byTime.drain())
        assertFalse(byTime.append(byteArrayOf(4), 1)) // timer restarted by drain
    }

    // MiMo

    @Test
    fun mimo_request_and_reply() {
        val call = miMoAsrCall(ASRProviderSetting.MiMo(apiKey = "k", baseUrl = "https://m/v1/", language = "zh"), byteArrayOf(1, 2))
        assertEquals("https://m/v1/chat/completions", call.url.toString())
        assertEquals("k", call.header("api-key"))
        val body = call.jsonBody()
        assertEquals("mimo-v2.5-asr", body["model"]!!.jsonPrimitive.content)
        assertEquals(json("""{"language":"zh"}"""), body["asr_options"])
        val dataUrl = body["messages"].toString().substringAfter("data:audio/wav;base64,").substringBefore("\"")
        val wav = Base64.getDecoder().decode(dataUrl)
        assertEquals(46, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertArrayEquals(byteArrayOf(1, 2), wav.copyOfRange(44, 46))
        assertFalse(miMoAsrCall(ASRProviderSetting.MiMo(language = ""), byteArrayOf()).jsonBody().containsKey("asr_options"))

        assertEquals("你好", miMoAsrText("""{"choices":[{"message":{"content":" 你好 "}}]}"""))
        assertEquals("", miMoAsrText("""{"choices":[]}"""))
        assertThrows(IOException::class.java) { miMoAsrText("<html>") }
    }

    // Step

    @Test
    fun step_request_shape() {
        val call = stepAsrCall(
            ASRProviderSetting.Step(apiKey = "s", baseUrl = "https://api.stepfun.com/", language = "zh", hotwords = listOf("CLmA")),
            byteArrayOf(1, 2, 3),
        )
        assertEquals("https://api.stepfun.com/v1/audio/asr/sse", call.url.toString())
        assertEquals("Bearer s", call.header("Authorization"))
        assertEquals("text/event-stream", call.header("Accept"))
        assertEquals(
            json(
                """{"audio":{"data":"AQID","input":{"transcription":{"model":"stepaudio-2.5-asr","enable_itn":true,
                "enable_timestamp":false,"language":"zh","hotwords":["CLmA"]},
                "format":{"type":"pcm","codec":"pcm_s16le","rate":16000,"bits":16,"channel":1}}}}"""
            ),
            call.jsonBody(),
        )
        val bare = stepAsrCall(ASRProviderSetting.Step(language = ""), byteArrayOf()).jsonBody().toString()
        assertFalse(bare.contains("language") || bare.contains("hotwords"))
    }

    @Test
    fun step_sse_reading() {
        fun read(vararg lines: String) = stepTranscriptFromSse(lines.asSequence())
        assertEquals(
            "你好世界",
            read(
                ": keepalive",
                "event: transcript.text.delta", "data: {\"delta\":\"你好\"}", "",
                "data: {\"type\":\"transcript.text.delta\",\"delta\":\"世界\"}", "",
            ),
        )
        assertEquals(
            "最终",
            read("event: transcript.text.delta", "data: {\"delta\":\"草稿\"}", "",
                "event: transcript.text.done", "data: {\"text\":\"最终\"}", "",
                "event: transcript.text.delta", "data: {\"delta\":\"之后\"}", ""),
        )
        assertEquals("ab", read("event: transcript.text.delta", "data: a", "", "event: transcript.text.delta", "data:b"))
        assertEquals("x", read("data: {\"delta\":\"x\"}", "", "data: [DONE]", "", "data: {\"delta\":\"y\"}", ""))
        val error = assertThrows(IOException::class.java) {
            read("event: error", "data: {\"error\":{\"message\":\"quota\"}}", "")
        }
        assertEquals("Step ASR error: quota", error.message)
    }

    @Test
    fun step_text_lookup() {
        fun t(s: String) = stepText(Json.parseToJsonElement(s).jsonObject)
        assertEquals("a", t("""{"delta":"a","text":"b"}"""))
        assertEquals("b", t("""{"delta":"  ","text":"b"}"""))
        assertEquals("n", t("""{"text":{"content":"n"}}"""))
        assertEquals("r", t("""{"result":{"transcript":"r"}}"""))
        assertNull(t("""{"other":"x"}"""))
        assertNull(stepText(null))
        assertTrue(JsonPrimitive("x").isString)
    }
}
