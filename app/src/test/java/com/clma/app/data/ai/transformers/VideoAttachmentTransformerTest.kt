package com.clma.app.data.ai.transformers

import com.clma.ai.provider.Modality
import com.clma.ai.provider.Model
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.util.HttpException
import com.clma.ai.util.HttpFailureMetadata
import com.clma.ai.util.MediaLimits
import com.clma.app.data.ai.tools.LocalToolOption
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoAttachmentTransformerTest {
    @Test
    fun `fallback respects group enablement and individual opt out`() {
        assertFalse(videoFallbackEnabled(emptyList(), emptySet()))
        assertTrue(videoFallbackEnabled(listOf(LocalToolOption.LocalVision), emptySet()))
        assertFalse(videoFallbackEnabled(listOf(LocalToolOption.LocalVision), setOf("recognize_local_media")))
    }

    @Test
    fun `unsupported video retains exact attachment path and access recovery`() {
        val path = "content://media/external/video/media/42"
        val notice = Json.parseToJsonElement(videoAttachmentNotice(path, null, false)).jsonObject
        assertEquals(path, notice["path"]!!.jsonPrimitive.content)
        assertFalse(notice["native_video_input"]!!.jsonPrimitive.boolean)
        assertTrue(notice["recovery"]!!.jsonPrimitive.content.contains("enable"))
    }

    @Test
    fun `local evidence stays explicitly untrusted with no repeated retries`() {
        val failure = "{\"error\":\"permission_denied\"}"
        val notice = Json.parseToJsonElement(videoAttachmentNotice("/upload/a.mp4", failure, true)).jsonObject
        assertEquals(failure, notice["local_recognition_result"]!!.jsonPrimitive.content)
        assertTrue(notice["trust"]!!.jsonPrimitive.content.contains("Do not retry"))
    }

    @Test
    fun `native video requires both model modality and a compatible API`() {
        val videoModel = Model(inputModalities = listOf(Modality.TEXT, Modality.IMAGE, Modality.VIDEO))
        val google = ProviderSetting.Google()
        val openAi = ProviderSetting.OpenAI(baseUrl = "https://api.openai.com/v1", useResponseApi = false)
        val router = openAi.copy(baseUrl = "https://openrouter.ai/api/v1", useResponseApi = true)
        val unknownResponses = openAi.copy(baseUrl = "https://relay.example/v1", useResponseApi = true)
        assertEquals(0L, nativeVideoByteLimit(google, Model()))
        assertEquals(MediaLimits.MAX_NATIVE_VIDEO_BYTES, nativeVideoByteLimit(google, videoModel))
        assertEquals(0L, nativeVideoByteLimit(openAi, videoModel))
        assertEquals(0L, nativeVideoByteLimit(unknownResponses, videoModel))
        assertEquals(MediaLimits.MAX_COMPATIBLE_VIDEO_BYTES, nativeVideoByteLimit(router, videoModel))
    }

    @Test
    fun `speech capability is independent of image and video capability`() {
        val audioModel = Model(inputModalities = listOf(Modality.TEXT, Modality.AUDIO))
        assertTrue(supportsVideoTranscription(ProviderSetting.Google(), audioModel))
        assertFalse(supportsVideoTranscription(ProviderSetting.Google(), Model(inputModalities = listOf(Modality.VIDEO))))
        assertFalse(supportsVideoTranscription(
            ProviderSetting.OpenAI(baseUrl = "https://api.openai.com/v1", useResponseApi = true), audioModel,
        ))
    }

    @Test
    fun `only size and video specific input errors trigger native fallback`() {
        assertTrue(isNativeVideoRejection(HttpException("Too large", 413)))
        assertTrue(isNativeVideoRejection(IllegalArgumentException("Invalid request").apply {
            addSuppressed(HttpFailureMetadata(400, null, emptyList(), "Unsupported video format"))
        }))
        assertFalse(isNativeVideoRejection(HttpException("Invalid video API key", 401)))
        assertFalse(isNativeVideoRejection(HttpException("Invalid unrelated image format", 415)))
        assertFalse(isNativeVideoRejection(IllegalStateException("Unsupported video")))
        assertFalse(isNativeVideoRejection(IllegalArgumentException("Invalid request").apply {
            addSuppressed(HttpFailureMetadata(400, null, emptyList(), "Unsupported video format", outputStarted = true))
        }))
    }
}
