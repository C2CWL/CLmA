package com.clma.app.ui.components.ui

import androidx.compose.foundation.Image
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.core.graphics.createBitmap
import com.clma.app.R
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

/**
 * Renders [value] as a QR code image of [size] x [size] pixels.
 * Unspecified [color] falls back to the theme secondary color; unspecified [backgroundColor]
 * falls back to transparent. The accessibility label announces the encoded value.
 */
@Composable
fun QRCode(
    value: String,
    modifier: Modifier = Modifier,
    size: Int = 512,
    color: Color = Color.Unspecified,
    backgroundColor: Color = Color.Unspecified
) {
    val dark = color.takeOrElse { MaterialTheme.colorScheme.secondary }.toArgb()
    val light = backgroundColor.takeOrElse { Color.Transparent }.toArgb()

    val writer = remember { QRCodeWriter() }
    val matrix = remember(value, size) { writer.encode(value, BarcodeFormat.QR_CODE, size, size) }
    // As before, the bitmap is rebuilt only when the encoded matrix changes, not on color changes.
    val bitmap = remember(matrix) {
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            val row = y * size
            for (x in 0 until size) {
                pixels[row + x] = if (matrix.get(x, y)) dark else light
            }
        }
        createBitmap(size, size).also { it.setPixels(pixels, 0, size, 0, 0, size, size) }
    }
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = stringResource(R.string.accessibility_qr_code_value, value),
        modifier = modifier,
    )
}
