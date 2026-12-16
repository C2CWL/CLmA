package com.clma.app.ui.components.message.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.jsonPrimitive
import com.clma.common.http.jsonObjectOrNull
import com.clma.highlight.CodeHighlightText
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Clipboard
import me.rerere.hugeicons.stroke.Clock02
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.Eraser
import me.rerere.hugeicons.stroke.GlobalSearch
import me.rerere.hugeicons.stroke.MagicWand01
import me.rerere.hugeicons.stroke.Message02
import me.rerere.hugeicons.stroke.Pin
import me.rerere.hugeicons.stroke.QuillWrite01
import me.rerere.hugeicons.stroke.Refresh01
import me.rerere.hugeicons.stroke.Search01
import me.rerere.hugeicons.stroke.Settings03
import me.rerere.hugeicons.stroke.Calendar03
import me.rerere.hugeicons.stroke.CalendarAdd01
import me.rerere.hugeicons.stroke.SmartPhone01
import me.rerere.hugeicons.stroke.Time02
import me.rerere.hugeicons.stroke.VolumeHigh
import com.clma.app.R
import com.clma.app.data.event.AppEvent
import com.clma.app.data.event.AppEventBus
import com.clma.app.data.repository.MemoryRepository
import com.clma.app.ui.components.richtext.MarkdownBlock
import com.clma.app.ui.components.ui.Favicon
import com.clma.app.ui.components.ui.FaviconRow
import com.clma.app.ui.modifier.shimmer
import com.clma.app.utils.JsonInstantPretty
import com.clma.app.utils.jsonPrimitiveOrNull
import com.clma.app.utils.openUrl
import com.clma.app.utils.toLocalString
import org.koin.compose.koinInject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

private fun ToolUIContext.argument(key: String) = arguments.getStringContent(key).orEmpty()

private fun ToolUIContext.entries(key: String): List<JsonElement> =
    (content?.jsonObjectOrNull?.get(key) as? JsonArray).orEmpty()

private fun ToolUIContext.results(): List<JsonElement> = (content as? JsonArray).orEmpty()

@Composable
private fun SummaryExcerpt(value: String?, loading: Boolean) {
    if (value == null) return
    Text(
        value, Modifier.shimmer(isLoading = loading),
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        style = MaterialTheme.typography.labelSmall,
        overflow = TextOverflow.Ellipsis, maxLines = 3,
    )
}

@Composable
private fun SecondaryLabel(value: String) {
    Text(
        value, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
        style = MaterialTheme.typography.labelSmall,
    )
}

@Composable
private fun ResultCount(size: Int) {
    if (size > 0) SecondaryLabel(stringResource(R.string.chat_message_tool_search_results_count, size))
}

@Composable
private fun PreviewList(rows: LazyListScope.() -> Unit) {
    LazyColumn(
        Modifier.fillMaxHeight(0.8f).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = rows,
    )
}

private enum class MemoryChange(val label: Int, val editable: Boolean) {
    Add(R.string.chat_message_tool_create_memory, true),
    Revise(R.string.chat_message_tool_edit_memory, true),
    Remove(R.string.chat_message_tool_delete_memory, false),
}

private fun ToolUIContext.memoryChange() = when (arguments.getStringContent("action")) {
    "create" -> MemoryChange.Add
    "edit" -> MemoryChange.Revise
    "delete" -> MemoryChange.Remove
    else -> null
}

object MemoryToolUI : ToolUIRenderer {
    override val toolName: String = "memory_tool"

    override fun icon(context: ToolUIContext): ImageVector =
        if (context.memoryChange() == MemoryChange.Remove) HugeIcons.Eraser else HugeIcons.QuillWrite01

    @Composable
    override fun title(context: ToolUIContext): String {
        val change = context.memoryChange() ?: return stringResource(R.string.chat_message_tool_call_generic, toolName)
        return stringResource(change.label)
    }

    override fun hasSummary(context: ToolUIContext): Boolean =
        context.memoryChange()?.editable == true && context.content.getStringContent("content") != null

    @Composable
    override fun Summary(context: ToolUIContext) {
        SummaryExcerpt(context.content.getStringContent("content"), context.loading)
    }

