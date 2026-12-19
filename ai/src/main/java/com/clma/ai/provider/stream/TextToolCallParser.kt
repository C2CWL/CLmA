package com.clma.ai.provider.stream

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import com.clma.ai.core.InputSchema
import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart

/** Recovers complete text-emitted tool calls while retaining prose and rejected blocks verbatim. */
internal class TextToolCallParser(tools: List<Tool> = emptyList()) {
    private val toolsByName = tools.associateBy { it.name }
    private val buffer = StringBuilder()
    // The pending block stays at offset zero until consumed. Only a partial delimiter
    // can begin before the next delta; never rescan the whole accumulated JSON body.
    private var scanned = 0
    private val original = StringBuilder()
    private var line = ""
    private var previousLine = ""
    private var pendingFinishReason: String? = null

    fun feed(delta: String): List<UIMessagePart> {
        if (delta.isEmpty()) return emptyList()
        if (toolsByName.isEmpty()) return listOf(UIMessagePart.Text(delta))
        original.append(delta)
        buffer.append(delta.filterNot { it in ZERO_WIDTH })
        return drain(endOfStream = false)
    }

    fun flushPending(): List<UIMessagePart> = drain(endOfStream = true).also {
        scanned = 0
        line = ""
        previousLine = ""
    }

    fun consumePendingFinishReason(): String? =
        pendingFinishReason.also { pendingFinishReason = null }

    private fun drain(endOfStream: Boolean): List<UIMessagePart> = buildList {
        while (buffer.isNotEmpty()) {
            val opener = OPENERS.find(buffer)
            val start = opener?.value
            val prefixLength = opener?.range?.first ?: if (endOfStream) {
                buffer.length
            } else {
                buffer.length - partialOpenerLength()
            }
            if (prefixLength > 0) add(UIMessagePart.Text(consume(prefixLength)))
            if (start == null) break

            val quoted = isQuoted()
            val block = when {
                start == "`" || start == "~~~" -> readCodeBlock(endOfStream, quoted)
                start == LLAMA -> readLlama(endOfStream)
                start in DEEP_OPENERS -> readDeepSeek(start)
                else -> readTagged(start)
            } ?: break

            val raw = consume(block.length, trackProse = block.calls == null || quoted)
            addAll(if (quoted) listOf(UIMessagePart.Text(raw)) else resolve(block.calls, raw))
        }
        if (endOfStream && original.isNotEmpty()) {
            add(UIMessagePart.Text(original.toString()))
            original.clear()
            buffer.clear()
        }
    }

    private fun consume(length: Int, trackProse: Boolean = true): String {
        // Scan normalized characters for delimiters but keep the source spelling on text paths.
        var rawLength = length
        if (original.length != buffer.length) {
            rawLength = 0
            var matched = 0
            while (matched < length) {
                if (original[rawLength++] !in ZERO_WIDTH) matched++
            }
        }
        val normalized = buffer.substring(0, length)
        if (trackProse) {
            normalized.splitToSequence('\n').forEachIndexed { index, segment ->
                if (index > 0) {
                    if (line.isNotBlank()) previousLine = line.trimEnd()
                    line = ""
                }
                line = (line + segment).takeLast(256)
            }
        } else if ('\n' in normalized) {
            line = ""
            previousLine = ""
        }
        scanned = 0
        buffer.delete(0, length)
        return original.substring(0, rawLength).also { original.delete(0, rawLength) }
    }

    private fun partialOpenerLength(): Int = STARTS.maxOf { opener ->
        val limit = minOf(opener.length - 1, buffer.length)
        (limit downTo 1).firstOrNull { length ->
            buffer.regionMatches(buffer.length - length, opener, 0, length)
        } ?: 0
    }

    private fun isQuoted(): Boolean {
        val prefix = line.trim()
        return prefix.startsWith('>') || prefix.endsWith('\\') ||
            prefix.lastOrNull() in QUOTES || prefix.count { it == '"' } % 2 != 0 ||
            prefix.lastIndexOf('“') > prefix.lastIndexOf('”') ||
            prefix.lastIndexOf('‘') > prefix.lastIndexOf('’') ||
            EXAMPLE.containsMatchIn(prefix) ||
            (prefix.isEmpty() && previousLine.endsWith(':') && EXAMPLE.containsMatchIn(previousLine))
    }

    private data class Block(val length: Int, val calls: List<Call>? = null)

    private data class Call(val name: String, val input: JsonElement?, val xml: Map<String, String>? = null)

