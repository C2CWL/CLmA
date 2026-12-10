package com.clma.app.data.ai

import com.clma.ai.ui.TextDegenerationGuard

internal object CompactionQuality {
    const val FAILURE_LIMIT = 2
    const val MIN_NEW_MESSAGES = 2
    private const val MAX_RETAINED_PERCENT = 85
    private val whitespace = Regex("\\s+")

    fun canRetry(failures: Int): Boolean = failures < FAILURE_LIMIT

    fun hasEnoughGrowth(newMessages: Int): Boolean = newMessages >= MIN_NEW_MESSAGES

    fun rejection(summary: String, previousSummary: String?, beforeTokens: Long, afterTokens: Long): String? {
        val normalized = normalize(summary)
        if (normalized.isBlank()) return "Empty compaction summary"
        if (previousSummary != null && normalized == normalize(previousSummary)) return "Unchanged compaction summary"
        if (hasRepeatedContent(summary)) return "Repetitive compaction summary"
        return sizeRejection(beforeTokens, afterTokens)
    }

    fun sizeRejection(beforeTokens: Long, afterTokens: Long): String? =
        if (beforeTokens <= 0 || afterTokens * 100 > beforeTokens * MAX_RETAINED_PERCENT) {
            "Compaction must reduce the active input by at least 15%"
        } else null

    fun hasRepeatedContent(summary: String): Boolean {
        if (TextDegenerationGuard.degenerateTailCutOffset(summary) >= 0) return true
        val lines = summary.lineSequence().map(::normalize).filter { it.isNotEmpty() }.toList()
        val total = lines.sumOf { it.length.toLong() }
        val repeated = total - lines.distinct().sumOf { it.length.toLong() }
        return lines.size >= 3 && repeated * 2 >= total
    }

    private fun normalize(text: String): String = text.trim().replace(whitespace, " ").lowercase()
}
