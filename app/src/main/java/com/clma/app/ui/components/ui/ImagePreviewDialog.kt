package com.clma.app.ui.components.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import coil3.compose.rememberAsyncImagePainter
import com.clma.app.R
import com.clma.app.data.files.FilesManager
import com.clma.app.ui.context.LocalToaster
import com.dokar.sonner.ToastType
import com.jvziyaoyao.scale.image.pager.ImagePager
import com.jvziyaoyao.scale.zoomable.pager.rememberZoomablePagerState
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Download01
import org.koin.compose.koinInject

/**
 * Full screen zoomable pager over [images], starting at [initialPage].
 * A download button at the bottom saves the currently shown image and reports progress with
 * toasts. Tapping outside does not close the dialog; back does.
 */
@Composable
fun ImagePreviewDialog(
    images: List<String>,
    initialPage: Int = 0,
    onDismissRequest: () -> Unit,
) {
    val context = LocalContext.current
    val filesManager = koinInject<FilesManager>()
    val pagerState = rememberZoomablePagerState(initialPage = initialPage) { images.size }
    val toaster = LocalToaster.current
    val lifecycleOwner = LocalLifecycleOwner.current

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Box {
            ImagePager(
                modifier = Modifier.fillMaxSize(),
                pagerState = pagerState,
                imageLoader = { index ->
                    val painter = rememberAsyncImagePainter(images[index])
                    Pair(painter, painter.intrinsicSize)
                },
            )
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(1f)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(onClick = {
                    lifecycleOwner.lifecycleScope.launch {
                        runCatching {
                            toaster.show(context.getString(R.string.image_preview_saving))
                            filesManager.saveMessageImage(context, images[pagerState.currentPage])
                        }.onSuccess {
                            toaster.show(
                                message = context.getString(R.string.image_preview_saved),
                                type = ToastType.Success,
                            )
                        }.onFailure { error ->
                            error.printStackTrace()
                            toaster.show(message = error.toString(), type = ToastType.Error)
                        }
                    }
                }) {
                    Icon(HugeIcons.Download01, contentDescription = null, tint = Color.White)
                }
            }
        }
    }
}
