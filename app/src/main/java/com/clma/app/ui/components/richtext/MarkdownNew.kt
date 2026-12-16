package com.clma.app.ui.components.richtext

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import androidx.core.graphics.toColorInt
import com.clma.app.ui.components.table.DataTable
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.theme.JetbrainsMono
import com.clma.app.utils.toDp
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.html.HtmlGenerator
import org.intellij.markdown.parser.MarkdownParser
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

private const val TAG = "MarkdownNew"
private val htmlDialect by lazy { GFMFlavourDescriptor(makeHttpsAutoLinks = true, useSafeLinks = true) }
private val htmlParser by lazy { MarkdownParser(htmlDialect) }

private fun toHtml(input: String): String {
    val source = markdownSource(input, html = true)
    val tree = htmlParser.buildMarkdownTreeFromString(source)
    return HtmlGenerator(source, tree, htmlDialect).generateHtml()
}

@Composable
fun MarkdownNew(
    content: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    onClickCitation: (String) -> Unit = {},
) {
    val handler = rememberMarkdownLinkClickHandler()
    CompositionLocalProvider(LocalMarkdownLinkClick provides handler) {
        val html = rememberMarkdownResult(content, TAG, "MarkdownNew: failed to generate markdown HTML", ::toHtml)
        val document = remember(html) { runCatching { Jsoup.parse(html) }.getOrElse { Jsoup.parse("") } }
        ProvideTextStyle(style) {
            Column(modifier.padding(start = 4.dp)) { document.body().Blocks(onClickCitation) }
        }
    }
}

private val Element.tagKey get() = tagName().lowercase()
private val Element.displayMath get() = hasClass("math") && attr("inline") != "true"

@Composable
private fun Element.Styled(body: @Composable () -> Unit) {
    val base = LocalTextStyle.current
    val density = LocalDensity.current
    val css = attr("style")
    val extra = remember(css, density, base) {
        if (css.isBlank()) null else CssText(density, base.fontSize).block(css)
    }
    if (extra == null) body() else ProvideTextStyle(base.merge(extra), body)
}

@Composable
private fun Element.Blocks(cite: (String) -> Unit) {
    childNodes().fastForEach { it.Body(cite) }
}

@Composable
private fun Node.Body(cite: (String) -> Unit) {
    when (this) {
        is Element -> BlockView(cite)
        is TextNode -> PlainText(text().trim())
    }
}

@Composable
private fun PlainText(value: String) {
    if (value.isNotEmpty()) Text(value.restoreChatContacts(LocalChatContactAliases.current))
}

@Composable
private fun Element.BlockView(cite: (String) -> Unit) {
    when (tagKey) {
        "p" -> {
            val spacing = if (nextElementSibling() == null) Modifier
                else Modifier.padding(bottom = LocalTextStyle.current.fontSize.toDp())
            ParagraphView(cite, spacing)
        }
        "h1", "h2", "h3", "h4", "h5", "h6" -> HeadingView(cite)
        "ul" -> ListView(false, 0, cite)
        "ol" -> ListView(true, 0, cite)
        "pre" -> CodeView()
        "blockquote" -> Styled { MarkdownQuote { Blocks(cite) } }
        "table" -> Styled { TableView(cite) }
        "hr" -> MarkdownRule()
        "img" -> ImageView(center = true)
        "span" -> if (displayMath) DisplayFormula(text()) else InlineGroup(listOf(this), cite)
        "details" -> Styled { Disclosure(cite) }
        "progress" -> ProgressView()
        "div" -> Styled { Column(Modifier.fillMaxWidth()) { Blocks(cite) } }
        else -> Styled { Blocks(cite) }
    }
}

@Composable
private fun Element.ImageView(center: Boolean) {
    val url = attr("src")
    val description = attr("alt").takeIf { it.isNotEmpty() }
    if (url.isEmpty()) return
    if (center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { MarkdownImage(url, description) }
    } else MarkdownImage(url, description)
}

