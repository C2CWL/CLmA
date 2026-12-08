package com.clma.app.data.ai.compaction.tomc

import java.text.Normalizer

/**
 * Adapts the assignment replay and later-change evidence in TOMC strategies/latest.py.
 * Only explicit assignments establish a value. Possible changes retain both source lines.
 */
internal class TomcCurrentState {
    private data class Evidence(val source: String, val line: Int, val text: String, val position: Int) {
        fun location(): String = "$source:L$line"
    }

    private data class Fact(val key: String, val value: String, val evidence: Evidence, val doubt: Evidence? = null)

    data class Row(val position: Int, val text: String)

    private val facts = linkedMapOf<String, Fact>()
    private val assignmentKeys = hashMapOf<Int, Set<String>>()
    private var fence: String? = null
    private var lastSource: TomcAgentCompiler.Source? = null
    private var frontMatterLines = emptySet<Int>()
    private var previous = ""
    private var lastAssignedKey: String? = null
    private var unnamedSwitch: Evidence? = null

    fun append(source: TomcAgentCompiler.Source, line: Int, text: String, position: Int) {
        if (source.role != "user" && source.role != "assistant") return
        if (lastSource !== source) {
            fence = null
            previous = ""
            frontMatterLines = frontMatter(source.text)
            lastSource = source
        }
        if (line in frontMatterLines) return
        val delimiter = fencePattern.find(text)?.value
        if (delimiter != null) {
            val open = fence
            if (open == null) {
                fence = delimiter
            } else if (closesFence(text, delimiter, open)) {
                fence = null
            }
            previous = ""
            return
        }
        if (fence != null) return
        val statement = stripLabels(text, stripBullet = true)
        val isExample = hypotheticalPattern.containsMatchIn(statement) ||
            ((previous.endsWith(':') || previous.endsWith('：')) && exampleMarker.containsMatchIn(previous))
        previous = statement
        if (isExample) return

        val evidence = Evidence(source.id, line, text, position)
        val parts = splitAssignments(statement)
        val first = assignment(parts.first())
        if (first == null) {
            recordPossibleChange(evidence)
            return
        }

        val keys = mutableSetOf<String>()
        var onlyConfirmedAssignments = true
        for ((index, part) in parts.withIndex()) {
            val assignment = if (index == 0) first else assignment(part)
            if (assignment == null) {
                onlyConfirmedAssignments = false
                continue
            }
            val (key, value) = assignment
            val normalizedKey = identity(key)
            if (isUncertain(value)) {
                onlyConfirmedAssignments = false
                facts[normalizedKey]?.let { facts[normalizedKey] = it.copy(doubt = evidence) }
                continue
            }
            keys += normalizedKey
            facts[normalizedKey] = Fact(key, value, evidence)
            lastAssignedKey = normalizedKey
        }
        // A source line may carry several keys. Only drop it when all its
        // assignments are superseded, and don't drop prose mixed into it.
        if (onlyConfirmedAssignments && keys.isNotEmpty()) assignmentKeys[position] = keys
    }

    private fun recordPossibleChange(evidence: Evidence) {
        val text = evidence.text
        val announcesSwitch = switchTargetPattern.containsMatchIn(text)
        if (!announcesSwitch && !changePattern.containsMatchIn(text)) return
        val words = keyPattern.findAll(text).map { identity(it.value) }.toSet()
        val normalizedText = identity(text)
        val matches = facts.filter { (key, fact) ->
            mentions(key, normalizedText, words) ||
                identity(fact.value.trim('\'', '"', '\u0060')).let { value ->
                    value.length in 3..40 && mentions(value, normalizedText, words)
                }
        }.keys
        if (matches.isEmpty() && undoPattern.containsMatchIn(text)) {
            val latest = lastAssignedKey ?: return
            facts[latest] = facts.getValue(latest).copy(doubt = evidence)
        } else if (matches.isEmpty() && announcesSwitch) {
            unnamedSwitch = evidence
        }
        for (key in matches) {
            facts[key] = facts.getValue(key).copy(doubt = evidence)
        }
    }

