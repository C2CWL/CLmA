package com.clma.common.android

enum class LogCategory {
    HTTP,
    GENERATION,
    TOOL,
    COMPRESSION,
    MASKING,
    AUTH,
    MCP,
    ERROR,
    SYSTEM,
}

internal fun logCategory(tag: String, event: String): LogCategory = when (tag) {
    "HTTP" -> LogCategory.HTTP
    "Auth" -> LogCategory.AUTH
    "CloudMasking" -> LogCategory.MASKING
    "MCP", "McpManager" -> LogCategory.MCP
    "PromptCachePrefix" -> LogCategory.GENERATION
    "GenerationDiag" -> when (event) {
        "compaction", "compaction_decision", "compaction_request" -> LogCategory.COMPRESSION
        "tool", "tool_result" -> LogCategory.TOOL
        else -> LogCategory.GENERATION
    }
    else -> LogCategory.SYSTEM
}

private val logPrefix = Regex(
    """^\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3} (DEBUG|INFO|WARN|ERROR) \[([^\]]*)] """ +
        """(?:session_id=\S+ request_id=\S+ )?(.*)$""",
)

data class LogFilter(val category: LogCategory? = null, val query: String = "") {
    private val keyword = query.trim()

    fun matches(entry: LogEntry): Boolean =
        matchesCategory(entry.category, entry.level) && Logging.format(entry).contains(keyword, ignoreCase = true)

    fun matches(line: String): Boolean {
        if (!line.contains(keyword, ignoreCase = true)) return false
        val (level, tag, message) = logPrefix.matchEntire(line)?.destructured
            ?: return matchesCategory(LogCategory.SYSTEM, null)
        val event = message.substringBefore(' ')
        val explicitCategory = LogCategory.entries.firstOrNull { event == "category=${it.name.lowercase()}" }
        return matchesCategory(explicitCategory ?: logCategory(tag, event), LogLevel.valueOf(level))
    }

    private fun matchesCategory(actual: LogCategory, level: LogLevel?): Boolean =
        category == null || category == actual || (category == LogCategory.ERROR && level == LogLevel.ERROR)
}
