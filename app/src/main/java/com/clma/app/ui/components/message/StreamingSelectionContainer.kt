package com.clma.app.ui.components.message

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos

private class SelectionContentSnapshot(var value: Any?)

/**
 * [SelectionContainer] that stays attached while [content] is still streaming.
 *
 * Foundation's selection manager sorts and inspects its live selectable list when a selected
 * node unsubscribes, moves, or shows the selection toolbar. Letting stale subselections survive a
 * streaming delta can therefore crash in `getPathForRange` (old offsets against new text) or
 * trigger toolbar layout/sort work synchronously during node unsubscription.
 *
 * Instead of disabling selection for the whole generation, keep the container composed and clear
 * only the previous selection whenever [selectionContent] itself changes — in a [SideEffect]
 * (before layout placement and draw) and again after the next frame to cover Markdown's async AST
 * replacement. Unrelated recompositions (such as the thinking elapsed-time ticker) keep the user's
 * active selection intact, and new selections made after streaming settles are not interrupted.
 */
@Composable
internal fun StreamingSelectionContainer(
    selectionContent: Any?,
    content: @Composable () -> Unit,
) {
    val selectionState = rememberSelectionState()
    val lastContent = remember { SelectionContentSnapshot(selectionContent) }

    SideEffect {
        if (lastContent.value != selectionContent) {
            lastContent.value = selectionContent
            if (selectionState.selectedTexts.isNotEmpty()) {
                selectionState.clear()
            }
        }
    }
    LaunchedEffect(selectionContent) {
        withFrameNanos { }
        if (selectionState.selectedTexts.isNotEmpty()) {
            selectionState.clear()
        }
    }

    SelectionContainer(state = selectionState, content = content)
}
