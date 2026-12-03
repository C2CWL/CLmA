package com.clma.app.data.ai.tools.local

import com.clma.app.data.ai.document.BoundedTextReader
import java.io.File
import java.io.PushbackReader
import java.io.Reader

internal fun resolveAttachmentFile(
    uploadDir: File,
    path: String,
): File {
    require(path.startsWith("/upload/")) { "Use the /upload/ path supplied with the attachment" }
    val root = uploadDir.canonicalFile
    val file = File(root, path.removePrefix("/upload/")).canonicalFile
    require(file.path.startsWith(root.path + File.separator)) { "Attachment path escapes /upload" }
    require(file.isFile) { "Attachment not found" }
    return file
}

internal data class AttachmentPage(
    val text: String,
    val nextOffset: Int?,
    val nextColumn: Int?,
)

/** Bounded memory even for extracted documents containing a single enormous line. */
internal fun readAttachmentPage(
    file: File,
    offset: Int,
    column: Int,
    limit: Int,
    maxChars: Int = 100_000,
): AttachmentPage =
    file.openAttachmentText().use { reader ->
        readAttachmentPage(reader, offset, column, limit, maxChars)
    }

internal fun readAttachmentPage(
    reader: Reader,
    offset: Int,
    column: Int,
    limit: Int,
    maxChars: Int,
): AttachmentPage {
    require(offset >= 1 && column >= 0 && limit >= 1 && maxChars >= 1)
    var line = 1
    var position = 0
    while (line < offset) {
        val ch = reader.read()
        if (ch < 0) return AttachmentPage("", null, null)
        if (ch == '\n'.code) line++
    }
    while (position < column) {
        val ch = reader.read()
        require(ch != '\n'.code) { "column exceeds the requested line" }
        if (ch < 0) return AttachmentPage("", null, null)
        position++
    }
    val text = StringBuilder()
    var lines = 0
    while (text.length < maxChars && lines < limit) {
        val ch = reader.read()
        if (ch < 0) return AttachmentPage(text.toString(), null, null)
        text.append(ch.toChar())
        if (ch == '\n'.code) {
            line++
            position = 0
            lines++
        } else {
            position++
        }
    }
    val more = reader.read() >= 0
    return AttachmentPage(text.toString(), line.takeIf { more }, position.takeIf { more })
}

internal fun File.openAttachmentText(): Reader {
    val encoding = BoundedTextReader.detectCharset(this)
    return inputStream().buffered().run {
        repeat(encoding.bomBytes) { read() }
        reader(encoding.charset).buffered()
    }
}

/** Walk CSV/TSV cells without retaining whole rows, including quoted multiline fields. */
internal fun scanAttachmentTable(
    source: Reader,
    delimiter: Char,
    maxChars: Long = Long.MAX_VALUE,
    onCell: (row: Int, column: Int, value: String) -> Boolean,
): Boolean {
    val reader = PushbackReader(source)
    val cell = StringBuilder()
    var row = 1
    var column = 1
    var quoted = false
    var started = false
    var remaining = maxChars
    while (remaining-- > 0) {
        val code = reader.read()
        if (code == -1) {
            if (started || column > 1) onCell(row, column, cell.toString())
            return true
        }
        val char = code.toChar()
        if (char == '"' && (!started || quoted)) {
            started = true
            if (!quoted) {
                quoted = true
                continue
            }
            val next = reader.read()
            if (next != '"'.code) {
                quoted = false
                if (next >= 0) reader.unread(next)
                continue
            }
            remaining--
        } else if (!quoted && (char == delimiter || char == '\r' || char == '\n')) {
            if (!onCell(row, column, cell.toString())) return false
            cell.clear()
            started = false
            if (char == delimiter) {
                column++
            } else {
                if (char == '\r') {
                    val next = reader.read()
                    if (next == '\n'.code) remaining-- else if (next >= 0) reader.unread(next)
                }
                row++
                column = 1
            }
            continue
        }
        started = true
        if (cell.length < TABLE_CELL_CHARS) cell.append(char)
    }
    return false
}

internal const val TABLE_CELL_CHARS = 256

internal fun attachmentTableDelimiter(name: String, mime: String = ""): Char? =
    when (name.substringAfterLast('.', "").lowercase()) {
        "tsv" -> '\t'
        "csv" -> ','
        else -> when (mime.substringBefore(';').trim().lowercase()) {
            "text/tab-separated-values" -> '\t'
            "text/csv" -> ','
            else -> null
        }
    }
