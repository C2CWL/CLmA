package com.clma.app.ui.components.ui

import android.app.Activity
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.roundToInt

private val MAX_SIZE = 10000.dp

/** True while content is being rendered off-screen for export (e.g. disables hardware bitmaps). */
val LocalExportContext = staticCompositionLocalOf { false }

/**
 * Renders composable content into a bitmap by attaching an invisible ComposeView to the
 * activity's decor view, measuring and laying it out, and drawing it after a short delay so
 * asynchronous content can finish.
 *
 * @param mainScope must run on the main thread, since measuring and layout happen on the UI thread.
 */
class BitmapComposer(private val mainScope: CoroutineScope) {

    /**
     * @param width optional width in dp; when null the content is measured with AT_MOST up to 10000dp.
     * @param height optional height in dp; when null the content is measured with AT_MOST up to 10000dp.
     * @param screenDensity density used to convert dp to pixels.
     */
    suspend fun composableToBitmap(
        activity: Activity,
        width: Dp? = null,
        height: Dp? = null,
        screenDensity: Density,
        content: @Composable () -> Unit
    ): Bitmap = suspendCancellableCoroutine { continuation ->
        mainScope.launch {
            val widthPx = screenDensity.px(width ?: MAX_SIZE)
            val heightPx = screenDensity.px(height ?: MAX_SIZE)
            val widthMode = if (width == null) View.MeasureSpec.AT_MOST else View.MeasureSpec.EXACTLY
            val heightMode = if (height == null) View.MeasureSpec.AT_MOST else View.MeasureSpec.EXACTLY

            val holder = FrameLayout(activity).apply {
                layoutParams = ViewGroup.LayoutParams(widthPx, heightPx)
                visibility = View.INVISIBLE
            }
            val composeView = ComposeView(activity).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setContent {
                    CompositionLocalProvider(LocalExportContext provides true) { content() }
                }
            }
            holder.addView(composeView)
            val decor = activity.window.decorView as ViewGroup
            decor.addView(holder)

            fun measure() {
                holder.measure(
                    View.MeasureSpec.makeMeasureSpec(widthPx, widthMode),
                    View.MeasureSpec.makeMeasureSpec(heightPx, heightMode),
                )
            }

            val main = Handler(Looper.getMainLooper())
            main.post {
                measure()
                holder.layout(0, 0, widthPx, heightPx)
                main.postDelayed({
                    measure()
                    holder.layout(0, 0, holder.measuredWidth, holder.measuredHeight)
                    val bitmap = composeView.drawToBitmap()
                    continuation.resume(bitmap)
                    decor.removeView(holder)
                }, RENDER_DELAY_MS)
            }
        }
    }

    private fun Density.px(size: Dp): Int = (density * size.value).roundToInt()

    private companion object {
        const val RENDER_DELAY_MS = 100L
    }
}
