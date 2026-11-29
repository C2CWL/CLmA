// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/data/engine.ts, src/components/data/data-format.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.data

import kotlinx.serialization.json.*

internal data class BotDataTable(val columns: List<String>, val rows: List<List<Any?>>, val truncated: Boolean = false)

internal object BotDataFormats {
    private val number = Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")

    fun parse(title: String, mimeType: String?, content: String): JsonObject {
        val extension = title.substringAfterLast('.', "").lowercase()
        val (columns, rows) = when {
            extension == "json" || mimeType == "application/json" -> parseJson(content)
            extension == "tsv" || mimeType == "text/tab-separated-values" -> parseDelimited(content, '\t')
            extension == "csv" || mimeType == "text/csv" -> parseDelimited(content, ',')
            else -> error("Unsupported file format")
        }
        return buildJsonObject {
            put("title", title.take(160))
            put("columns", columns)
            put("rows", rows)
        }
    }

    private fun parseJson(content: String): Pair<JsonArray, JsonArray> {
        return when (val parsed = Json.parseToJsonElement(content)) {
            is JsonObject -> parsed.getValue("columns").jsonArray to parsed.getValue("rows").jsonArray
            is JsonArray -> {
                require(parsed.size in 1..2_000)
                val objects = parsed.map { it.jsonObject }
                val names = objects.flatMap { it.keys }.distinct()
                require(names.size in 1..24)
                JsonArray(names.map(::JsonPrimitive)) to JsonArray(objects.map { row ->
                    JsonArray(names.map { row[it] ?: JsonNull })
                })
            }
            else -> error("Expected JSON records")
        }
    }

    private fun parseDelimited(content: String, delimiter: Char): Pair<JsonArray, JsonArray> {
        val records = mutableListOf<List<String>>()
        val row = mutableListOf<String>()
        var position = 0
        while (position < content.length) {
            val start = position
            val field = if (content[position] == '"') {
                position++
                buildString {
                    while (true) {
                        require(position < content.length)
                        val char = content[position++]
                        if (char == '"') {
                            if (content.getOrNull(position) != '"') break
                            position++
                        }
                        append(char)
                        require(length <= 2_048)
                    }
                }
            } else {
                while (position < content.length && content[position] != delimiter && content[position] != '\r' && content[position] != '\n') {
                    require(content[position] != '"')
                    position++
                }
                content.substring(start, position)
            }
            require(field.length <= 2_048)
            row += field
            require(row.size <= 24)
            when (content.getOrNull(position)) {
                delimiter -> {
                    position++
                    if (position == content.length) row += ""
                    else continue
                }
                '\r' -> {
                    position++
                    if (content.getOrNull(position) == '\n') position++
                }
                '\n' -> position++
                null -> Unit
                else -> error("Invalid delimited field")
            }
            // Ignore blank physical lines while preserving explicitly quoted empty fields.
            if (row.size == 1 && field.isEmpty() && content[start] != '"') {
                row.clear()
                continue
            }
            records += row.toList()
            row.clear()
            require(records.size <= 2_001)
        }
        val header = records.first()
        val data = records.drop(1)
        require(data.all { it.size == header.size })
        val numeric = header.indices.map { column ->
            data.all { row ->
                val value = row[column]
                value.isEmpty() || (number.matches(value) && value.toDoubleOrNull()?.isFinite() == true)
            }
        }
        return JsonArray(header.map(::JsonPrimitive)) to JsonArray(data.map { row ->
            JsonArray(row.mapIndexed { index, value ->
                when {
                    !numeric[index] -> JsonPrimitive(value)
                    value.isEmpty() -> JsonNull
                    else -> Json.parseToJsonElement(value)
                }
            })
        })
    }

    fun csv(table: BotDataTable): String {
        fun quote(cell: String): String =
            if (cell.isEmpty() || cell.any { it == ',' || it == '"' || it == '\r' || it == '\n' }) {
                "\"${cell.replace("\"", "\"\"")}\""
            } else cell
        return buildString {
            append(table.columns.joinToString(",", transform = ::quote))
            append("\r\n")
            table.rows.forEach { row ->
                append(row.joinToString(",") { quote(it?.toString().orEmpty()) })
                append("\r\n")
            }
        }
    }

    fun markdown(table: BotDataTable): String {
        fun line(cells: List<String>) = cells.joinToString(" | ", "| ", " |") {
            it.replace("\\", "\\\\").replace("|", "\\|").replace(Regex("[\\r\\n]+"), " ")
        }
        return buildString {
            appendLine(line(table.columns))
            append(line(List(table.columns.size) { "---" }))
            table.rows.forEach { row ->
                append('\n')
                append(line(row.map { it?.toString().orEmpty() }))
            }
        }
    }
}
