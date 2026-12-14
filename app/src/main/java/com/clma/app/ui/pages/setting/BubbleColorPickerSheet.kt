package com.clma.app.ui.pages.setting

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.datastore.ChatBubbleSetting
import kotlin.math.roundToInt

internal data class BubblePickerRequest(
    val original: ChatBubbleSetting,
    val target: Int,
    val title: Int,
    val color: Color,
    val opacity: Float?,
    val change: (Long?, Float?) -> Unit,
)

@Composable
internal fun BubbleColorPickerSheet(
    request: BubblePickerRequest,
    dark: Boolean,
    colors: ColorScheme,
    onCancel: () -> Unit,
    onConfirm: (Long?, Float?) -> Unit,
) {
    var hsv by remember { mutableStateOf(bubbleHsv(request.color.toArgb().toLong())) }
    var hex by remember { mutableStateOf(formatBubbleHex(hsv.argb())) }
    var opacity by remember { mutableStateOf(request.opacity) }
    val selected = hsv.argb()
    val color = Color(selected.toInt())
    val valid = parseBubbleHex(hex) != null
    fun choose(value: BubbleHsv) {
        hsv = value
        hex = formatBubbleHex(value.argb())
        request.change(value.argb(), opacity)
    }
    val recommended = remember(colors) {
        listOf(colors.primaryContainer, colors.secondaryContainer, colors.tertiaryContainer, colors.surfaceContainerHigh)
            .map { it.toArgb().toLong() and 0xFFFFFFFFL } + listOf(
            0xFFFFFFFFL, 0xFFF5F5F5L, 0xFFECE6F0L, 0xFFFFF8ECL,
            0xFFF2DCC0L, 0xFFC8EAD6L, 0xFFD6E9F8L, 0xFFFBE0E6L,
            0xFFFFE8B8L, 0xFF1D1B20L, 0xFF2B2930L, 0xFF381E72L,
        )
    }
    val palette = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onCancel,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.65f).navigationBarsPadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(32.dp).background(color.copy(alpha = opacity ?: 1f), CircleShape)
                    .border(1.dp, palette.outlineVariant, CircleShape))
                Text(
                    stringResource(R.string.chat_bubble_picker_title, stringResource(request.target), stringResource(request.title)),
                    Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                )
                Text(stringResource(if (dark) R.string.chat_bubble_dark else R.string.chat_bubble_light),
                    style = MaterialTheme.typography.labelMedium, color = palette.onSurfaceVariant)
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ColorSwatches(R.string.chat_bubble_recommended, recommended, selected) { choose(bubbleHsv(it, hsv.hue)) }
                ColorSwatches(R.string.chat_bubble_recent, request.original.recentColors.take(6), selected) {
                    choose(bubbleHsv(it, hsv.hue))
                }
                PickerLabel(R.string.chat_bubble_adjust)
                val hueColor = Color(BubbleHsv(hsv.hue, 1f, 1f).argb().toInt())
                PickerCanvas(hsv.saturation, 1f - hsv.value, color, { x, y ->
                    choose(hsv.copy(saturation = x, value = 1f - y))
                }) {
                    drawRect(Brush.horizontalGradient(listOf(Color.White, hueColor)))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                }
                PickerLabel(R.string.chat_bubble_hue)
                PickerCanvas(hsv.hue / 360f, null, hueColor, { x, _ -> choose(hsv.copy(hue = x * 360f)) }) {
                    drawRect(Brush.horizontalGradient((0..6).map { Color(BubbleHsv(it * 60f, 1f, 1f).argb().toInt()) }))
                }
                opacity?.let { alpha ->
                    PickerLabel(R.string.chat_bubble_alpha)
                    PickerCanvas(alpha, null, color.copy(alpha = alpha), { x, _ ->
                        opacity = x
                        request.change(hsv.argb(), x)
                    }) {
                        val cell = 6.dp.toPx()
                        drawRect(Color.White)
                        for (row in 0..(size.height / cell).toInt()) {
                            for (col in (row % 2)..(size.width / cell).toInt() step 2) {
                                drawRect(Color(0xFFCCCCCC), Offset(col * cell, row * cell), Size(cell, cell))
                            }
                        }
                        drawRect(Brush.horizontalGradient(listOf(color.copy(alpha = 0f), color)))
                    }
                }
                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    OutlinedTextField(
                        value = hex,
                        onValueChange = { input ->
                            hex = input
                            parseBubbleHex(input)?.let {
                                hsv = bubbleHsv(it, hsv.hue)
                                request.change(it, opacity)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("#RRGGBB") },
                        isError = !valid,
                    )
                    opacity?.let { Text("${(it * 100).roundToInt()}%") }
                }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { onConfirm(null, null) }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                    Text(stringResource(R.string.chat_bubble_default))
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
                Button(onClick = { onConfirm(selected, opacity) }, enabled = valid) { Text(stringResource(R.string.confirm)) }
            }
        }
    }
}

@Composable
private fun PickerLabel(title: Int) {
    Text(stringResource(title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun ColorSwatches(title: Int, colors: List<Long>, selected: Long, choose: (Long) -> Unit) {
    if (colors.isEmpty()) return
    PickerLabel(title)
    val palette = MaterialTheme.colorScheme
    colors.chunked(8).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            row.forEach { color ->
                val active = color == selected
                Box(
                    Modifier.weight(1f).aspectRatio(1f).clip(CircleShape)
                        .clickable(onClickLabel = formatBubbleHex(color)) { choose(color) }
                        .border(if (active) 3.dp else 1.dp, if (active) palette.primary else palette.outlineVariant, CircleShape)
                        .padding(if (active) 5.dp else 1.dp).background(Color(color.toInt()), CircleShape)
                )
            }
            repeat(8 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun PickerCanvas(
    x: Float, y: Float?, color: Color, onMove: (Float, Float) -> Unit, paint: DrawScope.() -> Unit,
) {
    val move by rememberUpdatedState(onMove)
    Canvas(
        Modifier.fillMaxWidth().height(if (y == null) 28.dp else 168.dp).clip(RoundedCornerShape(14.dp))
            .pointerInput(Unit) {
                // Claim the initial tap and subsequent drag before the sheet starts scrolling.
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fun update(position: Offset) {
                        move((position.x / size.width).coerceIn(0f, 1f), (position.y / size.height).coerceIn(0f, 1f))
                    }
                    down.consume()
                    update(down.position)
                    while (true) {
                        val point = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (point.isConsumed || !point.pressed) break
                        point.consume()
                        update(point.position)
                    }
                }
            }
    ) {
        paint()
        val radius = 10.dp.toPx()
        val center = Offset(size.width * x, size.height * (y ?: 0.5f))
        drawCircle(color, radius, center)
        drawCircle(Color.Black.copy(alpha = 0.4f), radius, center, style = Stroke(5.dp.toPx()))
        drawCircle(Color.White, radius, center, style = Stroke(3.dp.toPx()))
    }
}
