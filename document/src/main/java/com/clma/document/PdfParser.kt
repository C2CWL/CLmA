package com.clma.document

import com.artifex.mupdf.fitz.PDFDocument
import java.io.File

// MuPDF allocates native objects for every page and text block that are otherwise only freed by
// finalize(), so each one is destroyed explicitly right after use. The page cap also protects
// against huge or hostile documents: text beyond a few hundred pages cannot fit a model context.
private const val PAGE_LIMIT = 300

/** Text extraction from PDF files through MuPDF. */
object PdfParser {
    fun parserPdf(file: File): String = parserPdf(file, Int.MAX_VALUE)

    fun pageCount(file: File): Int = openPdf(file) { it.countPages() }

    /** Text of the 1-based [pageNumber], starting at character [offset] and at most [maxChars] long. */
    fun readPage(file: File, pageNumber: Int, offset: Int, maxChars: Int): String = openPdf(file) { document ->
        require(pageNumber in 1..document.countPages()) { "Page is outside the PDF" }
        val page = document.loadPage(pageNumber - 1)
        try {
            val structured = page.toStructuredText()
            try {
                val content = structured.asText()
                val from = offset.coerceIn(0, content.length)
                content.substring(from, from + minOf(maxChars, content.length - from))
            } finally {
                structured.destroy()
            }
        } finally {
            page.destroy()
        }
    }

    private inline fun <T> openPdf(file: File, block: (PDFDocument) -> T): T {
        val document = PDFDocument.openDocument(file.absolutePath).asPDF()
        return try {
            block(document)
        } finally {
            document.destroy()
        }
    }

    /**
     * Extracts the text of all pages (up to [PAGE_LIMIT]), each introduced by a "---Page N:" line.
     * Stops once [maxChars] characters are collected; later pages are then not loaded and the
     * result is only a prefix. When the page cap cuts the document short, a truncation note is
     * appended.
     */
    fun parserPdf(file: File, maxChars: Int): String = openPdf(file) { document ->
        val total = document.countPages()
        val readable = minOf(total, PAGE_LIMIT)
        val limit = maxChars.coerceAtLeast(0)
        val out = StringBuilder()
        var stoppedAtLimit = false

        for (index in 0 until readable) {
            if (out.length >= limit) {
                stoppedAtLimit = true
                break
            }
            val page = document.loadPage(index)
            try {
                val structured = page.toStructuredText()
                try {
                    out.appendUpTo(limit, "---Page " + (index + 1) + ":\n")
                    out.appendUpTo(limit, structured.asText())
                    out.appendUpTo(limit, "\n")
                } finally {
                    structured.destroy()
                }
            } finally {
                page.destroy()
            }
        }

        if (!stoppedAtLimit && readable < total && out.length < limit) {
            out.appendUpTo(limit, "\n[Truncated: showing $readable of $total pages]")
        }
        out.toString()
    }
}

/** Appends as much of [text] as still fits before the builder reaches [limit] characters. */
private fun StringBuilder.appendUpTo(limit: Int, text: String) {
    val room = limit - length
    if (room <= 0 || text.isEmpty()) return
    append(text, 0, minOf(room, text.length))
}
