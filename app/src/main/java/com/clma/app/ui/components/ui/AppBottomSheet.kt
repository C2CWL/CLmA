package com.clma.app.ui.components.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Shared visual shell for chat sheets: Miuix surface colors, 16dp top corners, no tonal
 * elevation and an optional small pill handle (28x3dp).
 * The window, insets, drag, back and focus handling stay in the existing Material3 sheet engine.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    sheetGesturesEnabled: Boolean = true,
    showHandle: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val miuix = MiuixTheme.colorScheme
    val handle: (@Composable () -> Unit)? = when {
        !showHandle -> null
        else -> {
            {
                Box(
                    Modifier
                        .padding(top = 10.dp, bottom = 6.dp)
                        .width(28.dp)
                        .height(3.dp)
                        .background(miuix.outline.copy(alpha = 0.55f), CircleShape),
                )
            }
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        sheetGesturesEnabled = sheetGesturesEnabled,
        dragHandle = handle,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        containerColor = miuix.surfaceContainerHigh,
        contentColor = miuix.onSurfaceContainerHigh,
        tonalElevation = 0.dp,
        content = content,
    )
}
