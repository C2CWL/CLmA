package com.clma.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.uuid.Uuid

/**
 * The in-memory half of "独立出去". The DAO clears the same two columns in one statement;
 * this test pins the shape so an active ChatService session cannot keep a stale parent link.
 */
class ConversationDetachTest {

    @Test
    fun `detaching clears only parent link and delegated flag`() {
        val parent = Uuid.random()
        val folder = Uuid.random()
        val model = Uuid.random()
        val child = Conversation.ofId(
            id = Uuid.random(),
            assistantId = Uuid.random(),
        ).copy(
            title = "[Sub-agent] research",
            parentConversationId = parent,
            isDelegatedConversation = true,
            folderId = folder,
            chatModelId = model,
        )

        val detached = child.detachedFromParent()

        assertNull(detached.parentConversationId)
        assertFalse(detached.isDelegatedConversation)
        assertEquals(child.id, detached.id)
        assertEquals(child.assistantId, detached.assistantId)
        assertEquals(child.title, detached.title)
        assertEquals(child.folderId, detached.folderId)
        assertEquals(child.chatModelId, detached.chatModelId)
        assertEquals(child.messageNodes, detached.messageNodes)
    }

    @Test
    fun `detaching an ordinary conversation is a no-op`() {
        val ordinary = Conversation.ofId(id = Uuid.random(), assistantId = Uuid.random())
        assertEquals(ordinary, ordinary.detachedFromParent())
    }
}
