package com.clma.app.ui.components.message.tools

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import com.clma.ai.ui.UIMessagePart
import com.clma.common.http.jsonObjectOrNull
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Tools
import com.clma.app.R
import com.clma.app.ui.components.ai.toolDisplayName
import com.clma.app.ui.components.richtext.HighlightCodeBlock
import com.clma.app.ui.components.ui.FormItem
import com.clma.app.utils.JsonInstant
import com.clma.app.utils.JsonInstantPretty
import com.clma.app.utils.jsonPrimitiveOrNull

data class ToolUIContext(
    val tool: UIMessagePart.Tool,
    val arguments: JsonElement,
    val content: JsonElement?,
    val loading: Boolean,
)

interface ToolUIRenderer {
    val toolName: String

    fun icon(context: ToolUIContext): ImageVector = HugeIcons.Tools

    @Composable
    fun title(context: ToolUIContext): String =
        stringResource(R.string.chat_message_tool_call_generic, toolDisplayName(context.tool.toolName))

    fun hasSummary(context: ToolUIContext): Boolean = false

    @Composable
    fun Summary(context: ToolUIContext) {
    }

    @Composable
    fun Preview(context: ToolUIContext, onDismissRequest: () -> Unit) {
        DefaultToolPreview(context = context)
    }
}

object ToolUIRegistry {
    private object Generic : ToolUIRenderer {
        override val toolName: String get() = ""
    }

    private val byName = buildMap<String, ToolUIRenderer> {
        fun register(vararg group: ToolUIRenderer) {
            for (renderer in group) put(renderer.toolName, renderer)
        }
        register(ContextCompactionToolUI, MemoryToolUI, SearchWebToolUI, ScrapeWebToolUI)
        register(GetTimeInfoToolUI, ClipboardToolUI, TextToSpeechToolUI, GetScreenTimeToolUI)
        register(CalendarQueryToolUI, CalendarCreateToolUI, UseSkillToolUI, RecentChatsToolUI, ConversationSearchToolUI)
        register(EditFileToolUI, ReadFileToolUI, WriteFileToolUI, ShellToolUI, RunJsToolUI)
        register(CreateCalendarEventToolUI, CreateContactToolUI, SendSmsIntentToolUI, SendEmailIntentToolUI)
        register(OpenWifiSettingsToolUI, ShowLocationOnMapToolUI)
    }

    fun resolve(toolName: String): ToolUIRenderer = byName.getOrElse(toolName) { Generic }
}

internal fun JsonElement?.getStringContent(key: String): String? {
    val field = this?.jsonObjectOrNull?.get(key) ?: return null
    return field.jsonPrimitiveOrNull?.contentOrNull
}

@Composable
fun DefaultToolPreview(
    context: ToolUIContext,
    headerActions: (@Composable () -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxHeight(0.8f).padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.chat_message_tool_call_title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            headerActions?.invoke()
        }
        FormItem(label = { Text(stringResource(R.string.chat_message_tool_call_label, context.tool.toolName)) }) {
            PreviewCode(JsonInstantPretty.encodeToString(context.arguments))
        }
        if (context.tool.output.isNotEmpty()) ToolOutput(context.tool)
    }
}

@Composable
private fun ToolOutput(tool: UIMessagePart.Tool) {
    FormItem(label = { Text(stringResource(R.string.chat_message_tool_call_result)) }) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            tool.output.fastForEach { part ->
                when (part) {
                    is UIMessagePart.Image -> ToolResultImage(url = part.url, modifier = Modifier.fillMaxWidth())
                    is UIMessagePart.Text -> PreviewCode(formatToolOutput(part.text))
                    else -> Unit
                }
            }
        }
    }
}

internal fun formatToolOutput(text: String): String = runCatching {
    val parsed = JsonInstant.parseToJsonElement(text)
    JsonInstantPretty.encodeToString(parsed)
}.getOrElse { text }

@Composable
private fun PreviewCode(value: String) {
    HighlightCodeBlock(
        code = value,
        language = "json",
        style = TextStyle(fontSize = 10.sp, lineHeight = 12.sp),
    )
}
