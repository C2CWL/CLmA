package com.clma.app.data.ai.transformers

import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.datastore.Settings
import kotlin.uuid.Uuid
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrTransformerTest {

    private fun userMessage(vararg parts: UIMessagePart) = UIMessage(
        role = MessageRole.USER,
        parts = parts.toList(),
    )

    @Test
    fun `text follow-up reuses cached history without recognizing old images`() = runTest {
        val cached = UIMessagePart.Image("file:///cached.png")
        val uncached = UIMessagePart.Image("file:///uncached.png")
        val history = userMessage(cached, uncached)
        val followUp = userMessage(UIMessagePart.Text("绿了吗"))
        val messages = listOf(history, UIMessage(role = MessageRole.ASSISTANT, parts = emptyList()), followUp)

        val result = applyOcrToRequest(messages, cachedText = { if (it == cached) "cached result" else null }) {
            error("Text follow-up must not start OCR")
        }

        assertEquals(listOf(UIMessagePart.Text("cached result"), uncached), result.first().parts)
        assertEquals(listOf(cached, uncached), messages.first().parts)
        assertEquals(followUp, result.last())
    }

    @Test
    fun `only uncached local attachments of the current user message start OCR`() = runTest {
        val old = UIMessagePart.Image("file:///old.png")
        val cached = UIMessagePart.Image("file:///cached.png")
        val fresh = UIMessagePart.Image("file:///fresh.png")
        val remote = UIMessagePart.Image("https://example.com/a.png")
        val notice = userMessage(UIMessagePart.Image("file:///injected.png")).copy(isSynthetic = true)
        val assistant = UIMessage(role = MessageRole.ASSISTANT, parts = listOf(old))
        val current = userMessage(cached, fresh, remote)
        val history = userMessage(fresh) // Same URL in history does not make it eligible there.
        val calls = mutableListOf<UIMessagePart.Image>()

        val result = applyOcrToRequest(
            listOf(history, current, assistant, notice),
            cachedText = { if (it == cached) "cached result" else null },
        ) {
            calls.add(it)
            "fresh result"
        }

        assertEquals(listOf(fresh), calls)
        assertEquals(listOf(history, current.copy(parts = listOf(
            UIMessagePart.Text("cached result"), UIMessagePart.Text("fresh result"), remote,
        )), assistant, notice), result)
    }

    @Test
    fun `failed OCR retains the current image`() = runTest {
        val messages = listOf(userMessage(UIMessagePart.Image("file:///failed.png")))
        val result = applyOcrToRequest(messages, cachedText = { null }) { null }
        assertEquals(messages, result)
    }

    @Test
    fun `local OCR is opt in and survives settings serialization`() {
        val settings = Settings()
        assertFalse(settings.useLocalOcr)
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val encoded = json.encodeToString(Settings.serializer(), settings.copy(useLocalOcr = true))
        assertTrue(json.decodeFromString(Settings.serializer(), encoded).useLocalOcr)
        assertFalse(json.decodeFromString(Settings.serializer(), "{}").useLocalOcr)
    }

    @Test
    fun `OCR cache is isolated by backend model prompt and image`() {
        val settings = Settings()
        val url = "file:///image.png"
        val key = ocrCacheKey(url, settings)
        assertEquals(key, ocrCacheKey(url, settings.copy()))
        assertNotEquals(key, ocrCacheKey(url, settings.copy(useLocalOcr = true)))
        assertNotEquals(key, ocrCacheKey(url, settings.copy(ocrModelId = Uuid.random())))
        assertNotEquals(key, ocrCacheKey(url, settings.copy(ocrPrompt = "other prompt")))
        assertNotEquals(key, ocrCacheKey("file:///other.png", settings))
    }
}
