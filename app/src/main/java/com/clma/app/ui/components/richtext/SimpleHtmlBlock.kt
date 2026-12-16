package com.clma.app.ui.components.richtext

import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.clma.app.ui.components.table.DataTable
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

private const val TAG = "SimpleHtmlBlock"

@Composable
fun SimpleHtmlBlock(
    html: String,
    modifier: Modifier = Modifier
) {
    val document = remember(html) {
        runCatching { Jsoup.parse(html) }.getOrElse {
            Jsoup.parse("<p>Error parsing HTML: ${it.message}</p>")
        }
    }

    val uriHandler = LocalUriHandler.current

    val renderer = HtmlRenderer { url ->
        try {
            uriHandler.openUri(url)
        } catch (e: Exception) {
            Log.e(TAG, "SimpleHtmlBlock: failed to open link: $url", e)
        }
    }
    Column(modifier) { renderer.Children(document.body()) }
}

private val Element.tagKey get() = tagName().lowercase()

// Links are stored as string annotations. Plain Text does not dispatch taps.
private class HtmlRenderer(private val onLinkClick: (String) -> Unit) {
    @Composable
    fun Children(parent: Element) {
        for (node in parent.childNodes()) {
            when (node) {
                is Element -> Block(node)
                is TextNode -> if (node.text().isNotBlank()) Text(node.text(), style = bodyStyle())
            }
        }
    }

    @Composable
    private fun Block(element: Element) {
        when (element.tagKey) {
            "div" -> Column(Modifier.fillMaxWidth()) { Children(element) }
            "br" -> Spacer(Modifier.height(8.dp))
            "ul", "ol" -> Items(element)
            "details" -> Disclosure(element)
            "img" -> HtmlImage(element)
            "progress" -> HtmlProgressBar(element)
            "table" -> HtmlTable(element)
            else -> Paragraph(element)
        }
    }

    @Composable
    private fun Items(list: Element) {
        val numbered = list.tagName() == "ol"
        Column(Modifier.padding(start = 16.dp, bottom = 8.dp)) {
            list.children().forEachIndexed { index, item ->
                if (item.tagKey != "li") return@forEachIndexed
                Row(Modifier.padding(vertical = 2.dp)) {
                    Text(if (numbered) "${index + 1}. " else "• ", style = bodyStyle())
                    Spacer(Modifier.width(4.dp))
                    CellText(item, Modifier.weight(1f))
                }
            }
        }
    }

    @Composable
    private fun Disclosure(element: Element) {
        var open by remember { mutableStateOf(element.hasAttr("open")) }
        val summary = element.children().firstOrNull { it.tagKey == "summary" }
        Column(Modifier.padding(vertical = 4.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (open) "▼ " else "▶ ", style = bodyStyle())
                Text(
                    summary?.inlineText() ?: AnnotatedString("Details"),
                    style = bodyStyle().copy(fontWeight = FontWeight.Medium),
                )
            }
            AnimatedVisibility(visible = open) {
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, top = 4.dp)) {
                    for (child in element.children()) {
                        if (child.tagKey != "summary") Block(child)
                    }
                }
            }
        }
    }
}

@Composable
private fun bodyStyle() = MaterialTheme.typography.bodyMedium.copy(color = LocalContentColor.current)

@Composable
private fun CellText(element: Element, modifier: Modifier = Modifier) {
    val value = element.inlineText()
    if (value.text.isNotBlank()) Text(value, modifier, style = bodyStyle())
}

@Composable
private fun Paragraph(element: Element) {
    val value = element.inlineText()
    if (value.text.isBlank()) return
    val type = MaterialTheme.typography
    val heading = when (element.tagKey) {
        "h1" -> type.headlineLarge
        "h2" -> type.headlineMedium
        "h3" -> type.headlineSmall
        "h4" -> type.titleLarge
        "h5" -> type.titleMedium
        "h6" -> type.titleSmall
        else -> null
    }
    val spacing = when {
        heading != null -> Modifier.padding(vertical = 8.dp)
        element.tagKey == "p" -> Modifier.padding(bottom = 8.dp)
        else -> Modifier
    }
    val css = element.inlineCss()
    val weight = if (heading == null) FontWeight.Normal else heading.fontWeight
    Text(
        value, spacing,
        style = (heading ?: type.bodyMedium).copy(
            color = css?.color ?: LocalContentColor.current,
            fontWeight = css?.fontWeight ?: weight,
        ),
    )
}

@Composable
private fun HtmlImage(element: Element) {
    val source = element.attr("src")
    if (source.isEmpty()) return
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        ZoomableAsyncImage(
            model = source, contentDescription = element.attr("alt").ifEmpty { null },
            modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp).clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Fit,
        )
    }
}

private fun Element.inlineText() = buildAnnotatedString { appendChildren(this@inlineText) }

private fun AnnotatedString.Builder.appendChildren(parent: Element) {
    for (child in parent.childNodes()) {
        when (child) {
            is TextNode -> append(child.text())
            is Element -> appendInline(child)
        }
    }
}

private fun AnnotatedString.Builder.appendInline(element: Element) {
    val tag = element.tagKey
    if (tag == "br") {
        append("\n")
        return
    }
    val url = if (tag == "a") element.attr("href") else ""
    val start = length
    appendChildren(element)
    val span = when (tag) {
        "b", "strong" -> SpanStyle(fontWeight = FontWeight.Bold)
        "em", "i" -> SpanStyle(fontStyle = FontStyle.Italic)
        "u" -> SpanStyle(textDecoration = TextDecoration.Underline)
        "a" -> if (url.isEmpty()) null else SpanStyle(color = Color.Blue, textDecoration = TextDecoration.Underline)
        "code" -> SpanStyle(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            background = Color.Gray.copy(alpha = 0.2f),
        )
        "font" -> element.attr("color").takeIf { it.isNotEmpty() }?.let(::cssColor)?.let { SpanStyle(color = it) }
        "span" -> element.inlineCss()
        else -> null
    }
    if (span != null) addStyle(span, start, length)
    if (url.isNotEmpty()) addStringAnnotation("URL", url, start, length)
}