@Composable
private fun DisplayFormula(value: String) {
    val bounds = Modifier.fillMaxWidth().padding(vertical = 8.dp)
    if (LocalSettings.current.displaySetting.enableLatexRendering) MathBlock(value, bounds)
    else Text(value, bounds, fontFamily = FontFamily.Monospace)
}

@Composable
private fun Element.CodeView() {
    val code = selectFirst("code")
    val language = code?.classNames()?.firstOrNull { it.startsWith("language-") }?.removePrefix("language-")
    HighlightCodeBlock(
        (code ?: this).wholeText().trimEnd('\n'),
        language ?: "plaintext",
        Modifier.fillMaxWidth().padding(bottom = 4.dp),
        completeCodeBlock = true,
    )
}

@Composable
private fun Element.HeadingView(cite: (String) -> Unit) {
    val level = tagName().removePrefix("h").toIntOrNull() ?: 1
    val style = HeaderStyle.fromLevel(level, LocalSettings.current.displaySetting.fontSizeRatio)
    val inset = HeaderStyle.verticalPadding(level)
    ProvideTextStyle(LocalTextStyle.current.merge(style)) {
        Box(Modifier.padding(vertical = inset)) { ParagraphView(cite) }
    }
}

@Composable
private fun Element.ListView(ordered: Boolean, depth: Int, cite: (String) -> Unit) {
    Styled {
        Column(Modifier.padding(start = (depth * 8).dp, top = 4.dp, bottom = 4.dp)) {
            var number = 1
            children().fastForEach { item ->
                if (item.tagKey == "li") {
                    val marker = if (ordered) "${number++}. " else markdownBullet(depth)
                    item.Entry(marker, depth, cite)
                }
            }
        }
    }
}

private fun Element.inlineRuns(): List<List<Node>> = buildList {
    var pending = mutableListOf<Node>()
    for (child in childNodes()) {
        if (child is Element) {
            when (child.tagKey) {
                "ul", "ol" -> continue
                "input" -> if (child.attr("type") == "checkbox") continue
                "p" -> {
                    if (pending.isNotEmpty()) add(pending)
                    pending = mutableListOf()
                    add(listOf(child))
                    continue
                }
            }
        }
        pending.add(child)
    }
    if (pending.isNotEmpty()) add(pending)
}

@Composable
private fun Element.Entry(marker: String, depth: Int, cite: (String) -> Unit) {
    val task = hasClass("task-list-item")
    val input = selectFirst("input[type=checkbox]")
    val checked = input?.hasAttr("checked") == true
    Styled {
        Column {
            Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
                if (task && input != null) {
                    MarkdownCheck(checked, Modifier.padding(end = 4.dp, top = 2.dp))
                } else Text(marker, Modifier.alignByBaseline(), color = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f)) {
                    inlineRuns().fastForEach { run ->
                        val first = run.first()
                        if (first is Element && first.tagKey == "p") first.ParagraphView(cite)
                        else InlineGroup(run, cite)
                    }
                }
            }
            children().fastForEach { child ->
                val tag = child.tagKey
                if (tag == "ol" || tag == "ul") child.ListView(tag == "ol", depth + 1, cite)
            }
        }
    }
}

@Composable
private fun Element.TableView(cite: (String) -> Unit) {
    val titles = select("thead tr th")
    val count = if (titles.isEmpty()) select("tbody tr:first-child td").size else titles.size
    if (count == 0) return
    fun row(cells: List<Element>): List<@Composable () -> Unit> = List(count) { index ->
        @Composable {
            val cell = cells.getOrNull(index)
            if (cell != null) cell.Styled { InlineGroup(cell.childNodes(), cite) }
        }
    }
    DataTable(
        row(titles), select("tbody tr").map { row(it.select("td")) },
        modifier = Modifier.padding(vertical = 8.dp),
        columnMinWidths = List(count) { 80.dp },
        columnMaxWidths = List(count) { 200.dp },
    )
}