    @Composable
    override fun Preview(context: ToolUIContext, onDismissRequest: () -> Unit) {
        val repository = koinInject<MemoryRepository>()
        val scope = rememberCoroutineScope()
        val id = context.content?.jsonObjectOrNull?.get("id")?.jsonPrimitiveOrNull?.intOrNull
        val action: (@Composable () -> Unit)? = if (context.memoryChange()?.editable != true || id == null) {
            null
        } else {
            {
                DeleteMemoryButton {
                    scope.launch {
                        repository.deleteMemory(id)
                        onDismissRequest()
                    }
                }
            }
        }
        DefaultToolPreview(context, headerActions = action)
    }
}

@Composable
private fun DeleteMemoryButton(delete: () -> Unit) {
    IconButton(onClick = delete) {
        Icon(HugeIcons.Delete01, stringResource(R.string.tool_ui_delete_memory))
    }
}

object GetTimeInfoToolUI : ToolUIRenderer {
    override val toolName: String = "get_time_info"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.Time02

    @Composable
    override fun title(context: ToolUIContext): String = stringResource(R.string.chat_message_tool_get_time)
}

object ClipboardToolUI : ToolUIRenderer {
    override val toolName: String = "clipboard_tool"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.Clipboard

    @Composable
    override fun title(context: ToolUIContext): String {
        val label = when (context.argument("action")) {
            "write" -> R.string.chat_message_tool_clipboard_write
            "read" -> R.string.chat_message_tool_clipboard_read
            else -> return stringResource(R.string.chat_message_tool_call_generic, toolName)
        }
        return stringResource(label)
    }
}

internal fun speechExcerpt(text: String?): String {
    val value = text.orEmpty()
    return if (value.length <= 24) value else value.substring(0, 24) + "…"
}

object TextToSpeechToolUI : ToolUIRenderer {
    override val toolName: String = "text_to_speech"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.VolumeHigh

    @Composable
    override fun title(context: ToolUIContext): String =
        stringResource(R.string.tool_ui_speaking, speechExcerpt(context.arguments.getStringContent("text")))

    override fun hasSummary(context: ToolUIContext): Boolean = context.arguments.getStringContent("text") != null

    @Composable
    override fun Summary(context: ToolUIContext) {
        val events = koinInject<AppEventBus>()
        val scope = rememberCoroutineScope()
        val phrase = context.argument("text")
        SpeechControls(phrase) { scope.launch { events.emit(AppEvent.Speak(phrase)) } }
    }
}

@Composable
private fun SpeechControls(phrase: String, replay: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            phrase, Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = MaterialTheme.typography.labelSmall,
            overflow = TextOverflow.Ellipsis, maxLines = 2,
        )
        FilledTonalIconButton(onClick = replay, modifier = Modifier.size(28.dp)) {
            Icon(HugeIcons.Refresh01, stringResource(R.string.tool_ui_replay), Modifier.size(14.dp))
        }
    }
}

object RecentChatsToolUI : ToolUIRenderer {
    override val toolName: String = "recent_chats"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.Message02

    @Composable
    override fun title(context: ToolUIContext): String = stringResource(R.string.chat_message_tool_recent_chats)

    override fun hasSummary(context: ToolUIContext): Boolean = context.results().isNotEmpty()

    @Composable
    override fun Summary(context: ToolUIContext) {
        val labels = context.results().mapNotNull { it.getStringContent("title") }
        if (labels.isNotEmpty()) SummaryExcerpt(labels.joinToString(", "), context.loading)
    }
}

object ConversationSearchToolUI : ToolUIRenderer {
    override val toolName: String = "conversation_search"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.Search01

    @Composable
    override fun title(context: ToolUIContext): String =
        stringResource(R.string.chat_message_tool_conversation_search, context.argument("query"))

    override fun hasSummary(context: ToolUIContext): Boolean = context.results().isNotEmpty()

    @Composable
    override fun Summary(context: ToolUIContext) {
        ResultCount(context.results().size)
    }
}

object CalendarCreateToolUI : ToolUIRenderer {
    override val toolName: String = "calendar_create"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.CalendarAdd01

    @Composable
    override fun title(context: ToolUIContext): String =
        stringResource(R.string.chat_message_tool_calendar_create, context.argument("title"))
}

object CalendarQueryToolUI : ToolUIRenderer {
    override val toolName: String = "calendar_query"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.Calendar03

    @Composable
    override fun title(context: ToolUIContext): String = stringResource(R.string.chat_message_tool_calendar_query)

    override fun hasSummary(context: ToolUIContext): Boolean = context.entries("events").isNotEmpty()

