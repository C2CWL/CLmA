package com.clma.app.data.ai.tools.local

import android.content.Context
import com.clma.ai.core.InputSchema
import com.clma.ai.core.Tool
import com.clma.app.data.ai.document.DocumentFormat
import com.clma.app.data.ai.document.DocumentTextExtractor
import com.clma.document.PdfParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.io.RandomAccessFile
import java.util.Base64
import java.util.zip.ZipFile

fun readAttachmentTool(
    context: Context,
    maskText: suspend (String) -> String = { it },
): Tool =
    Tool(
        name = "read_attachment",
        description =
            "Read an uploaded file or its /upload/.extracted/ UTF-8 text without a Workspace. " +
                "mode=overview: inspect file metadata. mode=text (default): use offset (1-based line), " +
                "column (0-based character position), and limit (line count). " +
                "mode=search: literal case-insensitive keyword search from the same cursor. " +
                "mode=pdf: select a 1-based page and use column as the character offset. " +
                "mode=table: read CSV/TSV using 1-based row and col, with optional rows and cols. " +
                "Pass mime from the attachment metadata when the filename has no extension. " +
                "mode=archive_list: list ZIP members (including Office and EPUB containers), offset is 1-based. " +
                "mode=archive_entry: read one UTF-8 member by the entry_index from archive_list, with text paging. " +
                "Follow the returned continuation fields. mode=base64: read binary using byte_offset and max_bytes.",
        parameters = {
            InputSchema.Obj(
                properties = buildJsonObject {
                    listOf("path", "mode", "keyword", "mime").forEach { name ->
                        put(name, buildJsonObject { put("type", "string") })
                    }
                    listOf(
                        "offset", "column", "limit", "page", "row", "col", "rows", "cols",
                        "entry_index", "byte_offset", "max_bytes",
                    ).forEach { name ->
                        put(name, buildJsonObject { put("type", "integer") })
                    }
                },
                required = listOf("path"),
            )
        },
        execute = { input ->
            withContext(Dispatchers.IO) {
                try {
                    fmTextPart(readAttachment(File(context.filesDir, "upload"), input.jsonObject, maskText))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val detail = maskText(e.message ?: "Cannot read attachment").take(512)
                    fmTextPart(fmErrEnvelope("attachment_read_failed", detail))
                }
            }
        },
    )

private const val READ_CHARS = 16_384

