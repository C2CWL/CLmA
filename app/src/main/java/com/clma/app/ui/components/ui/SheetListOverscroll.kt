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
 * A Material3 bottom sheet consumes the leftover nested scroll once a child list reaches an edge.
 * For a vertical list, a downward finger drag is reported as positive `available.y`; at the top of
 * the list that leftover is handed to the sheet and can hide it.
 *
 * Apply this modifier to the LazyColumn inside the sheet. It consumes only that leftover at the
 * top edge so the sheet stays put. Scrolls while the list can still move are never consumed, and
 * upward drags (negative) are left alone so the list can always scroll back down.
 */
internal fun shouldConsumeSheetTopOverscroll(
    availableY: Float,
    canScrollBackward: Boolean,
): Boolean = !canScrollBackward && availableY > 0f

@Composable
fun Modifier.consumeSheetTopOverscroll(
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
                    shouldConsumeSheetTopOverscroll(available.y, listState.canScrollBackward)
                ) {
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity {
                if (shouldConsumeSheetTopOverscroll(available.y, listState.canScrollBackward)) {
                    return Velocity(0f, available.y)
                }
                return Velocity.Zero
            }
        }
    }
    return this.nestedScroll(connection)
}
