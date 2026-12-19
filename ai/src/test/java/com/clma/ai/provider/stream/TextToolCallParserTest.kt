package com.clma.ai.provider.stream

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import com.clma.ai.core.InputSchema
import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for models that emit tool calls as literal text rather than as native
 * `tool_calls` deltas — seen both with Gemini Nano on-device and with the MiniMax-based free tier
 * behind an OpenAI-compatible gateway, where the raw `<tool_call>` markup was shown in the chat and
 * the tool was never executed.
 *
 * The first draft of this feature came from a community PR (#131); these tests keep its cases and
 * add the end-of-stream, disabled-fallback and empty-offer paths.
 */
class TextToolCallParserTest {

    private val echo = Tool(
        name = "agent-core",
        description = "core",
        parameters = {
            InputSchema.Obj(
                properties = JsonObject(mapOf("task" to JsonPrimitive("string"))),
                required = listOf("task"),
            )
        },
        execute = { emptyList() },
    )

    private val agent = Tool(
        name = "autonomous-agent",
        description = "agent",
        parameters = {
            InputSchema.Obj(
                properties = JsonObject(mapOf("goal" to JsonPrimitive("string"))),
                required = listOf("goal"),
            )
        },
        execute = { emptyList() },
    )

    /**
     * Feed the deltas then flush the tail, mirroring how the decoders drain the parser at end of
     * stream — the last few characters stay buffered in case they are a partial tag.
     */
    private fun parts(parser: TextToolCallParser, vararg deltas: String): List<UIMessagePart> {
        val out = deltas.flatMap { parser.feed(it) }.toMutableList()
        out += parser.flushPending()
        return out
    }

    private fun toolCalls(out: List<UIMessagePart>) = out.filterIsInstance<UIMessagePart.Tool>()

    private fun text(out: List<UIMessagePart>) =
        out.filterIsInstance<UIMessagePart.Text>().joinToString("") { it.text }

    @Test
    fun `parses a well formed text tool call`() {
        val parser = TextToolCallParser(listOf(echo))
        val out = parts(
            parser,
            "Let me check that. <tool_call>{\"name\":\"agent-core\",\"input\":{\"task\":\"battery\"}}</tool_call>"
        )
        val tool = toolCalls(out).single()
        assertEquals("agent-core", tool.toolName)
        assertTrue(tool.input.contains("\"task\":\"battery\""))
        assertEquals("tool_calls", parser.consumePendingFinishReason())
    }

    @Test
    fun `keeps the prose around the call`() {
        val parser = TextToolCallParser(listOf(echo))
        val out = parts(
            parser,
            "Checking now. <tool_call>{\"name\":\"agent-core\",\"input\":{\"task\":\"x\"}}</tool_call> Done."
        )
        assertEquals("Checking now.  Done.", text(out))
    }

    @Test
    fun `survives a tag split across stream chunks`() {
        val parser = TextToolCallParser(listOf(echo))
        val out = parts(
            parser,
            "<tool_", "call>{\"name\":\"agent-core\",", "\"input\":{\"task\":\"x\"}}</tool_", "call>"
        )
        assertEquals("agent-core", toolCalls(out).single().toolName)
    }

    @Test
    fun `handles zero width characters inside the tags`() {
        val parser = TextToolCallParser(listOf(echo))
        // These models sometimes wedge U+200B into the tag itself; matching must survive it.
        val zwsp = "\u200b"
        val out = parts(
            parser,
            "<${zwsp}tool_call>{\"name\":\"agent-core\",\"input\":{\"task\":\"y\"}}</${zwsp}tool_call>"
        )
        assertEquals("agent-core", toolCalls(out).single().toolName)
    }

    @Test
    fun `streams plain prose untouched when there is no tool call`() {
        val parser = TextToolCallParser(listOf(echo))
        val out = parts(parser, "Hello there, general Kenobi")
        assertEquals("Hello there, general Kenobi", text(out))
        assertTrue(toolCalls(out).isEmpty())
        assertNull(parser.consumePendingFinishReason())
    }

    @Test
    fun `refuses a tool that was never offered`() {
        val parser = TextToolCallParser(listOf(echo))
        val out = parts(parser, "<tool_call>{\"name\":\"rm-rf-slash\",\"input\":{}}</tool_call>")
        // Not dispatched — surfaced as visible text instead.
        assertTrue(toolCalls(out).isEmpty())
        assertTrue(text(out).contains("rm-rf-slash"))
        assertNull(parser.consumePendingFinishReason())
    }

    @Test
    fun `parses nothing at all when no tools were offered`() {
        // This is how the decoders implement the user-facing off switch.
        val parser = TextToolCallParser(emptyList())
        val out = parts(parser, "<tool_call>{\"name\":\"agent-core\",\"input\":{\"task\":\"x\"}}</tool_call>")
        assertTrue(toolCalls(out).isEmpty())
        assertTrue(text(out).contains("agent-core"))
        assertNull(parser.consumePendingFinishReason())
    }

    @Test
    fun `parses the arguments key as well as input`() {
        val parser = TextToolCallParser(listOf(echo))
        val out = parts(parser, "<tool_call>{\"name\":\"agent-core\",\"arguments\":{\"task\":\"z\"}}</tool_call>")
        assertEquals("agent-core", toolCalls(out).single().toolName)
    }

    @Test
    fun `nests a primitive input under the first required parameter`() {
        val parser = TextToolCallParser(listOf(echo))
        val out = parts(parser, "<tool_call>{\"name\":\"agent-core\",\"input\":\"battery level\"}</tool_call>")
        val tool = toolCalls(out).single()
        assertTrue(tool.input.contains("\"task\""))
        assertTrue(tool.input.contains("battery level"))
    }

    @Test
    fun `repairs a missing closing brace`() {
        val parser = TextToolCallParser(listOf(echo))
        val out = parts(parser, "<tool_call>{\"name\":\"agent-core\",\"input\":{\"task\":\"x\"}</tool_call>")
        assertEquals("agent-core", toolCalls(out).single().toolName)
        val tool = toolCalls(out).single()
        assertTrue(tool.input.contains("\"task\""))
    }

    @Test
    fun `parses two calls in one block`() {
        val parser = TextToolCallParser(listOf(echo, agent))
        val out = parts(
            parser,
            "<tool_call>{\"name\":\"agent-core\",\"input\":{\"task\":\"1\"}}</tool_call>" +
                "<tool_call>{\"name\":\"autonomous-agent\",\"input\":{\"goal\":\"2\"}}</tool_call>"
        )
        assertEquals(
            listOf("agent-core", "autonomous-agent"),
            toolCalls(out).map { it.toolName }
        )
    }

    @Test
    fun `shows malformed markup as text rather than swallowing it`() {
        val parser = TextToolCallParser(listOf(echo))
        val out = parts(parser, "<tool_call>not json at all</tool_call>")
        assertTrue(toolCalls(out).isEmpty())
        assertTrue(text(out).contains("not json"))
    }

    @Test
    fun `a plain delta is emitted whole rather than sliced at the tail`() {
        // Regression: the first version withheld a fixed number of trailing characters, so an
        // ordinary answer arrived split in two — and when the next thing was a structured tool
        // call, the withheld tail landed *after* that tool part (caught by the recorded
        // DeepSeek/OpenRouter stream traces).
        val parser = TextToolCallParser(listOf(echo))
        val prose = "I'll research each of these technologies independently."
        val out = parser.feed(prose)
        assertEquals(1, out.size)
        assertEquals(prose, (out.single() as UIMessagePart.Text).text)
    }

    @Test
    fun `a stray angle bracket does not hold the stream back`() {
        val parser = TextToolCallParser(listOf(echo))
        val out = parser.feed("a < b and c > d")
        assertEquals("a < b and c > d", text(out))
    }

    @Test
    fun `an unterminated tag is flushed as text at end of stream`() {
        val parser = TextToolCallParser(listOf(echo))
        val out = parts(parser, "working <tool_call>{\"name\":\"agent-core\",\"input\":{\"task\":\"x\"}}")
        assertTrue(toolCalls(out).isEmpty())
        assertEquals("working <tool_call>{\"name\":\"agent-core\",\"input\":{\"task\":\"x\"}}", text(out))
    }

    @Test
    fun `a partial opening tag at end of stream is not lost`() {
        val parser = TextToolCallParser(listOf(echo))
        val out = parts(parser, "hello <tool_")
        assertEquals("hello <tool_", text(out))
    }

    private val call = """{"name":"agent-core","parameters":{"task":"x"}}"""
    private val tagged = "<tool_call>$call</tool_call>"
    private val function = "<function=agent-core><parameter=task>x</parameter></function>"
    private val invoke = """<invoke name="agent-core"><parameter name="task">x</parameter></invoke>"""
    private val antmlInvoke =
        """<antml:invoke name='agent-core'><antml:parameter name='task'>x</antml:parameter></antml:invoke>"""

    private fun deepSeek(bar: Char, grouped: Boolean): String {
        fun token(name: String) = "<$bar$name$bar>"
        val inner = token("tool▁call▁begin") + "function" + token("tool▁sep") +
            "agent-core\n```json\n{\"task\":\"x\"}\n```" + token("tool▁call▁end")
        return if (grouped) token("tool▁calls▁begin") + inner + inner + token("tool▁calls▁end") else inner
    }

    @Test
    fun `long fragmented calls reset the closing cursor on consume and flush`() {
        val parser = TextToolCallParser(listOf(echo))
        val large = tagged.replace("\"x\"", "\"${"a".repeat(65536)}\"")
        val tail = deepSeek('|', grouped = true) + "<|python_tag|>$call<|eot_id|>" + tagged
        val out = parts(parser, *large.chunked(37).toTypedArray(), *tail.chunked(1).toTypedArray())
        assertEquals(5, toolCalls(out).size)
        assertTrue(toolCalls(out).first().input.length >= 65536)
        val truncated = large.dropLast(1)
        assertEquals(truncated, text(parts(parser, truncated)))
        assertEquals(1, toolCalls(parts(parser, tagged)).size)
    }

    @Test
    fun `all call formats survive every stream split without leaking markup`() {
        val cases = listOf(
            tagged to 1,
            "$tagged$tagged" to 2,
            "<tool_call>$function</tool_call>" to 1,
            function to 1,
            invoke to 1,
            "<function_calls>$invoke$invoke</function_calls>" to 2,
            "<antml:function_calls>$antmlInvoke</antml:function_calls>" to 1,
            antmlInvoke to 1,
            "```json\n$call\n```" to 1,
            "```json\n[$call,$call]\n```\n" to 2,
            deepSeek('｜', grouped = true) to 2,
            deepSeek('|', grouped = true) to 2,
            deepSeek('｜', grouped = false) to 1,
            deepSeek('|', grouped = false) to 1,
            "<|python_tag|>$call<|eom_id|>" to 1,
            "<|python_tag|>$call<|eot_id|>" to 1,
            "<|python_tag|>$call" to 1,
        )
        for ((source, count) in cases) {
            for (chunks in allSplits(source)) {
                val parser = TextToolCallParser(listOf(echo))
                val out = parts(parser, *chunks.toTypedArray())
                assertEquals(source, count, toolCalls(out).size)
                assertEquals(source, if (source.endsWith("```\n")) "\n" else "", text(out))
                assertEquals("tool_calls", parser.consumePendingFinishReason())
                toolCalls(out).forEach { assertEquals("""{"task":"x"}""", it.input) }
            }
        }
    }

    @Test
    fun `code quotations and noncalls pass through intact at every stream split`() {
        val unknown = call.replace("agent-core", "unknown")
        val cases = listOf(
            "```kotlin\n$tagged\n```\n",
            "```bash\necho hello\n```",
            "```xml\n$tagged\n```",
            "```text\n$invoke\n```",
            "````markdown\n```json\n$call\n```\n$tagged\n````",
            "~~~text\n$tagged\n~~~",
            "> ```xml\n> $tagged\n> ```",
            "Use `$tagged` to illustrate the syntax.",
            "The tag looks like \"$tagged\".",
            "For example: $tagged",
            "\"Use this: $tagged\"",
            "\\$tagged",
            "<\u200Btool_call>$unknown</tool_call>",
            "Example:\n\n$tagged",
            "> $tagged",
            "```json\n{\"name\":\"agent-core\",\"label\":\"demo\"}\n```",
            "```json\n$unknown\n```",
            "```json\n[$call,$unknown]\n```",
            "<tool_call> \n$unknown  </tool_call>",
            "<tool_call>\n$call",
            "<function_calls>$invoke",
            "```json\n$call",
            deepSeek('｜', grouped = true).substringBefore("<｜tool▁calls▁end｜>"),
            "<|python_tag|>{\"name\":",
            "<|python_t",
        )
        for (source in cases) {
            for (chunks in allSplits(source)) {
                val parser = TextToolCallParser(listOf(echo))
                val out = parts(parser, *chunks.toTypedArray())
                assertEquals(source, source, text(out))
                assertTrue(source, toolCalls(out).isEmpty())
                assertNull(parser.consumePendingFinishReason())
            }
        }
    }

    @Test
    fun `ordinary code fence ends before a subsequent call`() {
        val code = "```xml\n$tagged\n```\n"
        val out = parts(TextToolCallParser(listOf(echo)), code + tagged)
        assertEquals(code, text(out))
        assertEquals(1, toolCalls(out).size)
    }

    @Test
    fun `invalid arguments retain the original block and report the schema error`() {
        val tool = echo.copy(parameters = {
            InputSchema.Obj(
                properties = Json.parseToJsonElement(
                    """
                    {
                      "task":{"type":"string","enum":["x"]},
                      "flags":{"type":"array","items":{"type":"boolean"}},
                      "settings":{"type":"object","required":["count"],"properties":{"count":{"type":"integer"}}}
                    }
                    """.trimIndent(),
                ) as JsonObject,
                required = listOf("task"),
            )
        })
        val cases = listOf(
            "{}" to "missing task",
            """{"task":4}""" to "task expected string",
            """{"task":"y"}""" to "task is outside the allowed values",
            """{"task":"x","flags":"yes"}""" to "flags expected array",
            """{"task":"x","flags":["true"]}""" to "flags[0] expected boolean",
            """{"task":"x","settings":[]}""" to "settings expected object",
            """{"task":"x","settings":{}}""" to "missing settings.count",
            """{"task":"x","settings":{"count":1.5}}""" to "settings.count expected integer",
        )
        for ((input, error) in cases) {
            val parser = TextToolCallParser(listOf(tool))
            val source = "<tool_call> \n{\"name\":\"agent-core\",\"input\":$input} </tool_call>"
            val out = parts(parser, source)
            assertEquals(source, (out.first() as UIMessagePart.Text).text)
            assertTrue(text(out).contains("invalid tool arguments: $error"))
            assertTrue(toolCalls(out).isEmpty())
            assertNull(parser.consumePendingFinishReason())
        }

        val xml = "<function=agent-core><parameter=task>x</parameter>" +
            "<parameter=flags>[true]</parameter><parameter=settings>{\"count\":2}</parameter></function>"
        val part = toolCalls(parts(TextToolCallParser(listOf(tool)), xml)).single()
        assertEquals("""{"task":"x","flags":[true],"settings":{"count":2}}""", part.input)
    }

    @Test
    fun `a fenced batch with invalid arguments dispatches no calls`() {
        val invalid = """{"name":"agent-core","arguments":{}}"""
        val source = "```json\n[$call,$invalid]\n```"
        val parser = TextToolCallParser(listOf(echo))
        val out = parts(parser, source)
        assertEquals(source, (out.first() as UIMessagePart.Text).text)
        assertTrue(text(out).contains("invalid tool arguments: missing task"))
        assertTrue(toolCalls(out).isEmpty())
        assertNull(parser.consumePendingFinishReason())
    }

    @Test
    fun `recovered tool part has the same approval inputs as a structured part`() {
        val tool = echo.copy(
            needsApproval = { it is JsonObject && it["task"] == JsonPrimitive("x") },
            execute = { error("Parsing must not execute the tool") },
        )
        val recovered = toolCalls(parts(TextToolCallParser(listOf(tool)), tagged)).single()
        val structured = UIMessagePart.Tool("structured-id", tool.name, """{"task":"x"}""")
        assertEquals(structured, recovered.copy(toolCallId = structured.toolCallId))
        assertTrue(tool.needsApproval(recovered.inputAsJson()))
    }

    private fun allSplits(source: String): Sequence<List<String>> = sequence {
        for (index in 0..source.length) {
            yield(listOf(source.substring(0, index), source.substring(index)))
        }
        yield(source.map(Char::toString))
    }
}
