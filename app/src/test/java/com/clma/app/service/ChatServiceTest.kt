package com.clma.app.service

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import com.clma.ai.core.MessageRole
import com.clma.ai.core.ReasoningLevel
import com.clma.ai.provider.BuiltInTools
import com.clma.ai.provider.CustomBody
import com.clma.ai.provider.CustomHeader
import com.clma.ai.provider.Model
import com.clma.ai.provider.PromptCacheDiagnosticPurpose
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.provider.TextGenerationResult
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.ai.tools.shouldUseExternalWebSearch
import com.clma.app.data.datastore.AutoCompactionThresholdMode
import com.clma.app.data.datastore.CompactionEngine
import com.clma.app.data.datastore.DEFAULT_AUTO_MODEL_ID
import com.clma.app.data.datastore.Settings
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.Conversation
import com.clma.app.data.model.ConversationCompaction
import com.clma.app.data.model.MessageNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.uuid.Uuid

class ChatServiceTest {
    @Test
    fun `compaction keeps nonblank text when provider reports an output limit`() {
        val result = TextGenerationResult(
            id = "summary",
            model = "fake",
            message = UIMessage.user(" summary text "),
        )
        val outputLimitReasons = listOf(
            "length",
            "max_tokens",
            "MAX_TOKENS",
            "incomplete:max_output_tokens",
            "incomplete:max_output_tokens:output",
        )
        for (reason in outputLimitReasons) {
            assertEquals("summary text", result.copy(finishReason = reason).requireCompleteCompactionText())
            assertThrows(CompactionOutputTruncated::class.java) {
                result.copy(
                    finishReason = reason,
                    message = UIMessage.user("  "),
                ).requireCompleteCompactionText()
            }
        }
        for (reason in listOf(
            "model_length",
            "model_context_window_exceeded",
            "incomplete",
            "content_filter",
            "safety",
            "blocked",
            "refusal",
            "failed",
            "cancelled",
            "tool_calls",
            "tool_use",
            "pause_turn",
        )) {
            assertThrows(IllegalStateException::class.java) {
                result.copy(finishReason = reason).requireCompleteCompactionText()
            }
        }
        assertEquals("summary text", result.copy(finishReason = "stop").requireCompleteCompactionText())
        assertEquals("summary text", result.requireCompleteCompactionText())
    }

    @Test
    fun `fork conversation inherits folder and workspace context`() {
        val source = Conversation(
            assistantId = Uuid.random(),
            title = "Source conversation",
            messageNodes = emptyList(),
            workspaceCwd = "/workspace/project",
            folderId = Uuid.random(),
        )

        val fork = createForkConversation(source, emptyList())

        assertNotEquals(source.id, fork.id)
        assertEquals(source.assistantId, fork.assistantId)
        assertEquals(source.workspaceCwd, fork.workspaceCwd)
        assertEquals(source.folderId, fork.folderId)
        assertEquals("", fork.title)
        assertFalse(fork.isPinned)
    }

    @Test
    fun `compaction generation params preserve request configuration and label diagnostics`() {
        val headers = listOf(CustomHeader(name = "X-Gateway-Token", value = "test-token"))
        val bodies = listOf(CustomBody(key = "gateway_mode", value = JsonPrimitive("strict")))
        val model = Model(
            modelId = "custom-chat-model",
            customHeaders = headers,
            customBodies = bodies,
        )

        val conversationId = Uuid.random()
        val params = compactionTextGenerationParams(model, conversationId)

        assertEquals(model, params.model)
        assertEquals(ReasoningLevel.OFF, params.reasoningLevel)
        assertEquals(headers, params.customHeaders)
        assertEquals(bodies, params.customBody)
        assertEquals(conversationId.toString(), params.sessionId)
        assertEquals(PromptCacheDiagnosticPurpose.COMPACTION, params.promptCacheDiagnosticPurpose)
    }

