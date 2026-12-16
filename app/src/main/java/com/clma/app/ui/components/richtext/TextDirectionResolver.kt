package com.clma.app.ui.components.richtext

import androidx.compose.ui.text.style.TextDirection

// These blocks take precedence even for punctuation and digits.
private val rtlBlocks = arrayOf(
    0x0590..0x05FF,
    0x0600..0x06FF,
    0x0700..0x074F,
    0x0750..0x077F,
    0x0780..0x07BF,
    0x08A0..0x08FF,
    0xFB50..0xFDFF,
    0xFE70..0xFEFF,
)

fun resolveTextDirection(text: String): TextDirection {
    var offset = 0
    while (offset < text.length) {
        val point = text.codePointAt(offset)
        offset += Character.charCount(point)
        if (rtlBlocks.any { point in it }) return TextDirection.Rtl
        when (Character.getDirectionality(point)) {
            Character.DIRECTIONALITY_LEFT_TO_RIGHT -> return TextDirection.Ltr
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT -> return TextDirection.Rtl
        }
    }
    return TextDirection.Content
}