    private fun readCodeBlock(endOfStream: Boolean, quoted: Boolean): Block? {
        val run = buffer.takeWhile { it == buffer[0] }.length
        if (run == buffer.length && !endOfStream) return null
        val delimiter = buffer.substring(0, run)
        if (run < 3) {
            val close = Regex("(?<!`)$delimiter(?!`)").find(buffer, run) ?: return null
            if (close.range.last == buffer.lastIndex && !endOfStream) return null
            return Block(close.range.last + 1)
        }

        val headerEnd = buffer.indexOf('\n', run)
        if (headerEnd < 0) return null
        val marker = Regex.escape(delimiter)
        val extra = Regex.escape(delimiter.take(1))
        val end = if (endOfStream) "(?=\\r?\\n|\\z)" else "(?=\\r?\\n)"
        val quotePrefix = if (line.trimStart().startsWith('>')) "(?:> ?)*" else ""
        val closing = Regex("(?m)^ {0,3}$quotePrefix$marker$extra*[ \\t]*$end")
        val close = closing.find(buffer, headerEnd + 1) ?: return null
        val language = buffer.substring(run, headerEnd).trim()
        val calls = if (!quoted && line.isBlank() && line.length <= 3 && language.equals("json", ignoreCase = true)) {
            val body = buffer.substring(headerEnd + 1, close.range.first)
            readJsonCalls(body)
        } else {
            null
        }
        return Block(close.range.last + 1, calls)
    }

    private fun closingOffset(openerLength: Int, delimiterLength: Int): Int =
        maxOf(openerLength, scanned - delimiterLength + 1).also { scanned = buffer.length }

    private fun readTagged(start: String): Block? {
        val tag = start.drop(1).trimEnd('>', '=', ' ')
        val close = "</$tag>"
        val end = buffer.indexOf(close, closingOffset(start.length, close.length))
        if (end < 0) return null
        val length = end + close.length
        val body = buffer.substring(start.length, end).trim()
        val calls = when (tag) {
            "tool_call" -> {
                parseLenient(body)?.let(::readCall)?.let(::listOf)
                    ?: readXmlCalls(body)
            }
            "function", "invoke", "antml:invoke" -> readXmlCalls(buffer.substring(0, length))
            else -> readXmlCalls(body)
        }
        return Block(length, calls)
    }

    private fun readLlama(endOfStream: Boolean): Block? {
        val end = LLAMA_END.find(buffer, closingOffset(LLAMA.length, "<|eom_id|>".length))
        if (end == null && !endOfStream) return null
        val body = buffer.substring(LLAMA.length, end?.range?.first ?: buffer.length)
        val call = (parseJson(body) as? JsonObject)?.let(::readCall)
        return Block(end?.range?.last?.plus(1) ?: buffer.length, call?.let(::listOf))
    }

    private fun readDeepSeek(start: String): Block? {
        val bar = start[1]
        val callBegin = "<${bar}tool▁call▁begin$bar>"
        val callEnd = "<${bar}tool▁call▁end$bar>"
        val groupEnd = "<${bar}tool▁calls▁end$bar>"
        val separator = "<${bar}tool▁sep$bar>"
        val grouped = start != callBegin
        val closing = if (grouped) groupEnd else callEnd
        val end = buffer.indexOf(closing, closingOffset(start.length, closing.length))
        if (end < 0) return null
        val length = end + closing.length
        val payload = Regex(
            """function${Regex.escape(separator)}([^\r\n]+)\r?\n```json[ \t]*\r?\n(.*?)\r?\n```""",
            RegexOption.DOT_MATCHES_ALL,
        )
        val pattern = if (grouped) {
            Regex(Regex.escape(callBegin) + payload.pattern + Regex.escape(callEnd), RegexOption.DOT_MATCHES_ALL)
        } else {
            payload
        }
        val body = buffer.substring(start.length, end)
        val calls = readSequence(body, pattern) { match ->
            val input = parseJson(match.groupValues[2]) as? JsonObject ?: return@readSequence null
            Call(match.groupValues[1].trim(), input)
        }
        return Block(length, calls)
    }

    private fun readXmlCalls(body: String): List<Call>? = readSequence(body, XML_CALL) { match ->
        val tag = match.groupValues[1]
        val name = readXmlName(match.groupValues[2], tag == "function") ?: return@readSequence null
        val parameters = readSequence(match.groupValues[3], XML_PARAMETER, allowEmpty = true) { parameter ->
            val key = readXmlName(parameter.groupValues[2], tag == "function") ?: return@readSequence null
            key to XML_ENTITY.replace(parameter.groupValues[3].trim()) { XML_ENTITIES.getValue(it.value) }
        } ?: return@readSequence null
        val values = parameters.toMap()
        if (values.size != parameters.size) return@readSequence null
        Call(name, null, values)
    }

