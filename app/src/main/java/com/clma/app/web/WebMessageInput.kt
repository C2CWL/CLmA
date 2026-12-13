package com.clma.app.web

import com.clma.ai.ui.UIMessagePart
import com.clma.app.web.dto.WebInputPart

internal suspend fun resolveWebInputParts(
    input: List<WebInputPart>,
    resolveUpload: suspend (Long) -> UIMessagePart,
    originalParts: List<UIMessagePart> = emptyList(),
): List<UIMessagePart> {
    val parts = input.map { part ->
        when (part) {
            is WebInputPart.Text -> UIMessagePart.Text(part.text)
            is WebInputPart.Upload -> resolveUpload(part.fileId)
            is WebInputPart.RetainedAttachment -> when (val original = originalParts.getOrNull(part.index)) {
                is UIMessagePart.Document, is UIMessagePart.Image, is UIMessagePart.Audio, is UIMessagePart.Video -> original
                else -> throw BadRequestException("Invalid retained attachment")
            }
        }
    }
    if (parts.none { it !is UIMessagePart.Text || it.text.isNotBlank() }) {
        throw BadRequestException("Message must contain text or an attachment")
    }
    return parts
}
