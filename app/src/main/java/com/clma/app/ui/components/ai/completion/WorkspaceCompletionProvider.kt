package com.clma.app.ui.components.ai.completion

import androidx.compose.ui.text.TextRange
import kotlinx.coroutines.CancellationException
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.File02
import me.rerere.hugeicons.stroke.Folder01
import com.clma.app.data.repository.WorkspaceRepository
import com.clma.workspace.WorkspaceFileEntry
import com.clma.workspace.WorkspaceStorageArea

class WorkspaceCompletionProvider(
    private val workspaceId: String?,
    private val repository: WorkspaceRepository,
    private val currentCwd: String? = null,
) : ChatCompletionProvider {
    override val id: String = "workspace_files"
    private val cwd = stripRoot(currentCwd.orEmpty().replace('\\', '/').trim()).trim('/')
    private var indexedAt = 0L
    private var index = emptyList<WorkspaceFileEntry>()

    override suspend fun complete(context: ChatCompletionContext): ChatCompletionList? {
        val workspace = workspaceId?.takeUnless { it.isBlank() || context.hasSelection } ?: return null
        val range = workspaceMentionRange(context.text, context.cursor) ?: return null
        val input = context.text.substring(range.start + 1, range.end).replace('\\', '/').trimStart()
        val absolute = input.startsWith('/') || input == "workspace" || input.startsWith("workspace/")
        val term = stripRoot(input).trimStart('/').lowercase()
        val matches = entries(workspace).mapNotNull { suggestion(it, term, absolute) }
            .sortedWith(ranking)
            .take(MAX_COMPLETION_ITEMS)
        return if (matches.isEmpty()) null else ChatCompletionList(id, range, matches)
    }

    private fun suggestion(entry: WorkspaceFileEntry, term: String, absolute: Boolean): ChatCompletionItem? {
        val nameScore = workspaceScore(entry.name.lowercase(), term) ?: -1
        fun rank(path: String) = maxOf(nameScore, workspaceScore(path.lowercase(), term) ?: -1)
        val global = rank(entry.path)
        if (global < 0) return null
        val local = when {
            absolute -> null
            cwd.isBlank() -> entry.path
            entry.path == cwd -> ""
            entry.path.startsWith("$cwd/") -> entry.path.substring(cwd.length + 1)
            else -> null
        }
        val nearby = local?.let { rank(it) }?.takeIf { it >= 0 }?.plus(CWD_SCORE_BONUS)
        val label = "/workspace/" + entry.path
        return ChatCompletionItem(
            label = label,
            insertText = "@$label" + if (entry.isDirectory) "/" else " ",
            icon = if (entry.isDirectory) HugeIcons.Folder01 else HugeIcons.File02,
            sortScore = maxOf(global, nearby ?: -1) + if (entry.isDirectory) DIRECTORY_SCORE_BONUS else 0,
        )
    }

    private suspend fun entries(workspace: String): List<WorkspaceFileEntry> {
        val now = System.currentTimeMillis()
        if (indexedAt > 0L && now - indexedAt < CACHE_TTL_MILLIS) return index
        val fresh = Scan(workspace).collect()
        index = fresh
        indexedAt = now
        return fresh
    }

    private inner class Scan(private val workspace: String) {
        private val pending = ArrayDeque<String>()
        private val scheduled = mutableSetOf<String>()
        private val filters = mutableMapOf<String, WorkspaceIgnoreMatcher>()
        private val found = linkedMapOf<String, WorkspaceFileEntry>()

        private fun enqueue(path: String) {
            if (pending.size < MAX_INDEXED_DIRS && scheduled.add(path)) pending.addLast(path)
        }

        suspend fun collect(): List<WorkspaceFileEntry> {
            if (cwd.isNotBlank()) enqueue(cwd)
            enqueue("")
            repeat(MAX_INDEXED_DIRS) {
                if (pending.isEmpty() || found.size >= MAX_INDEXED_ENTRIES) return found.values.toList()
                visit(pending.removeFirst())
            }
            return found.values.toList()
        }

        private suspend fun visit(path: String) {
            val filter = inheritedRules(path)
            val children = try {
                repository.listFiles(workspace, WorkspaceStorageArea.FILES, path)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                return
            }
            for (child in children) {
                if (found.size >= MAX_INDEXED_ENTRIES) break
                if (filter.isIgnored(child.path, child.isDirectory)) continue
                found.getOrPut(child.path) { child }
                if (child.isDirectory) enqueue(child.path)
            }
        }

        private suspend fun inheritedRules(path: String): WorkspaceIgnoreMatcher {
            val directory = stripRoot(path.replace('\\', '/').trim()).trim('/')
            filters[directory]?.let { return it }
            var rules = WorkspaceIgnoreMatcher()
            val ancestors = directory.split('/').filter(String::isNotBlank).runningFold("") { parent, name ->
                if (parent.isEmpty()) name else "$parent/$name"
            }
            for (base in ancestors) {
                rules = filters.getOrPut(base) {
                    val file = if (base.isEmpty()) ".gitignore" else "$base/.gitignore"
                    val content = try {
                        repository.readText(workspace, file)
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        null
                    }
                    if (content == null) rules else rules.withGitignore(base, content)
                }
            }
            return rules
        }
    }

    companion object {
        private val ranking = compareByDescending<ChatCompletionItem> { it.sortScore }
            .thenBy { it.label.length }
            .thenBy { it.label.lowercase() }

        private const val MAX_COMPLETION_ITEMS = 8
        private const val MAX_INDEXED_ENTRIES = 500
        private const val MAX_INDEXED_DIRS = 80
        private const val CACHE_TTL_MILLIS = 5_000L
        private const val DIRECTORY_SCORE_BONUS = 25
        private const val CWD_SCORE_BONUS = 1_500
    }
}

private fun stripRoot(value: String): String = when {
    value == "workspace" || value == "/workspace" -> ""
    value.startsWith("/workspace/") -> value.removePrefix("/workspace/")
    else -> value.removePrefix("workspace/")
}

internal fun workspaceMentionRange(text: String, cursor: Int): TextRange? {
    if (cursor !in 1..text.length) return null
    val start = text.lastIndexOf('@', cursor - 1)
    if (start < 0) return null
    val before = text.getOrNull(start - 1)
    if (before != null && !before.isWhitespace() && before !in "([{<\"'") return null
    for (i in start + 1 until cursor) if (text[i].isWhitespace()) return null
    return TextRange(start, cursor)
}

internal fun workspaceScore(candidate: String, query: String): Int? {
    if (query.isBlank()) return 1
    if (candidate == query) return 1000
    val offset = candidate.indexOf(query)
    if (offset == 0) return 900 - minOf(candidate.length, 200)
    if (offset > 0) return 800 - minOf(offset, 200)

    val first = candidate.indexOf(query.first())
    if (first < 0) return null
    var end = first
    for (i in 1 until query.length) {
        end = candidate.indexOf(query[i], end + 1)
        if (end < 0) return null
    }
    return 500 - minOf(end - first + 1, 300) - minOf(first, 100)
}