@Composable
private fun Element.Disclosure(cite: (String) -> Unit) {
    val label = children().firstOrNull { it.tagKey == "summary" }?.text() ?: "Details"
    var open by remember { mutableStateOf(hasAttr("open")) }
    Column(Modifier.padding(vertical = 4.dp)) {
        val toggle = Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 8.dp)
        Row(toggle, verticalAlignment = Alignment.CenterVertically) {
            Text(if (open) "▼ " else "▶ ")
            Text(label.restoreChatContacts(LocalChatContactAliases.current), fontWeight = FontWeight.Medium)
        }
        if (open) Column(Modifier.padding(start = 16.dp)) {
            childNodes().fastForEach {
                if (it !is Element || it.tagKey != "summary") it.Body(cite)
            }
        }
    }
}

internal fun htmlProgressFraction(value: String, maximum: String): Float {
    val current = value.toFloatOrNull() ?: 0f
    val limit = maximum.toFloatOrNull()?.takeIf { it > 0 } ?: 100f
    return (current / limit).coerceIn(0f, 1f)
}

@Composable
private fun Element.ProgressView() {
    val fraction = htmlProgressFraction(attr("value"), attr("max"))
    val width = markdownCss(attr("style"))["width"] ?: attr("width")
    val bounds = if (width.endsWith("%")) {
        width.dropLast(1).toFloatOrNull()?.let { Modifier.fillMaxWidth(it / 100f) }
    } else width.removeSuffix("px").toIntOrNull()?.let { Modifier.width(it.dp) }
    androidx.compose.material3.LinearProgressIndicator(
        progress = { fraction },
        modifier = (bounds ?: Modifier.fillMaxWidth()).padding(vertical = 4.dp),
    )
}

@Composable
private fun Element.ParagraphView(cite: (String) -> Unit, modifier: Modifier = Modifier) {
    Styled {
        val images = select("img").isNotEmpty()
        val blocks = select("span.math").any { it.attr("inline") != "true" }
        if (images || blocks) {
            FlowRow(modifier.fillMaxWidth(), itemVerticalAlignment = Alignment.CenterVertically) {
                childNodes().fastForEach { it.Fragment(cite) }
            }
        } else {
            val math = select("span.math").any { it.attr("inline") == "true" }
            val key = outerHtml()
            val direction = remember(key) { resolveTextDirection(text()) }
            InlineText(key, cite, direction, modifier.fillMaxWidth(), math) { childNodes() }
        }
    }
}

@Composable
private fun Node.Fragment(cite: (String) -> Unit) {
    when (this) {
        is TextNode -> PlainText(text())
        is Element -> when (val tag = tagKey) {
            "img" -> ImageView(center = false)
            "br" -> Unit
            else -> if (tag == "span" && displayMath) DisplayFormula(text())
                else InlineText(outerHtml(), cite) { listOf(this) }
        }
    }
}

@Composable
private fun InlineGroup(nodes: List<Node>, cite: (String) -> Unit) {
    val key = remember(nodes) { nodes.joinToString("") { if (it is Element) it.outerHtml() else it.toString() } }
    val direction = remember(key) {
        resolveTextDirection(nodes.joinToString("") { if (it is Element) it.text() else it.toString() })
    }
    InlineText(key, cite, direction) { nodes }
}

@Composable
private fun InlineText(
    key: String,
    cite: (String) -> Unit,
    direction: TextDirection? = null,
    paragraph: Modifier? = null,
    math: Boolean = false,
    nodes: () -> List<Node>,
) {
    val enabled = LocalSettings.current.displaySetting.enableLatexRendering
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val base = LocalTextStyle.current
    val (annotation, slots) = remember(key, enabled, colors, density, base, cite) {
        val writer = HtmlWriter(colors, density, enabled, cite)
        val text = buildAnnotatedString { writer.write(this, nodes(), base) }
        text to writer.slots
    }
    when {
        paragraph != null -> LinkedMarkdownText(
            annotation, paragraph, slots,
            base.copy(
                textDirection = direction ?: base.textDirection,
                lineHeight = if (enabled && math) TextUnit.Unspecified else base.lineHeight,
            ),
            TextOverflow.Visible,
        )
        direction == null -> LinkedMarkdownText(annotation, Modifier, slots)
        annotation.isNotEmpty() -> LinkedMarkdownText(annotation, Modifier, slots, base.copy(textDirection = direction))
    }
}

