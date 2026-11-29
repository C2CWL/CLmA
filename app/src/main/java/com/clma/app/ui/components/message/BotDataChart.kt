// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/data/DataChart.tsx, server/data/chart-compiler.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.components.message

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.ui.theme.LocalChatFontFamily
import kotlin.math.abs

private enum class ChartType(@param:StringRes val label: Int) {
    BAR(R.string.bot_data_bar),
    LINE(R.string.bot_data_line),
    PIE(R.string.bot_data_pie),
    DONUT(R.string.bot_data_donut),
    SCATTER(R.string.bot_data_scatter),
    STACKED(R.string.bot_data_stacked),
}

private data class ChartPoint(val label: String, val y: Double, val secondary: Double?)

private fun List<Any?>.number(index: Int?): Double? =
    index?.let { (getOrNull(it) as? Number)?.toDouble()?.takeIf(Double::isFinite) }

@Composable
internal fun BotDataChart(columns: List<String>, rows: List<List<Any?>>, modifier: Modifier) {
    val numeric = remember(columns, rows) { columns.indices.filter { column -> rows.any { it.number(column) != null } } }
    var type by remember { mutableStateOf(ChartType.BAR) }
    var yColumn by remember(columns) { mutableStateOf<Int?>(null) }
    var secondColumn by remember(columns) { mutableStateOf<Int?>(null) }
    var labelColumn by remember(columns) { mutableStateOf<Int?>(null) }
    val y = yColumn?.takeIf { it in numeric } ?: numeric.firstOrNull { it != 0 } ?: numeric.firstOrNull()
    val otherNumeric = numeric.filter { it != y }
    val second = secondColumn?.takeIf { it in otherNumeric } ?: otherNumeric.firstOrNull()
    val label = labelColumn ?: columns.indices.firstOrNull { it != y } ?: 0
    val twoColumns = type == ChartType.SCATTER || type == ChartType.STACKED
    val circular = type == ChartType.PIE || type == ChartType.DONUT
    val points = remember(rows, type, y, second, label) {
        rows.asSequence().mapIndexedNotNull { index, row ->
            val value = row.number(y) ?: return@mapIndexedNotNull null
            val other = row.number(second)
            if ((twoColumns && other == null) || (circular && value <= 0)) return@mapIndexedNotNull null
            ChartPoint(row.getOrNull(label)?.toString() ?: (index + 1).toString(), value, other)
        }.take(101).toList()
    }
    val displayed = points.take(100)
    val scheme = MaterialTheme.colorScheme
    val colors = listOf(scheme.primary, scheme.tertiary, scheme.secondary, scheme.error, scheme.inversePrimary)
    Column(modifier) {
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            BotDataPicker(
                stringResource(R.string.bot_data_chart_type), ChartType.entries.map { stringResource(it.label) }, type.ordinal,
            ) { type = ChartType.entries[it] }
            if (y != null) {
                BotDataPicker(stringResource(R.string.bot_data_y), numeric.map { columns[it] }, numeric.indexOf(y)) {
                    yColumn = numeric[it]
                }
            }
            if (second != null && twoColumns) {
                BotDataPicker(
                    stringResource(if (type == ChartType.SCATTER) R.string.bot_data_x else R.string.bot_data_series),
                    otherNumeric.map { columns[it] }, otherNumeric.indexOf(second),
                ) { secondColumn = otherNumeric[it] }
            }
            if (columns.isNotEmpty() && type != ChartType.SCATTER) {
                BotDataPicker(stringResource(R.string.bot_data_labels), columns, label) { labelColumn = it }
            }
        }
        if (displayed.isEmpty()) {
            val message = when {
                twoColumns && second == null -> R.string.bot_data_two_columns
                circular -> R.string.bot_data_positive
                else -> R.string.bot_data_chart_empty
            }
            Text(stringResource(message))
            return
        }
        if (points.size > 100) Text(stringResource(R.string.bot_data_chart_limit))
        when (type) {
            ChartType.BAR, ChartType.STACKED -> BarChart(displayed, type == ChartType.STACKED, colors, scheme.outlineVariant)
            ChartType.LINE, ChartType.SCATTER -> PointChart(
                displayed, type == ChartType.SCATTER, colors.first(), scheme.outlineVariant,
            )
            ChartType.PIE, ChartType.DONUT -> CircularChart(displayed, type == ChartType.DONUT, colors)
        }
    }
}

