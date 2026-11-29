// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/chat-widgets.ts, server/drivers/agents-widget-tools.ts, shared/widget.ts
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode

import com.clma.ai.core.InputSchema
import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.URI
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.UUID
import kotlin.uuid.Uuid

internal const val BOT_WIDGET_TOOL = "show_widget"
private const val WIDGET_SHOWN = """{"shown":true}"""
private const val MAX_WIDGET_LENGTH = 16_000

@Serializable
internal data class BotChatWidget(
    val title: String,
    val caption: String? = null,
    val buttons: List<Button> = emptyList(),
    val datePicker: DatePicker? = null,
    val table: Table? = null,
    val chart: Chart? = null,
    val form: Form? = null,
) {
    @Serializable
    data class Button(val id: String, val label: String, val url: String? = null)

    @Serializable
    data class Form(val fields: List<Field>)

    @Serializable
    data class Option(val id: String, val label: String)

    @Serializable
    enum class FieldType {
        @SerialName("text") TEXT,
        @SerialName("number") NUMBER,
        @SerialName("single_choice") SINGLE_CHOICE,
        @SerialName("multi_choice") MULTI_CHOICE,
        @SerialName("date") DATE,
        @SerialName("toggle") TOGGLE,
    }

    @Serializable
    data class Field(
        val id: String,
        val label: String,
        val type: FieldType,
        val required: Boolean = false,
        val options: List<Option> = emptyList(),
    ) {
        fun isValid(): Boolean =
            id.matches(actionId) && label.validLabel() &&
                when (type) {
                    FieldType.SINGLE_CHOICE, FieldType.MULTI_CHOICE ->
                        options.size in 1..8 && options.map { it.id }.distinct().size == options.size &&
                            options.all { it.id.matches(actionId) && it.label.validLabel() }
                    else -> options.isEmpty()
                }

        // Text controls send strings. Validate and convert these at the message boundary.
        fun answer(value: JsonElement?): JsonElement? {
            if (type == FieldType.TOGGLE) {
                val checked = if (value == null) false else
                    (value as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull ?: return null
                return if (required && !checked) null else JsonPrimitive(checked)
            }
            if (type == FieldType.MULTI_CHOICE) {
                val choices = if (value == null) emptyList() else (value as? JsonArray) ?: return null
                if (choices.size > options.size || (choices.isEmpty() && required)) return null
                val ids = choices.map { choice -> choice.stringValue() ?: return null }.toSet()
                val selected = options.filter { it.id in ids }.map { JsonPrimitive(it.id) }
                return if (ids.size == choices.size && selected.size == ids.size) JsonArray(selected) else null
            }
            val raw = if (value == null) "" else value.stringValue() ?: return null
            if (raw.length > MAX_WIDGET_FIELD_LENGTH) return null
            val text = raw.trim()
            if (text.isEmpty()) return if (required) null else JsonNull
            return when (type) {
                FieldType.TEXT -> JsonPrimitive(text)
                FieldType.NUMBER -> {
                    val decimal = text.replace(',', '.')
                    if (!decimalNumber.matches(decimal) || decimal.toDoubleOrNull()?.isFinite() != true) return null
                    decimal.toBigDecimalOrNull()?.let { JsonPrimitive(it) }
                }
                FieldType.SINGLE_CHOICE -> JsonPrimitive(text).takeIf { options.any { option -> option.id == text } }
                FieldType.DATE -> JsonPrimitive(text).takeIf { widgetDate(text) != null }
                FieldType.MULTI_CHOICE, FieldType.TOGGLE -> null
            }
        }
    }

    @Serializable
    data class DatePicker(val label: String, val defaultDate: String? = null)

    @Serializable
    data class Table(val columns: List<String>, val rows: List<List<String>>)

    @Serializable
    data class Chart(val label: String, val points: List<Point>)

    @Serializable
    data class Point(val label: String, val value: Double)

    fun isValid(): Boolean =
        title.isNotBlank() && title.length <= 120 && (caption?.length ?: 0) <= 500 &&
            (buttons.isNotEmpty() || datePicker != null || table != null || chart != null || form != null) &&
            buttons.size <= 6 && buttons.map { it.id }.distinct().size == buttons.size &&
            buttons.all { it.id.matches(actionId) && it.label.validLabel() &&
                (it.url == null || widgetLink(it.url) != null) } &&
            (form == null || (datePicker == null && buttons.all { it.url != null } &&
                form.fields.size in 1..12 && form.fields.map { it.id }.distinct().size == form.fields.size &&
                form.fields.all { it.isValid() })) &&
            (datePicker == null || (datePicker.label.validLabel() &&
                (datePicker.defaultDate == null || widgetDate(datePicker.defaultDate) != null))) &&
            (table == null || (table.columns.size in 1..8 && table.columns.all { it.validLabel() } &&
                table.rows.size in 1..30 && table.rows.all { row ->
                    row.size == table.columns.size && row.all { it.length <= 160 }
                })) &&
            (chart == null || (chart.label.validLabel() && chart.points.size in 1..24 &&
                chart.points.all { it.label.validLabel() && it.value.isFinite() }))

    fun selection(buttonId: String?, date: String?, formValues: JsonObject? = null): String? = when {
        formValues != null -> if (buttonId == null && date == null) formResponse(formValues) else null
        buttonId != null && date == null -> buttons.find { it.id == buttonId && it.url == null }?.let { button ->
            buildJsonObject {
                put("button_id", button.id)
                put("label", button.label)
            }.toString()
        }
        buttonId == null && date != null && datePicker != null && widgetDate(date) != null ->
            buildJsonObject { put("date", date) }.toString()
        else -> null
    }

    private fun formResponse(values: JsonObject): String? {
        val fields = form?.fields ?: return null
        if (values.keys.any { id -> fields.none { it.id == id } }) return null
        val answers = buildJsonObject {
            fields.forEach { field -> put(field.id, field.answer(values[field.id]) ?: return null) }
        }
        return buildJsonObject {
            put("type", "widget_form_submission")
            put("title", title)
            put("answers", answers)
        }.toString()
    }
}

internal const val MAX_WIDGET_FIELD_LENGTH = 1000
private val decimalNumber = Regex("""[+-]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:[eE][+-]?[0-9]+)?""")

private fun JsonElement?.stringValue(): String? =
    (this as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun widgetLink(value: String): URI? {
    if (value.length > 2048) return null
    val uri = runCatching { URI(value).parseServerAuthority() }.getOrNull() ?: return null
    return uri.takeIf {
        (it.scheme.equals("https", ignoreCase = true) || it.scheme.equals("http", ignoreCase = true)) &&
            !it.host.isNullOrEmpty() && it.rawUserInfo == null && it.port in -1..65535 &&
            !it.rawAuthority.endsWith(":")
    }
}

private val actionId = Regex("[A-Za-z0-9_-]{1,40}")
private val isoDate = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
private fun String.validLabel() = isNotBlank() && length <= 80

internal fun widgetDate(value: String): LocalDate? =
    if (isoDate.matches(value)) {
        runCatching { LocalDate.parse(value) }.getOrNull()?.takeIf { it.year in 1900..2100 }
    } else {
        null
    }

internal fun decodeBotChatWidget(input: JsonElement): BotChatWidget? {
    val widget = (input as? JsonObject)?.get("widget") as? JsonObject ?: return null
    if (widget.toString().length > MAX_WIDGET_LENGTH) return null
    return runCatching { Json.decodeFromJsonElement(BotChatWidget.serializer(), widget) }
        .getOrNull()?.takeIf { it.isValid() }
}

internal fun UIMessagePart.Tool.botChatWidget(): BotChatWidget? {
    if (toolName != BOT_WIDGET_TOOL || input.length > MAX_WIDGET_LENGTH + 128 ||
        (output.firstOrNull() as? UIMessagePart.Text)?.text != WIDGET_SHOWN
    ) return null
    return decodeBotChatWidget(inputAsJsonObject())
}

internal fun widgetReplyId(conversationId: Uuid, messageId: Uuid, toolCallId: String): Uuid {
    val key = "widget-reply:$conversationId:$messageId:$toolCallId"
    return Uuid.parse(UUID.nameUUIDFromBytes(key.toByteArray(StandardCharsets.UTF_8)).toString())
}

internal fun createBotWidgetTool() = Tool(
    name = BOT_WIDGET_TOOL,
    description = """
        Display a card in the current Bot chat. widget is a JSON object with a required title and
        optional caption, buttons [{id,label,url?}] (up to 6, unique IDs of letters/digits/_/-),
        datePicker {label,defaultDate?} (YYYY-MM-DD, years 1900–2100), table {columns:[string],
        rows:[[string]]} (up to 8 columns and 30 rows), and chart {label,points:[{label,value}]}
        (numeric bar chart, up to 24 points). Include at least one control, table, or chart.
        A button with a URL opens an absolute HTTP(S) address after user confirmation and
        sends no message. For a compound form use form {fields:[{id,label,type,required?,options?}]}.
        Use 1–12 fields with unique IDs following the button ID rules. Field types: text
        (up to 1000 characters), number (finite decimal), single_choice, multi_choice,
        date (same format as datePicker), and toggle (required means it must be on).
        Choice fields need 1–8 options [{id,label}] with unique IDs. Forms may include link
        buttons but cannot include reply buttons or a standalone datePicker.
        A reply button, standalone date, or one completed form arrives as the user's next
        message. Form answers are JSON keyed by field ID, with option IDs for choices.
        Do not wait for a reply or call the tool again unless a new card is needed.
        Never request secrets in a card.
    """.trimIndent(),
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("widget", buildJsonObject { put("type", "object") })
            },
            required = listOf("widget"),
        )
    },
    execute = { input ->
        val result = if (decodeBotChatWidget(input) != null && input.toString().length <= MAX_WIDGET_LENGTH + 128) {
            WIDGET_SHOWN
        } else {
            """{"error":"Invalid widget. Check the tool description for fields and limits."}"""
        }
        listOf(UIMessagePart.Text(result))
    },
)
