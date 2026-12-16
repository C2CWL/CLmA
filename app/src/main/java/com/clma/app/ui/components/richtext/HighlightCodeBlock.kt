package com.clma.app.ui.components.richtext

import android.content.ClipData
import android.net.Uri
import androidx.compose.ui.graphics.vector.ImageVector
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import com.clma.highlight.HighlightTextColorPalette
import com.clma.highlight.buildHighlightText
import com.clma.highlight.CodeHighlightText
import com.clma.highlight.CodeHighlighter
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.Code
import me.rerere.hugeicons.stroke.Copy01
import me.rerere.hugeicons.stroke.Download04
import me.rerere.hugeicons.stroke.Eye
import me.rerere.hugeicons.stroke.View
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.ui.components.webview.WebView
import com.clma.app.ui.components.webview.WebViewContentCache
import com.clma.app.ui.components.webview.rememberWebViewState
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.context.LocalSettings
import com.clma.app.data.datastore.usesModernChatUi
import com.clma.app.ui.components.ui.ModernSurfaceCorner
import com.clma.app.ui.components.ui.modernHairline
import com.clma.app.ui.components.ui.modernTonal
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import com.clma.app.ui.modifier.onClick
import com.clma.app.ui.theme.AtomOneDarkPalette
import com.clma.app.ui.theme.AtomOneLightPalette
import com.clma.app.ui.theme.JetbrainsMono
import com.clma.app.ui.theme.LocalDarkMode
import com.clma.app.utils.toDp
import kotlin.time.Clock

private const val TAG = "HighlightCodeBlock"
private const val COLLAPSE_LINES = 10
private val PREVIEWABLE_LANGUAGES = setOf("html", "svg")

@Composable
fun HighlightCodeBlock(
    code: String,
    language: String,
    modifier: Modifier = Modifier,
    completeCodeBlock: Boolean = true,
    style: TextStyle? = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
) {
    val palette = if (LocalDarkMode.current) AtomOneDarkPalette else AtomOneLightPalette
    val scroll = rememberScrollState()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val navigator = LocalNavController.current
    val context = LocalContext.current
    val display = LocalSettings.current.displaySetting
    val format = remember(language) { language.lowercase() }
    val previewable = completeCodeBlock && format in PREVIEWABLE_LANGUAGES
    var preview by remember(previewable, code, format) { mutableStateOf(false) }
    var expanded by remember(display.codeBlockAutoCollapse) { mutableStateOf(!display.codeBlockAutoCollapse) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri: Uri? ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            try {
                context.contentResolver.openOutputStream(uri, "wt")?.use { stream ->
                    stream.write(code.toByteArray(Charsets.UTF_8))
                }
            } catch (e: Exception) {
                Log.e(TAG, "HighlightCodeBlock: failed to save code to document", e)
            }
        }
    }

    val modern = display.usesModernChatUi
    val frame = if (modern) {
        modifier.clip(RoundedCornerShape(ModernSurfaceCorner)).background(modernTonal())
    } else {
        val shape = MaterialTheme.shapes.large
        modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clip(shape).background(MaterialTheme.colorScheme.surfaceContainer)
    }
    val hairline = modernHairline()
    Column(frame) {
        val bar = if (modern) Modifier.drawBehind {
            val stroke = 1.dp.toPx()
            val y = size.height - stroke / 2
            drawLine(hairline, Offset(0f, y), Offset(size.width, y), strokeWidth = stroke)
        } else Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)
        Box(Modifier.fillMaxWidth().then(bar).padding(horizontal = 12.dp, vertical = if (modern) 6.dp else 8.dp)) {
            val host = LocalContext.current
            CodeToolbar(language) {
                CodeAction(HugeIcons.Download04, R.string.chat_page_save) {
                    val extension = codeFileSuffix(language)
                    val time = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
                    save.launch("code_$time.$extension")
                }
                CodeAction(HugeIcons.Copy01, R.string.code_block_copy) {
                    scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("code", code))) }
                }
                if (previewable) {
                    CodeAction(
                        if (preview) HugeIcons.Code else HugeIcons.View,
                        if (preview) R.string.accessibility_code_view else R.string.code_block_preview,
                    ) { preview = !preview }
                    CodeAction(HugeIcons.Eye, R.string.code_block_preview) {
                        val html = previewDocument(code, format)
                        val id = WebViewContentCache.store(host.cacheDir, html)
                        navigator.navigate(Screen.WebView(contentId = id))
                    }
                }
            }
        }
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)) {
            when {
                previewable && preview -> InlineDocument(code, format, Modifier.fillMaxWidth().height(200.dp))
                completeCodeBlock && format == "mermaid" -> Mermaid(code = code, modifier = Modifier.fillMaxWidth())
                else -> SourceListing(
                    code, language, LocalTextStyle.current.merge(style), palette, scroll,
                    display.codeBlockAutoWrap, display.showLineNumbers, display.codeBlockAutoCollapse, expanded,
                ) { expanded = !expanded }
            }
        }
    }
}

@Composable
private fun CodeToolbar(language: String, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            language, fontSize = 12.sp, lineHeight = 12.sp, fontFamily = JetbrainsMono,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        )
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            actions()
        }
    }
}

