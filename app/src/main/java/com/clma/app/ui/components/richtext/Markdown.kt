package com.clma.app.ui.components.richtext

import android.content.ClipData
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Copy01
import me.rerere.hugeicons.stroke.Download04
import me.rerere.hugeicons.stroke.Tick01
import com.clma.app.R
import com.clma.app.data.datastore.Settings
import com.clma.app.ui.components.table.DataTable
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.modifier.onClick
import com.clma.app.ui.theme.JetbrainsMono
import com.clma.app.utils.toDp
import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes as Block
import org.intellij.markdown.MarkdownTokenTypes as Token
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.LeafASTNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes as Gfm
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes as GfmToken
import org.intellij.markdown.parser.MarkdownParser
import kotlin.time.Clock

private const val TAG = "Markdown"

private val astDialect by lazy {
    GFMFlavourDescriptor(
        makeHttpsAutoLinks = true, useSafeLinks = true
    )
}

private val astParser by lazy {
    MarkdownParser(astDialect)
}

private val INLINE_LATEX_REGEX = Regex("\\\\\\((.+?)\\\\\\)")
private val BLOCK_LATEX_REGEX = Regex("\\\\\\[(.+?)\\\\\\]", RegexOption.DOT_MATCHES_ALL)
val THINKING_REGEX = Regex("<think>([\\s\\S]*?)(?:</think>|$)", RegexOption.DOT_MATCHES_ALL)
private val CODE_BLOCK_REGEX = Regex("```[\\s\\S]*?```|`[^`\n]*`", RegexOption.DOT_MATCHES_ALL)
private val BREAK_LINE_REGEX = Regex("(?i)<br\\s*/?>")
private val LATEX_BLOCK_LINE_BREAK_REGEX = Regex("""[ \t]*\r?\n[ \t]*""")

internal fun markdownSource(content: String, html: Boolean): String {
    // Both passes use the original code offsets, even after inline replacements.
    val codeRanges = CODE_BLOCK_REGEX.findAll(content).map { it.range }.toList()
    fun rewrite(input: String, pattern: Regex, delimiter: String): String =
        pattern.replace(input) { match ->
            if (codeRanges.any { match.range.first in it }) return@replace match.value
            val body = match.groupValues[1]
            val math = if (!html && pattern === BLOCK_LATEX_REGEX) {
                body.trim().replace(LATEX_BLOCK_LINE_BREAK_REGEX, " ")
            } else body
            delimiter + math + delimiter
        }

    val inline = rewrite(content, INLINE_LATEX_REGEX, "$")
    val result = rewrite(inline, BLOCK_LATEX_REGEX, "$$")
    return if (html) protectNumericRangeTildes(result) else result
}

private data class ParsedDocument(val source: String, val root: ASTNode, val html: Boolean)

private fun parseDocument(input: String): ParsedDocument {
    val source = markdownSource(input, html = false)
    val root = astParser.buildMarkdownTreeFromString(source)
    return ParsedDocument(source, root, root.locate(Block.HTML_BLOCK, Token.HTML_TAG) != null)
}

@Composable
internal fun <T> rememberMarkdownResult(
    input: String,
    tag: String,
    error: String,
    parse: (String) -> T,
): T {
    var result by remember { mutableStateOf(parse(input)) }
    val latest by rememberUpdatedState(input)
    LaunchedEffect(Unit) {
        snapshotFlow { latest }
            .distinctUntilChanged()
            .conflate()
            .mapLatest { parse(it) }
            .catch { Log.e(tag, error, it) }
            .flowOn(Dispatchers.Default)
            .collect { result = it }
    }
    return result
}

@Composable
fun MarkdownBlock(
    content: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    onClickCitation: (String) -> Unit = {}
) {
    val handler = rememberMarkdownLinkClickHandler()
    CompositionLocalProvider(LocalMarkdownLinkClick provides handler) {
        val split = remember(content) { streamingMarkdownSplit(content) }
        if (split.prefix.isNotEmpty()) {
            DocumentColumn(style, modifier) {
                DocumentPart(split.prefix, onClickCitation, live = false)
                androidx.compose.runtime.key(split.prefix) {
                    val tail = split.tail
                    if (tail.isNotEmpty()) DocumentPart(tail, onClickCitation, live = tail.length >= 2000)
                }
            }
        } else {
            DocumentPart(content, onClickCitation, live = true, modifier = modifier, style = style, wrap = true)
        }
    }
}

