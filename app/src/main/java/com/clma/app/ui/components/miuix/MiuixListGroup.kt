package com.clma.app.ui.components.miuix

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider as MiuixHorizontalDivider
import top.yukonga.miuix.kmp.basic.Surface as MiuixSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Draws a single rounded group while composing each keyed row lazily. */
internal fun <T> LazyListScope.miuixListGroup(
    entries: List<T>,
    key: (T) -> Any,
    dividerStart: Dp = 16.dp,
    horizontalInset: Dp = 12.dp,
    row: @Composable LazyItemScope.(T) -> Unit,
) {
    itemsIndexed(entries, key = { _, entry -> key(entry) }) { index, entry ->
        val lazyItemScope = this
        val radius = CardDefaults.CornerRadius
        val top = if (index == 0) radius else 0.dp
        val last = index == entries.lastIndex
        val bottom = if (last) radius else 0.dp
        MiuixSurface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = horizontalInset),
            shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
            color = MiuixTheme.colorScheme.surfaceContainer,
            contentColor = MiuixTheme.colorScheme.onSurfaceContainer,
        ) {
            Column {
                lazyItemScope.row(entry)
                if (!last) {
                    MiuixHorizontalDivider(Modifier.padding(start = dividerStart, end = 16.dp))
                }
            }
        }
    }
}