    @Composable
    override fun Summary(context: ToolUIContext) {
        val rows = context.entries("events")
        if (rows.isEmpty()) return
        Column(Modifier.shimmer(isLoading = context.loading), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            ResultCount(rows.size)
            for (row in rows.take(3)) {
                val name = row.getStringContent("title") ?: continue
                Text(
                    name, color = MaterialTheme.colorScheme.onPrimaryContainer,
                    style = MaterialTheme.typography.labelSmall,
                    overflow = TextOverflow.Ellipsis, maxLines = 1,
                )
            }
        }
    }
}

object UseSkillToolUI : ToolUIRenderer {
    override val toolName: String = "use_skill"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.MagicWand01

    @Composable
    override fun title(context: ToolUIContext): String = buildString {
        append("Skill: ").append(context.argument("name"))
        context.arguments.getStringContent("path")?.let { append(" / ").append(it) }
    }
}

private fun String.withPrefixOr(prefix: String, fallback: String) = if (isBlank()) fallback else prefix + this

object RunJsToolUI : ToolUIRenderer {
    override val toolName: String = "run_js"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.MagicWand01

    @Composable
    override fun title(context: ToolUIContext): String =
        context.argument("skill_name").withPrefixOr("JS skill: ", "JS skill")
}

private fun ToolUIContext.intentLabel(key: String, prefix: String, fallback: String) =
    content.getStringContent("summary") ?: argument(key).withPrefixOr(prefix, fallback)

object CreateCalendarEventToolUI : ToolUIRenderer {
    override val toolName: String = "create_calendar_event"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.Clock02

    @Composable
    override fun title(context: ToolUIContext): String =
        context.intentLabel("title", "Calendar event: ", "Create calendar event")
}

object CreateContactToolUI : ToolUIRenderer {
    override val toolName: String = "create_contact"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.SmartPhone01

    @Composable
    override fun title(context: ToolUIContext): String =
        context.content.getStringContent("summary") ?: listOf("first_name", "last_name")
            .map { context.argument(it) }.filterNot { it.isBlank() }.joinToString(" ")
            .withPrefixOr("Contact: ", "Create contact")
}

object SendSmsIntentToolUI : ToolUIRenderer {
    override val toolName: String = "send_sms_intent"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.SmartPhone01

    @Composable
    override fun title(context: ToolUIContext): String =
        context.intentLabel("phone_number", "SMS to ", "Compose SMS")
}

object SendEmailIntentToolUI : ToolUIRenderer {
    override val toolName: String = "send_email_intent"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.Message02

    @Composable
    override fun title(context: ToolUIContext): String =
        context.intentLabel("to", "Email to ", "Compose email")
}

object OpenWifiSettingsToolUI : ToolUIRenderer {
    override val toolName: String = "open_wifi_settings"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.Settings03

    @Composable
    override fun title(context: ToolUIContext): String =
        context.content.getStringContent("summary") ?: "WiFi Settings"
}

object ShowLocationOnMapToolUI : ToolUIRenderer {
    override val toolName: String = "show_location_on_map"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.Pin

    @Composable
    override fun title(context: ToolUIContext): String =
        context.intentLabel("query", "Map: ", "Open map")
}

private fun JsonElement?.number(key: String) = this?.jsonObjectOrNull?.get(key)?.jsonPrimitiveOrNull?.longOrNull

private fun JsonElement.foregroundMillis() = number("total_ms") ?: 0L

internal fun usageMinutes(app: JsonElement): Long =
    app.number("total_minutes") ?: app.foregroundMillis() / 60000

internal fun usageDuration(minutes: Long): String {
    val hours = minutes / 60
    val remaining = minutes % 60
    if (hours <= 0) return "${remaining}m"
    return if (remaining == 0L) "${hours}h" else "${hours}h ${remaining}m"
}

private val usageClock = DateTimeFormatter.ofPattern("MM-dd HH:mm")

internal fun usageTimestamp(value: String): String {
    val zoned = runCatching { usageClock.format(ZonedDateTime.parse(value)) }
    val offset = zoned.recoverCatching { usageClock.format(OffsetDateTime.parse(value)) }
    return offset.recoverCatching { usageClock.format(LocalDateTime.parse(value)) }.getOrDefault(value)
}

private fun JsonElement.applicationName() = getStringContent("app_name") ?: getStringContent("package")

private fun ToolUIContext.permissionMissing() = content.getStringContent("error") == "NO_PERMISSION"

object GetScreenTimeToolUI : ToolUIRenderer {
    override val toolName: String = "get_screen_time"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.SmartPhone01