    private fun readXmlName(attributes: String, assignment: Boolean): String? {
        val match = (if (assignment) XML_ASSIGNMENT else XML_NAME).matchEntire(attributes) ?: return null
        return match.groupValues.drop(1).firstOrNull { it.isNotEmpty() }
    }

    private fun <T> readSequence(
        body: String,
        pattern: Regex,
        allowEmpty: Boolean = false,
        read: (MatchResult) -> T?,
    ): List<T>? {
        val values = mutableListOf<T>()
        var position = 0
        for (match in pattern.findAll(body)) {
            if (body.substring(position, match.range.first).isNotBlank()) return null
            values += read(match) ?: return null
            position = match.range.last + 1
        }
        return values.takeIf { (allowEmpty || it.isNotEmpty()) && body.substring(position).isBlank() }
    }

    private fun readJsonCalls(body: String): List<Call>? {
        val value = parseJson(body)
        val objects = when (value) {
            is JsonObject -> listOf(value)
            is JsonArray -> value
            else -> return null
        }
        if (objects.isEmpty()) return null
        return objects.map { item ->
            val obj = item as? JsonObject ?: return null
            if (obj.keys.count { it in ARGUMENT_KEYS } != 1 || obj.size != 2) return null
            readCall(obj) ?: return null
        }
    }

