package com.clma.app.data.ai.tools

import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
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
    fun `repeated padding never pauses saved ssh`() = runBlocking {
        val surface = ChatToolSurface(listOf(ssh))
        for (padding in listOf(JsonNull, JsonPrimitive(""), JsonPrimitive("  "), JsonPrimitive("\t\n"))) {
            val padded = buildJsonObject {
                put("name", "example")
                put("command", "date")
                put("stdin", JsonNull)
                put("stdin_secret", padding)
                put("stdout_secret", padding)
                put("stdout_secret_purpose", padding)
            }
            repeat(2) { surface.tools().single().execute(padded) }
        }
        assertEquals(List(8) { args() }, received)
    }

    @Test
    fun `literal names and malformed nonblank targets reach vault validation unchanged`() = runBlocking {
        val tool = ChatToolSurface(listOf(ssh)).tools().single()
        for (name in listOf("null", "none", " target ", "bad-name")) {
            val original = args("date", "stdout_secret" to name)
            tool.execute(original)
            assertEquals(original, received.last())
        }
    }

    @Test
    fun `purpose without a target still pauses on repeated errors`() = runBlocking {
        val surface = ChatToolSurface(listOf(ssh, other))
        for (name in listOf(JsonNull, JsonPrimitive(" "))) {
            val bad = JsonObject(args("date", "stdout_secret_purpose" to "backup") + ("stdout_secret" to name))
            val result = surface.tools().first().execute(bad).single() as UIMessagePart.Text
            assertTrue(result.text.contains("invalid_output_secret_name"))
        }
        assertSame(other, surface.tools().single())
        assertTrue(received.isEmpty())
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
            args("date", "stdin_secret" to " ", "stdin" to "data"),
            args("date", "stdout_secret" to " ", "stdout_secret_purpose" to "backup"),
            args("date", "background" to "true", "stdout_secret" to "token"),
            args("date", "background" to "true", "stdin" to " "),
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
            surface.tools().single().execute(args("date", "stdout_secret_purpose" to "backup"))
            surface.tools().single().execute(args("date", "stdout_secret" to " "))
        }
        assertEquals(2, received.size)
    }
}
