@file:Suppress("unused")

package com.clma.app.ui.components.table

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.clma.app.data.datastore.Settings
import com.clma.app.ui.components.richtext.MarkdownBlock
import com.clma.app.ui.context.LocalSettings
import kotlin.math.max

@Composable
fun DataTable(
    headers: List<@Composable () -> Unit>,
    rows: List<List<@Composable () -> Unit>>,
    modifier: Modifier = Modifier,
    cellPadding: Dp = 4.dp,
    cellBorder: BorderStroke? = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
    headerBackground: Color = MaterialTheme.colorScheme.surfaceVariant,
    zebraStriping: Boolean = false,
    columnMinWidths: List<Dp> = emptyList(),
    columnMaxWidths: List<Dp> = emptyList(),
    cellAlignment: Alignment = Alignment.CenterStart,
    outerBorder: BorderStroke? = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    shape: Shape = MaterialTheme.shapes.small,
    stretchToFillWidth: Boolean = true,
) {
    val scroll = rememberScrollState()
    val stripe = MaterialTheme.colorScheme.surfaceContainer
    BoxWithConstraints(
        modifier.clip(shape)
            .then(outerBorder?.let { Modifier.border(it, shape) } ?: Modifier)
            .semantics {
                isTraversalGroup = true
                collectionInfo = CollectionInfo(rows.size + 1, max(headers.size, rows.maxOfOrNull { it.size } ?: 0))
            }
    ) {
        val viewport = constraints.maxWidth
        Box(Modifier.horizontalScroll(scroll)) {
            SubcomposeLayout { limits ->
                val columns = max(headers.size, rows.maxOfOrNull { it.size } ?: 0)
                if (columns == 0) return@SubcomposeLayout layout(0, 0) {}
                val minimum = IntArray(columns) { columnMinWidths.getOrNull(it)?.roundToPx() ?: 0 }
                val maximum = IntArray(columns) { columnMaxWidths.getOrNull(it)?.roundToPx() ?: Int.MAX_VALUE }
                val widths = IntArray(columns)
                val heights = IntArray(rows.size + 1)

                fun measureCell(row: Int, col: Int, probe: Boolean): Placeable {
                    val pass = if (probe) 1 else 2
                    val slot = if (row == 0) "h${pass}_$col" else "b${pass}_${row - 1}_$col"
                    val background = when {
                        row == 0 -> headerBackground
                        zebraStriping && row % 2 == 0 -> stripe
                        else -> Color.Transparent
                    }
                    val cell = subcompose(slot) {
                        val info = if (probe) Modifier.clearAndSetSemantics {} else Modifier.semantics {
                            if (row == 0) heading()
                            traversalIndex = (row * columns + col).toFloat()
                            collectionItemInfo = CollectionItemInfo(row, 1, col, 1)
                        }
                        Box(
                            modifier = info
                                .then(if (background == Color.Transparent) Modifier else Modifier.background(background))
                                .then(cellBorder?.let { Modifier.border(it) } ?: Modifier)
                                .padding(cellPadding),
                            contentAlignment = cellAlignment,
                        ) {
                            val cells = if (row == 0) headers else rows[row - 1]
                            cells.getOrNull(col)?.invoke()
                        }
                    }.first()
                    val width = widths[col].coerceAtLeast(0)
                    val bounds = if (probe) {
                        Constraints(maxWidth = maximum[col])
                    } else {
                        Constraints(minWidth = width, maxWidth = width, minHeight = heights[row].coerceAtLeast(0))
                    }
                    return cell.measure(bounds)
                }

                for (row in heights.indices) {
                    for (col in widths.indices) {
                        val measured = measureCell(row, col, probe = true)
                        widths[col] = maxOf(widths[col], minimum[col], measured.width).coerceAtMost(maximum[col])
                        heights[row] = max(heights[row], measured.height)
                    }
                }
                if (stretchToFillWidth) stretchColumns(widths, viewport)

                val grid = Array(heights.size) { row ->
                    Array(columns) { col -> measureCell(row, col, probe = false) }
                }
                layout(
                    widths.sum().coerceIn(limits.minWidth, limits.maxWidth),
                    heights.sum().coerceIn(limits.minHeight, limits.maxHeight),
                ) {
                    var top = 0
                    grid.forEachIndexed { row, line ->
                        var left = 0
                        line.forEachIndexed { col, cell ->
                            cell.placeRelative(left, top)
                            left += widths[col]
                        }
                        top += heights[row]
                    }
                }
            }
        }
    }
}

internal fun stretchColumns(widths: IntArray, viewport: Int) {
    val total = widths.sum()
    if (viewport == Constraints.Infinity || total <= 0 || total >= viewport) return
    val surplus = viewport - total
    var remaining = surplus
    for (column in widths.indices) {
        val share = when (column) {
            widths.lastIndex -> remaining
            else -> (surplus.toLong() * widths[column] / total).toInt()
        }
        widths[column] += share
        remaining -= share
    }
}

@Preview(showBackground = true)
@Composable
private fun DataTablePreview() {
    CompositionLocalProvider(LocalSettings provides Settings()) {
        Surface {
            val headers = listOf<@Composable () -> Unit>(
                { Text("Semester", style = MaterialTheme.typography.labelLarge) },
                { Text("Attendance", style = MaterialTheme.typography.labelLarge) },
                { Text("Notes / Example", style = MaterialTheme.typography.labelLarge) },
            )

            val rows = listOf<List<@Composable () -> Unit>>(
                listOf<@Composable () -> Unit>(
                    { Text("Fall 2024") },
                    { Text("Excellent", style = MaterialTheme.typography.bodyMedium) },
                    { Text("x² + y² = 1") },
                ),
                listOf(
                    { Text("Fall 2024") },
                    { Text("Good", style = MaterialTheme.typography.bodyMedium) },
                    { Text("∑ k = n(n+1)/2", maxLines = 2, overflow = TextOverflow.Ellipsis) },
                ),
                listOf(
                    { Text("Fall 2024") },
                    { Text("Fair", style = MaterialTheme.typography.bodyMedium) },
                    { MarkdownBlock("这行更高会把整行拉齐! 这是一个很长的文本用来测试换行功能!  \n>haha") },
                ),
            )

            DataTable(
                headers = headers,
                rows = rows,
                columnMinWidths = listOf(60.dp, 100.dp, 80.dp),
                columnMaxWidths = listOf(120.dp, 100.dp, 200.dp),
                zebraStriping = false,
            )
        }
    }
}
