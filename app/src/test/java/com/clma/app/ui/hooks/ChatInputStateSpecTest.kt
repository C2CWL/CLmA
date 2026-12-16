package com.clma.app.ui.hooks

import com.clma.ai.ui.UIMessagePart
import kotlin.uuid.Uuid
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatInputStateSpecTest {
    private val a = UIMessagePart.Image("file:///a.jpg")
    private val b = UIMessagePart.Image("file:///b.jpg")
    private val c = UIMessagePart.Document(url = "file:///c.txt", fileName = "c.txt", mime = "text/plain")
    private val remote = UIMessagePart.Image("https://example.com/r.jpg")

    private fun editing(state: ChatInputState) {
        state.editingMessage = Uuid.random()
    }

    @Test
    fun newMessagePutsTextFirstThenAttachments() {
        val s = ChatInputState()
        s.messageContent = listOf(a, b)
        assertEquals(listOf(a, b), s.getContents())
        s.setMessageText("hello")
        assertEquals(listOf(UIMessagePart.Text("hello"), a, b), s.getContents())
        s.setMessageText("   ")
        assertEquals(listOf(a, b), s.getContents())
    }

    @Test
    fun appendAndClear() {
        val s = ChatInputState()
        s.setMessageText("ab")
        s.appendText("cd")
        assertEquals("abcd", s.textContent.text.toString())
        s.messageContent = listOf(a)
        editing(s)
        s.clearInput()
        assertEquals("", s.textContent.text.toString())
        assertTrue(s.messageContent.isEmpty())
        assertFalse(s.isEditing())
        assertTrue(s.isEmpty())
    }

    @Test
    fun editingKeepsOriginalInterleaving() {
        val s = ChatInputState()
        val parts = listOf(UIMessagePart.Text("one"), a, UIMessagePart.Text("two"), b)
        s.setContents(parts)
        editing(s)
        assertEquals("two", s.textContent.text.toString())
        assertEquals(listOf(a, b), s.messageContent)
        assertEquals(parts, s.getContents())
        s.setMessageText("changed")
        assertEquals(listOf(UIMessagePart.Text("one"), a, UIMessagePart.Text("changed"), b), s.getContents())
        s.setMessageText("")
        assertEquals(listOf(UIMessagePart.Text("one"), a, b), s.getContents())
    }

    @Test
    fun editingMessageWithoutTextPutsNewTextFirst() {
        val s = ChatInputState()
        s.setContents(listOf(a, b))
        editing(s)
        assertEquals(listOf(a, b), s.getContents())
        s.setMessageText("cap")
        assertEquals(listOf(UIMessagePart.Text("cap"), a, b), s.getContents())
    }

    @Test
    fun removedAttachmentLeavesSlotAndNewOnesGoLast() {
        val s = ChatInputState()
        s.setContents(listOf(a, UIMessagePart.Text("t"), b))
        editing(s)
        s.messageContent = listOf(b, c)
        assertEquals(listOf(UIMessagePart.Text("t"), b, c), s.getContents())
    }

    @Test
    fun afterReorderDisplayOrderIsUsed() {
        val s = ChatInputState()
        s.setContents(listOf(a, UIMessagePart.Text("t"), b, c))
        editing(s)
        s.moveAttachment(2, 0)
        assertEquals(listOf(c, a, b), s.messageContent)
        assertEquals(listOf(c, UIMessagePart.Text("t"), a, b), s.getContents())
    }

    @Test
    fun loadedMessageNotBeingEditedSendsTextFirst() {
        val s = ChatInputState()
        s.setContents(listOf(a, UIMessagePart.Text("t"), b))
        assertEquals(listOf(UIMessagePart.Text("t"), a, b), s.getContents())
    }

    @Test
    fun fileDeletionOnRemove() {
        val s = ChatInputState()
        assertTrue(s.shouldDeleteFileOnRemove(a))
        assertFalse(s.shouldDeleteFileOnRemove(remote))
        assertFalse(s.shouldDeleteFileOnRemove(UIMessagePart.Text("x")))
        s.setContents(listOf(a, UIMessagePart.Text("t")))
        editing(s)
        assertFalse(s.shouldDeleteFileOnRemove(a))
        assertTrue(s.shouldDeleteFileOnRemove(b))
        s.clearInput()
        assertTrue(s.shouldDeleteFileOnRemove(a))
    }
}
