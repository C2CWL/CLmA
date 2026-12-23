package com.clma.app.service

import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessage

internal const val TITLE_FALLBACK_MAX_CHARS = 32
private const val CJK_TITLE_LIMIT = 18
private val whitespace = Regex("""\s+""")
private val separator = Regex("[，。！？；,]|[!?;](?=\\s|$)")
private val courtesy = Regex("^(?:你好|麻烦你|请问|请你|帮我|能不能帮我|能否帮我|很多时候|其实|现在|又(?=无法|不|失败))++")
private val bugLabel = Regex("([A-Za-z][A-Za-z0-9._-]*?)Bug")
private val topic = Regex("中断|截断|无法|失败|异常|报错|错误|闪退|崩溃|不太|不能|没有|修复|优化|添加|支持|改成|增加")

/** Local extraction only. Do not use assistant/tool output or send another request. */
internal fun titleFallbackFrom(messages: List<UIMessage>): String? {
    val text = messages.asSequence().filter { it.role == MessageRole.USER }
        .map { it.toText() }.firstOrNull { it.isNotBlank() } ?: return null
    val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
    val first = lines.first().replace(whitespace, " ")
    if (first.none { it in '\u4e00'..'\u9fff' } && !first.endsWith("Bug", ignoreCase = true)) {
        return first.limitTitle(TITLE_FALLBACK_MAX_CHARS)
    }

    val clauses = lines.take(3).takeWhile { !it.startsWith("```") }
        .flatMap { separator.splitToSequence(it.take(512)) }
        .map { it.trim().replace(whitespace, " ") }
        .filter { it.isNotEmpty() }.take(6).toList()
    val label = clauses.firstOrNull() ?: return first.limitTitle(CJK_TITLE_LIMIT)
    val project = bugLabel.matchEntire(label)?.groupValues?.get(1)
    val skipLabel = project != null || label.equals("bug", ignoreCase = true)
    val candidates = clauses.drop(if (skipLabel) 1 else 0)
        .map { it.replace(courtesy, "").trim() }
        .map { it.removeSuffix("啊").removeSuffix("了").trimEnd() }
        .filterNot { it.isBlank() || it in listOf("看", "看看", "看一下", "这个", "有个问题") }
    val lead = candidates.firstOrNull() ?: return first.limitTitle(CJK_TITLE_LIMIT)
    // Keep the subject when the symptom is in a later clause.
    val detail = candidates.drop(1).firstOrNull { topic.containsMatchIn(it) }
    val title = when {
        project != null -> "$project $lead"
        detail != null && !topic.containsMatchIn(lead) && lead.length <= 8 -> "$lead $detail"
        else -> lead
    }
    return title.limitTitle(if (title.any { it in '\u4e00'..'\u9fff' }) CJK_TITLE_LIMIT else TITLE_FALLBACK_MAX_CHARS)
}

private fun String.limitTitle(max: Int): String =
    if (length <= max) this else take(offsetByCodePoints(0, minOf(max, codePointCount(0, length)))).trimEnd()

/** Background generation must not clobber a title the user or an earlier run already set. */
internal fun shouldWriteTitle(force: Boolean, storedTitle: String): Boolean = force || storedTitle.isBlank()
