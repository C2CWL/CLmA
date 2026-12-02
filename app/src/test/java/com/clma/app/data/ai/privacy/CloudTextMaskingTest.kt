package com.clma.app.data.ai.privacy

import com.clma.ai.provider.ImageGenerationParams
import com.clma.ai.provider.Model
import com.clma.ai.provider.Provider
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.provider.TextGenerationParams
import com.clma.ai.provider.TextGenerationResult
import com.clma.ai.ui.ImageGenerationItem
import com.clma.ai.ui.StreamChunk
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.datastore.Settings
import com.clma.app.data.usage.UsageCallContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import javax.crypto.spec.SecretKeySpec

class CloudTextMaskingTest {
    private val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "HmacSHA256")
    private val params = TextGenerationParams(model = Model(modelId = "test"))
    private val network = ProviderSetting.OpenAI()

    @Test
    fun `masks common credentials and Chinese adjacent personal data with scoped stable tokens`() {
        val text = "邮箱sample@example.technology和手机+86 13800138000，另一个号码138123456789"
        val masked = CloudTextMasker("a") { key }.mask(text)
        assertTrue(masked.matches(Regex("邮箱\\[CLMA_EMAIL_[a-f0-9]{24}]和手机\\[CLMA_PHONE_[a-f0-9]{24}]，另一个号码138123456789")))
        assertEquals(masked, CloudTextMasker("a") { key }.mask(text))
        assertNotEquals(masked, CloudTextMasker("b") { key }.mask(text))
        assertEquals(masked, CloudTextMasker("a") { key }.mask(masked))

        val apiKey = "sk-" + "A".repeat(24)
        val pem = "-----BEGIN OPENSSH PRIVATE KEY-----\nfixture-content\n-----END OPENSSH PRIVATE KEY-----"
        val fakeBearer = "Bearer " + "f".repeat(24)
        assertEquals(
            "凭据[CLMA_CREDENTIAL] [CLMA_CREDENTIAL]\n[CLMA_CREDENTIAL] 后文",
            CloudTextMasker("a") { error("credential masking does not need a key") }
                .mask("凭据$apiKey $fakeBearer\n$pem 后文"),
        )
        assertEquals(
            "key=[CLMA_CREDENTIAL]",
            CloudTextMasker("a") { key }
                .mask("key=-----BEGIN PRIVATE KEY-----\npartial fixture"),
        )
    }

    @Test
    fun `projects ordinary text and local tools but leaves media and protocol data alone`() {
        val email = "sample@example.test"
        val image = UIMessagePart.Image("data:image/png;base64,fixture-payload")
        val signed =
            UIMessagePart.Reasoning(
                reasoning = "signed provider data",
                metadata = buildJsonObject { put("signature", "fixture-signature") },
            )
        val input = """{"query":"$email","password":"fixture password","password_secret":"vault_ref","count":2}"""
        val output = """{"email":"sample\u0040example.test","ok":true,"nested":["$email",null]}"""
        val tool = UIMessagePart.Tool("c1", "lookup", input, listOf(UIMessagePart.Text(output), image))
        val original = UIMessage.assistant(email).let { it.copy(parts = it.parts + listOf(signed, tool)) }
        val masker = CloudTextMasker("thread") { key }
        val masked = masker.messages(listOf(UIMessage.system(email), original))
        val token = masker.mask(email)
        assertEquals(token, masked[0].toText())
        assertEquals(token, masked[1].toText())
        assertSame(signed, masked[1].parts[1])
        val projected = masked[1].getTools().single()
        assertEquals("c1", projected.toolCallId)
        assertEquals(
            Json.parseToJsonElement("""{"query":"$token","password":"***","password_secret":"vault_ref","count":2}"""),
            projected.inputAsJsonObject(),
        )
        assertEquals(
            Json.parseToJsonElement("""{"email":"$token","ok":true,"nested":["$token",null]}"""),
            Json.parseToJsonElement((projected.output.first() as UIMessagePart.Text).text),
        )
        assertSame(image, projected.output[1])
        assertEquals(email, original.toText())
        assertEquals(tool, original.getTools().single())
    }

    @Test
    fun `streaming and non streaming send the same scoped placeholder without restoring outputs`() =
        runBlocking {
            val provider = RecordingProvider()
            val wrapper = CloudTextMaskingProvider(provider, { true }, { key })
            val messages = listOf(UIMessage.user("sample@example.test"))
            withContext(UsageCallContext(conversationId = "chat-a")) {
                val result = wrapper.generateText(network, messages, params)
                val token = provider.messages.single().toText()
                assertTrue(token.startsWith("[CLMA_EMAIL_"))
                assertEquals(token, result.message.toText())
                assertEquals(
                    """{"to":"$token"}""",
                    result.message
                        .getTools()
                        .single()
                        .input,
                )
                val chunks = wrapper.streamText(network, messages, params.copy(sessionId = "different-attempt")).toList()
                assertEquals(token, provider.messages.single().toText())
                assertEquals(listOf(StreamChunk.TextDelta("t", token), StreamChunk.Finish()), chunks)
                assertEquals("sample@example.test", messages.single().toText())
            }
            assertEquals(2, provider.calls)
        }

    @Test
    fun `opt out and built in local models do not transform messages`() =
        runBlocking {
            assertFalse(Settings().cloudTextMasking)
            val provider = RecordingProvider()
            val messages = listOf(UIMessage.user("sample@example.test"))
            CloudTextMaskingProvider(provider, { false }, { error("not needed") }).generateText(network, messages, params)
            assertSame(messages, provider.messages)
            CloudTextMaskingProvider(provider, { error("local path must not read settings") }, { error("not needed") })
                .streamText(ProviderSetting.LlamaCppLocal(), messages, params)
                .toList()
            assertSame(messages, provider.messages)
        }

    @Test
    fun `masking failure does not send the original message`() =
        runBlocking {
            val provider = RecordingProvider()
            val wrapper = CloudTextMaskingProvider(provider, { true }, { throw IOException("key unavailable") })
            val messages = listOf(UIMessage.user("sample@example.test"))
            for (stream in listOf(false, true)) {
                try {
                    if (stream) {
                        wrapper.streamText(network, messages, params).toList()
                    } else {
                        wrapper.generateText(network, messages, params)
                    }
                    fail("Expected key failure")
                } catch (expected: IOException) {
                    assertEquals("key unavailable", expected.message)
                }
            }
            assertEquals(0, provider.calls)
        }

    private class RecordingProvider : Provider<ProviderSetting> {
        lateinit var messages: List<UIMessage>
        var calls = 0

        override suspend fun listModels(providerSetting: ProviderSetting): List<Model> = emptyList()

        override suspend fun generateImage(
            providerSetting: ProviderSetting,
            params: ImageGenerationParams,
        ): Flow<ImageGenerationItem> = error("not exercised")

        override suspend fun generateText(
            providerSetting: ProviderSetting,
            messages: List<UIMessage>,
            params: TextGenerationParams,
        ): TextGenerationResult {
            this.messages = messages
            calls++
            val text = messages.single().toText()
            val reply =
                UIMessage.assistant(text).let {
                    it.copy(parts = it.parts + UIMessagePart.Tool("t", "mail", """{"to":"$text"}"""))
                }
            return TextGenerationResult("1", params.model.modelId, reply)
        }

        override suspend fun streamText(
            providerSetting: ProviderSetting,
            messages: List<UIMessage>,
            params: TextGenerationParams,
        ): Flow<StreamChunk> {
            this.messages = messages
            calls++
            return flowOf(StreamChunk.TextDelta("t", messages.single().toText()), StreamChunk.Finish())
        }
    }
}