    @Test
    fun `token threshold does not make an unknown compression window known`() {
        val model = Model(modelId = "unlisted-test-compression-model", contextLength = null)
        val settings = Settings(
            autoCompactionThresholdMode = AutoCompactionThresholdMode.TOKENS,
            autoCompactionThresholdTokensK = 372,
        )

        assertNull(compactionContextLength(settings, model))
        assertEquals(8_192, compactionContextLength(settings, model.copy(contextLength = 8_192)))
    }

    @Test
    fun `custom summary body cannot raise the negotiated output cap`() {
        val input = listOf(
            CustomBody("max_output_tokens", JsonPrimitive(16_000)),
            CustomBody("max_completion_tokens", JsonPrimitive(500)),
            CustomBody("generationConfig", JsonObject(mapOf(
                "maxOutputTokens" to JsonPrimitive(30_000), "topP" to JsonPrimitive(0.8),
            ))),
            CustomBody("service_tier", JsonPrimitive("flex")),
        )
        val output = boundedCompactionOutputBody(input, 2_048)
        assertEquals(JsonPrimitive(2_048), output[0].value)
        assertEquals(input[1], output[1])
        assertEquals(JsonPrimitive(2_048), (output[2].value as JsonObject)["maxOutputTokens"])
        assertEquals(JsonPrimitive(0.8), (output[2].value as JsonObject)["topP"])
        assertEquals(input[3], output[3])
    }

    @Test
    fun `percent threshold keeps advertised compression context`() {
        val model = Model(modelId = "model", contextLength = 128_000)
        val settings = Settings(
            autoCompactionThresholdMode = AutoCompactionThresholdMode.PERCENT,
            autoCompactionThresholdTokensK = 372,
        )

        assertEquals(128_000, compactionContextLength(settings, model))
    }

    @Test
    fun `findToolCallPart locates a tool call in the currently selected branch`() {
        val target = UIMessagePart.Tool(
            toolCallId = "call-1",
            toolName = "search_web",
            input = "{}",
            output = listOf(UIMessagePart.Text("result")),
        )
        val node = MessageNode(
            messages = listOf(UIMessage(role = MessageRole.ASSISTANT, parts = listOf(target)))
        )
        val conversation = Conversation(assistantId = Uuid.random(), messageNodes = listOf(node))

        val found = findToolCallPart(conversation, "call-1")

        assertEquals(target, found)
    }

    @Test
    fun `findToolCallPart locates a tool call in a non-selected branch`() {
        val target = UIMessagePart.Tool(
            toolCallId = "call-2",
            toolName = "search_web",
            input = "{}",
            output = listOf(UIMessagePart.Text("result")),
        )
        val node = MessageNode(
            messages = listOf(
                UIMessage(role = MessageRole.ASSISTANT, parts = listOf(target)),
                UIMessage(role = MessageRole.ASSISTANT, parts = listOf(UIMessagePart.Text("regenerated"))),
            ),
            selectIndex = 1, // the branch containing "call-2" is NOT the selected one
        )
        val conversation = Conversation(assistantId = Uuid.random(), messageNodes = listOf(node))

        val found = findToolCallPart(conversation, "call-2")

        assertEquals(target, found)
    }

    @Test
    fun `findToolCallPart returns null when no tool call matches`() {
        val node = MessageNode(
            messages = listOf(UIMessage(role = MessageRole.ASSISTANT, parts = listOf(UIMessagePart.Text("hi"))))
        )
        val conversation = Conversation(assistantId = Uuid.random(), messageNodes = listOf(node))

        assertNull(findToolCallPart(conversation, "missing-call"))
    }

