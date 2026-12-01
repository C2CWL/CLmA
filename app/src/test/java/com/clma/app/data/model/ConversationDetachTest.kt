package com.clma.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.uuid.Uuid

/**
 * The in-memory half of "独立出去". The DAO clears the same fields in one statement;
 * this test pins the shape so an active ChatService session cannot keep a stale parent link.
 */
class ConversationDetachTest {

    private fun child(): Conversation = Conversation.ofId(
        id = Uuid.random(),
        assistantId = Uuid.random(),
    ).copy(
        title = "[Sub-agent] research",
        parentConversationId = Uuid.random(),
        isDelegatedConversation = true,
        folderId = Uuid.random(),
        chatModelId = Uuid.random(),
    )

    @Test
    fun `detaching clears parent link and delegated flag`() {
        val child = child()

        val detached = child.detachedFromParent()

        assertNull(detached.parentConversationId)
        assertFalse(detached.isDelegatedConversation)
        assertEquals(child.folderId, detached.folderId)
        assertEquals(child.id, detached.id)
        assertEquals(child.assistantId, detached.assistantId)
        assertEquals(child.title, detached.title)
        assertEquals(child.chatModelId, detached.chatModelId)
        assertEquals(child.messageNodes, detached.messageNodes)
    }

    @Test
    fun `detaching can also leave an archive folder`() {
        val detached = child().detachedFromParent(clearFolder = true)
        assertNull(detached.folderId)
    }

    @Test
    fun `detaching an ordinary conversation is a no-op`() {
        val ordinary = Conversation.ofId(id = Uuid.random(), assistantId = Uuid.random())
        assertEquals(ordinary, ordinary.detachedFromParent())
    }

    @Test
    fun `handoff does not store the source conversation as a parent`() {
        val service = listOf(
            File("app/src/main/java/com/clma/app/service/ChatService.kt"),
            File("src/main/java/com/clma/app/service/ChatService.kt"),
        ).first { it.isFile }.readText()
        val start = service.indexOf("private suspend fun handoffConversationFromTool")
        val end = service.indexOf("private suspend fun assembleChatModeToolSurface", start)
        assertTrue(start >= 0 && end > start)
        val handoff = service.substring(start, end)
        // Comments may name the field. Only an assignment would nest the new chat.
        assertFalse(Regex("parentConversationId\\s*=").containsMatchIn(handoff))
        assertFalse(Regex("isDelegatedConversation\\s*=").containsMatchIn(handoff))
    }

    @Test
    fun `DAO detaches in one statement and clears an archive folder when asked`() {
        val dao = listOf(
            File("app/src/main/java/com/clma/app/data/db/dao/ConversationDAO.kt"),
            File("src/main/java/com/clma/app/data/db/dao/ConversationDAO.kt"),
        ).first { it.isFile }.readText()
        assertTrue(dao.contains("suspend fun detachSubAgentConversation(id: String, clearFolder: Boolean)"))
        assertTrue(dao.contains("parent_conversation_id = '', is_delegated_conversation = 0"))
        assertTrue(dao.contains("CASE WHEN :clearFolder THEN '' ELSE folder_id END"))
        assertFalse(dao.substring(dao.indexOf("suspend fun detachSubAgentConversation")).contains("messageNodeDAO"))
    }
}
