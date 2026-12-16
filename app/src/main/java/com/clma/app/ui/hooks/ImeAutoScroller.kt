package com.clma.app.ui.hooks

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity

/**
 * Keeps a lazy list scrolled along with the soft keyboard: while the keyboard is visible, every
 * change of its height scrolls the list by the same amount (down when it grows, up when it
 * shrinks). A fully hidden keyboard (height 0) leaves the list and the remembered height alone.
 */
@Composable
fun ImeLazyListAutoScroller(
    lazyListState: LazyListState,
) {
    val imeInsets = WindowInsets.ime
    val density = LocalDensity.current
    var lastKeyboardHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        snapshotFlow { imeInsets.getBottom(density) }.collect { keyboardHeight ->
            if (keyboardHeight <= 0) return@collect
            val delta = keyboardHeight - lastKeyboardHeight
            lazyListState.scrollBy(delta.toFloat())
            lastKeyboardHeight = keyboardHeight
        }
    }
}