    private fun assignment(part: String): Pair<String, String>? {
        val text = stripLabels(part)
        if (hypotheticalPattern.containsMatchIn(text)) return null
        val (key, delimiter, value) = assignmentPattern.matchEntire(text)?.destructured ?: return null
        if (delimiter == ":" || delimiter == "：") {
            if (identity(key) in proseLabels || value.length > 80 || value.startsWith("//") ||
                text.contains('=') || text.contains('＝') || speakerName.matches(key)
            ) {
                return null
            }
        }
        return key to value
    }

    private fun isUncertain(value: String): Boolean {
        if (value.endsWith('?') || value.endsWith('？')) return true
        val quoted = value.length >= 2 && quoteClose(value.first()) == value.last()
        return !quoted && uncertaintyPattern.containsMatchIn(value)
    }

    private fun stripLabels(text: String, stripBullet: Boolean = false): String {
        var stripped = text.trim()
        if (stripBullet) stripped = bulletPattern.replaceFirst(stripped, "")
        stripped = labelPattern.replaceFirst(stripped, "")
        val speaker = speakerPattern.find(stripped)
        if (speaker != null && normalizedAssignmentStart.containsMatchIn(stripped.drop(speaker.value.length))) {
            stripped = labelPattern.replaceFirst(stripped.drop(speaker.value.length), "")
        }
        return stripped
    }

    private fun splitAssignments(text: String): List<String> {
        val parts = mutableListOf<String>()
        var start = 0
        var quote: Char? = null
        var escaped = false
        for ((index, char) in text.withIndex()) {
            if (quote != null) {
                when {
                    escaped -> escaped = false
                    char == '\\' -> escaped = true
                    char == quote -> quote = null
                }
            } else if (char == ';' || char == '；') {
                parts += text.substring(start, index).trim()
                start = index + 1
            } else {
                val previous = text.getOrNull(index - 1)
                if (char != '\'' || previous?.isLetterOrDigit() != true) quote = quoteClose(char)
            }
        }
        return parts.apply { add(text.substring(start).trim()) }
    }

    private fun closesFence(text: String, delimiter: String, open: String): Boolean =
        delimiter.first() == open.first() && delimiter.length >= open.length && text.drop(delimiter.length).isBlank()

