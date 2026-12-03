package com.clma.app.data.ai.compaction.tomc

import java.text.Normalizer

/**
 * Adapts the assignment replay and later-change evidence in TOMC strategies/latest.py.
 * Only explicit, single-key assignments establish a value. A possible change retains both sources.
 */
internal class TomcCurrentState {
    private data class Evidence(val source: String, val line: Int, val text: String, val position: Int) {
        fun location(): String = "$source:L$line"
    }

    private data class Fact(val key: String, val value: String, val evidence: Evidence, val doubt: Evidence? = null)

    data class Row(val position: Int, val text: String)

    private val facts = linkedMapOf<String, Fact>()
    private val assignmentKeys = hashMapOf<Int, String>()
    private var inCode = false
    private var lastSource: String? = null
    private var unnamedSwitch: Evidence? = null

    fun append(source: TomcAgentCompiler.Source, line: Int, text: String, position: Int) {
        if (source.role != "user" && source.role != "assistant") return
        if (lastSource != source.id) {
            inCode = false
            lastSource = source.id
        }
        if (text.startsWith("```") || text.startsWith("~~~")) {
            inCode = !inCode
            return
        }
        if (inCode) return
        if (hypotheticalPattern.containsMatchIn(text)) return
        val evidence = Evidence(source.id, line, text, position)
        val statement = labelPattern.replaceFirst(text, "")
        val assignment = assignmentPattern.matchEntire(statement)
        if (assignment != null) {
            val (key, delimiter, value) = assignment.destructured
            val normalizedKey = identity(key)
            val uncertain = uncertaintyPattern.containsMatchIn(value) || value.endsWith('?') || value.endsWith('？')
            val isSetting = delimiter == "=" || delimiter == "＝" ||
                (normalizedKey !in proseLabels && value.length <= 80 && !value.startsWith("//"))
            if (isSetting && !uncertain) {
                assignmentKeys[position] = normalizedKey
                facts[normalizedKey] = Fact(key, value, evidence)
                return
            }
        }
        val announcesSwitch = switchTargetPattern.containsMatchIn(text)
        if (!announcesSwitch && !changePattern.containsMatchIn(text)) return
        val words = keyPattern.findAll(text).map { identity(it.value) }.toSet()
        val normalizedText = identity(text)
        val matches = facts.filter { (key, fact) ->
            mentions(key, normalizedText, words) ||
                identity(fact.value.trim('\'', '"', '`')).let { value ->
                    value.length in 3..40 && mentions(value, normalizedText, words)
                }
        }.keys
        if (matches.isEmpty() && undoPattern.containsMatchIn(text)) {
            val latest = facts.maxByOrNull { it.value.evidence.position }?.key ?: return
            facts[latest] = facts.getValue(latest).copy(doubt = evidence)
        } else if (matches.isEmpty() && announcesSwitch) {
            unnamedSwitch = evidence
        }
        for (key in matches) {
            facts[key] = facts.getValue(key).copy(doubt = evidence)
        }
    }

    private fun mentions(value: String, text: String, words: Set<String>): Boolean =
        value in words || when {
            value.any { it in '\u4e00'..'\u9fff' } -> text.contains(value)
            else -> Regex("""(?<![\p{L}\p{N}_])${Regex.escape(value)}(?![\p{L}\p{N}_])""").containsMatchIn(text)
        }

    fun isSuperseded(position: Int): Boolean =
        assignmentKeys[position]?.let { facts[it]?.evidence?.position != position } == true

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
        val labelPattern = Regex(
            """^(?:[-*•]\s+)?(?:(?:update|correction|decision|更新|更正|最终)\s*[:：]\s*)?""",
            RegexOption.IGNORE_CASE,
        )
        val assignmentPattern = Regex("""^([\p{L}_][\p{L}\p{N}_.-]{0,23})\s*([=＝:：])(?![=＝])\s*(\S.*)$""")
        val keyPattern = Regex("""[\p{L}_][\p{L}\p{N}_.-]*""")
        val proseLabels = setOf("note", "error", "warning", "example", "summary", "http", "https", "示例", "备注", "说明")
        val uncertaintyPattern = Regex("""\b(?:might|maybe|possibly|probably)\b|可能|也许""", RegexOption.IGNORE_CASE)
        val undoPattern = Regex("""\b(?:undo|revert(?:ed)?|scratch that|rolled back)\b|撤销|回滚|算了""", RegexOption.IGNORE_CASE)
        val switchTargetPattern = Regex(
            """\b(?:changed|switched|moved) to\s+[\p{L}\p{N}_]+|(?:改用|改成|改为|换成)\s*[\p{L}\p{N}_]+""",
            RegexOption.IGNORE_CASE,
        )
        val hypotheticalPattern = Regex(
            """^(?:for example|suppose|if |例如|比如|假如|如果)|\s(?:#|//)\s*(?:example|示例)""",
            RegexOption.IGNORE_CASE,
        )
        val changePattern = Regex(
            """\b(?:might|maybe|possibly|probably|changed|switched|replaced|no longer|instead|correction)\b""" +
                "|可能|也许|改用|改成|改为|不再|换成|调整|更正|${undoPattern.pattern}",
            RegexOption.IGNORE_CASE,
        )

        fun identity(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase()
    }
}