@Composable
private fun DocumentColumn(style: TextStyle, modifier: Modifier, body: @Composable () -> Unit) {
    ProvideTextStyle(style) {
        Column(modifier.padding(horizontal = 4.dp)) { body() }
    }
}

@Composable
private fun DocumentPart(
    source: String,
    cite: (String) -> Unit,
    live: Boolean,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    wrap: Boolean = false,
) {
    val document = if (live) {
        rememberMarkdownResult(source, TAG, "MarkdownBlock: failed to parse markdown", ::parseDocument)
    } else remember(source) { parseDocument(source) }

    when {
        document.html -> MarkdownNew(source, modifier, style, cite)
        wrap -> DocumentColumn(style, modifier) { document.root.Children(document.source, cite) }
        else -> document.root.Children(document.source, cite)
    }
}

private fun headingLevel(type: IElementType) = when (type) {
    Block.ATX_1 -> 1
    Block.ATX_2 -> 2
    Block.ATX_3 -> 3
    Block.ATX_4 -> 4
    Block.ATX_5 -> 5
    else -> 6
}

object HeaderStyle {
    private const val LINE_HEIGHT_RATIO = 1.25f
    private val sizes = intArrayOf(24, 22, 20, 18, 16, 14)
    private val padding = intArrayOf(16, 14, 12, 10, 8, 6)

    fun fromLevel(level: Int, fontSizeRatio: Float): TextStyle {
        val scaled = sizes.getOrElse(level - 1) { 14 }.sp * fontSizeRatio
        return TextStyle(
            fontSize = scaled,
            lineHeight = scaled * LINE_HEIGHT_RATIO,
            fontWeight = FontWeight.Bold,
            fontStyle = FontStyle.Normal,
        )
    }

    fun verticalPadding(level: Int) = padding.getOrElse(level - 1) { 6 }.dp

    fun fromMarkdownType(type: IElementType, fontSizeRatio: Float): TextStyle =
        fromLevel(headingLevel(type), fontSizeRatio)

    fun verticalPadding(type: IElementType) = verticalPadding(headingLevel(type))
}

private fun ASTNode.raw(source: String) = source.substring(startOffset, endOffset)

private fun ASTNode.locate(vararg kinds: IElementType): ASTNode? =
    if (type in kinds) this else children.firstNotNullOfOrNull { it.locate(*kinds) }

@Composable
private fun ASTNode.Children(source: String, cite: (String) -> Unit, modifier: Modifier = Modifier) {
    children.fastForEach { it.Render(source, cite, modifier) }
}

@Composable
private fun ASTNode.Render(source: String, cite: (String) -> Unit, modifier: Modifier = Modifier, depth: Int = 0) {
    when (type) {
        Block.PARAGRAPH -> Prose(source, cite, modifier)
        Block.ATX_1, Block.ATX_2, Block.ATX_3, Block.ATX_4, Block.ATX_5, Block.ATX_6 ->
            Heading(source, cite, modifier)
        Block.UNORDERED_LIST -> Items(source, cite, modifier, depth, false)
        Block.ORDERED_LIST -> Items(source, cite, modifier, depth, true)
        GfmToken.CHECK_BOX -> MarkdownCheck(raw(source).trim() == "[x]", modifier)
        Block.BLOCK_QUOTE -> MarkdownQuote { Children(source, cite) }
        Block.INLINE_LINK -> StandaloneLink(source, modifier)
        Block.EMPH -> ProvideTextStyle(TextStyle(fontStyle = FontStyle.Italic)) { Children(source, cite, modifier) }
        Block.STRONG -> ProvideTextStyle(TextStyle(fontWeight = FontWeight.Bold)) { Children(source, cite, modifier) }
        Gfm.STRIKETHROUGH -> Text(
            raw(source).restoreChatContacts(LocalChatContactAliases.current), modifier,
            textDecoration = TextDecoration.LineThrough,
        )
        Gfm.TABLE -> MarkdownTable(source, modifier)
        Token.HORIZONTAL_RULE -> MarkdownRule()
        Block.IMAGE -> {
            val alt = locate(Block.LINK_TEXT)?.raw(source).orEmpty()
            val url = locate(Block.LINK_DESTINATION)?.raw(source).orEmpty()
            Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) { MarkdownImage(url, alt) }
        }
        Gfm.INLINE_MATH -> Formula(raw(source), modifier.padding(horizontal = 1.dp), false)
        Gfm.BLOCK_MATH -> Formula(raw(source), modifier.fillMaxWidth().padding(vertical = 8.dp), true)
        Block.CODE_SPAN -> Text(raw(source).trim('`'), modifier, fontFamily = JetbrainsMono)
        Block.CODE_BLOCK -> Text(raw(source), modifier)
        Block.CODE_FENCE -> Fence(source)
        Token.TEXT -> Text(HtmlEntities.decode(raw(source)).restoreChatContacts(LocalChatContactAliases.current), modifier)
        Block.HTML_BLOCK -> SimpleHtmlBlock(html = raw(source), modifier = modifier)
        else -> Children(source, cite, modifier)
    }
}

