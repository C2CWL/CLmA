package com.clma.app.data.ai.tools.local

import com.clma.app.data.model.Assistant
import com.clma.app.data.model.MediaReadingSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import kotlin.uuid.Uuid

class LocalMediaEvidenceTest {
    @Test
    fun `evidence preserves observations and distinguishes files with no frames`() {
        val text = "Visible caption: \"开始\"\nNext line"
        val time = "[Video frame near 00:01:09.000]"
        val result = Json.parseToJsonElement(localMediaEvidence("vision", text, listOf(listOf(time), emptyList()))).jsonObject
        assertEquals(text, result.getValue("observations").jsonPrimitive.content)
        val videos = result.getValue("videos").jsonArray
        assertEquals(time, videos[0].jsonObject.getValue("sample_times").jsonArray.single().jsonPrimitive.content)
        assertEquals("no_frames", videos[1].jsonObject.getValue("status").jsonPrimitive.content)
    }

    @Test
    fun `assistant defaults and media settings round trip`() {
        val oldAssistant = Json.decodeFromString(Assistant.serializer(), "{}")
        assertEquals(MediaReadingSettings(), oldAssistant.mediaReading)
        assertFalse(oldAssistant.mediaReading.autoLocalVision)
        val settings = MediaReadingSettings(maxFrames = 4, transcribe = false, audioModelId = Uuid.random())
        val saved = Json.encodeToString(Assistant.serializer(), oldAssistant.copy(mediaReading = settings))
        assertEquals(settings, Json.decodeFromString(Assistant.serializer(), saved).mediaReading)
    }

    @Test
    fun `external settings cannot bypass media work limits`() {
        val settings = MediaReadingSettings(
            maxFrames = 100,
            sceneThreshold = 0,
            similarityThreshold = -1,
            maxAudioSegments = 99,
            timeoutSeconds = 1,
        ).bounded()
        assertEquals(12, settings.maxFrames)
        assertEquals(1, settings.sceneThreshold)
        assertEquals(0, settings.similarityThreshold)
        assertEquals(6, settings.maxAudioSegments)
        assertEquals(10, settings.timeoutSeconds)
    }
}
