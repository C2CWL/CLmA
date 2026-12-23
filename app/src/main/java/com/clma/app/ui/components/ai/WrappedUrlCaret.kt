package com.clma.app.ui.components.ai

import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.insert
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.TextLayoutResult

/** Keep typing on the line the user sees when Android wraps a URL as a unit. */
internal class WrappedUrlCaret {
    var layout: () -> TextLayoutResult? = { null }
    private val pinned = mutableStateOf<WrappedUrlEdit?>(null)

    val input = InputTransformation {
        val offset = originalSelection.start
        val next = selection.start
        val previous = pinned.value
        pinned.value = when {
            !originalSelection.collapsed || !selection.collapsed || next == 0 ||
                !asCharSequence().hasUrlAt(next) -> null
            previous != null && previous.text.contentEquals(originalText) &&
                offset == previous.url && next > previous.start &&
                changes.changeCount == 1 && changes.getOriginalRange(0).min >= previous.start &&
                changes.getOriginalRange(0).max == offset ->
                wrappedUrlEdit(asCharSequence(), previous.start, next)
            offset > 0 && next > offset && originalText.hasUrlAt(offset) &&
                changes.changeCount == 1 && changes.getOriginalRange(0) == originalSelection &&
                layout()?.isSoftStart(originalText, offset) == true ->
                wrappedUrlEdit(asCharSequence(), offset, next)
            else -> null
        }
    }

    // Only transform the displayed buffer. Compose maps IME and selection offsets back to
    // the unmodified draft. Programmatic draft replacement bypasses InputTransformation.
    val output = OutputTransformation {
        val edit = pinned.value
        if (edit != null && edit.text.contentEquals(asCharSequence())) insert(edit.start, "\n")
    }
}

private fun TextLayoutResult.isSoftStart(text: CharSequence, offset: Int): Boolean =
    text[offset - 1] != '\n' && layoutInput.text.text.contentEquals(text) &&
        getLineStart(getLineForOffset(offset)) == offset

private fun CharSequence.hasUrlAt(index: Int) =
    startsWith("https://", index, ignoreCase = true) || startsWith("http://", index, ignoreCase = true)

private data class WrappedUrlEdit(val text: String, val start: Int, val url: Int)

private fun wrappedUrlEdit(text: CharSequence, start: Int, url: Int): WrappedUrlEdit? {
    if (start >= url) return null
    for (i in start until url) if (text[i] == '\n' || text[i] == '\r') return null
    return WrappedUrlEdit(text.toString(), start, url)
}