@Composable
private fun CodeAction(glyph: ImageVector, description: Int, run: () -> Unit) {
    Icon(
        glyph, stringResource(description),
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).onClick { run() }.padding(4.dp).size(16.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
    )
}

internal fun codeFileSuffix(language: String): String = when (val key = language.lowercase()) {
    "kotlin" -> "kt"
    "python" -> "py"
    "javascript" -> "js"
    "typescript" -> "ts"
    "cpp", "c++" -> "cpp"
    "yaml", "yml" -> "yml"
    "markdown", "md" -> "md"
    "sh", "bash" -> "sh"
    "java", "c", "html", "css", "xml", "json", "sql", "svg" -> key
    else -> "txt"
}

@Composable
private fun SourceListing(
    code: String,
    language: String,
    style: TextStyle,
    palette: HighlightTextColorPalette,
    scroll: ScrollState,
    wrap: Boolean,
    numbered: Boolean,
    collapsible: Boolean,
    expanded: Boolean,
    toggle: () -> Unit,
) {
    val all = remember(code) { code.lines() }
    val prefix = remember(all) { all.take(COLLAPSE_LINES).joinToString("\n") }
    val visible = if (expanded) code else prefix
    val lines = remember(visible) { visible.lines() }
    val source: @Composable (String, Modifier) -> Unit = { value, modifier ->
        CodeHighlightText(
            code = value, language = language, modifier = modifier,
            fontSize = style.fontSize, lineHeight = style.lineHeight,
            colors = palette, overflow = TextOverflow.Visible, softWrap = wrap, fontFamily = JetbrainsMono,
        )
    }
    if (numbered && wrap) {
        val digits = remember(lines.size) { lines.size.toString().length }
        SelectionContainer {
            Column {
                lines.forEachIndexed { index, line ->
                    Row(Modifier.fillMaxWidth()) {
                        LineIndex(index, digits, style, Modifier.padding(end = 8.dp))
                        source(line, Modifier.weight(1f))
                    }
                }
            }
        }
    } else {
        Row(if (wrap) Modifier else Modifier.horizontalScroll(scroll)) {
            if (numbered) {
                val digits = remember(lines.size) { lines.size.toString().length }
                Column(Modifier.padding(end = 8.dp)) {
                    for (index in lines.indices) LineIndex(index, digits, style)
                }
            }
            SelectionContainer { source(visible, Modifier.animateContentSize()) }
        }
    }
    Spacer(Modifier.height(4.dp))
    if (collapsible && all.size > COLLAPSE_LINES) FoldControl(expanded, style, toggle)
}

@Composable
private fun LineIndex(index: Int, digits: Int, style: TextStyle, modifier: Modifier = Modifier) {
    Text(
        (index + 1).toString().padStart(digits, ' '), modifier,
        fontSize = style.fontSize, lineHeight = style.lineHeight, fontFamily = JetbrainsMono,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f), softWrap = false,
    )
}

@Composable
private fun FoldControl(expanded: Boolean, style: TextStyle, toggle: () -> Unit) {
    Box(Modifier.semantics { role = Role.Button }.onClick { toggle() }.fillMaxWidth()) {
        Row(
            Modifier.align(Alignment.Center).padding(vertical = 4.dp),
            Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
        ) {
            Icon(
                if (expanded) HugeIcons.ArrowUp01 else HugeIcons.ArrowDown01, null,
                modifier = Modifier.size(style.fontSize.toDp()),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            )
            Text(
                stringResource(if (expanded) R.string.code_block_collapse else R.string.code_block_expand),
                fontSize = style.fontSize, lineHeight = style.lineHeight,
            )
        }
    }
}

@Composable
private fun InlineDocument(
    code: String,
    language: String,
    modifier: Modifier = Modifier,
) {
    val state = rememberWebViewState(
        data = previewDocument(code = code, language = language),
        baseUrl = "https://rikkahub.local",
        mimeType = "text/html",
        settings = {
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
        }
    )

    WebView(
        state = state,
        modifier = modifier.clip(RoundedCornerShape(4.dp)),
    )
}

private fun previewDocument(code: String, language: String): String {
    return if (language == "svg") {
        """<!DOCTYPE html><html><body style="margin:0;display:flex;justify-content:center;align-items:center;min-height:100vh;">$code</body></html>"""
    } else {
        code
    }
}

class HighlightCodeVisualTransformation(
    val language: String,
    val highlighter: CodeHighlighter,
    val darkMode: Boolean
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val result = try {
            highlight(text.text)
        } catch (e: Exception) {
            Log.e(TAG, "HighlightCodeVisualTransformation: failed to highlight code", e)
            AnnotatedString(text.text)
        }
        return TransformedText(result, OffsetMapping.Identity)
    }

    private fun highlight(source: String): AnnotatedString {
        val palette = if (darkMode) AtomOneDarkPalette else AtomOneLightPalette
        if (source.isEmpty()) return AnnotatedString("")
        val tokens = highlighter.highlight(source, language)
        return buildAnnotatedString {
            for (token in tokens) buildHighlightText(token, palette)
        }
    }
}
