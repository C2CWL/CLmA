package com.clma.app.data.ai.tools

import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.ai.ConversationHandoff
import com.clma.app.data.ai.HandoffDraft
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandoffToolTest {
    @Test
    fun `success yields only a review draft and is allowed in chat mode`() = runBlocking {
        var preview: HandoffDraft? = null
        val tool = buildHandoffTool { preview = it }
        val response = tool.execute(buildJsonObject { put("body", "# PR1\nVerify CI first.") })
        val result = Json.parseToJsonElement((response.single() as UIMessagePart.Text).text).jsonObject
        assertTrue(ChatModeTools.isAllowed(tool.name))
        assertEquals(HandoffDraft("PR1", "# PR1\nVerify CI first."), preview)
        assertEquals("draft_ready", result.getValue("status").jsonPrimitive.content)
        assertFalse("conversationId" in result)
    }

    @Test
    fun `malformed empty and oversized payloads do not publish a draft`() = runBlocking {
        var preview: HandoffDraft? = null
        val tool = buildHandoffTool { preview = it }
        val invalid = listOf(
            Json.parseToJsonElement("[]"),
            Json.parseToJsonElement("""{"body":17}"""),
            buildJsonObject { put("body", " ") },
            buildJsonObject { put("body", "x".repeat(ConversationHandoff.MAX_BODY_CHARS + 1)) },
        )
        invalid.forEach { args ->
            val result = tool.execute(args).single() as UIMessagePart.Text
            assertFalse(Json.parseToJsonElement(result.text).jsonObject.getValue("ok").jsonPrimitive.boolean)
        }
        assertNull(preview)
    }
}
