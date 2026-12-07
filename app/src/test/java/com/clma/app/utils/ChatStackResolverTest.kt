package com.clma.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatStackResolverTest {

    @Test
    fun `deep link present and differs from default pushes deep link on top`() {
        val result = resolveInitialChatStack(
            deepLinkConversationId = "deep-link-id",
            createNewOnStart = true,
            lastConversationId = null,
            newId = { "default-id" },
        )
        assertEquals(listOf("default-id", "deep-link-id"), result)
    }

    @Test
    fun `deep link present but equal to default does not duplicate`() {
        val result = resolveInitialChatStack(
            deepLinkConversationId = "same-id",
            createNewOnStart = false,
            lastConversationId = "same-id",
            newId = { "unused" },
        )
        assertEquals(listOf("same-id"), result)
    }

    @Test
    fun `no deep link and createNew true starts a fresh conversation`() {
        val result = resolveInitialChatStack(
            deepLinkConversationId = null,
            createNewOnStart = true,
            lastConversationId = "last-id",
            newId = { "new-id" },
        )
        assertEquals(listOf("new-id"), result)
    }

    @Test
    fun `no deep link and createNew false resumes last conversation`() {
        val result = resolveInitialChatStack(
            deepLinkConversationId = null,
            createNewOnStart = false,
            lastConversationId = "last-id",
            newId = { "new-id" },
        )
        assertEquals(listOf("last-id"), result)
    }

    @Test
    fun `no deep link, createNew false and no last conversation falls back to a new one`() {
        val result = resolveInitialChatStack(
            deepLinkConversationId = null,
            createNewOnStart = false,
            lastConversationId = null,
            newId = { "new-id" },
        )
        assertEquals(listOf("new-id"), result)
    }

    @Test
    fun `only a generated blank chat can skip the restored chat access check`() {
        assertEquals("new", resolveInitialChatLaunch(null, true, "old") { "new" }.freshChatId)
        assertEquals(null, resolveInitialChatLaunch(null, false, "old") { "new" }.freshChatId)
        val linked = resolveInitialChatLaunch("linked", true, "old") { "new" }
        assertEquals(listOf("new", "linked"), linked.chatIds)
        assertEquals("new", linked.freshChatId)
        assertEquals(null, resolveInitialChatLaunch("linked", true, null) { "linked" }.freshChatId)
    }

    @Test
    fun `the initial fresh chat permission cannot be reused after navigation`() {
        val credit = resolveInitialChatLaunch(null, true, null) { "new" }.freshChatCredit()
        assertEquals(false, credit.claim("old"))
        assertEquals(true, credit.claim("new"))
        assertEquals(false, credit.claim("new"))
    }
}