@Composable
private fun BarChart(points: List<ChartPoint>, stacked: Boolean, colors: List<Color>, axis: Color) {
    val scale = points.maxOf {
        maxOf(abs(it.y), if (stacked) abs(requireNotNull(it.secondary)) else 0.0)
    }.takeIf { it > 0 } ?: 1.0
    val segments = points.map { point ->
        if (stacked) listOf(point.y / scale, requireNotNull(point.secondary) / scale) else listOf(point.y / scale)
    }
    val left = segments.minOf { row -> row.sumOf { it.coerceAtMost(0.0) } }
    val right = segments.maxOf { row -> row.sumOf { it.coerceAtLeast(0.0) } }
    val span = (right - left).takeIf { it > 0 } ?: 1.0
    val font = LocalChatFontFamily.current
    LazyColumn {
        itemsIndexed(points) { index, point ->
            Row(Modifier.fillMaxWidth().heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(point.label, Modifier.weight(1f), fontFamily = font, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Canvas(Modifier.weight(2f).height(16.dp)) {
                    fun x(value: Double) = ((value - left) / span * size.width).toFloat()
                    var positive = 0.0
                    var negative = 0.0
                    drawLine(axis, Offset(x(0.0), 0f), Offset(x(0.0), size.height))
                    segments[index].forEachIndexed { series, value ->
                        val start = if (value >= 0) positive else negative
                        val end = start + value
                        if (value >= 0) positive = end else negative = end
                        drawRect(colors[series], Offset(x(minOf(start, end)), 0f), Size(abs(x(end) - x(start)), size.height))
                    }
                }
                Text(
                    if (stacked) "${point.y} / ${point.secondary}" else point.y.toString(),
                    Modifier.weight(1f).padding(start = 8.dp),
                    style = MaterialTheme.typography.bodySmall, fontFamily = font,
                )
            }
        }
    }
}

private fun normalized(values: List<Double>): List<Float> {
    val scale = values.maxOf(::abs).takeIf { it > 0 } ?: 1.0
    val scaled = values.map { it / scale }
    val minimum = scaled.min()
    val span = scaled.max() - minimum
    return scaled.map { if (span > 0) ((it - minimum) / span).toFloat() else 0.5f }
}

@Composable
private fun ColumnScope.PointChart(points: List<ChartPoint>, scatter: Boolean, color: Color, axis: Color) {
    val x = normalized(points.mapIndexed { index, point ->
        if (scatter) requireNotNull(point.secondary) else index.toDouble()
    })
    val y = normalized(points.map { it.y })
    Canvas(Modifier.fillMaxWidth().weight(1f).padding(12.dp)) {
        drawLine(axis, Offset(0f, size.height), Offset(size.width, size.height))
        drawLine(axis, Offset.Zero, Offset(0f, size.height))
        val positions = x.indices.map { index -> Offset(x[index] * size.width, (1f - y[index]) * size.height) }
        if (!scatter) positions.zipWithNext { start, end -> drawLine(color, start, end, 2.dp.toPx()) }
        positions.forEach { drawCircle(color, 3.dp.toPx(), it) }
    }
    val font = LocalChatFontFamily.current
    val first = if (scatter) points.minOf { requireNotNull(it.secondary) }.toString() else points.first().label
    val last = if (scatter) points.maxOf { requireNotNull(it.secondary) }.toString() else points.last().label
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(first, Modifier.weight(1f), fontFamily = font, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(last, Modifier.weight(1f), fontFamily = font, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Text("${points.minOf { it.y }} … ${points.maxOf { it.y }}", style = MaterialTheme.typography.bodySmall, fontFamily = font)
}

@Composable
private fun ColumnScope.CircularChart(points: List<ChartPoint>, donut: Boolean, colors: List<Color>) {
    val scale = points.maxOf { it.y }
    val total = points.sumOf { it.y / scale }
    Canvas(Modifier.fillMaxWidth().weight(1f).padding(8.dp)) {
        val side = size.minDimension * if (donut) 0.76f else 1f
        val origin = Offset((size.width - side) / 2, (size.height - side) / 2)
        var start = -90f
        points.forEachIndexed { index, point ->
            val sweep = (360 * (point.y / scale) / total).toFloat()
            val color = colors[index % colors.size]
            if (donut) drawArc(color, start, sweep, false, origin, Size(side, side), style = Stroke(side * 0.27f))
            else drawArc(color, start, sweep, true, origin, Size(side, side))
            start += sweep
        }
    }
    val font = LocalChatFontFamily.current
    LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
        itemsIndexed(points) { index, point ->
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.padding(end = 8.dp).size(10.dp)) { drawCircle(colors[index % colors.size]) }
                Text("${point.label} · ${point.y}", fontFamily = font)
            }
        }
    }
}