private class HtmlWriter(
    val colors: ColorScheme,
    val density: Density,
    val enabled: Boolean,
    val cite: (String) -> Unit,
) {
    val slots = mutableMapOf<String, InlineTextContent>()

    fun write(out: AnnotatedString.Builder, nodes: List<Node>, base: TextStyle) {
        nodes.fastForEach { node ->
            when (node) {
                is TextNode -> out.append(node.text())
                is Element -> out.element(node, base)
            }
        }
    }

    private fun AnnotatedString.Builder.element(node: Element, base: TextStyle) {
        val parser = CssText(density, base.fontSize)
        val css = node.attr("style").takeIf { it.isNotBlank() }?.let(parser::span)
        fun children(span: SpanStyle, force: Boolean = false) {
            if (!force && span == SpanStyle()) write(this, node.childNodes(), base)
            else withStyle(span) { write(this, node.childNodes(), base.merge(span.toBlockStyle())) }
        }
        fun styled(defaults: SpanStyle = SpanStyle()) = children(defaults.merge(css ?: SpanStyle()))

        when (node.tagKey) {
            "br" -> append("\n")
            "b", "strong" -> styled(SpanStyle(fontWeight = FontWeight.Bold))
            "i", "em" -> styled(SpanStyle(fontStyle = FontStyle.Italic))
            "del", "s", "strike" -> styled(SpanStyle(textDecoration = TextDecoration.LineThrough))
            "u" -> styled(SpanStyle(textDecoration = TextDecoration.Underline))
            "code" -> {
                val code = SpanStyle(fontFamily = JetbrainsMono, fontSize = 0.9.em, color = colors.primary)
                withStyle(code.merge(css ?: SpanStyle())) {
                    append(' ')
                    append(node.text())
                    append(' ')
                }
            }
            "a" -> {
                val href = node.attr("href")
                val label = node.text()
                when {
                    label.startsWith("citation,") ->
                        markdownCitation(href, label.substringAfter("citation,"), colors, slots, cite)
                    href.isEmpty() -> styled()
                    else -> {
                        val link = SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline)
                        withSelectableLink(href) { children(link.merge(css ?: SpanStyle()), force = true) }
                    }
                }
            }
            "font" -> {
                val font = parser.font(node)
                if (font == null) styled() else children(font, force = true)
            }
            "span" -> if (node.hasClass("math") && node.attr("inline") == "true") {
                formula(node.text(), base.fontSize)
            } else styled()
            else -> styled()
        }
    }

    private fun AnnotatedString.Builder.formula(value: String, size: TextUnit) {
        if (!enabled) return literalFormula(value)
        appendInlineContent(value, "[Latex]")
        val bounds = assumeLatexSize(value, with(density) { size.toPx() })
        slots.mathSlot(value, density, bounds) { MathInline(value, Modifier, size) }
    }
}

internal fun markdownCss(source: String): Map<String, String> = buildMap {
    for (entry in source.split(';')) {
        val separator = entry.indexOf(':')
        if (separator < 0) continue
        val key = entry.substring(0, separator).trim().lowercase()
        put(key, entry.substring(separator + 1).trim())
    }
}

private fun SpanStyle.toBlockStyle() = TextStyle(
    color = color,
    background = background,
    fontSize = fontSize,
    fontWeight = fontWeight,
    fontStyle = fontStyle,
    fontFamily = fontFamily,
    textDecoration = textDecoration,
    letterSpacing = letterSpacing,
)

