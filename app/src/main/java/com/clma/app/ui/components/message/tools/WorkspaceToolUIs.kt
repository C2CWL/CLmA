package com.clma.app.ui.components.message.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.intOrNull
import com.clma.app.ui.components.richtext.DiffStats
import androidx.compose.ui.text.TextStyle
import com.clma.ai.ui.DiffMetadata
import com.clma.ai.ui.metadataAs
import com.clma.common.http.jsonObjectOrNull
import com.clma.highlight.CodeHighlightText
import androidx.compose.ui.res.stringResource
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ComputerTerminal01
import me.rerere.hugeicons.stroke.FileAdd
import me.rerere.hugeicons.stroke.FileEdit
import me.rerere.hugeicons.stroke.FileView
import com.clma.app.R
import com.clma.app.ui.components.richtext.DiffAddedColor
import com.clma.app.ui.components.richtext.DiffRemovedColor
import com.clma.app.ui.components.richtext.DiffView
import com.clma.app.ui.components.richtext.HighlightCodeBlock
import com.clma.app.ui.components.richtext.parseDiffStats
import com.clma.app.ui.modifier.shimmer
import com.clma.app.utils.generateUnifiedDiff
import com.clma.app.utils.jsonPrimitiveOrNull

private const val FILE_SUMMARY_MAX_LINES = 10
private const val TITLE_MAX_CHARS = 40

internal fun shellCaption(command: String): String {
    val line = command.replace('\n', ' ').trim()
    return line.take(TITLE_MAX_CHARS) + if (line.length > TITLE_MAX_CHARS) "…" else ""
}

internal fun shellExcerpt(stdout: String?, stderr: String?): String =
    listOfNotNull(stdout, stderr).filter { it.isNotBlank() }.joinToString("\n").trim()

private val ToolUIContext.filePath get() = arguments.getStringContent("path")

@Composable
private fun ToolUIContext.fileTitle(named: Int, fallback: Int): String {
    val path = filePath ?: return stringResource(fallback)
    return stringResource(named, path)
}

private fun ToolUIContext.patch(): String? {
    if (tool.isExecuted) return tool.output.firstOrNull()?.metadataAs<DiffMetadata>()?.diff
    val name = filePath ?: return null
    val before = arguments.getStringContent("old_text") ?: return null
    val after = arguments.getStringContent("new_text") ?: return null
    return generateUnifiedDiff(before, after, name)
}

@Composable
private fun DetailPane(body: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxHeight(0.8f).padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { body() }
}

@Composable
private fun ExcerptPane(loading: Boolean, body: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .shimmer(isLoading = loading),
    ) { body() }
}

@Composable
private fun ChangeCounts(stats: DiffStats, path: String? = null) {
    Row(
        modifier = if (path == null) Modifier else Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (path != null) FileHeading(path, Modifier.weight(1f))
        val label = if (path == null) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium
        Text("+${stats.additions}", style = label, color = DiffAddedColor)
        Text("-${stats.deletions}", style = label, color = DiffRemovedColor)
    }
}

