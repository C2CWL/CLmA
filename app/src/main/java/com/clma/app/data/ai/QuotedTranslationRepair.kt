package com.clma.app.data.ai

import java.util.Locale

private val quoteLine = Regex("""^( {0,3}>[ \t]?)(.*)$""")
private val fenceStart = Regex("""^[ \t]*(`{3,}|~{3,})(.*)$""")
private val latinWord = Regex("""\p{IsLatin}{2,}""")
private val latinLetter = Regex("""\p{IsLatin}""")
private val scriptsByLanguage = mapOf(
    "zh" to setOf(Character.UnicodeScript.HAN),
    "ja" to setOf(Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA),
    "ko" to setOf(Character.UnicodeScript.HANGUL),
    "ar" to setOf(Character.UnicodeScript.ARABIC),
    "fa" to setOf(Character.UnicodeScript.ARABIC),
    "ur" to setOf(Character.UnicodeScript.ARABIC),
)
private const val MAX_QUOTE_REPAIRS = 3
private const val MAX_QUOTE_LENGTH = 1_200

/**
 * A model can echo a Markdown quote in mixed-language output, even when it translated
 * the surrounding prose. Retry only plain Latin prose quoted verbatim from the source.
 * Keep Markdown syntax outside the retry payload; never rewrite code or link-bearing quotes.
 */
internal suspend fun repairUntranslatedQuotes(
    source: String,
    translation: String,
    target: Locale,
    translateQuote: suspend (String) -> String?,
): String {
    val scripts = scriptsByLanguage[target.language] ?: return translation
    if ('>' !in source || '>' !in translation) return translation
    val original = plainQuotedPassages(source).mapTo(mutableSetOf()) { it.body }
    if (original.isEmpty()) return translation

    val result = StringBuilder(translation)
    val replacements = mutableListOf<Pair<QuotedPassage, String>>()
    val repaired = mutableMapOf<String, String?>()
    for (passage in plainQuotedPassages(translation)) {
        if (passage.body !in original) continue
        if (passage.body !in repaired && repaired.size >= MAX_QUOTE_REPAIRS) continue
        val translated = if (passage.body in repaired) {
            repaired[passage.body]
        } else {
            translateQuote(passage.body)?.trim()?.takeIf { candidate ->
                candidate.isNotBlank() &&
                    candidate != passage.body &&
                    candidate.codePoints().anyMatch { Character.UnicodeScript.of(it) in scripts } &&
                    candidate.lineSequence().all { it.isBlank() || isPlainQuoteText(it) }
            }.also { repaired[passage.body] = it }
        } ?: continue
        replacements += passage to translated
    }
    for ((passage, translated) in replacements.asReversed()) {
        val newline = if (translation.substring(passage.start, passage.end).contains("\r\n")) "\r\n" else "\n"
        result.replace(
            passage.start,
            passage.end,
            translated.lineSequence().joinToString(newline) { line ->
                if (line.isBlank()) passage.prefix.trimEnd() else passage.prefix + line
            }
        )
    }
    return result.toString()
}

private data class QuotedPassage(val start: Int, val end: Int, val prefix: String, val body: String)
private data class Fence(val marker: Char, val length: Int, val quoted: Boolean)

private fun plainQuotedPassages(text: String): List<QuotedPassage> = buildList {
    var offset = 0
    var start = 0
    var end = 0
    var prefix = ""
    var fence: Fence? = null
    val body = StringBuilder()

    fun finish() {
        if (body.length <= MAX_QUOTE_LENGTH && latinWord.findAll(body).take(4).count() >= 4) {
            add(QuotedPassage(start, end, prefix, body.toString()))
        }
        body.clear()
    }

    for (rawLine in text.splitToSequence('\n')) {
        val line = rawLine.removeSuffix("\r")
        val begin = offset
        offset += rawLine.length + 1
        val quote = quoteLine.matchEntire(line)
        val content = quote?.groupValues?.get(2) ?: line
        val delimiter = fenceStart.matchEntire(content)
        val activeFence = fence
        if (activeFence != null) {
            finish()
            if (activeFence.quoted && quote == null) fence = null
            else if (delimiter != null && (quote != null) == activeFence.quoted) {
                val markers = delimiter.groupValues[1]
                if (markers.first() == activeFence.marker && markers.length >= activeFence.length &&
                    delimiter.groupValues[2].isBlank()
                ) fence = null
            }
            continue
        }
        if (delimiter != null) {
            finish()
            val markers = delimiter.groupValues[1]
            fence = Fence(markers.first(), markers.length, quote != null)
            continue
        }
        if (quote == null || content.isBlank() || !isPlainQuoteText(content) ||
            content.any { it.isLetter() && !latinLetter.matches(it.toString()) }
        ) {
            finish()
            continue
        }
        if (prefix != quote.groupValues[1]) finish()
        if (body.isEmpty()) {
            start = begin
            prefix = quote.groupValues[1]
        } else {
            body.append('\n')
        }
        body.append(content.trim())
        end = begin + line.length
    }
    finish()
}

private val protectedQuoteText = Regex("""[`<>\[\]\\*_]|(?:[a-z][a-z0-9+.-]*://|www\.)""", RegexOption.IGNORE_CASE)
private fun isPlainQuoteText(text: String): Boolean = !protectedQuoteText.containsMatchIn(text)
