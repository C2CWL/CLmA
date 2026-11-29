// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/Reactions.tsx, src/components/widget/WidgetMessage.tsx, src/components/widget/WidgetControls.tsx, src/components/widget/WidgetFields.tsx
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.chat

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessage
import com.clma.app.R
import com.clma.app.data.botmode.BotChatWidget
import com.clma.app.data.botmode.BotChatWidget.FieldType
import com.clma.app.data.botmode.MAX_WIDGET_FIELD_LENGTH
import com.clma.app.data.botmode.botChatWidget
import com.clma.app.data.botmode.botReactionEmoji
import com.clma.app.data.botmode.widgetDate
import com.clma.app.data.botmode.widgetLink
import com.clma.app.data.botmode.widgetReplyId
import com.clma.app.data.model.Conversation
import com.clma.app.data.model.isBot
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.pages.bot.BotButton
import com.clma.app.ui.pages.bot.BotDialog
import com.clma.app.ui.theme.LocalChatFontFamily
import com.clma.app.ui.theme.rememberChatFontFamily
import com.clma.app.ui.theme.withFontFamily
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.abs
import kotlin.uuid.Uuid
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import top.yukonga.miuix.kmp.basic.Text as MiuixText

private val reactionLabels = listOf(
    R.string.bot_reaction_like, R.string.bot_reaction_dislike, R.string.bot_reaction_love,
    R.string.bot_reaction_laugh, R.string.bot_reaction_celebrate, R.string.bot_reaction_looking,
)

