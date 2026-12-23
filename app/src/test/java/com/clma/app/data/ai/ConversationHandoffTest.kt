package com.clma.app.data.ai

import com.clma.ai.ui.ToolApprovalState
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.model.Conversation
import com.clma.app.data.model.ConversationCompaction
import com.clma.app.data.model.toMessageNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.uuid.Uuid

class ConversationHandoffTest {
    private fun chat(vararg messages: UIMessage) = Conversation(
        assistantId = Uuid.random(), messageNodes = messages.map { it.toMessageNode() },
    )

    @Test
    fun `direct intent takes precise positive requests but leaves quoted negated or ambiguous text alone`() {
        listOf("换个新对话继续", "帮我把当前任务交接到新对话。", "新开一个对话接着做吧",
            "写个交接稿", "Continue this in a new chat!").forEach {
            assertEquals(it, "", ConversationHandoff.requestedFocus(it))
        }
        assertEquals("优先核对 PR1", ConversationHandoff.requestedFocus("换个新对话继续：优先核对 PR1"))
        listOf("你可以交接，有工具", "不要交接到新对话", "‘换个新对话继续’这句怎么翻译？",
            "派子代理继续", "新对话交接是什么？", "继续").forEach {
            assertNull(it, ConversationHandoff.requestedFocus(it))
        }
    }

    @Test
    fun `direct handoff is opt in and a writing request only prepares a draft`() {
        assertEquals(HandoffMode.REVIEW, HandoffMode.read(null))
        assertEquals(HandoffMode.REVIEW, HandoffMode.read("invalid"))
        assertEquals(HandoffMode.DIRECT, HandoffMode.read("DIRECT"))
        assertEquals("核对 CI", ConversationHandoff.requestedFocus("直接交接到新对话继续：核对 CI"))
        assertFalse(ConversationHandoff.requestsDraftOnly("直接交接到新对话继续"))
        assertTrue(ConversationHandoff.requestsDraftOnly("请写一份交接稿：核对 CI"))
        assertEquals("核对 CI", ConversationHandoff.requestedFocus("请写一份交接稿：核对 CI"))
        assertNull(ConversationHandoff.requestedFocus("不用直接交接到新对话继续"))
    }

    @Test
    fun `large active task retrieves related history and preserves latest status and exact identifiers`() {
        val sha = "0d5f8f8b9af0df7b4a7f6d8e350256335b8d00bf"
        val history = chat(
            UIMessage.user("ByMusic 音质 PR1 完成数据层，其他功能另开 PR"),
            UIMessage.assistant("PR1 音质实现入口 KugouCatalog.kt，工作区 /workspace/bymusic-repo"),
            UIMessage.assistant("irrelevant volcano detour archived"),
            *Array(36) { UIMessage.assistant("unrelated astronomy detour $it") },
            UIMessage.user("音质 PR1 先核对分支，再走 GitHub CI；PR2 不要混进来"),
            UIMessage.assistant("尚未验证远端和 CI，本地提交 $sha"),
        )
        val evidence = ConversationHandoff.evidence(history, stored = null)
        val request = evidence.request(8192, "聚焦音质 PR1")
        val source = request.messages.last().toText()
        assertTrue(source.contains("KugouCatalog.kt"))
        assertTrue(source.contains("/workspace/bymusic-repo"))
        assertTrue(source.contains(sha))
        assertTrue(source.contains("PR2 不要混进来"))
        assertFalse(source.contains("irrelevant volcano"))
        assertTrue(request.maxOutputTokens > 0)
        val smaller = evidence.request(2048, "聚焦音质 PR1", smaller = true)
        assertTrue(smaller.messages.last().toText().contains("PR2 不要混进来"))
        assertTrue(smaller.maxOutputTokens + smaller.messages.sumOf { ContextCompactionPlanner.estimateTokens(it.toText()) } < 2048)
    }

    @Test
    fun `recent direct request survives a large burst of tool results with smaller context`() {
        val messages = chat(
            UIMessage.user("Do not merge PR1; verify CI only."),
            *Array(12) {
                UIMessage.assistant("Latest result $it\n" + "large log section\n".repeat(750))
            },
        )
        val request = ConversationHandoff.evidence(messages, null).request(2048, "", smaller = true)
        val content = request.messages.last().toText()
        assertTrue(content.contains("Do not merge PR1; verify CI only."))
        assertTrue(content.contains("Latest result 11"))
        assertTrue(content.length < 7000)
    }

