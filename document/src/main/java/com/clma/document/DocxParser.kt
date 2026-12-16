package com.clma.document

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

object DocxParser {
    fun parse(file: File): String = parse(file, Int.MAX_VALUE)

    fun parse(file: File, maxChars: Int): String = try {
        file.inputStream().use { source ->
            ZipInputStream(source).use { archive ->
                val found = generateSequence { archive.nextEntry }
                    .any { it.name == "word/document.xml" }
                if (found) decode(archive, maxOf(0, maxChars))
                else "Unable to find document content in DOCX file"
            }
        }
    } catch (failure: Exception) {
        "Error parsing DOCX file: ${failure.message}"
    }

    private fun decode(source: InputStream, budget: Int): String = try {
        val xml = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = true
        }.newPullParser().apply { setInput(source, "UTF-8") }
        val markdown = buildString {
            var active = false
            while (xml.eventType != XmlPullParser.END_DOCUMENT && length < budget) {
                when (xml.eventType) {
                    XmlPullParser.END_TAG -> if (xml.name == "body") active = false
                    XmlPullParser.START_TAG -> when (xml.name) {
                        "body" -> active = true
                        "tbl" -> if (active) xml.table(this)
                        "p" -> if (active) xml.block(this)
                    }
                }
                xml.next()
            }
        }
        if (markdown.length <= budget) markdown.trim() else markdown.take(budget)
    } catch (failure: Exception) {
        "Error parsing document XML: ${failure.message}"
    }

    private class Style {
        var nesting = 0
        var ordered = false
        var rank = 0

        fun write(out: StringBuilder, line: String) {
            if (line.isBlank()) return
            if (ordered || nesting > 0) {
                out.append("  ".repeat(nesting)).append(if (ordered) "1. " else "- ")
                out.append(line).append('\n')
                return
            }
            if (rank > 0) out.append("#".repeat(rank)).append(' ')
            out.append(line).append("\n\n")
        }
    }

    private fun XmlPullParser.style(): Style {
        val style = Style()
        visitTags { tag ->
            when (tag) {
                "numPr" -> visitTags { key ->
                    when (key) {
                        "numId" -> style.ordered = getAttributeValue(null, "val") != null
                        "ilvl" -> style.nesting = getAttributeValue(null, "val")?.toIntOrNull() ?: 0
                    }
                }
                "pStyle" -> {
                    val id = getAttributeValue(null, "val").orEmpty()
                    if (id.startsWith("Heading") || id.startsWith("heading")) {
                        style.rank = id.last().digitToIntOrNull() ?: 1
                    }
                }
            }
        }
        return style
    }

    private fun XmlPullParser.block(out: StringBuilder) {
        var layout = Style()
        val line = buildString {
            visitTags { tag ->
                when (tag) {
                    "pPr" -> layout = style()
                    "r" -> inlineText(this)
                }
            }
        }
        layout.write(out, line.trim().take(8192))
    }

    private fun XmlPullParser.inlineText(out: StringBuilder) {
        var delimiter = ""
        visitTags { tag ->
            when (tag) {
                "Fallback" -> visitTags { }
                "rPr" -> {
                    var weight = 0
                    visitTags { flag ->
                        when (flag) {
                            "b" -> weight = weight or 2
                            "i" -> weight = weight or 1
                        }
                    }
                    delimiter = "*".repeat(weight)
                }
                "t" -> if (next() == XmlPullParser.TEXT) {
                    out.append(delimiter).append(text.orEmpty()).append(delimiter)
                }
            }
        }
    }

    private fun XmlPullParser.cell(): String {
        val lines = mutableListOf<String>()
        visitTags { tag ->
            if (tag == "p") {
                val line = buildString {
                    visitTags { if (it == "r") inlineText(this) }
                }.trim()
                if (line.isNotBlank()) lines.add(line)
            }
        }
        return lines.joinToString(" ")
    }

    private inline fun XmlPullParser.visitTags(visit: (String) -> Unit) {
        val boundary = depth
        val element = name
        while (true) {
            when (next()) {
                XmlPullParser.END_DOCUMENT -> return
                XmlPullParser.END_TAG -> if (depth == boundary && name == element) return
                XmlPullParser.START_TAG -> visit(name)
            }
        }
    }

    private fun XmlPullParser.table(out: StringBuilder) {
        val grid = mutableListOf<List<String>>()
        visitTags { row ->
            if (row == "tr") {
                val values = mutableListOf<String>()
                visitTags { field ->
                    if (field == "tc") values.add(cell())
                }
                if (values.isNotEmpty()) grid.add(values)
            }
        }
        val width = grid.maxOfOrNull { it.size } ?: 0
        grid.forEachIndexed { index, values ->
            out.append("| ")
            repeat(width) { out.append(values.getOrNull(it).orEmpty()).append(" | ") }
            out.append('\n')
            if (index == 0) out.append("| ").append("--- | ".repeat(width)).append('\n')
        }
        out.append('\n')
    }
}
