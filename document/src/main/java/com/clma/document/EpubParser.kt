package com.clma.document

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream
import java.io.StringReader
import java.util.zip.ZipFile

private class OpfItem(val href: String, val mediaType: String)

// Chapter files in an EPUB are often loose HTML: they contain named entities such as &nbsp; and
// stray ampersands. The reader does not load a DTD, so an entity it cannot resolve aborts parsing
// and the rest of the chapter would be lost. Rewriting every ampersand that does not already start
// a predefined or numeric entity as "&amp;" keeps it as literal text instead.
private val LOOSE_AMPERSAND = Regex("&(?!amp;|lt;|gt;|quot;|apos;|#[0-9]+;|#x[0-9a-fA-F]+;)")

internal fun escapeUnresolvableEntities(xml: String): String = xml.replace(LOOSE_AMPERSAND, "&amp;")

private val WHITESPACE_RUN = Regex("\\s+")
private val BLANK_LINES = Regex("\n{3,}")
private val HEADINGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")

/** Extracts readable text from EPUB files, rendered roughly as Markdown. */
object EpubParser {
    fun parse(file: File): String = parse(file, Int.MAX_VALUE)

    /**
     * Reads chapters in spine order until [maxChars] characters are collected. The result may be a
     * prefix of the full text. Failures are reported as a short message instead of thrown.
     */
    fun parse(file: File, maxChars: Int): String {
        return try {
            ZipFile(file).use { zip ->
                val opfPath = locatePackageFile(zip) ?: return "Unable to find OPF file in EPUB"
                val opfEntry = zip.getEntry(opfPath) ?: return "Unable to read OPF file in EPUB"
                val opfDir = opfPath.substringBeforeLast('/', "")
                val (items, spine) = zip.getInputStream(opfEntry).use { readPackage(it) }

                val limit = maxChars.coerceAtLeast(0)
                val result = StringBuilder()
                for (id in spine) {
                    if (result.length >= limit) break
                    val item = items[id] ?: continue
                    if (!item.mediaType.contains("html")) continue
                    val path = if (opfDir.isEmpty()) item.href else opfDir + "/" + item.href
                    val entry = zip.getEntry(path) ?: continue
                    val chapter = zip.getInputStream(entry).use { chapterToText(it, limit - result.length) }
                    if (chapter.isBlank()) continue
                    result.appendClipped(chapter, limit)
                    if (result.length < limit) result.append("\n\n")
                }

                val text = result.toString()
                when {
                    text.length > limit -> text.substring(0, limit)
                    else -> text.trim().ifEmpty { "No readable content found in EPUB file" }
                }
            }
        } catch (e: Exception) {
            "Error parsing EPUB file: " + e.message
        }
    }

