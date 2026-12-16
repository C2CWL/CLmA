package com.clma.app.ui.components.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import com.clma.app.ui.theme.RikkahubTheme
import com.petterp.floatingx.FloatingX
import com.petterp.floatingx.assist.FxGravity
import com.petterp.floatingx.listener.control.IFxAppControl

/**
 * Shows [content] in an app-level floating window identified by [tag], anchored to the
 * bottom-left with a small offset. Follows [visibility]; the window is cancelled when this
 * composable leaves the composition or the context changes.
 */
@Composable
fun FloatingWindow(
    tag: String,
    visibility: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    var control: IFxAppControl? by remember { mutableStateOf(null) }

    LaunchedEffect(visibility) {
        control?.let { if (visibility) it.show() else it.hide() }
    }

    DisposableEffect(context) {
        val installed = FloatingX.install {
            setTag(tag)
            setContext(context)
            setGravity(FxGravity.LEFT_OR_BOTTOM)
            setOffsetXY(20f, -20f)
            setEnableAnimation(true)
            setLayoutView(
                ComposeView(context).apply {
                    setContent { RikkahubTheme { content() } }
                }
            )
        }
        control = installed
        if (visibility) installed.show() else installed.hide()
        onDispose { installed.cancel() }
    }
}
