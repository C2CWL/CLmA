/*
 * Copyright 2021 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

// The drawer layout and accessibility behavior are adapted from AndroidX NavigationDrawer.kt.
package com.clma.app.ui.pages.chat

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.Scrim
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.datastore.DrawerOpeningMode
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.LocalHazePerformanceMode
import kotlin.math.roundToInt

@Composable
internal fun SwipeModalDrawer(
    drawerState: SwipeDrawerState,
    paneName: String,
    onDismiss: () -> Unit,
    drawerContent: @Composable () -> Unit,
    gesturesEnabled: Boolean = true,
    openingMode: DrawerOpeningMode = DrawerOpeningMode.OVERLAY,
    content: @Composable () -> Unit,
) {
    val appDensity = LocalDensity.current
    val anchorDensity = remember(appDensity.density) { drawerAnchorDensity(appDensity) }
    val velocityThreshold = rememberUpdatedState(with(anchorDensity) { 125.dp.toPx() })
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(drawerState.isOpen, drawerState.isVisible) {
        if (drawerState.isOpen && drawerState.isVisible) focusRequester.requestFocus()
    }

    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pushesContent = openingMode == DrawerOpeningMode.PUSH
    val visible = drawerState.isVisible
    CompositionLocalProvider(LocalDensity provides anchorDensity) {
        // Keep touch slop during animation so a tap can still reach the scrim and buttons.
        val dragModifier = Modifier.draggable(
            state = drawerState.draggableState,
            orientation = Orientation.Horizontal,
            reverseDirection = isRtl,
            enabled = gesturesEnabled,
            startDragImmediately = false,
            onDragStopped = { velocity -> drawerState.settle(velocity, velocityThreshold.value) },
        )
        val viewportModifier = if (pushesContent) Modifier.clipToBounds() else Modifier
        Box(Modifier.fillMaxSize().then(viewportModifier).then(dragModifier)) {
            // Relative placement follows the revealed drawer edge without recomposing or
            // reflowing the message list and input bar. Keep the viewport clipped to the screen.
            val contentModifier = if (pushesContent) {
                Modifier.offset { IntOffset(drawerState.revealedWidthPx.roundToInt(), 0) }
            } else {
                Modifier
            }
            Box(contentModifier) {
                CompositionLocalProvider(LocalDensity provides appDensity, content = content)
            }
            Scrim(
                contentDescription = stringResource(R.string.update_card_close),
                onClick = if (visible) onDismiss else null,
                alpha = { drawerState.progress },
                // Like ByMusic's push drawer, the exposed page stays undimmed but can dismiss it.
                color = if (pushesContent) Color.Transparent else DrawerDefaults.scrimColor,
            )
            Layout(
                content = {
                    // Several overlapping surfaces sample the same wallpaper. Keep their styling
                    // but use smaller blur inputs while the drawer is moving or scrolling.
                    CompositionLocalProvider(
                        LocalDensity provides appDensity,
                        LocalHazePerformanceMode provides HazePerformanceMode.Performance,
                        content = drawerContent,
                    )
                },
                modifier = Modifier
                    .offset {
                        IntOffset(drawerState.offset.takeUnless(Float::isNaN)?.roundToInt() ?: 0, 0)
                    }
                    .semantics {
                        if (visible) {
                            paneTitle = paneName
                            dismiss {
                                onDismiss()
                                true
                            }
                        }
                    }
                    .onKeyEvent {
                        if (drawerState.backEnabled && it.type == KeyEventType.KeyUp && it.key == Key.Escape) {
                            onDismiss()
                            true
                        } else {
                            false
                        }
                    }
                    .focusRequester(focusRequester),
            ) { measurables, constraints ->
                val loose = constraints.copy(minWidth = 0, minHeight = 0)
                val sheets = measurables.map { it.measure(loose) }
                val width = sheets.maxOfOrNull { it.width } ?: 0
                val height = sheets.maxOfOrNull { it.height } ?: 0
                layout(width, height) {
                    drawerState.updateWidth(width)
                    if (drawerState.isVisible) sheets.forEach { it.placeRelative(0, 0) }
                }
            }
        }
    }
}