internal fun htmlProperties(style: String): Map<String, String> = buildMap {
    for (entry in style.split(';')) {
        val separator = entry.indexOf(':')
        if (separator < 0 || separator != entry.lastIndexOf(':')) continue
        put(entry.substring(0, separator).trim(), entry.substring(separator + 1).trim())
    }
}

private fun Element.inlineCss(): SpanStyle? {
    val raw = attr("style")
    if (raw.isEmpty()) return null
    val fields = htmlProperties(raw)
    val ink = fields["color"]?.let(::cssColor)
    val weight = fields["font-weight"]?.let(::cssWeight)
    if (ink == null && weight == null) return null
    return SpanStyle(color = ink ?: Color.Unspecified, fontWeight = weight)
}

private fun functionalColor(raw: String, alpha: Boolean): Color? {
    val parts = raw.substringAfter('(').removeSuffix(")").split(',').map { it.trim() }
    if (parts.size != (if (alpha) 4 else 3)) return null
    val rgb = parts.take(3).map { it.toIntOrNull()?.takeIf { n -> n in 0..255 } ?: return null }
    if (!alpha) return Color(rgb[0], rgb[1], rgb[2])
    val opacity = parts.last().toFloatOrNull()?.takeIf { it in 0f..1f } ?: return null
    return Color(rgb[0], rgb[1], rgb[2], (opacity * 255).toInt())
}

private fun cssColor(raw: String): Color? = try {
    when {
        raw.startsWith("#") -> when (raw.length - 1) {
            3 -> Color(("#" + raw.drop(1).map { it.toString().repeat(2) }.joinToString("")).toColorInt())
            6 -> Color(raw.toColorInt())
            else -> null
        }
        raw.startsWith("rgb(") -> functionalColor(raw, false)
        raw.startsWith("rgba(") -> functionalColor(raw, true)
        else -> when (raw.lowercase()) {
            "red" -> Color.Red
            "green" -> Color.Green
            "blue" -> Color.Blue
            "black" -> Color.Black
            "white" -> Color.White
            "gray", "grey" -> Color.Gray
            "yellow" -> Color.Yellow
            "cyan" -> Color.Cyan
            "magenta" -> Color.Magenta
            "orange" -> Color(0xFFFFA500)
            "purple" -> Color(0xFF800080)
            "brown" -> Color(0xFFA52A2A)
            "pink" -> Color(0xFFFFC0CB)
            else -> null
        }
    }
} catch (e: Exception) {
    null
}

private fun cssWeight(weightString: String): FontWeight? {
    return when (weightString.lowercase()) {
        "normal" -> FontWeight.Normal
        "bold" -> FontWeight.SemiBold
        "bolder" -> FontWeight.ExtraBold
        "lighter" -> FontWeight.Light
        "100" -> FontWeight.W100
        "200" -> FontWeight.W200
        "300" -> FontWeight.W300
        "400" -> FontWeight.W400
        "500" -> FontWeight.W500
        "600" -> FontWeight.W600
        "700" -> FontWeight.W700
        "800" -> FontWeight.W800
        "900" -> FontWeight.W900
        else -> null
    }
}

internal fun htmlProgress(value: String, maximum: String): Float {
    val amount = value.toFloatOrNull() ?: 0f
    val limit = maximum.toFloatOrNull() ?: 100f
    return if (limit > 0) (amount / limit).coerceIn(0f, 1f) else 0f
}

private fun progressWidth(raw: String): Modifier {
    if (raw.endsWith("%")) {
        val percent = raw.dropLast(1).toFloatOrNull()
        if (percent != null && percent > 0) return Modifier.fillMaxWidth(percent / 100f)
    } else {
        val pixels = raw.removeSuffix("px").toIntOrNull()
        if (pixels != null && pixels > 0) return Modifier.width(pixels.dp)
    }
    return Modifier.fillMaxWidth()
}

@Composable
private fun HtmlProgressBar(element: Element) {
    val fraction = htmlProgress(element.attr("value"), element.attr("max"))
    val width = htmlProperties(element.attr("style"))["width"].orEmpty().ifEmpty { element.attr("width") }
    LinearProgressIndicator(progress = { fraction }, modifier = progressWidth(width))
}

private typealias HtmlCell = @Composable () -> Unit

@Composable
private fun HtmlTable(element: Element) {
    val rows = mutableListOf<List<HtmlCell>>()
    var header = emptyList<HtmlCell>()
    for (row in element.select("tr")) {
        val cells = row.select("th, td").map { cell -> @Composable { CellText(cell) } }
        if (cells.isEmpty()) continue
        if (header.isEmpty() && row.select("th").isNotEmpty()) header = cells else rows.add(cells)
    }
    if (header.isEmpty()) {
        val first = rows.firstOrNull() ?: return
        header = first.map { @Composable { Text("") } }
    }
    Box(Modifier.padding(vertical = 8.dp)) {
        DataTable(
            headers = header, rows = rows, cellBorder = null,
            headerBackground = Color.Transparent, zebraStriping = false,
        )
    }
}
