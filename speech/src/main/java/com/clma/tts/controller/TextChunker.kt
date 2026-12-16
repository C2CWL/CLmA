package com.clma.tts.controller

import java.util.UUID

/**
 * Cuts text into pieces short enough to synthesize one at a time.
 *
 * Paragraphs (separated by a blank line) never share a piece. Inside a paragraph the text is cut
 * right after Chinese or Western clause punctuation or a line break; the trimmed, non-empty
 * clauses are then packed greedily, appending to the current piece while the result stays within
 * [maxChunkLength]. A single clause longer than the limit becomes a piece on its own.
 */
class TextChunker(private val maxChunkLength: Int = 150) {
    fun split(text: String): List<TtsChunk> {
        if (text.isBlank()) return emptyList()
        val pieces = mutableListOf<String>()
        for (paragraph in text.split("\n\n")) {
            var current: StringBuilder? = null
            for (clause in clauses(paragraph)) {
                val open = current
                if (open != null && open.length + clause.length <= maxChunkLength) {
                    open.append(clause)
                } else {
                    open?.let { pieces += it.toString() }
                    current = StringBuilder(clause)
                }
            }
            current?.let { pieces += it.toString() }
        }
        return pieces.mapIndexed { position, piece -> TtsChunk(index = position, text = piece) }
    }

    private fun clauses(paragraph: String): List<String> =
        paragraph.split(clauseEnd).map(String::trim).filter(String::isNotEmpty)

    private companion object {
        val clauseEnd = Regex("(?<=[。！？，、：;.!?:,\n])")
    }
}

/** One piece of text to speak; [id] stays stable while it is queued, [index] is its order. */
data class TtsChunk(
    val id: UUID = UUID.randomUUID(),
    val index: Int,
    val text: String,
)