@Composable
private fun ASTNode.Heading(source: String, cite: (String) -> Unit, modifier: Modifier) {
    val heading = HeaderStyle.fromMarkdownType(type, LocalSettings.current.displaySetting.fontSizeRatio)
    val padded = modifier.padding(vertical = HeaderStyle.verticalPadding(type))
    ProvideTextStyle(LocalTextStyle.current.merge(heading)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            children.fastForEach { if (it.type == Token.ATX_CONTENT) it.Prose(source, cite, padded, true) }
        }
    }
}

@Composable
internal fun MarkdownCheck(checked: Boolean, modifier: Modifier) {
    Surface(modifier = modifier, shape = RoundedCornerShape(2.dp), color = MaterialTheme.colorScheme.primary.copy(0.1f)) {
        val side = LocalTextStyle.current.fontSize.toDp() * 0.8f
        Box(Modifier.padding(2.dp).size(side), contentAlignment = Alignment.Center) {
            if (checked) Icon(HugeIcons.Tick01, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
internal fun MarkdownQuote(body: @Composable () -> Unit) {
    ProvideTextStyle(LocalTextStyle.current.copy(fontStyle = FontStyle.Italic)) {
        val colors = MaterialTheme.colorScheme
        val stripe = colors.onSurfaceVariant.copy(0.3f)
        val wash = colors.surfaceVariant.copy(0.2f)
        val frame = Modifier.drawWithContent {
            drawContent()
            drawRect(wash, size = size)
            drawRect(stripe, size = Size(10f, size.height))
        }
        Column(frame.padding(8.dp)) { body() }
    }
}

@Composable
internal fun MarkdownRule() {
    HorizontalDivider(Modifier.padding(vertical = 16.dp), 0.5.dp, MaterialTheme.colorScheme.primary.copy(0.5f))
}

@Composable
internal fun MarkdownImage(url: String, alt: String?) {
    val bounds = Modifier.clip(RoundedCornerShape(8.dp)).widthIn(min = 120.dp).heightIn(min = 120.dp)
    ZoomableAsyncImage(url, alt, bounds)
}

@Composable
private fun Formula(value: String, modifier: Modifier, block: Boolean) {
    when {
        !LocalSettings.current.displaySetting.enableLatexRendering -> Text(value, modifier, fontFamily = FontFamily.Monospace)
        block -> MathBlock(value, modifier, LocalTextStyle.current.fontSize)
        else -> MathInline(value, modifier, LocalTextStyle.current.fontSize)
    }
}

@Composable
private fun ASTNode.Fence(source: String) {
    // Start after the preceding newline to include indentation outside the first token.
    val first = children.indexOfFirst { it.type == Token.CODE_FENCE_CONTENT }
    if (first < 0) return
    val start = children.take(first).lastOrNull { it.type == Token.EOL }?.endOffset ?: return
    val end = children.lastOrNull { it.type == Token.CODE_FENCE_CONTENT }?.endOffset ?: return
    HighlightCodeBlock(
        source.substring(start, end).trimIndent(),
        locate(Token.FENCE_LANG)?.raw(source) ?: "plaintext",
        Modifier.padding(bottom = 4.dp).fillMaxWidth(),
        completeCodeBlock = locate(Token.CODE_FENCE_END) != null,
    )
}

internal fun markdownBullet(depth: Int) = when (depth % 3) {
    0 -> "• "
    1 -> "◦ "
    else -> "▪ "
}

@Composable
private fun ASTNode.Items(source: String, cite: (String) -> Unit, modifier: Modifier, depth: Int, ordered: Boolean) {
    Column(modifier.padding(start = (depth * 8).dp)) {
        var ordinal = 1
        children.fastForEach { item ->
            if (item.type != Block.LIST_ITEM) return@fastForEach
            val marker = if (ordered) item.locate(Token.LIST_NUMBER)?.raw(source) ?: "$ordinal. "
                else markdownBullet(depth)
            Column {
                val (nested, body) = item.children.partition {
                    it.type == Block.ORDERED_LIST || it.type == Block.UNORDERED_LIST
                }
                if (body.isNotEmpty()) Row {
                    Text(marker, Modifier.alignByBaseline(), color = MaterialTheme.colorScheme.primary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        body.fastForEach { it.Render(source, cite, depth = depth) }
                    }
                }
                nested.fastForEach { it.Render(source, cite, depth = depth + 1) }
            }
            ordinal++
        }
    }
}

@Composable
private fun ASTNode.StandaloneLink(source: String, modifier: Modifier) {
    val label = locate(Block.LINK_TEXT)?.locate(GfmToken.GFM_AUTOLINK, Token.TEXT)?.raw(source).orEmpty()
    val target = locate(Block.LINK_DESTINATION)?.raw(source).orEmpty()
    val annotation = remember(label, target) {
        buildAnnotatedString { withSelectableLink(target) { append(label) } }
    }
    LinkedMarkdownText(annotation, modifier, standalone = true)
}

@Composable
internal fun LinkedMarkdownText(
    annotation: AnnotatedString,
    modifier: Modifier,
    slots: Map<String, InlineTextContent> = emptyMap(),
    style: TextStyle = LocalTextStyle.current,
    overflow: TextOverflow = TextOverflow.Clip,
    standalone: Boolean = false,
) {
    val contacts = LocalChatContactAliases.current
    val display = remember(annotation, contacts) { annotation.restoreChatContacts(contacts) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = display,
        modifier = modifier.selectableLinks({ layout }, display, LocalMarkdownLinkClick.current),
        color = if (standalone) MaterialTheme.colorScheme.primary else Color.Unspecified,
        textDecoration = if (standalone) TextDecoration.Underline else null,
        inlineContent = slots,
        style = style,
        overflow = overflow,
        softWrap = true,
        onTextLayout = { layout = it },
    )
}

@Composable
private fun ASTNode.Prose(source: String, cite: (String) -> Unit, modifier: Modifier, trim: Boolean = false) {
    if (locate(Block.IMAGE, Gfm.BLOCK_MATH) != null) {
        FlowRow(modifier) { Children(source, cite) }
        return
    }
    val colors = MaterialTheme.colorScheme
    val slots = remember { mutableStateMapOf<String, InlineTextContent>() }
    val math = remember(this) { locate(Gfm.INLINE_MATH) != null }
    val enabled = LocalSettings.current.displaySetting.enableLatexRendering
    val style = LocalTextStyle.current
    val density = LocalDensity.current
    val direction = remember(this, source) { resolveTextDirection(raw(source)) }
    val ink = LocalContentColor.current.toArgb()
    val siblings = parent?.children
    val index = siblings?.indexOf(this) ?: -1
    val spaced = if (siblings != null && index >= 0 && index < siblings.lastIndex) {
        modifier.padding(bottom = style.fontSize.toDp())
    } else modifier
    FlowRow(spaced) {
        val annotation = remember(source, enabled, ink) {
            val writer = AstWriter(source, colors, slots, density, style, enabled, ink, cite)
            buildAnnotatedString {
                children.fastForEach { writer.write(this, it, trim) }
            }
        }
        val current = LocalTextStyle.current
        LinkedMarkdownText(
            annotation, Modifier, slots,
            current.copy(
                lineHeight = if (math && enabled) TextUnit.Unspecified else current.lineHeight,
                textDirection = direction,
            ),
            TextOverflow.Visible,
        )
    }
}

internal fun AnnotatedString.Builder.markdownCitation(
    id: String,
    domain: String,
    colors: ColorScheme,
    slots: MutableMap<String, InlineTextContent>,
    cite: (String) -> Unit,
) {
    if (id.length != 6) return
    val key = "citation:$id"
    val space = Placeholder((domain.length * 7).sp, 1.em, PlaceholderVerticalAlign.TextCenter)
    slots.putIfAbsent(key, InlineTextContent(space) {
        val chip = Modifier.clickable { cite(id.trim()) }.fillMaxSize()
            .clip(CircleShape).background(colors.tertiaryContainer.copy(0.2f))
        Box(chip, contentAlignment = Alignment.Center) {
            Text(
                domain, Modifier.wrapContentSize(),
                style = TextStyle(
                    fontSize = 10.sp, lineHeight = 10.sp, fontFamily = JetbrainsMono,
                    color = colors.onTertiaryContainer, fontWeight = FontWeight.Thin,
                ),
            )
        }
    })
    appendInlineContent(key)
}

internal fun AnnotatedString.Builder.literalFormula(value: String) {
    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 0.95.em)) { append(value) }
}

internal fun MutableMap<String, InlineTextContent>.mathSlot(
    key: String,
    density: Density,
    bounds: android.graphics.Rect,
    draw: @Composable () -> Unit,
) {
    val space = with(density) {
        Placeholder(bounds.width().toSp(), bounds.height().toSp(), PlaceholderVerticalAlign.TextCenter)
    }
    putIfAbsent(key, InlineTextContent(space) { draw() })
}

private fun List<ASTNode>.strip(marker: IElementType, count: Int): List<ASTNode> {
    val left = take(count).takeWhile { it.type == marker }.size
    val right = takeLast(count).takeLastWhile { it.type == marker }.size
    return subList(left, maxOf(left, size - right))
}

private class AstWriter(
    val source: String,
    val colors: ColorScheme,
    val slots: MutableMap<String, InlineTextContent>,
    val density: Density,
    val style: TextStyle,
    val enabled: Boolean,
    val ink: Int,
    val cite: (String) -> Unit,
) {
    fun write(out: AnnotatedString.Builder, node: ASTNode, trim: Boolean = false) {
        val kind = node.type
        when {
            kind == Token.BLOCK_QUOTE -> return
            kind == GfmToken.GFM_AUTOLINK -> {
                val (url, rest) = splitGfmAutoLink(node.raw(source))
                out.link(url, url)
                if (rest.isNotEmpty()) out.append(rest)
            }
            node is LeafASTNode -> {
                val raw = node.raw(source)
                val value = if (kind == Token.TEXT) HtmlEntities.decode(raw) else raw
                out.append((if (trim) value.trim() else value).replace(BREAK_LINE_REGEX, "\n"))
            }
            else -> out.composite(node)
        }
    }

    private fun AnnotatedString.Builder.composite(node: ASTNode) {
        fun styled(span: SpanStyle, marker: IElementType, count: Int) {
            withStyle(span) {
                node.children.strip(marker, count).fastForEach { write(this, it) }
            }
        }
        when (node.type) {
            Block.EMPH -> styled(SpanStyle(fontStyle = FontStyle.Italic), Token.EMPH, 1)
            Block.STRONG -> styled(SpanStyle(fontWeight = FontWeight.Bold), Token.EMPH, 2)
            Gfm.STRIKETHROUGH -> styled(SpanStyle(textDecoration = TextDecoration.LineThrough), GfmToken.TILDE, 2)
            Block.INLINE_LINK -> {
                val url = node.locate(Block.LINK_DESTINATION)?.raw(source).orEmpty()
                val label = node.locate(Block.LINK_TEXT)?.raw(source)?.trim('[', ']') ?: url
                if (label.startsWith("citation,")) {
                    markdownCitation(url, label.substringAfter("citation,"), colors, slots, cite)
                } else link(url, label)
            }
            Block.AUTOLINK -> node.children.strip(Token.LT, 1).strip(Token.GT, 1).fastForEach {
                val url = it.raw(source)
                link(url, url)
            }
            Block.CODE_SPAN -> withStyle(SpanStyle(fontFamily = JetbrainsMono, fontSize = 0.9.em, color = colors.primary)) {
                append(' ')
                append(node.raw(source).trim('`'))
                append(' ')
            }
            Gfm.INLINE_MATH -> math(node.raw(source))
            else -> node.children.fastForEach { write(this, it) }
        }
    }

    private fun AnnotatedString.Builder.link(url: String, label: String) {
        withSelectableLink(url) {
            withStyle(SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline)) { append(label) }
        }
    }

    private fun AnnotatedString.Builder.math(value: String) {
        if (!enabled) return literalFormula(value)
        val pixels = with(density) { style.fontSize.toPx() }
        val pieces = splitLatex(value, pixels * 2, pixels, ink)
        if (pieces.isEmpty()) {
            appendInlineContent(value, "[Latex]")
            slots.mathSlot(value, density, assumeLatexSize(value, pixels)) { MathInline(value, Modifier) }
            return
        }
        pieces.forEachIndexed { index, piece ->
            if (index > 0) append('\u200B')
            val key = "latex:${value.hashCode()}:$index"
            appendInlineContent(key, "[Latex]")
            slots.mathSlot(key, density, piece.bounds) { LatexDrawable(piece) }
        }
    }
}

internal fun markdownCsv(headers: List<String>, rows: List<List<String>>): String = buildString {
    fun line(fields: List<String>) {
        fields.joinTo(this, ",") { field ->
            if (field.none { it in ",\"\n" }) field else "\"" + field.replace("\"", "\"\"") + "\""
        }
        appendLine()
    }
    line(headers)
    rows.forEach(::line)
}

private fun ASTNode.cells(source: String) = children.mapNotNull {
    if (it.type == GfmToken.CELL) it.raw(source).trim() else null
}

@Composable
private fun ASTNode.MarkdownTable(source: String, modifier: Modifier) {
    val titles = children.firstOrNull { it.type == Gfm.HEADER }?.cells(source).orEmpty()
    val count = titles.size
    if (count == 0) return
    val records = children.filter { it.type == Gfm.ROW }.map { it.cells(source) }
    fun cells(values: List<String>): List<@Composable () -> Unit> =
        List(count) { index -> @Composable { MarkdownBlock(values.getOrNull(index).orEmpty()) } }

    val headers = cells(titles)
    val rows = records.map { cells(it) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val plain = remember(this, source) { raw(source).trim() }
    val csv = remember(titles, records) { markdownCsv(titles, records) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            try {
                context.contentResolver.openOutputStream(uri)?.use { it.write(csv.toByteArray()) }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
    val shape = MaterialTheme.shapes.large
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.padding(vertical = 8.dp).clip(shape)
            .border(BorderStroke(1.dp, colors.outlineVariant), shape).background(colors.surfaceContainer)
    ) {
        TableActions(
            copy = {
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("table", plain))) }
            },
            download = {
                val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
                save.launch("table_$now.csv")
            },
        )
        DataTable(
            headers, rows, columnMinWidths = List(count) { 80.dp }, columnMaxWidths = List(count) { 200.dp },
            outerBorder = null, shape = RectangleShape,
        )
    }
}

