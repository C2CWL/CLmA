package com.clma.app.ui.components.richtext

import android.content.Context
import androidx.compose.material3.ColorScheme
import com.clma.app.utils.base64Encode
import com.clma.app.utils.toCssHex

private const val TEMPLATE_ASSET = "html/mark.html"

/**
 * Builds the HTML page that previews [markdown] (marked.js, KaTeX, mermaid, highlight.js)
 * from the bundled template, inserting the base64 markdown and the theme colors.
 */
fun buildMarkdownPreviewHtml(context: Context, markdown: String, colorScheme: ColorScheme): String {
    val template = context.assets.open(TEMPLATE_ASSET).bufferedReader().use { reader -> reader.readText() }
    val values = linkedMapOf(
        "{{MARKDOWN_BASE64}}" to markdown.base64Encode(),
        "{{BACKGROUND_COLOR}}" to colorScheme.background.toCssHex(),
        "{{ON_BACKGROUND_COLOR}}" to colorScheme.onBackground.toCssHex(),
        "{{SURFACE_COLOR}}" to colorScheme.surface.toCssHex(),
        "{{ON_SURFACE_COLOR}}" to colorScheme.onSurface.toCssHex(),
        "{{SURFACE_VARIANT_COLOR}}" to colorScheme.surfaceVariant.toCssHex(),
        "{{ON_SURFACE_VARIANT_COLOR}}" to colorScheme.onSurfaceVariant.toCssHex(),
        "{{PRIMARY_COLOR}}" to colorScheme.primary.toCssHex(),
        "{{OUTLINE_COLOR}}" to colorScheme.outline.toCssHex(),
        "{{OUTLINE_VARIANT_COLOR}}" to colorScheme.outlineVariant.toCssHex(),
    )
    var html = template
    for ((placeholder, value) in values) {
        html = html.replace(placeholder, value)
    }
    return html
}