    /** Follows META-INF/container.xml to the path of the first rootfile (the OPF package). */
    private fun locatePackageFile(zip: ZipFile): String? {
        val container = zip.getEntry("META-INF/container.xml") ?: return null
        return zip.getInputStream(container).use { stream ->
            val parser = newParser(namespaceAware = true)
            parser.setInput(stream, "UTF-8")
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name == "rootfile") {
                    return@use parser.getAttributeValue(null, "full-path")
                }
                parser.next()
            }
            null
        }
    }

    /** Manifest items by id, and the spine as the ordered list of item ids. */
    private fun readPackage(stream: InputStream): Pair<Map<String, OpfItem>, List<String>> {
        val parser = newParser(namespaceAware = true)
        parser.setInput(stream, "UTF-8")
        val items = LinkedHashMap<String, OpfItem>()
        val spine = ArrayList<String>()
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "item" -> {
                        val id = parser.getAttributeValue(null, "id").orEmpty()
                        if (id.isNotEmpty()) {
                            items[id] = OpfItem(
                                href = parser.getAttributeValue(null, "href").orEmpty(),
                                mediaType = parser.getAttributeValue(null, "media-type").orEmpty(),
                            )
                        }
                    }
                    "itemref" -> {
                        val ref = parser.getAttributeValue(null, "idref").orEmpty()
                        if (ref.isNotEmpty()) spine.add(ref)
                    }
                }
            }
            parser.next()
        }
        return items to spine
    }

    private fun chapterToText(stream: InputStream, maxChars: Int): String {
        return try {
            val reader = stream.bufferedReader(Charsets.UTF_8)
            // With a budget, only read a bounded prefix of the chapter; markup is stripped later,
            // so a little extra is read to leave room for tags.
            val raw = if (maxChars == Int.MAX_VALUE) {
                reader.readText()
            } else {
                val buffer = CharArray((maxChars.coerceAtLeast(0) + 4_096).coerceAtMost(256_000))
                val read = reader.read(buffer)
                if (read <= 0) "" else String(buffer, 0, read)
            }

            val parser = newParser(namespaceAware = false)
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
            parser.setInput(StringReader(escapeUnresolvableEntities(raw)))

            val limit = maxChars.coerceAtLeast(0)
            val out = StringBuilder()
            val openTags = ArrayDeque<String>()
            var inBody = false
            var orderedIndex = 0

            while (parser.eventType != XmlPullParser.END_DOCUMENT && out.length < limit) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name.lowercase()
                        openTags.addLast(tag)
                        when (tag) {
                            "body" -> inBody = true
                            "ol" -> orderedIndex = 0
                            "li" -> {
                                val parent = openTags.elementAtOrNull(openTags.size - 2)
                                if (parent == "ol") out.append("${++orderedIndex}. ") else out.append("- ")
                            }
                            "br" -> out.append("\n")
                            "img" -> if (inBody) {
                                val alt = parser.getAttributeValue(null, "alt")
                                if (!alt.isNullOrBlank()) out.append("[image: $alt]")
                            }
                            in HEADINGS -> if (inBody) out.append("#".repeat(tag[1].digitToInt()) + " ")
                            "strong", "b" -> if (inBody) out.append("**")
                            "em", "i" -> if (inBody) out.append("*")
                            "hr" -> if (inBody) out.append("\n---\n")
                            "blockquote" -> if (inBody) out.append("> ")
                        }
                    }

                    XmlPullParser.TEXT -> if (inBody) {
                        val text = parser.text
                            ?.replace('\n', ' ')
                            ?.replace('\r', ' ')
                            ?.replace(WHITESPACE_RUN, " ")
                        if (!text.isNullOrBlank()) out.appendClipped(text, limit)
                    }

                    XmlPullParser.END_TAG -> {
                        val tag = parser.name.lowercase()
                        if (openTags.isNotEmpty()) openTags.removeLast()
                        when (tag) {
                            "body" -> inBody = false
                            "p", "div" -> if (inBody) out.append("\n\n")
                            in HEADINGS -> if (inBody) out.append("\n\n")
                            "li", "ul", "ol" -> if (inBody) out.append("\n")
                            "strong", "b" -> if (inBody) out.append("**")
                            "em", "i" -> if (inBody) out.append("*")
                            "blockquote" -> if (inBody) out.append("\n")
                        }
                    }
                }
                // A malformed tail ends the chapter here; whatever was read so far is kept.
                try {
                    parser.next()
                } catch (_: Exception) {
                    break
                }
            }

            val text = out.toString().replace(BLANK_LINES, "\n\n")
            if (text.length > limit) text.substring(0, limit) else text.trim()
        } catch (_: Exception) {
            ""
        }
    }

    private fun newParser(namespaceAware: Boolean): XmlPullParser =
        XmlPullParserFactory.newInstance().apply { isNamespaceAware = namespaceAware }.newPullParser()
}

private fun StringBuilder.appendClipped(text: String, limit: Int) {
    val room = limit - length
    if (room <= 0) return
    append(text, 0, minOf(room, text.length))
}
