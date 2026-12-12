package com.clma.app.data.ai.tools

import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedSshChatArgumentsTest {
    private val received = mutableListOf<JsonObject>()
    private val ssh = Tool(name = "ssh_exec_saved", description = "test", needsApproval = { true }) {
        received.add(it.jsonObject)
        emptyList()
    }
    private val other = ssh.copy(name = "other")
    private fun args(command: String = "date", vararg fields: Pair<String, String>) = buildJsonObject {
        put("name", "example")
        put("command", command)
        fields.forEach { (key, value) -> put(key, value) }
    }

    @Test
    fun `empty model padding is equivalent to omission and approval stays attached`() = runBlocking {
        val tool = ChatToolSurface(listOf(ssh)).tools().single()
        assertSame(ssh.needsApproval, tool.needsApproval)
        tool.execute(args("date", "stdin" to "", "stdin_secret" to "", "stdout_secret" to "", "stdout_secret_purpose" to ""))
        assertEquals(args(), received.single())
    }

    @Test
    fun `real vault references and whitespace data are preserved`() = runBlocking {
        val tool = ChatToolSurface(listOf(ssh)).tools().single()
        val refs = args("date", "stdin_secret" to "source", "stdout_secret" to "target", "stdout_secret_purpose" to "backup")
        tool.execute(JsonObject(refs + ("stdin" to kotlinx.serialization.json.JsonPrimitive(""))))
        val plain = args("date", "stdin" to " \n")
        tool.execute(plain)
        assertEquals(listOf(refs, plain), received)
    }

    @Test
    fun `invalid reference cannot turn into plain input or unprotected output`() = runBlocking {
        for (bad in listOf(
            args("date", "stdin_secret" to "", "stdin" to "data"),
            args("date", "stdin_secret" to "source", "stdin" to "data"),
            args("date", "stdin_secret" to " "),
            args("date", "stdout_secret" to " "),
            args("date", "stdout_secret" to "", "stdout_secret_purpose" to "backup"),
            args("date", "stdout_secret_purpose" to "backup"),
        )) {
            val output = ChatToolSurface(listOf(ssh)).tools().single().execute(bad)
            assertTrue((output.single() as UIMessagePart.Text).text.contains("No command ran"))
        }
        assertTrue(received.isEmpty())
    }

    @Test
    fun `changed commands do not reset the same argument error and next turn recovers`() = runBlocking {
        val surface = ChatToolSurface(listOf(ssh, other))
        val tool = surface.tools().first()
        for (cmd in listOf("date", "pwd")) {
            surface.tools().first().execute(args(cmd, "stdin_secret" to "", "stdin" to "data"))
        }
        assertSame(other, surface.tools().single())
        tool.execute(args())
        assertTrue(received.isEmpty())
        ChatToolSurface(listOf(ssh)).tools().single().execute(args())
        assertEquals(args(), received.single())
    }

    @Test
    fun `correcting arguments clears the streak`() = runBlocking {
        val surface = ChatToolSurface(listOf(ssh))
        repeat(2) {
            surface.tools().single().execute(args("date", "stdin_secret" to " "))
            surface.tools().single().execute(args())
        }
        assertEquals(2, received.size)
    }
}
