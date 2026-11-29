package com.clma.app.service

import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.uuid.Uuid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ConversationSteersTest {
    private val conversationId = Uuid.random()

    @Before
    fun clearPending() {
        ConversationSteers.clear(conversationId)
    }

    @Test
    fun `remove cancels only the matching pending interject`() {
        val first = UIMessage(role = MessageRole.USER, parts = listOf(UIMessagePart.Text("first")))
        val second = UIMessage(role = MessageRole.USER, parts = listOf(UIMessagePart.Text("second")))
        ConversationSteers.push(conversationId, first, first.parts)
        ConversationSteers.push(conversationId, second, second.parts)

        assertTrue(ConversationSteers.contains(conversationId, first.id))
        assertFalse(ConversationSteers.remove(conversationId, Uuid.random()))
        assertTrue(ConversationSteers.remove(conversationId, first.id))
        assertFalse(ConversationSteers.contains(conversationId, first.id))
        assertEquals(1, ConversationSteers.pendingCount(conversationId))

        val remaining = ConversationSteers.drain(conversationId)
        assertEquals(listOf(second.id), remaining.map { it.id })
    }

    @Test
    fun `undo entry survives a late subscriber such as a recreated chat VM`() = runBlocking {
        val original = listOf(UIMessagePart.Text("原始输入"))
        val steer = UIMessage(
            role = MessageRole.USER,
            parts = listOf(UIMessagePart.Text("预处理后的输入")),
        )
        ConversationSteers.push(conversationId, steer, original)

        // 新建的 VM / ChatPage 重新订阅时，仍能看到撤销入口和原文。
        val observed = ConversationSteers.undoByConv.first()[conversationId]
        assertEquals(steer.id, observed?.id)
        assertEquals(original, observed?.content)

        assertTrue(ConversationSteers.remove(conversationId, steer.id))
        assertNull(ConversationSteers.undoByConv.value[conversationId])
    }

    @Test
    fun `undo entry follows the steer queue through drain clear and other conversations`() = runBlocking {
        val other = Uuid.random()
        ConversationSteers.clear(other)
        val original = listOf(UIMessagePart.Text("pending"))
        val steer = UIMessage(role = MessageRole.USER, parts = original)
        ConversationSteers.push(conversationId, steer, original)

        // 另一会话的清理不影响本会话撤销入口。
        ConversationSteers.clear(other)
        assertNotNullUndo(steer.id, original)

        // 被并入生成后不再可撤销。
        assertEquals(listOf(steer.id), ConversationSteers.drain(conversationId).map { it.id })
        assertNull(ConversationSteers.undoByConv.value[conversationId])

        // 停止生成走 clear()，同样收起撤销入口。
        ConversationSteers.push(conversationId, steer, original)
        ConversationSteers.clear(conversationId)
        assertNull(ConversationSteers.undoByConv.value[conversationId])
    }

    private suspend fun assertNotNullUndo(id: Uuid, content: List<UIMessagePart>) {
        val observed = ConversationSteers.undoByConv.first()[conversationId]
        assertEquals(id, observed?.id)
        assertEquals(content, observed?.content)
    }
}