@Composable
private fun TableActions(copy: () -> Unit, download: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().background(colors.surfaceContainerHighest).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.table), fontSize = 12.sp, lineHeight = 12.sp,
            fontWeight = FontWeight.SemiBold, color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            val tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(0.5f)
            val button = Modifier.clip(RoundedCornerShape(4.dp))
            Icon(
                HugeIcons.Copy01, stringResource(R.string.accessibility_copy_table),
                button.onClick { copy() }.padding(4.dp).size(16.dp), tint,
            )
            Icon(
                HugeIcons.Download04, stringResource(R.string.accessibility_download_table),
                button.onClick { download() }.padding(4.dp).size(16.dp), tint,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MarkdownPreview() {
    MaterialTheme {
        CompositionLocalProvider(LocalSettings provides Settings()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                MarkdownBlock(
                    content = "Hi there!", modifier = Modifier.background(Color.Red)
                )
                MarkdownBlock(
                    content = """
                    ### 🌍 This is Markdown Test This Markdown Test
                    1. How many roads must a man walk down
                        * the slings and arrows of outrageous fortune, Or to take arms against a sea of troubles,
                        * by opposing end them.
                            * How many times must a man look up, Before he can see the sky?
                            * How many times $ f(x) = \sum_{n=0}^{\infty} \frac{f^{(n)}(a)}{n!}(x-a)^n$
                    2. How many times must a man look up, Before he can see the sky?

                    * [ ] Before they're allowed to be free? Yes, 'n' how many times can a man turn his head
                    * [x] Before they're allowed to be free? Yes, 'n' how many times can a man turn his head

                    4. For in that sleep of death what dreams may come [citation](1)

                    This is Markdown Test, This <br/> is Markdown Test.
                    ha<br/>ha

                    ***
                    This is Markdown Test, This is Markdown Test.

                    | Name | Age | Address | Email | Job | Homepage |
                    | ---- | --- | ------- | ----- | --- | -------- |
                    | John | 25  | New York | john@example.com | Software Engineer | john.com |
                    | Jane | 26  | London   | jane@example.com | Data Scientist | jane.com |

                    ## HTML Escaping
                    This is a &gt;  test
                """.trimIndent()
                )
            }
        }
    }
}