    @Composable
    override fun title(context: ToolUIContext): String = stringResource(R.string.chat_message_tool_screen_time)

    override fun hasSummary(context: ToolUIContext): Boolean =
        context.permissionMissing() || context.entries("apps").isNotEmpty()

    @Composable
    override fun Summary(context: ToolUIContext) {
        if (context.permissionMissing()) {
            Text(
                stringResource(R.string.assistant_page_local_tools_screen_time_permission_required),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelSmall,
            )
        } else {
            UsageSummary(context.entries("apps"), context)
        }
    }

    @Composable
    override fun Preview(context: ToolUIContext, onDismissRequest: () -> Unit) {
        val rows = context.entries("apps")
        if (rows.isEmpty()) DefaultToolPreview(context) else UsageReport(context.content!!, rows)
    }
}

@Composable
private fun UsageSummary(rows: List<JsonElement>, context: ToolUIContext) {
    if (rows.isEmpty()) return
    val minutes = context.content.number("total_minutes") ?: 0L
    Column(Modifier.shimmer(isLoading = context.loading), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        UsagePair(stringResource(R.string.tool_ui_screen_time_total), minutes, total = true)
        for (app in rows.take(3)) {
            UsagePair(app.applicationName().orEmpty(), usageMinutes(app), total = false)
        }
    }
}

