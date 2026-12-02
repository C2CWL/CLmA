package com.clma.app.ui.components.richtext

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import com.clma.app.data.ai.privacy.chatContactToken

internal val LocalChatContactAliases = compositionLocalOf<Map<String, String>> { emptyMap() }

internal fun String.restoreChatContacts(aliases: Map<String, String>): String =
    if (aliases.isEmpty()) this else chatContactToken.replace(this) { aliases[it.value] ?: it.value }

/** Restore only already-rendered text. In particular, never substitute into Markdown/HTML source,
 * a URL annotation, image source, citation ID, code block, or an action's message object. */
internal fun AnnotatedString.restoreChatContacts(aliases: Map<String, String>): AnnotatedString {
    if (aliases.isEmpty()) return this
    val replacements = chatContactToken.findAll(text).filter { it.value in aliases }.toList()
    if (replacements.isEmpty()) return this
    return buildAnnotatedString {
        var cursor = 0
        for (match in replacements) {
            val start = match.range.first
            append(this@restoreChatContacts, cursor, start)
            val replacementStart = length
            append(aliases.getValue(match.value))
            // Keep visual styling, but do not make the restored contact an interactive link.
            this@restoreChatContacts.spanStyles.forEach { range ->
                if (start in range.start until range.end) addStyle(range.item, replacementStart, length)
            }
            cursor = match.range.last + 1
        }
        append(this@restoreChatContacts, cursor, this@restoreChatContacts.length)
    }
}