private class CssText(val density: Density, val base: TextUnit) {
    fun block(source: String): TextStyle? {
        val declarations = markdownCss(source)
        var result = inlineStyle(declarations)?.toBlockStyle()
        declarations["line-height"]?.let { lineHeight(it) }?.let {
            result = (result ?: TextStyle()).merge(TextStyle(lineHeight = it))
        }
        declarations["text-align"]?.let(::alignment)?.let {
            result = (result ?: TextStyle()).merge(TextStyle(textAlign = it))
        }
        return result
    }

    fun font(node: Element): SpanStyle? {
        val color = node.attr("color").takeUnless { it.isBlank() }?.let(::cssColor)
        var result = node.attr("style").takeUnless { it.isBlank() }?.let(::span)
        val size = node.attr("size").takeUnless { it.isBlank() }?.let { legacy(it.trim()) }
        if (color != null) result = (result ?: SpanStyle()).merge(SpanStyle(color = color))
        if (size != null) result = (result ?: SpanStyle()).merge(SpanStyle(fontSize = size))
        return result
    }

    fun span(source: String) = inlineStyle(markdownCss(source))

    private fun inlineStyle(values: Map<String, String>): SpanStyle? {
        var result: SpanStyle? = null
        fun applyStyle(delta: SpanStyle) {
            result = (result ?: SpanStyle()).merge(delta)
        }
        values["color"]?.let(::cssColor)?.let { applyStyle(SpanStyle(color = it)) }
        values["background-color"]?.let(::cssColor)?.let { applyStyle(SpanStyle(background = it)) }
        values["font-weight"]?.let(::weight)?.let { applyStyle(SpanStyle(fontWeight = it)) }
        val slant = when (values["font-style"]?.lowercase()) {
            "normal" -> FontStyle.Normal
            "italic", "oblique" -> FontStyle.Italic
            else -> null
        }
        if (slant != null) applyStyle(SpanStyle(fontStyle = slant))
        values["font-family"]?.let(::family)?.let { applyStyle(SpanStyle(fontFamily = it)) }
        values["font-size"]?.let { length(it) }?.let { applyStyle(SpanStyle(fontSize = it)) }
        values["letter-spacing"]?.let { length(it, spacing = true) }?.let { applyStyle(SpanStyle(letterSpacing = it)) }
        values["text-decoration"]?.let(::decoration)?.let { applyStyle(SpanStyle(textDecoration = it)) }
        val background = values["background-color"] ?: values["background"]
        background?.let(::cssColor)?.let { applyStyle(SpanStyle(background = it)) }
        return result
    }

    private fun scaled(multiplier: Float, divisor: Float = 1f): TextUnit? = when (base.type) {
        TextUnitType.Sp -> (base.value * multiplier / divisor).sp
        TextUnitType.Em -> (base.value * multiplier / divisor).em
        else -> null
    }

    private fun lineHeight(input: String): TextUnit? {
        val value = input.trim().lowercase()
        return if (value.matches(Regex("[0-9]*\\.?[0-9]+"))) {
            if (base.isSpecified) scaled(value.toFloat()) else null
        } else length(value)
    }

    private fun length(input: String, spacing: Boolean = false): TextUnit? {
        val value = input.trim().lowercase()
        if (value.isEmpty()) return null
        if (!spacing) sizeScales[value]?.let { return scaled(it) }
        fun number(suffix: String) = value.removeSuffix(suffix).trim().toFloatOrNull()
        // The original em suffix also consumes rem, which fails numeric parsing.
        return when {
            value.endsWith("sp") -> number("sp")?.sp
            value.endsWith("px") -> number("px")?.let { with(density) { it.toSp() } }
            value.endsWith("em") -> number("em")?.em
            value.endsWith("%") -> number("%")?.let {
                if (spacing) scaled(it, 100f) else scaled(it / 100f)
            }
            else -> value.toFloatOrNull()?.let { with(density) { it.toSp() } }
        }
    }

    private fun legacy(value: String): TextUnit? {
        val level = when {
            value.length == 1 && value[0] in '1'..'7' -> value.toInt()
            base.isSpecified && (value.startsWith('+') || value.startsWith('-')) ->
                (3 + (value.toIntOrNull() ?: return null)).coerceIn(1, 7)
            else -> return length(value)
        }
        val percent = legacyScales[level - 1] * 100
        val context = if (base.isSpecified) this else CssText(density, 16.sp)
        return context.length("$percent%")
    }
}

