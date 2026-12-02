package com.clma.app.ui.components.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity

/**
 * Keeps a bottom sheet from being dragged closed when a child LazyColumn is flung to its top.
 *
 * Material3's bottom sheet consumes nested downward scroll before the list gets it, and also takes
 * the leftover fling once the list reaches an edge. Two connections are needed because
 * onPreScroll/onPreFling dispatch parent-first while onPostScroll/onPostFling dispatch child-first:
 * - [preventSheetDismissWhenListAtTop] is applied to the sheet modifier and wins the pre passes.
 * - [consumeListTopOverscroll] is applied to the LazyColumn and wins the post passes.
 *
 * Swiping the visual drag handle is unaffected: that gesture goes through anchoredDraggable,
 * not nested scroll.
 */

internal fun shouldConsumeTopOverscroll(
    availableY: Float,
    canScrollBackward: Boolean?,
): Boolean = canScrollBackward == false && availableY < 0f

@Composable
fun Modifier.preventSheetDismissWhenListAtTop(
    listState: LazyListState?,
): Modifier {
    val connection = remember(listState) {
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (
                    source == NestedScrollSource.UserInput &&
                    shouldConsumeTopOverscroll(available.y, listState?.canScrollBackward)
                ) {
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (shouldConsumeTopOverscroll(available.y, listState?.canScrollBackward)) {
                    return Velocity(0f, available.y)
                }
                return Velocity.Zero
            }
        }
    }
    return this.nestedScroll(connection)
}

@Composable
fun Modifier.consumeListTopOverscroll(
    listState: LazyListState,
): Modifier {
    val connection = remember(listState) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (
                    source == NestedScrollSource.UserInput &&
                    shouldConsumeTopOverscroll(available.y, listState.canScrollBackward)
                ) {
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity {
                if (shouldConsumeTopOverscroll(available.y, listState.canScrollBackward)) {
                    return Velocity(0f, available.y)
                }
                return Velocity.Zero
            }
        }
    }
    return this.nestedScroll(connection)
}
