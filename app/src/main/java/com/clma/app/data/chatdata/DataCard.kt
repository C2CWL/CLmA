// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/data/tools.ts, server/data/types.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.chatdata

import com.clma.ai.ui.UIMessagePart
import kotlinx.serialization.json.*

/** Reads persisted table/chart records; never registers or executes a model tool. */
internal data class DataCard(
    val title: String?,
    val table: DataTable,
    val chart: Boolean,
) {
    companion object {
        const val TOOL_NAME = "data_show"
        private const val SUCCESS = """{"status":"data_card_ready"}"""

        fun fromTool(tool: UIMessagePart.Tool): DataCard? {
            if (tool.toolName != TOOL_NAME || tool.output.filterIsInstance<UIMessagePart.Text>()
                    .none { it.text == SUCCESS }
            ) return null
            if (tool.input.length > 384_000) return null
            return parse(tool.inputAsJson())
        }

        fun parse(input: JsonElement): DataCard? {
            val args = input as? JsonObject ?: return null
            val rawColumns = args["columns"] as? JsonArray ?: return null
            if (rawColumns.size !in 1..24) return null
            val columns = rawColumns.map { element ->
                (element as? JsonPrimitive)?.takeIf { it.isString }?.content
                    ?.takeIf { it.isNotBlank() && it.length <= 80 && '\u0000' !in it } ?: return null
            }
            if (columns.distinctBy { it.lowercase() }.size != columns.size) return null
            val rawRows = args["rows"] as? JsonArray ?: return null
            if (rawRows.size > 2_000) return null
            val title = (args["title"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.take(160)
            val kind = (args["kind"] as? JsonPrimitive)?.content ?: "table"
            if (kind !in setOf("table", "chart")) return null
            var length = columns.sumOf { JsonPrimitive(it).toString().length } + (title?.length ?: 0)
            val rows = rawRows.map { element ->
                val row = element as? JsonArray ?: return null
                if (row.size != columns.size) return null
                row.map { value ->
                    val cell = value as? JsonPrimitive ?: return null
                    if (cell.content.length > 2_048) return null
                    length += cell.toString().length + 2
                    if (length > 350_000) return null
                    when {
                        cell == JsonNull -> null
                        cell.isString -> cell.content
                        else -> cell.booleanOrNull?.let { if (it) 1L else 0L }
                            ?: cell.longOrNull
                            ?: cell.doubleOrNull?.takeIf { it.isFinite() } ?: return null
                    }
                }
            }
            return DataCard(title, DataTable(columns, rows), kind == "chart")
        }
    }
}
