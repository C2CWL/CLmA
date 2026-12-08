package com.clma.app.data.ai.local

import java.util.Locale

private val lineSeparator = Regex("\\r\\n|\\n|\\r")
private val fence = Regex("""^\s*(?:>\s*)*([`~]{3,})(.*)$""")
private val markdownPrefix = Regex("""^(?:[ \t]*>[ \t]?)*[ \t]*(?:(?:#{1,6}|[-*+] |\d+[.)] )\s*)?""")
private val protectedInline = Regex("""(`+)[^`\r\n]*\1|!?\[[^\]\r\n]*]\([^\r\n)]*\)|<?https?://[^\s<>]+>?|\*{1,3}|_{1,3}|~{2}""")
private val latinWord = Regex("[A-Za-z]{2,}")

/**
 * Each visible line contributes only its foreign prose to the downloaded engine.
 * Preserve structural Markdown, hyperlinks, literal code and exact line endings.
 */
internal suspend fun translateOfflineMarkdown(
    markdown: String,
    sourceLanguageTag: String,
    targetLanguageTag: String,
    translate: suspend (String) -> String,
): String {
    val source = Locale.forLanguageTag(sourceLanguageTag).language
    val target = Locale.forLanguageTag(targetLanguageTag).language
    if (source == target) return markdown

    var openFence: String? = null
    suspend fun transform(line: String): String {
        val match = fence.find(line)
        val marker = match?.groupValues?.get(1)
        val currentFence = openFence
        if (currentFence != null) {
            if (marker != null && marker.first() == currentFence.first() &&
                marker.length >= currentFence.length && match?.groupValues?.get(2).orEmpty().isBlank()
            ) openFence = null
            return line
        }
        if (marker != null && marker.all { it == marker.first() }) {
            openFence = marker
            return line
        }
        val prefix = markdownPrefix.find(line)?.value.orEmpty()
        val body = line.substring(prefix.length)
        if (body.isBlank()) return line
        val out = StringBuilder(prefix)
        var offset = 0

        suspend fun appendProse(text: String) {
            val trimmed = text.trim()
            if (trimmed.isEmpty() || !looksLikeSource(trimmed, source, target)) {
                out.append(text)
                return
            }
            out.append(text.takeWhile { it.isWhitespace() })
            out.append(translate(trimmed).trim().ifEmpty { trimmed })
            out.append(text.takeLastWhile { it.isWhitespace() })
        }
        for (token in protectedInline.findAll(body)) {
            appendProse(body.substring(offset, token.range.first))
            val raw = token.value
            val linkTextEnd = raw.indexOf("](")
            if (raw.startsWith("[") && linkTextEnd > 0) {
                out.append("[")
                appendProse(raw.substring(1, linkTextEnd))
                out.append(raw.substring(linkTextEnd))
            } else {
                out.append(raw)
            }
            offset = token.range.last + 1
        }
        appendProse(body.substring(offset))
        return out.toString()
    }

    val out = StringBuilder(markdown.length)
    var offset = 0
    for (separator in lineSeparator.findAll(markdown)) {
        out.append(transform(markdown.substring(offset, separator.range.first)))
        out.append(separator.value)
        offset = separator.range.last + 1
    }
    out.append(transform(markdown.substring(offset)))
    return out.toString()
}

private fun looksLikeSource(text: String, source: String, target: String): Boolean {
    fun count(predicate: (Int) -> Boolean): Int {
        var hits = 0
        var i = 0
        while (i < text.length) {
            val ch = text.codePointAt(i)
            if (predicate(ch)) hits++
            i += Character.charCount(ch)
        }
        return hits
    }
    fun countScript(vararg script: Character.UnicodeScript) =
        count { Character.UnicodeScript.of(it) in script }

    val latin = countScript(Character.UnicodeScript.LATIN)
    val han = countScript(Character.UnicodeScript.HAN)
    val kana = countScript(Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA)
    val hangul = countScript(Character.UnicodeScript.HANGUL)
    return when (source) {
        "zh" -> han > 0 && kana == 0 && hangul == 0
        "ja" -> kana > 0 || (han > 0 && target != "zh")
        "ko" -> hangul > 0
        "en" -> latinWord.containsMatchIn(text) && (target != "zh" || latin > han)
        "ar", "fa", "ur" -> countScript(Character.UnicodeScript.ARABIC) > 0
        else -> count(Character::isLetter) > 0 &&
            (target !in setOf("zh", "ja", "ko") || latin > han + kana + hangul)
    }
}
