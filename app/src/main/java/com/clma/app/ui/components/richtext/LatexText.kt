package com.clma.app.ui.components.richtext

import android.graphics.Rect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import ru.noties.jlatexmath.JLatexMathDrawable
import ru.noties.jlatexmath.JLatexMathSplitter

/** Bounds of the rendered formula, or an empty rect if it cannot be parsed. */
fun assumeLatexSize(latex: String, fontSize: Float): Rect =
    runCatching {
        JLatexMathDrawable.builder(latex)
            .textSize(fontSize)
            .padding(0)
            .build()
            .bounds
    }.getOrDefault(Rect())

/** Draws a LaTeX formula; if rendering fails the raw [latex] source is shown as text. */
@Composable
fun LatexText(
    latex: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = TextUnit.Unspecified,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current
) {
    val merged = style.merge(fontSize = fontSize, color = color)
    val density = LocalDensity.current

    val drawable = remember(latex, fontSize, merged) {
        runCatching {
            with(density) {
                getLatexDrawable(
                    latex = stripMathDelimiters(latex),
                    fontSize = fontSize.toPx(),
                    color = merged.color.toArgb(),
                    background = merged.background.toArgb(),
                )
            }
        }.onFailure { it.printStackTrace() }.getOrNull()
    }

    if (drawable == null) {
        Text(text = latex, style = merged, modifier = modifier)
        return
    }
    LatexDrawable(drawable, modifier)
}

@Composable
fun LatexDrawable(drawable: JLatexMathDrawable, modifier: Modifier = Modifier) {
    with(LocalDensity.current) {
        Canvas(
            modifier = modifier.size(
                width = drawable.bounds.width().toDp(),
                height = drawable.bounds.height().toDp(),
            )
        ) {
            drawable.draw(drawContext.canvas.nativeCanvas)
        }
    }
}

fun getLatexDrawable(
    latex: String,
    fontSize: Float,
    color: Int,
    background: Int
): JLatexMathDrawable? =
    runCatching {
        JLatexMathDrawable.builder(stripMathDelimiters(latex))
            .textSize(fontSize)
            .color(color)
            .background(background)
            .padding(0)
            .align(JLatexMathDrawable.ALIGN_LEFT)
            .build()
    }.onFailure { it.printStackTrace() }.getOrNull()

/**
 * Splits an inline formula at top-level operators into several drawables so it can wrap inside a
 * text flow. Returns an empty list on failure; the caller then falls back.
 */
fun splitLatex(
    latex: String,
    maxWidthPx: Float,
    fontSize: Float,
    color: Int
): List<JLatexMathDrawable> =
    runCatching {
        JLatexMathSplitter.split(stripMathDelimiters(latex), maxWidthPx, fontSize, color)
    }.onFailure { it.printStackTrace() }.getOrElse { emptyList() }

/**
 * Delimiter pairs recognized around a whole formula, checked in this order.
 * Each regex anchors at the start and matches lazily up to the first closing delimiter.
 */
private val delimiterPatterns = listOf(
    Regex("""^\$\$(.*?)\$\$""", RegexOption.DOT_MATCHES_ALL),
    Regex("""^\$(.*?)\$""", RegexOption.DOT_MATCHES_ALL),
    Regex("""^\\\[(.*?)\\\]""", RegexOption.DOT_MATCHES_ALL),
    Regex("""^\\\((.*?)\\\)""", RegexOption.DOT_MATCHES_ALL),
)

/** Removes surrounding $...$, $$...$$, \(...\) or \[...\] and trims whitespace. */
internal fun stripMathDelimiters(latex: String): String {
    val trimmed = latex.trim()
    // Require a whole-string match, then capture up to the first closing delimiter.
    val pattern = delimiterPatterns.firstOrNull { it.matches(trimmed) } ?: return trimmed
    return pattern.find(trimmed)?.groupValues?.get(1)?.trim() ?: trimmed
}