@Composable
internal fun BotChatMessageContent(
    message: UIMessage,
    conversation: Conversation,
    loading: Boolean,
    onReaction: (Uuid, String) -> Unit,
    onWidgetResponse: (Uuid, String, String?, String?, JsonObject?) -> Boolean,
) {
    if (message.role != MessageRole.ASSISTANT || message.isSynthetic || message.parts.isEmpty()) return
    val messages = conversation.currentMessages
    val settings = LocalSettings.current
    val widgetTools = if (settings.assistants.any { it.id == conversation.assistantId && it.isBot }) {
        message.getTools()
    } else {
        emptyList()
    }
    val font = LocalChatFontFamily.current ?: rememberChatFontFamily(settings.displaySetting)
    MaterialTheme(typography = MaterialTheme.typography.withFontFamily(font)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            widgetTools.forEach { tool ->
                val widget = remember(tool) { tool.botChatWidget() } ?: return@forEach
                key(message.id, tool.toolCallId) {
                    val replyId = remember(conversation.id, message.id, tool.toolCallId) {
                        widgetReplyId(conversation.id, message.id, tool.toolCallId)
                    }
                    val sent = messages.any { it.id == replyId }
                    val enabled = !loading && !sent &&
                        messages.none { row -> row.getTools().any { it.isPending } }
                    BotWidgetCard(widget, enabled, sent) { buttonId, date, values ->
                        onWidgetResponse(message.id, tool.toolCallId, buttonId, date, values)
                    }
                }
            }
            if (!loading || message.botReaction != null) {
                val groupLabel = stringResource(R.string.bot_reactions)
                Row(
                    Modifier.horizontalScroll(rememberScrollState())
                        .semantics { contentDescription = groupLabel },
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    botReactionEmoji.forEachIndexed { index, emoji ->
                        val label = stringResource(reactionLabels[index])
                        FilterChip(
                            selected = message.botReaction == emoji,
                            enabled = !loading,
                            onClick = { onReaction(message.id, emoji) },
                            label = { Text(emoji, Modifier.semantics { contentDescription = label }) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BotWidgetCard(
    widget: BotChatWidget,
    enabled: Boolean,
    sent: Boolean,
    onSubmit: (String?, String?, JsonObject?) -> Boolean,
) {
    var sendFailed by remember { mutableStateOf(false) }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(widget.title, fontWeight = FontWeight.SemiBold)
            widget.caption?.let { Text(it) }
            widget.table?.let { table ->
                Column(Modifier.horizontalScroll(rememberScrollState())) {
                    (listOf(table.columns) + table.rows).forEachIndexed { index, cells ->
                        Row {
                            cells.forEach { cell ->
                                Text(
                                    text = cell,
                                    modifier = Modifier.width(128.dp).padding(4.dp),
                                    fontWeight = if (index == 0) FontWeight.SemiBold else null,
                                )
                            }
                        }
                    }
                }
            }
            widget.chart?.let { chart -> BotWidgetChart(chart) }
            widget.buttons.forEach { button ->
                if (button.url != null) {
                    BotWidgetLinkButton(button)
                } else {
                    TextButton(enabled = enabled, onClick = { sendFailed = !onSubmit(button.id, null, null) }) {
                        Text(button.label)
                    }
                }
            }
            widget.datePicker?.let { picker ->
                BotWidgetDateButton(picker, enabled) { sendFailed = !onSubmit(null, it, null) }
            }
            if (!sent) {
                widget.form?.let { form ->
                    BotWidgetForm(form, enabled) { sendFailed = !onSubmit(null, null, it) }
                }
            }
            if (sent) {
                Text(stringResource(R.string.bot_widget_sent))
            } else if (sendFailed) {
                Text(stringResource(R.string.bot_widget_send_failed), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun BotWidgetForm(
    form: BotChatWidget.Form,
    enabled: Boolean,
    onSubmit: (JsonObject) -> Unit,
) {
    var values by remember(form) { mutableStateOf(emptyMap<String, JsonElement>()) }
    var validate by remember(form) { mutableStateOf(false) }
    form.fields.forEach { field ->
        key(field.id) {
            val value = values[field.id]
            val invalid = validate && field.answer(value) == null
            BotWidgetField(field, value, enabled, invalid) { next ->
                values = if (next == null) values - field.id else values + (field.id to next)
            }
            if (invalid) {
                val missing = when (value) {
                    null -> true
                    is JsonArray -> value.isEmpty()
                    is JsonPrimitive -> if (value.isString) value.content.isBlank() else value.booleanOrNull == false
                    else -> false
                }
                Text(
                    stringResource(
                        if (missing) R.string.bot_widget_form_required else R.string.bot_widget_form_invalid,
                        field.label,
                    ),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
    TextButton(enabled = enabled, onClick = {
        validate = true
        if (form.fields.all { it.answer(values[it.id]) != null }) onSubmit(JsonObject(values))
    }) {
        Text(stringResource(R.string.bot_widget_form_submit))
    }
}

@Composable
private fun BotWidgetField(
    field: BotChatWidget.Field,
    value: JsonElement?,
    enabled: Boolean,
    invalid: Boolean,
    onChange: (JsonElement?) -> Unit,
) {
    val primitive = value as? JsonPrimitive
    val label = if (field.required) stringResource(R.string.bot_widget_form_required_label, field.label) else field.label
    when (field.type) {
        FieldType.TEXT, FieldType.NUMBER -> OutlinedTextField(
            value = primitive?.content.orEmpty(),
            onValueChange = { if (it.length <= MAX_WIDGET_FIELD_LENGTH) onChange(JsonPrimitive(it)) },
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            label = { Text(label) },
            isError = invalid,
            singleLine = field.type == FieldType.NUMBER,
            maxLines = if (field.type == FieldType.NUMBER) 1 else 4,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (field.type == FieldType.NUMBER) KeyboardType.Decimal else KeyboardType.Text,
            ),
        )
        FieldType.SINGLE_CHOICE, FieldType.MULTI_CHOICE -> {
            Text(label)
            val selected = value as? JsonArray ?: JsonArray(emptyList())
            field.options.forEach { option ->
                val id = JsonPrimitive(option.id)
                val multi = field.type == FieldType.MULTI_CHOICE
                val checked = if (multi) id in selected else id == value
                FilterChip(
                    selected = checked,
                    enabled = enabled,
                    onClick = {
                        onChange(
                            if (multi) JsonArray(if (checked) selected - id else selected + id)
                            else id.takeUnless { checked },
                        )
                    },
                    label = { Text(option.label) },
                )
            }
        }
        FieldType.DATE -> {
            val date = primitive?.content
            Text(label)
            Row(verticalAlignment = Alignment.CenterVertically) {
                BotWidgetDateButton(
                    BotChatWidget.DatePicker(date ?: stringResource(R.string.bot_widget_choose), date),
                    enabled,
                ) { onChange(JsonPrimitive(it)) }
                if (date != null) {
                    TextButton(enabled = enabled, onClick = { onChange(null) }) {
                        Text(stringResource(R.string.bot_widget_form_clear, field.label))
                    }
                }
            }
        }
        FieldType.TOGGLE -> {
            val checked = primitive?.booleanOrNull == true
            Row(
                Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch) {
                    onChange(JsonPrimitive(it))
                },
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, Modifier.weight(1f))
                Switch(checked = checked, onCheckedChange = null, enabled = enabled)
            }
        }
    }
}

@Composable
private fun BotWidgetLinkButton(button: BotChatWidget.Button) {
    val url = remember(button.url) { button.url?.let(::widgetLink) } ?: return
    val context = LocalContext.current
    var confirm by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }
    TextButton(onClick = { confirm = true }) { Text(button.label) }
    if (failed) {
        Text(stringResource(R.string.bot_widget_link_failed), color = MaterialTheme.colorScheme.error)
    }
    if (confirm) {
        BotDialog(
            onDismissRequest = { confirm = false },
            title = stringResource(R.string.bot_widget_link_confirm, url.host),
            text = { MiuixText(url.toASCIIString()) },
            confirmButton = {
                BotButton(onClick = {
                    confirm = false
                    val intent = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)
                    intent.action = Intent.ACTION_VIEW
                    intent.data = Uri.parse(url.toASCIIString()).normalizeScheme()
                    failed = try {
                        context.startActivity(intent)
                        false
                    } catch (_: ActivityNotFoundException) {
                        true
                    } catch (_: SecurityException) {
                        true
                    }
                }) { MiuixText(stringResource(R.string.bot_widget_link_open)) }
            },
            dismissButton = {
                BotButton(onClick = { confirm = false }) { MiuixText(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun BotWidgetChart(chart: BotChatWidget.Chart) {
    Text(chart.label)
    val scale = chart.points.maxOf { abs(it.value) }.takeIf { it > 0 } ?: 1.0
    val signed = chart.points.any { it.value < 0 }
    val colors = MaterialTheme.colorScheme
    chart.points.forEach { point ->
        Text(stringResource(R.string.bot_widget_chart_point, point.label, point.value.toString()))
        val fraction = (abs(point.value) / scale).toFloat()
        Row(Modifier.fillMaxWidth().height(6.dp)) {
            if (signed) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    if (point.value < 0) {
                        Box(Modifier.fillMaxWidth(fraction).height(6.dp).background(colors.tertiary))
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                if (point.value > 0) {
                    Box(Modifier.fillMaxWidth(fraction).height(6.dp).background(colors.primary))
                }
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BotWidgetDateButton(
    picker: BotChatWidget.DatePicker,
    enabled: Boolean,
    onSubmit: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    TextButton(enabled = enabled, onClick = { open = true }) { Text(picker.label) }
    if (open) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = picker.defaultDate?.let(::widgetDate)
                ?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
            yearRange = 1900..2100,
        )
        BotDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                BotButton(enabled = enabled && state.selectedDateMillis != null, onClick = {
                    val millis = state.selectedDateMillis ?: return@BotButton
                    open = false
                    onSubmit(Instant.ofEpochMilli(millis).atOffset(ZoneOffset.UTC).toLocalDate().toString())
                }) { MiuixText(stringResource(R.string.bot_widget_choose)) }
            },
            dismissButton = {
                BotButton(onClick = { open = false }) { MiuixText(stringResource(android.R.string.cancel)) }
            },
            insideMargin = DpSize(0.dp, 16.dp),
            text = { DatePicker(state) },
        )
    }
}
