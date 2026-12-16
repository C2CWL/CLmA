package com.clma.app.ui.components.ai.completion

internal class WorkspaceIgnoreMatcher private constructor(
    private val rules: List<IgnoreRule>,
) {
    constructor() : this(defaults)

    fun withGitignore(directory: String, content: String): WorkspaceIgnoreMatcher {
        val base = cleanPath(directory)
        val additions = content.lineSequence().mapNotNull { parseRule(base, it) }.toList()
        return when {
            additions.isEmpty() -> this
            else -> WorkspaceIgnoreMatcher(rules + additions)
        }
    }

    fun isIgnored(path: String, isDirectory: Boolean): Boolean {
        val candidate = cleanPath(path)
        return rules.lastOrNull { it.accepts(candidate, isDirectory) }?.exclude == true
    }

    companion object {
        private val defaults = listOf("build/", ".gradle/", ".git/", "node_modules/", "dist/", "out/")
            .mapNotNull { parseRule("", it) }
    }
}

private fun cleanPath(value: String) = value.replace('\\', '/').trim().trim('/')

private class IgnoreRule(
    val exclude: Boolean,
    private val prefix: String,
    private val foldersOnly: Boolean,
    private val basenameOnly: Boolean,
    private val expression: Regex,
) {
    fun accepts(candidate: String, folder: Boolean): Boolean {
        if (foldersOnly && !folder || !candidate.startsWith(prefix)) return false
        val local = candidate.substring(prefix.length)
        if (local.isBlank()) return false
        return expression.matches(if (basenameOnly) local.substringAfterLast('/') else local)
    }
}

private fun parseRule(base: String, raw: String): IgnoreRule? {
    val trimmed = raw.trim()
    if (trimmed.startsWith('#')) return null
    val line = when {
        trimmed.startsWith("\\!") || trimmed.startsWith("\\#") -> trimmed.substring(1)
        else -> trimmed
    }
    val body = line.removePrefix("!").trim()
    val glob = body.trim('/')
    if (glob.isBlank()) return null
    return IgnoreRule(
        exclude = !line.startsWith('!'),
        prefix = if (base.isBlank()) "" else "$base/",
        foldersOnly = body.endsWith('/'),
        basenameOnly = !body.startsWith('/') && '/' !in glob,
        expression = compileGlob(glob),
    )
}

private fun compileGlob(glob: String): Regex {
    val pattern = buildString {
        append('^')
        var cursor = 0
        while (cursor < glob.length) {
            val token = glob[cursor++]
            when {
                token == '?' -> append("[^/]")
                token != '*' -> {
                    if (token in "\\.[]{}()+-^$|") append('\\')
                    append(token)
                }
                glob.getOrNull(cursor) != '*' -> append("[^/]*")
                glob.getOrNull(++cursor) != '/' -> append(".*")
                else -> {
                    cursor++
                    append("(?:.*/)?")
                }
            }
        }
        append('$')
    }
    return Regex(pattern)
}