internal suspend fun readAttachment(
    uploadDir: File,
    args: JsonObject,
    maskText: suspend (String) -> String,
    readPdfPage: (File, Int, Int, Int) -> String = PdfParser::readPage,
): String {
    val path = args["path"]?.jsonPrimitive?.contentOrNull.orEmpty()
    val file = resolveAttachmentFile(uploadDir, path)
    val mode = args["mode"]?.jsonPrimitive?.contentOrNull ?: "text"
    fun int(name: String, default: Int) = args[name]?.jsonPrimitive?.intOrNull ?: default
    val offset = int("offset", 1)
    val column = int("column", 0)
    val limit = int("limit", 500).coerceIn(1, 2_000)
    suspend fun masked(value: String, cap: Int = READ_CHARS) = maskText(value).take(cap)

    return buildJsonObject {
        put("path", masked(path, 1_024))
        val mime = args["mime"]?.jsonPrimitive?.contentOrNull.orEmpty()
        when (mode) {
            "overview" -> put("overview", masked(attachmentOverview(file, file.name, mime)))
            "base64" -> {
                val byteOffset = args["byte_offset"]?.jsonPrimitive?.longOrNull ?: 0L
                require(byteOffset >= 0) { "byte_offset must be nonnegative" }
                val maxBytes = int("max_bytes", 65_536).coerceIn(1, 1_048_576)
                RandomAccessFile(file, "r").use { source ->
                    source.seek(byteOffset)
                    val bytes = ByteArray(minOf(maxBytes.toLong(), (source.length() - byteOffset).coerceAtLeast(0)).toInt())
                    source.readFully(bytes)
                    val next = byteOffset + bytes.size
                    put("content_base64", Base64.getEncoder().encodeToString(bytes))
                    put("bytes_read", bytes.size)
                    put("total_bytes", source.length())
                    put("truncated", next < source.length())
                    if (next < source.length()) put("next_byte_offset", next)
                }
            }
            "text", "archive_entry" -> {
                val page = if (mode == "text") {
                    readAttachmentPage(file, offset, column, limit, READ_CHARS)
                } else {
                    val index = int("entry_index", 0)
                    require(index >= 1) { "List the archive first and specify an entry_index" }
                    ZipFile(file).use { zip ->
                        val entry = zip.entries().asSequence().drop(index - 1).firstOrNull()
                        require(entry != null && !entry.isDirectory) { "Archive file entry not found" }
                        zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use {
                            readAttachmentPage(it, offset, column, limit, READ_CHARS)
                        }
                    }
                }
                put("text", masked(page.text))
                put("truncated", page.nextOffset != null)
                page.nextOffset?.let { put("next_offset", it) }
                page.nextColumn?.let { put("next_column", it) }
            }
            "pdf" -> {
                val page = int("page", 1)
                require(page >= 1 && column >= 0) { "page must be positive and column nonnegative" }
                val text = readPdfPage(file, page, column, READ_CHARS + 1)
                put("page", page)
                put("text", masked(text.take(READ_CHARS)))
                if (text.length > READ_CHARS) put("next_column", column + READ_CHARS)
            }
            "search" -> {
                val keyword = args["keyword"]?.jsonPrimitive?.contentOrNull.orEmpty()
                require(keyword.length in 1..128 && '\n' !in keyword) { "Specify a single-line keyword of 1–128 characters" }
                val window = readAttachmentPage(file, offset, column, limit, 65_536)
                val matches = mutableListOf<Pair<Int, String>>()
                var nextOffset = window.nextOffset
                var nextColumn = window.nextColumn
                val lines = window.text.splitToSequence('\n').iterator()
                var line = offset
                while (lines.hasNext()) {
                    val text = lines.next()
                    val match = text.indexOf(keyword, ignoreCase = true)
                    if (match >= 0) {
                        val start = maxOf(0, match - 80)
                        val end = minOf(text.length, match + keyword.length + 80)
                        matches += line to text.substring(start, end)
                        if (matches.size == 20 && lines.hasNext()) {
                            nextOffset = line + 1
                            nextColumn = 0
                            break
                        }
                    }
                    line++
                }
                // Overlap only the unfinished line so matches crossing the window survive.
                if (nextOffset == window.nextOffset && nextColumn == window.nextColumn && nextColumn != null) {
                    val lastLineLength = window.text.length - window.text.lastIndexOf('\n') - 1
                    nextColumn -= minOf(keyword.length - 1, (lastLineLength - 1).coerceAtLeast(0))
                }
                put("matches", buildJsonArray {
                    matches.forEach { (number, excerpt) ->
                        add(buildJsonObject {
                            put("line", number)
                            put("text", masked(excerpt, 512))
                        })
                    }
                })
                nextOffset?.let { put("next_offset", it) }
                nextColumn?.let { put("next_column", it) }
            }
            "table" -> {
                val row = int("row", 1)
                val col = int("col", 1)
                require(row >= 1 && col >= 1) { "row and col must be positive" }
                val rows = int("rows", 10).coerceIn(1, 20)
                val cols = int("cols", 8).coerceIn(1, 10)
                val delimiter = attachmentTableDelimiter(file.name, mime) ?: error("Table reads require CSV or TSV")
                val cells = linkedMapOf<Int, MutableList<String>>()
                file.openAttachmentText().use { reader ->
                    scanAttachmentTable(reader, delimiter) { r, c, value ->
                        if (r >= row && r - row < rows && c >= col && c - col < cols) {
                            cells.getOrPut(r) { mutableListOf() }.add(value)
                        }
                        r < row || r - row < rows
                    }
                }
                put("col", col)
                put("cell_character_limit", TABLE_CELL_CHARS)
                put("rows", buildJsonArray {
                    cells.forEach { (number, values) ->
                        add(buildJsonObject {
                            put("row", number)
                            put("cells", buildJsonArray {
                                values.forEach { add(masked(it, TABLE_CELL_CHARS * 2)) }
                            })
                        })
                    }
                })
            }
            "archive_list" -> {
                require(offset >= 1) { "offset must be positive" }
                ZipFile(file).use { zip ->
                    val entries = zip.entries().asSequence().drop(offset - 1).take(20).toList()
                    put("total_entries", zip.size())
                    put("entries", buildJsonArray {
                        entries.forEachIndexed { i, entry ->
                            add(buildJsonObject {
                                put("entry_index", offset + i)
                                put("name", masked(entry.name, 512))
                                put("bytes", entry.size)
                                put("directory", entry.isDirectory)
                            })
                        }
                    })
                    if (entries.size < zip.size() - (offset - 1)) put("next_offset", offset + entries.size)
                }
            }
            else -> error("Unknown attachment read mode")
        }
    }.toString()
}

internal fun attachmentOverview(file: File, name: String, mime: String): String {
    val delimiter = attachmentTableDelimiter(name, mime)
    val metadata = runCatching {
        val format = DocumentTextExtractor.detectFormat(file, name, mime)
        when {
            format == DocumentFormat.PDF -> {
                val pages = runCatching { PdfParser.pageCount(file) }.getOrNull()?.toString() ?: "unavailable"
                "PDF pages: $pages. Use mode=pdf with page."
            }
            delimiter != null -> {
                var rows = 0
                var columns = 0
                val complete = file.openAttachmentText().use { reader ->
                    scanAttachmentTable(reader, delimiter, maxChars = 65_536) { row, col, _ ->
                        rows = row
                        columns = maxOf(columns, col)
                        true
                    }
                }
                val qualifier = if (complete) "" else "at least "
                "rows: $qualifier$rows; columns: $qualifier$columns (maximum row width). Use mode=table."
            }
            format == DocumentFormat.TEXT ->
                "Use mode=text with offset and limit for line ranges, or mode=search with keyword."
            else -> ZipFile(file).use { zip ->
                val first = zip.entries().asSequence().take(5).joinToString { it.name.take(120) }
                "ZIP entries: ${zip.size()}. First entries: $first. Use mode=archive_list, then mode=archive_entry."
            }
        }
    }.getOrDefault("Use mode=base64 for bounded binary reads.")
    return "Type: ${mime.take(128)}; size: ${file.length()} bytes. $metadata"
}
