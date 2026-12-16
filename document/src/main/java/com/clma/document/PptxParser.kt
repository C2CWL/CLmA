package com.clma.document

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

object PptxParser {
    private val slidePath = Regex("""ppt/slides/slide\d+\.xml""")

    fun parse(file: File): String = parse(file, Int.MAX_VALUE)

    fun parse(file: File, maxChars: Int): String = try {
        ZipFile(file).use { it.render(maxOf(0, maxChars)) }
    } catch (failure: Exception) {
        "Error parsing PPTX file: ${failure.message}"
    }

    private fun ZipFile.render(budget: Int): String {
        // Notes are paired by position in the archive, including when slide IDs have gaps.
        val pages = entries().asSequence().filter { slidePath.matches(it.name) }.sortedBy { it.name.substringAfter("slide").substringBefore(".xml").toIntOrNull() ?: 0 }.toList()
        if (pages.isEmpty()) return "No slides found in PPTX file"

        val output = StringBuilder()
        fun emit(fragment: String) {
            output.append(fragment, 0, minOf(fragment.length, budget - output.length))
        }

        // Markup counts toward the output limit but doesn't stop subsequent XML reads.
        var payload = 0
        for (index in pages.indices) {
            if (payload >= budget) break
            val ordinal = index + 1
            val main = getInputStream(pages[index]).use { decode(it, budget, notes = false) }
            val entry = getEntry("ppt/notesSlides/notesSlide$ordinal.xml")
            val remaining = budget - main.length
            val extra = if (entry == null || remaining <= 0) "" else {
                getInputStream(entry).use { decode(it, remaining, notes = true) }
            }
            payload += main.length + extra.length
            if (output.length == budget) continue
            emit("## Slide $ordinal\n\n")
            emit(main)
            if (extra.isNotBlank() && output.length < budget) {
                emit("\n### Speaker Notes\n\n")
                emit(extra)
            }
            emit("\n")
        }
        return output.toString().let { if (it.length < budget) it.trim() else it }
    }

    private fun decode(source: InputStream, budget: Int, notes: Boolean): String = try {
        val xml = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = true
        }.newPullParser().apply { setInput(source, "UTF-8") }
        val body = buildString {
            while (xml.eventType != XmlPullParser.END_DOCUMENT && length < budget) {
                if (xml.eventType == XmlPullParser.START_TAG) {
                    when (xml.name) {
                        "sp" -> if (notes) xml.note(this) else xml.shape(this)
                        "graphicFrame" -> if (!notes) xml.visitTags {
                            if (it == "tbl") xml.table(this)
                        }
                    }
                }
                xml.next()
            }
        }
        when {
            body.length > budget -> body.take(budget)
            notes -> body.trim()
            else -> body
        }
    } catch (failure: Exception) {
        if (notes) "" else "Error parsing slide XML: ${failure.message}\n"
    }

    private fun XmlPullParser.note(out: StringBuilder) {
        val boundary = depth
        var reading = false
        while (true) {
            when (next()) {
                XmlPullParser.END_DOCUMENT -> return
                XmlPullParser.END_TAG -> {
                    if (depth <= boundary) return
                    if (reading && name == "p") out.append('\n')
                }
                XmlPullParser.START_TAG -> when {
                    !reading && name == "ph" -> {
                        if (getAttributeValue(null, "type") != "body") return
                        reading = true
                    }
                    reading && name == "t" -> copyText(out)
                }
            }
        }
    }

    private fun XmlPullParser.shape(out: StringBuilder) {
        val content = buildString {
            visitTags { if (it == "p") line(this) }
        }.trim().take(8192)
        if (content.isNotBlank()) out.append(content).append("\n\n")
    }

    private fun XmlPullParser.line(out: StringBuilder) {
        var indent = 0
        var prefix = ""
        val value = buildString {
            visitTags { tag ->
                when (tag) {
                    "r" -> visitTags { if (it == "t") copyText(this) }
                    "pPr" -> {
                        indent = getAttributeValue(null, "lvl")?.toIntOrNull() ?: 0
                        prefix = ""
                        visitTags { flag ->
                            when (flag) {
                                "buAutoNum" -> prefix = "1. "
                                "buChar" -> prefix = "- "
                            }
                        }
                    }
                }
            }
        }.trim()
        if (value.isBlank()) return
        if (prefix.isNotEmpty()) out.append("  ".repeat(indent)).append(prefix)
        out.append(value).append('\n')
    }

    private fun XmlPullParser.copyText(out: StringBuilder, spaced: Boolean = false) {
        if (next() != XmlPullParser.TEXT) return
        if (spaced && out.isNotEmpty()) out.append(' ')
        out.append(text.orEmpty())
    }

    private fun XmlPullParser.cell(): String = buildString {
        visitTags { if (it == "t") copyText(this, spaced = true) }
    }.trim()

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
        if (width > 0) out.append('\n')
    }
}