@Composable
private fun UsagePair(name: String, minutes: Long, total: Boolean) {
    val color = MaterialTheme.colorScheme.onPrimaryContainer
    val muted = color.copy(alpha = 0.8f)
    val font = MaterialTheme.typography.labelSmall
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (total) {
            Text(name, Modifier.weight(1f), color = muted, style = font)
        } else {
            Text(name, Modifier.weight(1f), color = color, style = font, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(usageDuration(minutes), color = if (total) color else muted, style = font)
    }
}

@Composable
private fun UsageReport(data: JsonElement, rows: List<JsonElement>) {
    val minutes = data.number("total_minutes") ?: 0L
    val peak = rows.maxOfOrNull { it.foregroundMillis() }?.coerceAtLeast(1L) ?: 1L
    PreviewList {
        item { UsageHeader(data, minutes) }
        items(rows) { app ->
            val label = app.applicationName() ?: return@items
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val font = MaterialTheme.typography.bodyMedium
                    Text(label, Modifier.weight(1f), style = font, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        usageDuration(usageMinutes(app)), style = font,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    )
                }
                LinearProgressIndicator(
                    progress = { (app.foregroundMillis().toFloat() / peak).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun UsageHeader(data: JsonElement, minutes: Long) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val font = MaterialTheme.typography.titleMedium
            Text(stringResource(R.string.tool_ui_screen_time_total), Modifier.weight(1f), style = font)
            Text(usageDuration(minutes), color = MaterialTheme.colorScheme.primary, style = font)
        }
        val start = data.getStringContent("start")
        val end = data.getStringContent("end")
        if (start != null && end != null) {
            Text(
                "${usageTimestamp(start)} → ${usageTimestamp(end)}",
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

object ScrapeWebToolUI : ToolUIRenderer {
    override val toolName: String = "scrape_web"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.GlobalSearch

    @Composable
    override fun title(context: ToolUIContext): String = stringResource(R.string.chat_message_tool_scrape_web)

    override fun hasSummary(context: ToolUIContext): Boolean = context.arguments.getStringContent("url") != null

    @Composable
    override fun Summary(context: ToolUIContext) {
        SecondaryLabel(context.argument("url"))
    }

    @Composable
    override fun Preview(context: ToolUIContext, onDismissRequest: () -> Unit) {
        val data = context.content ?: return DefaultToolPreview(context)
        val pages = data.jsonObject["urls"]?.jsonArray.orEmpty()
        PreviewList {
            item {
                val links = pages.joinToString(", ") { it.getStringContent("url").orEmpty() }
                Text(stringResource(R.string.chat_message_tool_scrape_prefix, links))
            }
            items(pages) { ScrapedPage(it) }
        }
    }
}

@Composable
private fun ScrapedPage(page: JsonElement) {
    val fields = page.jsonObject
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            fields["url"]?.jsonPrimitive?.content.orEmpty(), Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
            style = MaterialTheme.typography.bodySmall,
        )
        Card {
            MarkdownBlock(
                content = fields["content"]?.jsonPrimitive?.content.orEmpty(),
                modifier = Modifier.fillMaxWidth().padding(8.dp),
            )
        }
    }
}

private fun ToolUIContext.webHits() = content?.jsonObjectOrNull?.get("items")?.jsonArray.orEmpty()

object SearchWebToolUI : ToolUIRenderer {
    override val toolName: String = "search_web"
    override fun icon(context: ToolUIContext): ImageVector = HugeIcons.Search01

    @Composable
    override fun title(context: ToolUIContext): String =
        stringResource(R.string.chat_message_tool_search_web, context.argument("query"))

    override fun hasSummary(context: ToolUIContext): Boolean =
        context.content.getStringContent("answer") != null || context.webHits().isNotEmpty()

    @Composable
    override fun Summary(context: ToolUIContext) {
        SummaryExcerpt(context.content.getStringContent("answer"), context.loading)
        val hits = context.webHits()
        if (hits.isEmpty()) return
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            FaviconRow(urls = hits.mapNotNull { it.getStringContent("url") }, size = 18.dp)
            ResultCount(hits.size)
        }
    }

    @Composable
    override fun Preview(context: ToolUIContext, onDismissRequest: () -> Unit) {
        val data = context.content ?: return DefaultToolPreview(context)
        val browser = LocalContext.current
        val hits = data.jsonObject["items"]?.jsonArray.orEmpty()
        val answer = data.getStringContent("answer")
        val query = context.argument("query")
        val filters = context.arguments.jsonObjectOrNull?.entries.orEmpty().filterNot { it.key == "query" }
        val pictures = data.jsonObject["images"]?.jsonArray.orEmpty()
            .mapNotNull { it.jsonPrimitive.contentOrNull }.filterNot { it.isBlank() }

        PreviewList {
            item { Text(stringResource(R.string.chat_message_tool_search_prefix, query)) }
            if (filters.isNotEmpty()) item { SearchFilters(filters) }
            if (answer != null) item { SearchAnswer(answer) }
            if (pictures.isNotEmpty()) item { PictureStrip(pictures) { browser.openUrl(it) } }
            if (hits.isEmpty()) {
                item {
                    CodeHighlightText(code = JsonInstantPretty.encodeToString(data), language = "json", fontSize = 12.sp)
                }
            } else {
                items(hits) { hit -> SearchHit(hit) { browser.openUrl(it) } }
            }
        }
    }
}

internal fun searchParameterText(value: JsonElement): String {
    fun render(part: JsonElement) = part.jsonPrimitiveOrNull?.contentOrNull ?: part.toString()
    return if (value is JsonArray) value.joinToString(", ", transform = ::render) else render(value)
}

@Composable
private fun SearchFilters(filters: List<Map.Entry<String, JsonElement>>) {
    val gap = Arrangement.spacedBy(6.dp)
    FlowRow(horizontalArrangement = gap, verticalArrangement = gap) {
        for ((key, value) in filters) {
            val label = "$key: ${searchParameterText(value)}"
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun SearchAnswer(markdown: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        MarkdownBlock(
            content = markdown, modifier = Modifier.padding(16.dp).fillMaxWidth(),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun PictureStrip(links: List<String>, open: (String) -> Unit) {
    LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(links) { link ->
            AsyncImage(
                model = link, contentDescription = null,
                modifier = Modifier.height(120.dp).width(160.dp).clip(RoundedCornerShape(12.dp))
                    .clickable { open(link) },
                contentScale = ContentScale.Crop,
            )
        }
    }
}

private fun publicationLabel(raw: String): String {
    val parsed = runCatching { LocalDate.parse(raw, DateTimeFormatter.ISO_DATE_TIME) }
        .recoverCatching { LocalDate.parse(raw, DateTimeFormatter.ISO_DATE) }
    return parsed.getOrNull()?.toLocalString(includeYear = true) ?: raw
}

@Composable
private fun SearchHit(hit: JsonElement, open: (String) -> Unit) {
    val link = hit.getStringContent("url") ?: return
    val headline = hit.getStringContent("title") ?: return
    val excerpt = hit.getStringContent("text") ?: return
    val published = hit.getStringContent("publishedDate")?.takeUnless { it.isBlank() }
    val date = remember(published) { published?.let(::publicationLabel) }
    Card(
        onClick = { open(link) },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Favicon(url = link, modifier = Modifier.size(24.dp))
            Column {
                val label = MaterialTheme.typography.labelSmall
                Text(headline, maxLines = 1)
                if (date != null) {
                    Text(
                        date, style = label, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(excerpt, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(link, style = label, maxLines = 1, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            }
        }
    }
}