    private fun frontMatter(text: String): Set<Int> {
        val lines = text.lines().map(String::trim)
        val ignored = mutableSetOf<Int>()
        var codeFence: String? = null
        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            val delimiter = fencePattern.find(line)?.value
            if (delimiter != null) {
                val open = codeFence
                if (open == null) codeFence = delimiter
                else if (closesFence(line, delimiter, open)) codeFence = null
            }
            if (codeFence == null && line == "---") {
                var end = index + 1
                while (end < lines.size && end - index <= 30 && metadataPattern.containsMatchIn(lines[end])) end++
                if (end > index + 1 && lines.getOrNull(end) == "---") {
                    ignored += (index + 1)..(end + 1)
                    index = end
                }
            }
            index++
        }
        return ignored
    }

    private fun mentions(value: String, text: String, words: Set<String>): Boolean =
        value in words || when {
            value.any { it in '\u4e00'..'\u9fff' } -> text.contains(value)
            else -> Regex("""(?<![\p{L}\p{N}_])${Regex.escape(value)}(?![\p{L}\p{N}_])""").containsMatchIn(text)
        }

    fun isSuperseded(position: Int): Boolean =
        assignmentKeys[position]?.all { facts[it]?.evidence?.position != position } == true

    fun render(query: String, budget: Int): List<Row> {
        val queryText = identity(query)
        val words = keyPattern.findAll(queryText).map { it.value }.toSet()
        val asked = facts.keys.filter { mentions(it, queryText, words) }.toSet()
        val inferredKey = asked.singleOrNull()
        var remaining = budget
        return facts.values.sortedWith(
            compareByDescending<Fact> { identity(it.key) in asked }.thenByDescending { it.evidence.position },
        ).mapNotNull { fact ->
            val doubt = fact.doubt ?: unnamedSwitch?.takeIf {
                inferredKey == identity(fact.key) && it.position > fact.evidence.position
            }
            val label = if (doubt == null) "STATE" else "STATE?"
            val text = buildString {
                append("[$label source=${fact.evidence.location()}] ${fact.key} = ${fact.value}")
                doubt?.let { append(" [possible change source=${it.location()}] ${it.text}") }
            }
            val cost = TomcAgentCompiler.estimate("$text\n")
            if (cost > remaining) return@mapNotNull null
            remaining -= cost
            Row(fact.evidence.position, text)
        }
    }

    private companion object {
        val bulletPattern = Regex("""^(?:[-*+•]|\d{1,3}[.)、．])\s+""")
        val labelPattern = Regex(
            """^(?:(?:updated?|updates|correction|decision|edit|final(?:\s+decision)?|now|更新|更正|最终|最新|现在)\s*[:：,，]\s*)+""",
            RegexOption.IGNORE_CASE,
        )
        val speakerName = Regex("""[A-Z][a-z]+""")
        val speakerPattern = Regex("""^(?:[A-Z][a-z]+|(?i:user|assistant|human|ai)|用户|助手)\s*[:：]\s*""")
        val normalizedAssignmentStart = Regex("""^[\p{L}_][\p{L}\p{N}_.-]{0,23}\s*[=＝]""")
        val assignmentPattern = Regex("""^([\p{L}_][\p{L}\p{N}_.-]{0,23})\s*([=＝:：])\s*([^=＝\s].*)$""")
        val fencePattern = Regex("""^(?:\x60{3,}|~{3,})""")
        val metadataPattern = Regex("""^[\p{L}\p{N}_.-]+\s*[:：]""")
        val keyPattern = Regex("""[\p{L}_][\p{L}\p{N}_.-]*""")
        val proseLabels = setOf(
            "user", "assistant", "human", "ai", "system", "tool", "note", "error", "warning", "example",
            "summary", "http", "https", "ftp", "mailto", "question", "answer", "示例", "备注", "说明", "用户", "助手",
        )
        val uncertaintyPattern = Regex("""\b(?:might|maybe|possibly|probably)\b|可能|也许|或许|尚未确认""", RegexOption.IGNORE_CASE)
        val undoPattern = Regex("""\b(?:undo|revert(?:ed)?|scratch that|rolled back)\b|撤销|回滚|算了""", RegexOption.IGNORE_CASE)
        val switchTargetPattern = Regex(
            """\b(?:changed|switched|moved) to\s+[\p{L}\p{N}_]+|(?:改用|改成|改为|换成)\s*[\p{L}\p{N}_]+""",
            RegexOption.IGNORE_CASE,
        )
        val exampleMarker = Regex("""\b(?:for example|example|for instance|suppose|hypothetical)\b|例如|比如|假如|示例|举例""", RegexOption.IGNORE_CASE)
        val hypotheticalPattern = Regex(
            """^(?:for example|for instance|example\b|suppose|if\s|hypothetical\b|例如|比如|假如|如果|示例|举例)|\s(?:#|//)\s*(?:example|示例)""",
            RegexOption.IGNORE_CASE,
        )
        val changePattern = Regex(
            """\b(?:might|maybe|possibly|probably|changed|switched|replaced|no longer|instead|correction)\b""" +
                "|可能|也许|改用|改成|改为|不再|换成|调整|更正|${undoPattern.pattern}",
            RegexOption.IGNORE_CASE,
        )

        fun quoteClose(open: Char): Char? = when (open) {
            '"', '\'', '\u0060' -> open
            '“' -> '”'
            '‘' -> '’'
            else -> null
        }

        fun identity(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase()
    }
}