    private fun readCall(obj: JsonObject): Call? {
        val name = (obj["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?.takeIf { it.isNotBlank() } ?: return null
        return Call(name, ARGUMENT_KEYS.firstNotNullOfOrNull { obj[it] })
    }

    private fun resolve(calls: List<Call>?, raw: String): List<UIMessagePart> {
        if (calls == null || calls.any { it.name !in toolsByName }) return listOf(UIMessagePart.Text(raw))
        val parts = calls.map { call ->
            val tool = toolsByName.getValue(call.name)
            val schema = try {
                tool.parameters() as? InputSchema.Obj
            } catch (_: Exception) {
                return invalid(raw, "schema unavailable")
            }
            val input = prepareInput(call, schema)
            if (schema != null) {
                val obj = input as? JsonObject ?: return invalid(raw, "expected object")
                validateObject(obj, schema.properties, schema.required.orEmpty(), "")?.let {
                    return invalid(raw, it)
                }
            }
            UIMessagePart.Tool(
                toolCallId = "text-tool-${java.util.UUID.randomUUID()}",
                toolName = tool.name,
                input = input.toString(),
                output = emptyList(),
            )
        }
        pendingFinishReason = "tool_calls"
        return parts
    }

    private fun invalid(raw: String, reason: String): List<UIMessagePart> = listOf(
        UIMessagePart.Text(raw),
        UIMessagePart.Text(" [工具调用参数无效 / invalid tool arguments: ${reason.take(120)}]"),
    )

    private fun prepareInput(call: Call, schema: InputSchema.Obj?): JsonElement {
        call.xml?.let { values ->
            return JsonObject(values.mapValues { (key, value) ->
                val property = schema?.properties?.get(key)
                if (propertyType(property) in JSON_VALUE_TYPES) parseJson(value) ?: JsonPrimitive(value)
                else JsonPrimitive(value)
            })
        }
        return when (val input = call.input) {
            null, JsonNull -> JsonObject(emptyMap())
            is JsonPrimitive -> {
                val key = schema?.required?.firstOrNull() ?: schema?.properties?.keys?.firstOrNull() ?: "command"
                JsonObject(mapOf(key to JsonPrimitive(input.content)))
            }
            else -> input
        }
    }

    private fun validateObject(
        value: JsonObject,
        properties: JsonObject,
        required: List<String>,
        path: String,
    ): String? {
        required.firstOrNull { it !in value }?.let { return "missing $path$it" }
        for ((key, property) in properties) {
            val member = value[key] ?: continue
            validateValue(member, property, "$path$key")?.let { return it }
        }
        return null
    }

    private fun propertyType(schema: JsonElement?): String? =
        ((if (schema is JsonObject) schema["type"] else schema) as? JsonPrimitive)?.contentOrNull

    private fun validateValue(value: JsonElement, schema: JsonElement, path: String): String? {
        val definition = schema as? JsonObject
        val types = (definition?.get("type") as? JsonArray)?.mapNotNull {
            (it as? JsonPrimitive)?.contentOrNull
        } ?: listOfNotNull(propertyType(schema))
        if (types.isNotEmpty() && types.none { matchesType(value, it) }) {
            return "$path expected ${types.joinToString(" or ")}"
        }
        val allowed = definition?.get("enum") as? JsonArray
        if (allowed != null && value !in allowed) return "$path is outside the allowed values"

        if (value is JsonObject && definition != null) {
            val properties = definition["properties"] as? JsonObject ?: JsonObject(emptyMap())
            val required = (definition["required"] as? JsonArray).orEmpty().mapNotNull {
                (it as? JsonPrimitive)?.contentOrNull
            }
            return validateObject(value, properties, required, "$path.")
        }
        val items = definition?.get("items")
        if (value is JsonArray && items != null) {
            value.forEachIndexed { index, item ->
                validateValue(item, items, "$path[$index]")?.let { return it }
            }
        }
        return null
    }

    private fun matchesType(value: JsonElement, type: String): Boolean {
        val primitive = (value as? JsonPrimitive)?.takeUnless { it.isString }
        return when (type) {
            "object" -> value is JsonObject
            "array" -> value is JsonArray
            "string" -> (value as? JsonPrimitive)?.isString == true
            "boolean" -> primitive?.booleanOrNull != null
            "number" -> primitive?.content?.toBigDecimalOrNull() != null
            "integer" -> primitive?.content?.toBigDecimalOrNull()?.let {
                it.scale() <= 0 || it.stripTrailingZeros().scale() <= 0
            } == true
            "null" -> value == JsonNull
            else -> true
        }
    }

    private fun parseJson(body: String): JsonElement? = try {
        Json.parseToJsonElement(body)
    } catch (_: IllegalArgumentException) {
        null
    }

    /**
     * Parses [body] as a JSON object, repairing the malformations these models actually emit — wrong
     * closing punctuation (`}>` instead of `}}`), unbalanced braces (one `}` short), trailing commas.
     * Returns null only when no amount of repair makes the text parse, in which case the caller
     * surfaces the raw markup as text so the user sees what the model tried to emit.
     */
    private fun parseLenient(body: String): JsonObject? {
        (parseJson(body) as? JsonObject)?.let { return it }
        val candidates = buildList {
            add(body.replace(Regex("""\}\s*>\s*$"""), "}}"))
            add(body.replace("}>", "}}"))
            add(body.replace(Regex(""",\s*\}"""), "}").replace(Regex(""",\s*\]"""), "]"))
            val balance = body.count { it == '{' } - body.count { it == '}' }
            if (balance > 0) add(body + "}".repeat(balance))
        }
        return candidates.firstNotNullOfOrNull { parseJson(it) as? JsonObject }
    }

    private companion object {
        val ZERO_WIDTH = setOf('\u200B', '\u200C', '\u200D', '\u2060', '\uFEFF')
        val QUOTES = setOf('"', '\'', '“', '‘')
        val EXAMPLE = Regex(
            """\b(?:examples?|syntax|markup|literal|sample|quoted?|format|looks\s+like|such\s+as)\b""",
            RegexOption.IGNORE_CASE,
        )
        val ARGUMENT_KEYS = listOf("input", "arguments", "parameters")
        val JSON_VALUE_TYPES = setOf("array", "object", "boolean", "integer", "number", "null")
        const val LLAMA = "<|python_tag|>"
        val LLAMA_END = Regex("""<\|(?:eom|eot)_id\|>""")
        val DEEP_OPENERS = listOf(
            "<｜tool▁calls▁begin｜>",
            "<｜tool▁call▁begin｜>",
            "<|tool▁calls▁begin|>",
            "<|tool▁call▁begin|>",
        )
        val STARTS = listOf(
            "`", "~~~", "<tool_call>", "<function=", "<invoke ", "<function_calls>",
            "<antml:function_calls>", "<antml:invoke ", LLAMA,
        ) + DEEP_OPENERS
        val OPENERS = Regex(STARTS.joinToString("|", transform = Regex::escape))
        val XML_CALL = Regex("""<(function|(?:antml:)?invoke)([^>]*)>(.*?)</\1>""", RegexOption.DOT_MATCHES_ALL)
        val XML_PARAMETER = Regex("""<((?:antml:)?parameter)([^>]*)>(.*?)</\1>""", RegexOption.DOT_MATCHES_ALL)
        val XML_ASSIGNMENT = Regex("""=\s*(?:"([^"]+)"|'([^']+)'|([^\s"'<>]+))\s*""")
        val XML_NAME = Regex("""\s+name\s*=\s*(?:"([^"]+)"|'([^']+)')\s*""")
        val XML_ENTITIES = mapOf("&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&apos;" to "'")
        val XML_ENTITY = Regex(XML_ENTITIES.keys.joinToString("|", transform = Regex::escape))
    }
}