private val legacyScales = floatArrayOf(0.625f, 0.8125f, 1f, 1.125f, 1.5f, 2f, 3f)
private val sizeScales = mapOf(
    "xx-small" to 0.6f, "x-small" to 0.75f, "small" to 0.89f, "medium" to 1f,
    "large" to 1.2f, "x-large" to 1.5f, "xx-large" to 2f, "smaller" to 0.833f, "larger" to 1.2f,
)

private fun family(input: String): FontFamily? {
    val first = input.substringBefore(',').trim().trim('"', '\'').lowercase()
    fun matches(vararg names: String) = names.any { first.contains(it) }
    return when {
        matches("mono", "courier") -> FontFamily.Monospace
        matches("serif", "georgia", "times") -> FontFamily.Serif
        matches("sans", "arial", "helvetica") -> FontFamily.SansSerif
        matches("cursive") -> FontFamily.Cursive
        else -> null
    }
}

private val weights = mapOf(
    "normal" to FontWeight.Normal, "bold" to FontWeight.Bold,
    "bolder" to FontWeight.ExtraBold, "lighter" to FontWeight.Light,
    "100" to FontWeight.W100, "200" to FontWeight.W200, "300" to FontWeight.W300,
    "400" to FontWeight.W400, "500" to FontWeight.W500, "600" to FontWeight.W600,
    "700" to FontWeight.W700, "800" to FontWeight.W800, "900" to FontWeight.W900,
)

private fun weight(value: String) = weights[value.lowercase()]

private fun alignment(value: String) = when (value.trim().lowercase()) {
    "left", "start" -> TextAlign.Start
    "right", "end" -> TextAlign.End
    "center" -> TextAlign.Center
    "justify" -> TextAlign.Justify
    else -> null
}

private fun decoration(value: String): TextDecoration? {
    val tokens = value.lowercase().split(Regex("\\s+"))
    val underline = "underline" in tokens
    val strike = "line-through" in tokens
    return when {
        underline && strike -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
        underline -> TextDecoration.Underline
        strike -> TextDecoration.LineThrough
        else -> null
    }
}

private val namedColors = mapOf(
    "red" to Color.Red, "green" to Color.Green, "blue" to Color.Blue,
    "black" to Color.Black, "white" to Color.White, "gray" to Color.Gray, "grey" to Color.Gray,
    "yellow" to Color.Yellow, "cyan" to Color.Cyan, "magenta" to Color.Magenta,
    "orange" to Color(0xFFFFA500), "purple" to Color(0xFF800080),
    "brown" to Color(0xFFA52A2A), "pink" to Color(0xFFFFC0CB),
)

private fun cssColor(input: String): Color? = try {
    when {
        input.startsWith("#") -> when (input.length) {
            7 -> Color(input.toColorInt())
            4 -> Color(input.drop(1).map { "$it$it" }.joinToString("", prefix = "#").toColorInt())
            else -> null
        }
        input.startsWith("rgb(") -> channels(input.drop(4), false)
        input.startsWith("rgba(") -> channels(input.drop(5), true)
        else -> namedColors[input.lowercase()]
    }
} catch (_: Exception) {
    null
}

private fun channels(input: String, alpha: Boolean): Color? {
    val parts = input.removeSuffix(")").split(',').map { it.trim() }
    if (parts.size != (if (alpha) 4 else 3)) return null
    val rgb = parts.take(3).map { part -> part.toIntOrNull()?.takeIf { it in 0..255 } ?: return null }
    if (!alpha) return Color(rgb[0], rgb[1], rgb[2])
    val opacity = parts.last().toFloatOrNull()?.takeIf { it in 0f..1f } ?: return null
    return Color(rgb[0], rgb[1], rgb[2], (opacity * 255).toInt())
}
