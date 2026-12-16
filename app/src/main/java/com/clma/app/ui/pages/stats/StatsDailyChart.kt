package com.clma.app.ui.pages.stats

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.data.columnModel
import com.patrykandpatrick.vico.compose.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.marker.CartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.marker.CartesianMarkerController
import com.patrykandpatrick.vico.compose.cartesian.marker.DefaultCartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.marker.rememberDefaultCartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoZoomState
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.Insets
import com.patrykandpatrick.vico.compose.common.MarkerCornerBasedShape
import com.patrykandpatrick.vico.compose.common.component.TextComponent
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.component.rememberShapeComponent
import com.patrykandpatrick.vico.compose.common.component.rememberTextComponent
import com.patrykandpatrick.vico.compose.common.data.ExtraStore
import com.clma.app.data.usage.UsageStatBucket

private val tokenDates = ExtraStore.Key<List<String>>()

@Composable
fun StatsDailyChart(
    days: List<UsageStatBucket>,
    inputColor: Color,
    outputColor: Color,
    modifier: Modifier = Modifier,
) {
    val producer = rememberDailyData(days)
    val dates = CartesianValueFormatter { context, index, _ ->
        context.model.extraStore[tokenDates].getOrNull(index.toInt())?.takeLast(5).orEmpty()
    }
    val amounts = CartesianValueFormatter { _, amount, _ ->
        formatCompactTokens(amount.toLong())
    }

    val width = when (days.size) {
        in 0..31 -> 14.dp
        in 32..62 -> 8.dp
        else -> 4.dp
    }
    val input = rememberLineComponent(fill = Fill(inputColor), thickness = width)
    val output = rememberLineComponent(fill = Fill(outputColor), thickness = width)
    val layer = rememberColumnCartesianLayer(
        mergeMode = { ColumnCartesianLayer.MergeMode.Stacked },
        columnProvider = ColumnCartesianLayer.ColumnProvider.series(listOf(input, output)),
    )

    val chart = rememberCartesianChart(
        layer,
        startAxis = VerticalAxis.rememberStart(valueFormatter = amounts),
        bottomAxis = HorizontalAxis.rememberBottom(
            valueFormatter = dates,
            itemPlacer = remember { HorizontalAxis.ItemPlacer.segmented() },
        ),
        marker = rememberDailyLabel(),
        markerController = CartesianMarkerController.rememberToggleOnTap(),
    )
    CartesianChartHost(
        chart = chart,
        modifier = modifier.fillMaxWidth().height(160.dp),
        modelProducer = producer,
        zoomState = rememberVicoZoomState(zoomEnabled = false),
    )
}

@Composable
private fun rememberDailyData(days: List<UsageStatBucket>): CartesianChartModelProducer {
    val producer = remember { CartesianChartModelProducer() }
    LaunchedEffect(days) {
        val inputs = days.map { it.inputTokens.toDouble() }
        val outputs = days.map { it.outputTokens.toDouble() }
        val dates = days.map { it.key }
        producer.runTransaction {
            columnModel {
                series(inputs)
                series(outputs)
            }
            extras { store -> store[tokenDates] = dates }
        }
    }
    return producer
}

@Composable
private fun rememberDailyLabel(): CartesianMarker {
    val palette = MaterialTheme.colorScheme
    val text = TextStyle(fontSize = 12.sp, textAlign = TextAlign.Center, color = palette.onSurface)
    val capsule = rememberShapeComponent(
        shape = MarkerCornerBasedShape(CircleShape),
        fill = Fill(palette.surface),
        strokeThickness = 1.dp,
        strokeFill = Fill(palette.outline),
    )
    return rememberDefaultCartesianMarker(
        label = rememberTextComponent(
            style = text,
            background = capsule,
            minWidth = TextComponent.MinWidth.fixed(40.dp),
            padding = Insets(8.dp, 4.dp),
        ),
        valueFormatter = DefaultCartesianMarker.ValueFormatter.default(),
    )
}