    @Test
    fun `replaceToolCallPart replaces only the matching part and leaves the rest untouched`() {
        val original = UIMessagePart.Tool(
            toolCallId = "call-3",
            toolName = "search_web",
            input = "{\"q\":\"weather\"}",
            output = listOf(UIMessagePart.Text("old result")),
            executionStartedAt = 1_000L,
        )
        val otherText = UIMessagePart.Text("keep me")
        val node = MessageNode(
            messages = listOf(UIMessage(role = MessageRole.ASSISTANT, parts = listOf(otherText, original)))
        )
        val conversation = Conversation(assistantId = Uuid.random(), messageNodes = listOf(node))

        val updated = replaceToolCallPart(conversation, "call-3") {
            it.copy(output = listOf(UIMessagePart.Text("new result")), executionStartedAt = 2_000L)
        }

        val updatedTool = updated.messageNodes.single().messages.single().parts
            .filterIsInstance<UIMessagePart.Tool>().single()
        assertEquals("new result", (updatedTool.output.single() as UIMessagePart.Text).text)
        assertEquals(2_000L, updatedTool.executionStartedAt)
        // Unrelated parts are unaffected.
        assertTrue(updated.messageNodes.single().messages.single().parts.contains(otherText))
    }

    @Test
    fun `replaceToolCallPart is a no-op when the tool call is not found`() {
        val node = MessageNode(
            messages = listOf(UIMessage(role = MessageRole.ASSISTANT, parts = listOf(UIMessagePart.Text("hi"))))
        )
        val conversation = Conversation(assistantId = Uuid.random(), messageNodes = listOf(node))

        val result = replaceToolCallPart(conversation, "missing-call") { it }

        assertSame(conversation, result)
    }

    @Test
    fun `isStalledTurn is true on failure regardless of the last message`() {
        assertTrue(isStalledTurn(succeeded = false, lastMessage = null))
    }

    @Test
    fun `isStalledTurn is true on failure with an empty message list`() {
        // Mirrors handleMessageComplete calling this against currentMessages.lastOrNull()
        // when the conversation has no assistant message at all.
        val conversation = Conversation(assistantId = Uuid.random(), messageNodes = emptyList())

        assertTrue(isStalledTurn(succeeded = false, lastMessage = conversation.currentMessages.lastOrNull()))
    }

    @Test
    fun `isStalledTurn is false on success when the last assistant message has text`() {
        val message = UIMessage(role = MessageRole.ASSISTANT, parts = listOf(UIMessagePart.Text("hello there")))

        assertTrue(!isStalledTurn(succeeded = true, lastMessage = message))
    }

    @Test
    fun `isStalledTurn is true on success when the last message is reasoning and tool parts only`() {
        val message = UIMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(
                UIMessagePart.Reasoning(reasoning = "thinking..."),
                UIMessagePart.Tool(
                    toolCallId = "call-4",
                    toolName = "search_web",
                    input = "{}",
                    output = listOf(UIMessagePart.Text("result")),
                ),
            ),
        )