@Composable
private fun FileHeading(path: String, modifier: Modifier) {
    Text(path, modifier, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

object EditFileToolUI : ToolUIRenderer {
    private const val SUMMARY_MAX_LINES = 10
    override val toolName: String = "workspace_edit_file"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.FileEdit

    @Composable
    override fun title(context: ToolUIContext): String =
        context.fileTitle(R.string.tool_ui_edit_file, R.string.tool_ui_edit_file_default)

    override fun hasSummary(context: ToolUIContext): Boolean = context.patch() != null

    @Composable
    override fun Summary(context: ToolUIContext) {
        val patch = remember(context) { context.patch() } ?: return
        ChangeCounts(remember(patch) { parseDiffStats(patch) })
        DiffView(diff = patch, modifier = Modifier.fillMaxWidth(), maxLines = SUMMARY_MAX_LINES, showFileHeader = false)
    }

    @Composable
    override fun Preview(context: ToolUIContext, onDismissRequest: () -> Unit) {
        val patch = remember(context) { context.patch() } ?: return DefaultToolPreview(context)
        val counts = remember(patch) { parseDiffStats(patch) }
        DetailPane {
            ChangeCounts(counts, context.filePath ?: toolName)
            DiffView(diff = patch, modifier = Modifier.fillMaxWidth())
        }
    }
}

object ReadFileToolUI : ToolUIRenderer {
    override val toolName: String = "workspace_read_file"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.FileView

    @Composable
    override fun title(context: ToolUIContext): String =
        context.fileTitle(R.string.tool_ui_read_file, R.string.tool_ui_read_file_default)

    override fun hasSummary(context: ToolUIContext): Boolean =
        context.content.getStringContent("text") != null

    @Composable
    override fun Summary(context: ToolUIContext) {
        FileOutput(context, context.content, full = false)
    }

    @Composable
    override fun Preview(context: ToolUIContext, onDismissRequest: () -> Unit) {
        FileOutput(context, context.content, full = true)
    }
}

object WriteFileToolUI : ToolUIRenderer {
    override val toolName: String = "workspace_write_file"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.FileAdd

    @Composable
    override fun title(context: ToolUIContext): String =
        context.fileTitle(R.string.tool_ui_write_file, R.string.tool_ui_write_file_default)

    override fun hasSummary(context: ToolUIContext): Boolean =
        EditFileToolUI.hasSummary(context) || context.arguments.getStringContent("text") != null

    @Composable
    override fun Summary(context: ToolUIContext) {
        if (context.hasRecordedPatch()) return EditFileToolUI.Summary(context)
        FileOutput(context, context.arguments, full = false)
    }

    @Composable
    override fun Preview(context: ToolUIContext, onDismissRequest: () -> Unit) {
        if (context.hasRecordedPatch()) return EditFileToolUI.Preview(context, onDismissRequest)
        FileOutput(context, context.arguments, full = true)
    }
}

private fun ToolUIContext.hasRecordedPatch() = tool.isExecuted && EditFileToolUI.hasSummary(this)

@Composable
private fun FileOutput(context: ToolUIContext, source: JsonElement?, full: Boolean) {
    val code = remember(context) { source.getStringContent("text") }
    if (code == null) {
        if (full) DefaultToolPreview(context)
        return
    }
    val path = context.filePath
    if (full) {
        DetailPane {
            FileHeading(path ?: stringResource(R.string.tool_ui_file), Modifier.fillMaxWidth())
            HighlightCodeBlock(code, workspaceLanguage(path), Modifier.fillMaxWidth())
        }
        return
    }
    val excerpt = remember(code) { code.lineSequence().take(FILE_SUMMARY_MAX_LINES).joinToString("\n") }
    ExcerptPane(context.loading) {
        CodeHighlightText(
            code = excerpt, language = workspaceLanguage(path),
            fontSize = 11.sp, lineHeight = 14.sp, maxLines = FILE_SUMMARY_MAX_LINES,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun ToolUIContext.shellResult(): JsonElement? {
    content?.let { return it }
    if (tool.isExecuted) return null
    return tool.metadata?.takeIf { it["running"]?.jsonPrimitive?.booleanOrNull == true }
}

object ShellToolUI : ToolUIRenderer {
    private const val SUMMARY_MAX_LINES = 8
    override val toolName: String = "workspace_shell"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.ComputerTerminal01

    @Composable
    override fun title(context: ToolUIContext): String {
        val raw = context.arguments.getStringContent("command") ?: return stringResource(R.string.tool_ui_shell_default)
        return stringResource(R.string.tool_ui_shell, shellCaption(raw))
    }

    override fun hasSummary(context: ToolUIContext): Boolean = context.shellResult() != null

    @Composable
    override fun Summary(context: ToolUIContext) {
        val result = context.shellResult() ?: return
        val output = remember(result) {
            shellExcerpt(result.getStringContent("stdout"), result.getStringContent("stderr"))
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ExitLabel(result, MaterialTheme.typography.labelSmall)
            if (output.isNotEmpty()) ExcerptPane(context.loading) {
                Text(
                    output.lineSequence().take(SUMMARY_MAX_LINES).joinToString("\n"),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    fontSize = 11.sp, lineHeight = 14.sp,
                    maxLines = SUMMARY_MAX_LINES, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    @Composable
    override fun Preview(context: ToolUIContext, onDismissRequest: () -> Unit) {
        val result = context.shellResult() ?: return DefaultToolPreview(context)
        val command = context.arguments.getStringContent("command").orEmpty()
        val cwd = context.arguments.getStringContent("cwd")
        val stdout = result.getStringContent("stdout").orEmpty()
        val stderr = result.getStringContent("stderr").orEmpty()
        DetailPane {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.tool_ui_shell_default),
                    Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                )
                ExitLabel(result, MaterialTheme.typography.labelMedium)
            }
            val script = if (cwd.isNullOrBlank()) command else "# cwd: $cwd\n$command"
            HighlightCodeBlock(script, "bash", Modifier.fillMaxWidth())
            StreamBlock(stdout, error = false)
            StreamBlock(stderr, error = true)
        }
    }
}

@Composable
private fun StreamBlock(value: String, error: Boolean) {
    if (value.isEmpty()) return
    val style = MaterialTheme.typography.labelMedium
    if (error) Text("stderr", style = style, color = MaterialTheme.colorScheme.error)
    else Text("stdout", style = style)
    HighlightCodeBlock(value, "plaintext", Modifier.fillMaxWidth())
}

@Composable
private fun ExitLabel(content: JsonElement, style: TextStyle) {
    val running = content.boolean("running") == true && content.int("exitCode") == null
    val exitCode = content.int("exitCode")
    val timedOut = content.boolean("timedOut") ?: false
    val ok = !running && !timedOut && exitCode == 0
    Text(
        text = when {
            running -> stringResource(R.string.tool_ui_shell_running)
            timedOut -> stringResource(R.string.tool_ui_shell_timeout)
            else -> stringResource(R.string.tool_ui_shell_exit, exitCode?.toString() ?: "?")
        },
        style = style,
        color = if (ok) DiffAddedColor else MaterialTheme.colorScheme.error,
    )
}

private fun JsonElement?.boolean(key: String): Boolean? =
    this?.jsonObjectOrNull?.get(key)?.jsonPrimitiveOrNull?.booleanOrNull

private fun JsonElement?.int(key: String): Int? =
    this?.jsonObjectOrNull?.get(key)?.jsonPrimitiveOrNull?.intOrNull

internal fun workspaceLanguage(path: String?): String = when (
    path?.substringAfterLast('.', "")?.lowercase().orEmpty()
) {
    "kt", "kts" -> "kotlin"
    "java" -> "java"
    "js", "mjs", "cjs" -> "javascript"
    "ts" -> "typescript"
    "tsx" -> "tsx"
    "jsx" -> "jsx"
    "py" -> "python"
    "rb" -> "ruby"
    "go" -> "go"
    "rs" -> "rust"
    "c", "h" -> "c"
    "cpp", "cc", "cxx", "hpp", "hxx" -> "cpp"
    "cs" -> "csharp"
    "swift" -> "swift"
    "php" -> "php"
    "sh", "bash", "zsh" -> "bash"
    "json" -> "json"
    "xml" -> "xml"
    "html", "htm" -> "html"
    "css" -> "css"
    "scss" -> "scss"
    "yaml", "yml" -> "yaml"
    "toml" -> "toml"
    "md", "markdown" -> "markdown"
    "sql" -> "sql"
    "gradle" -> "groovy"
    else -> "plaintext"
}