    @Test
    fun `only valid prior text summary from selected branch is included`() {
        val source = chat(UIMessage.user("goal"), UIMessage.assistant("latest result"))
        val earlierNode = source.messageNodes.first()
        val valid = ConversationCompaction(
            conversationId = source.id,
            summary = "Earlier verification path retained in the summary",
            tailStartNodeId = source.messageNodes.last().id,
            sourceEndNodeId = earlierNode.id,
            summaryModelId = Uuid.random(),
            isAuto = true,
            sourceTokenEstimate = 1000,
            createdAt = Instant.EPOCH,
            sourcePrefixFingerprint = ContextCompactionView.sourcePrefixFingerprint(source.messageNodes, 1),
        )
        fun evidence(compaction: ConversationCompaction) =
            ConversationHandoff.evidence(source, compaction).request(8192, "").messages.last().toText()
        assertTrue(evidence(valid).contains("Earlier verification path"))
        assertFalse(evidence(valid.copy(sourceEndNodeId = Uuid.random())).contains("Earlier verification path"))
        assertFalse(evidence(valid.copy(sourcePrefixFingerprint = "v2:old")).contains("Earlier verification path"))
    }

    @Test
    fun `request contains observed results not tool arguments private artifacts or reasoning`() {
        val source = chat(
            UIMessage.user("Verify PR1"),
            UIMessage.assistant("PR1 status").copy(parts = listOf(
                UIMessagePart.Text("Checks pending. Token was Authorization: Bearer example-private-value"),
                UIMessagePart.Reasoning(reasoning = "reasoning not included"),
                UIMessagePart.Tool("test", "shell", "entire_tool_input", output = listOf(UIMessagePart.Text("exit_code=0"))),
                UIMessagePart.Tool("denied", "shell", "", output = listOf(UIMessagePart.Text("denied_output")),
                    approvalState = ToolApprovalState.Denied()),
                UIMessagePart.Tool("secret", "request_secret", "", output = listOf(UIMessagePart.Text("secret_output"))),
                UIMessagePart.Tool("memory", "memory_read", "", output = listOf(UIMessagePart.Text("cold_memory_doc"))),
                UIMessagePart.Document(url = "file:///secret-path.txt", fileName = "secret-path.txt", mime = "text/plain"),
            )),
        )
        val request = ConversationHandoff.evidence(source, null).request(8192, "")
        assertEquals(2, request.messages.size)
        val excerpts = request.messages.last().toText()
        assertTrue(excerpts.contains("Tool shell returned: exit_code=0"))
        listOf("entire_tool_input", "example-private-value", "reasoning not included", "denied_output",
            "secret_output", "cold_memory_doc", "secret-path.txt").forEach { assertFalse(it, excerpts.contains(it)) }
    }

    @Test
    fun `new conversation copies mode and binding but not scope state or any message`() {
        val source = chat(UIMessage.user("original task")).copy(
            agentModeEnabled = false,
            chatModelId = Uuid.random(),
            workspaceCwd = "/workspace/project",
            parentConversationId = Uuid.random(),
            isDelegatedConversation = true,
            customSystemPrompt = "do not copy",
        )
        val draft = checkNotNull(ConversationHandoff.draft("PR1 status", "Verify CI first"))
        val created = ConversationHandoff.newConversation(source, draft, keepWorkspaceCwd = true)
        assertNotEquals(source.id, created.id)
        assertEquals(source.assistantId, created.assistantId)
        assertEquals(source.chatModelId, created.chatModelId)
        val override = Uuid.random()
        val switched = ConversationHandoff.newConversation(source, draft, false, modelId = override)
        assertEquals(override, switched.chatModelId)
        assertNotEquals(source.chatModelId, switched.chatModelId)
        assertEquals("PR1 status", created.title)
        assertEquals("/workspace/project", created.workspaceCwd)
        assertFalse(created.agentModeEnabled)
        assertFalse(created.isDelegatedConversation)
        assertNull(created.parentConversationId)
        assertNull(created.customSystemPrompt)
        assertTrue(created.messageNodes.isEmpty())
        assertEquals(1, source.messageNodes.size)
        assertNull(ConversationHandoff.newConversation(source, draft, keepWorkspaceCwd = false).workspaceCwd)
    }

    @Test
    fun `draft creation is an interactive ordinary chat feature only`() {
        val source = chat()
        assertTrue(ConversationHandoff.canOfferDraft(source, isHeadless = false))
        assertFalse(ConversationHandoff.canOfferDraft(source, isHeadless = true))
        assertFalse(ConversationHandoff.canOfferDraft(source.copy(isTemporary = true), isHeadless = false))
        assertFalse(ConversationHandoff.canOfferDraft(source.copy(isDelegatedConversation = true), isHeadless = false))
    }
}