        assertTrue(isStalledTurn(succeeded = true, lastMessage = message))
    }

    @Test
    fun `isStalledTurn is true on success when the only text part is blank`() {
        val message = UIMessage(role = MessageRole.ASSISTANT, parts = listOf(UIMessagePart.Text("   ")))

        assertTrue(isStalledTurn(succeeded = true, lastMessage = message))
    }

    @Test
    fun `external web search is disabled when assistant preference is disabled`() {
        val assistant = Assistant(enableWebSearch = false)
        val model = Model()

        assertFalse(shouldUseExternalWebSearch(assistant, model, ProviderSetting.Google()))
    }

    @Test
    fun `external web search is enabled when assistant preference is enabled`() {
        val assistant = Assistant(enableWebSearch = true)
        val model = Model()

        assertTrue(shouldUseExternalWebSearch(assistant, model, ProviderSetting.Google()))
    }

    @Test
    fun `built-in search suppresses enabled external web search`() {
        val assistant = Assistant(enableWebSearch = true)
        val model = Model(tools = setOf(BuiltInTools.Search))

        assertFalse(shouldUseExternalWebSearch(assistant, model, ProviderSetting.Google()))
    }

    @Test
    fun `stale built-in search does not suppress external web search`() {
        val assistant = Assistant(enableWebSearch = true)
        val model = Model(tools = setOf(BuiltInTools.Search))
        val providers = listOf(
            null,
            ProviderSetting.OpenAI(useResponseApi = false),
            ProviderSetting.OpenAI(useResponseApi = true, enabled = false),
            ProviderSetting.LlamaCppLocal(enabled = true),
        )

        providers.forEach { provider ->
            assertTrue(shouldUseExternalWebSearch(assistant, model, provider))
        }
    }

    @Test
    fun `built-in search remains exclusive when external web search is disabled`() {
        val assistant = Assistant(enableWebSearch = false)
        val model = Model(tools = setOf(BuiltInTools.Search))

        assertFalse(shouldUseExternalWebSearch(assistant, model, ProviderSetting.Google()))
    }

    @Test
    fun `unrelated built-in tools do not suppress external web search`() {
        val assistant = Assistant(enableWebSearch = true)
        val model = Model(tools = setOf(BuiltInTools.UrlContext))

        assertTrue(shouldUseExternalWebSearch(assistant, model, ProviderSetting.Google()))
    }

    // --- resolveCompressionModel: Compress Model "Auto" resolving to a disabled provider -----

    @Test
    fun `auto with the built-in provider disabled resolves to the current chat model`() {
        val chatModel = Model(modelId = "gpt-5")
        val autoModel = Model(id = DEFAULT_AUTO_MODEL_ID, modelId = "auto")
        val rikkaHub = ProviderSetting.OpenAI(enabled = false, name = "RikkaHub", models = listOf(autoModel))
        val chatProvider = ProviderSetting.OpenAI(enabled = true, name = "OpenAI", models = listOf(chatModel))
        val settings = Settings(
            compressModelId = autoModel.id,
            chatModelId = chatModel.id,
            providers = listOf(rikkaHub, chatProvider),
        )

        assertEquals(chatModel, resolveCompressionModel(settings))
    }

    @Test
    fun `auto with the current chat model's provider also disabled resolves to a model from an enabled provider`() {
        val chatModel = Model(modelId = "gpt-5")
        val autoModel = Model(id = DEFAULT_AUTO_MODEL_ID, modelId = "auto")
        val fallbackModel = Model(modelId = "fallback-model")
        val rikkaHub = ProviderSetting.OpenAI(enabled = false, name = "RikkaHub", models = listOf(autoModel))
        val chatProvider = ProviderSetting.OpenAI(enabled = false, name = "OpenAI", models = listOf(chatModel))
        val enabledProvider = ProviderSetting.OpenAI(enabled = true, name = "Groq", models = listOf(fallbackModel))
        val settings = Settings(
            compressModelId = autoModel.id,
            chatModelId = chatModel.id,
            providers = listOf(rikkaHub, chatProvider, enabledProvider),
        )

        assertEquals(fallbackModel, resolveCompressionModel(settings))
    }

    @Test
    fun `no enabled provider at all resolves to null`() {
        val chatModel = Model(modelId = "gpt-5")
        val autoModel = Model(id = DEFAULT_AUTO_MODEL_ID, modelId = "auto")
        val rikkaHub = ProviderSetting.OpenAI(enabled = false, name = "RikkaHub", models = listOf(autoModel))
        val chatProvider = ProviderSetting.OpenAI(enabled = false, name = "OpenAI", models = listOf(chatModel))
        val settings = Settings(
            compressModelId = autoModel.id,
            chatModelId = chatModel.id,
            providers = listOf(rikkaHub, chatProvider),
        )

        assertNull(resolveCompressionModel(settings))
        // generateAndStoreCompaction throws this exact message when resolution fails, and it
        // names the setting to change so the resulting error card is actionable.
        assertTrue(compressionModelUnavailableMessage().contains("Compress Model"))
    }

    @Test
    fun `a configured non-auto model on an enabled provider is used as-is`() {
        val configured = Model(modelId = "claude")
        val provider = ProviderSetting.OpenAI(enabled = true, name = "Anthropic", models = listOf(configured))
        val settings = Settings(
            compressModelId = configured.id,
            providers = listOf(provider),
        )

        assertEquals(configured, resolveCompressionModel(settings))
    }

    @Test
    fun `classic compression falls back to the global chat model if no summary model is selected`() {
        val global = Model(modelId = "global-chat")
        val provider = ProviderSetting.OpenAI(enabled = true, models = listOf(global))
        val settings = Settings(chatModelId = global.id, providers = listOf(provider))
        assertEquals(global, resolveCompressionModel(settings))
    }

    // --- automaticCompactionBoundaryIsNoOp: a non-advancing boundary must not abort the turn -----

    @Test
    fun `automatic compaction treats short and non-advancing boundaries as no-op`() {
        assertTrue(automaticCompactionBoundaryIsNoOp(0, 0, 6))
        assertTrue(automaticCompactionBoundaryIsNoOp(2, 2, 6))
        assertTrue(automaticCompactionBoundaryIsNoOp(-1, 0, 6))
        assertFalse(automaticCompactionBoundaryIsNoOp(3, 2, 6))
        assertFalse(automaticCompactionBoundaryIsNoOp(6, 2, 6))
    }

    // --- recordAutoCompactionIfCreated: a no-op must not surface as newlyCreatedAutoCompaction

    @Test
    fun `a no-op compaction result is not recorded as newly created`() {
        var recorded: ConversationCompaction? = null

        val result = recordAutoCompactionIfCreated(null) { recorded = it }

        assertNull(result)
        assertNull(recorded)
    }

    @Test
    fun `a freshly created compaction result is recorded as newly created`() {
        val fresh = ConversationCompaction(
            conversationId = Uuid.random(),
            summary = "new summary",
            tailStartNodeId = Uuid.random(),
            sourceEndNodeId = Uuid.random(),
            summaryModelId = Uuid.random(),
            isAuto = true,
            sourceTokenEstimate = 500,
            createdAt = Instant.EPOCH,
        )
        var recorded: ConversationCompaction? = null

        val result = recordAutoCompactionIfCreated(fresh) { recorded = it }

        assertSame(fresh, result)
        assertSame(fresh, recorded)
    }

    @Test
    fun `a local context-window miss is a context-limit error`() {
        val error = IllegalArgumentException(
            "Local context window exceeded: prompt needs 2400 bytes, budget is 100 bytes",
        )
        assertTrue(error.isContextLimitError())
    }

    @Test
    fun `local and online TOMC engines reserve identical original evidence budgets`() {
        assertNull(compactionEvidenceBudget(CompactionEngine.MODEL, 3000))
        assertEquals(3000, compactionEvidenceBudget(CompactionEngine.TOMC, 3000))
        assertEquals(1000, compactionEvidenceBudget(CompactionEngine.HYBRID, 3000))
        assertEquals(1000, compactionEvidenceBudget(CompactionEngine.LOCAL, 3000))
    }

    // --- LOCAL compaction engine: explicit llama.cpp text model, never a cloud fallback ----

    @Test
    fun `local mode resolves the selected GGUF on an enabled llama cpp provider`() {
        val gguf = Model(modelId = "Qwen3-1.7B-Q4_K_M.gguf")
        val local = ProviderSetting.LlamaCppLocal(enabled = true, models = listOf(gguf))
        val settings = Settings(
            compactionEngine = CompactionEngine.LOCAL,
            compressModelId = gguf.id,
            providers = listOf(local),
        )

        assertEquals(gguf, resolveCompressionModel(settings))
    }

    @Test
    fun `local mode never falls back to a cloud provider`() {
        val cloud = Model(modelId = "gpt-5")
        val cloudProvider = ProviderSetting.OpenAI(enabled = true, name = "OpenAI", models = listOf(cloud))
        val settings = Settings(
            compactionEngine = CompactionEngine.LOCAL,
            compressModelId = cloud.id,
            chatModelId = cloud.id,
            providers = listOf(cloudProvider),
        )

        assertNull(resolveCompressionModel(settings))
    }

    @Test
    fun `local mode rejects a disabled llama cpp provider and vision catalog models`() {
        val gguf = Model(modelId = "Qwen3-0.6B-Q8_0.gguf")
        val vision = Model(modelId = "Qwen3VL-2B-Instruct-Q8_0.gguf")
        val disabled = ProviderSetting.LlamaCppLocal(
            enabled = false,
            models = listOf(gguf, vision),
        )
        assertNull(
            resolveCompressionModel(
                Settings(
                    compactionEngine = CompactionEngine.LOCAL,
                    compressModelId = gguf.id,
                    providers = listOf(disabled),
                ),
            ),
        )

        val enabled = ProviderSetting.LlamaCppLocal(enabled = true, models = listOf(vision))
        assertNull(
            resolveCompressionModel(
                Settings(
                    compactionEngine = CompactionEngine.LOCAL,
                    compressModelId = vision.id,
                    providers = listOf(enabled),
                ),
            ),
        )
    }

    @Test
    fun `local compaction failures are never routed to another model`() {
        val localFailure = LocalCompactionException(IllegalStateException("native prefill failed"))
        assertTrue(localFailure.message!!.contains("cloud fallback is disabled"))
        // handleMessageComplete excludes this type from model routing, so a billed model
        // cannot pick up the turn after a local failure.
        assertSame(IllegalStateException::class.java, localFailure.cause!!.javaClass)
    }

    @Test
    fun `compaction boundary keeps recent messages and latest two user turns raw`() {
        val messages = listOf(
            UIMessage.user("old one"),
            UIMessage.assistant("old answer"),
            UIMessage.user("recent one"),
            UIMessage.assistant("recent answer"),
            UIMessage.user("latest"),
            UIMessage.assistant("latest answer"),
        )

        // Six messages are inside the 32-message floor; none may be summarized.
        assertEquals(0, compactionTailStartPreservingRecentTurns(messages.size, messages))
        // A smaller explicit keep still honors the two-user-turn floor.
        assertEquals(
            2,
            compactionTailStartPreservingRecentTurns(
                requestedTailStart = messages.size - 2,
                messages = messages,
                keepRecentMessages = 2,
            ),
        )
        assertEquals(
            1,
            compactionTailStartPreservingRecentTurns(
                requestedTailStart = 1,
                messages = messages,
                keepRecentMessages = 2,
            ),
        )
        // The 32-message floor governs on long histories.
        val longMessages = List(40) { UIMessage.user("u$it") }
        assertEquals(8, compactionTailStartPreservingRecentTurns(longMessages.size, longMessages))
        assertEquals(
            messages.size,
            compactionTailStartPreservingRecentTurns(
                requestedTailStart = messages.size,
                messages = messages,
                allowCompactingRecentTurns = true,
            ),
        )
        val currentTurn = listOf(
            UIMessage.user("old"),
            UIMessage.assistant("old answer"),
            UIMessage.user("current"),
            UIMessage.assistant("tool result"),
        )
        assertEquals(2, automaticCompactionTailStart(currentTurn.size, currentTurn))
        assertEquals(0, automaticCompactionTailStart(0, currentTurn))
    }

    @Test
    fun `tool compaction boundary advances when heavy tool turns exceed the 32-message floor`() {
        val heavy = "x".repeat(30_000) // ~10K estimated tokens per message
        val messages = listOf(
            UIMessage.user("old"),
            UIMessage.assistant(heavy),
            UIMessage.assistant(heavy),
            UIMessage.assistant(heavy),
            UIMessage.user("current"),
            UIMessage.assistant(heavy),
        )
        val boundary = toolCompactionTailStart(messages, currentRawTailStart = 1, tailTokenBudget = 16_384)
        assertTrue("boundary must advance past currentRawTailStart", boundary > 1)
        assertTrue("boundary must retain recent messages", boundary <= messages.size - 1)
        assertEquals(4, boundary)
        assertEquals(4, toolCompactionTailStart(messages, currentRawTailStart = 4, tailTokenBudget = 16_384))
        val synthetic = UIMessage(
            role = MessageRole.USER,
            parts = listOf(UIMessagePart.Text("scaffold")),
            isSynthetic = true,
        )
        assertEquals(3, automaticCompactionTailStart(5, listOf(synthetic) + currentTurn))
    }
}
