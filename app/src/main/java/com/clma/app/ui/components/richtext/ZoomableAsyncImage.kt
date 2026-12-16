package com.clma.app.ui.components.richtext

import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.DefaultAlpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.request.error
import coil3.request.placeholder
import com.clma.app.R
import com.clma.app.data.ai.tools.local.AgentWorkspace
import com.clma.app.ui.components.ui.ImagePreviewDialog
import com.clma.app.ui.components.ui.LocalExportContext
import com.clma.app.ui.modifier.shimmer
import com.clma.app.ui.theme.LocalDarkMode

/**
 * Image that shows a shimmer while loading and opens a full screen preview when tapped.
 * Placeholder and error images depend on dark mode. Hardware bitmaps are disabled while
 * exporting, because export draws into a software canvas.
 *
 * Workspace paths written by the AI (/workspace/a.png, relative paths...) are mapped to host
 * files through [LocalWorkspaceImageResolver]; "~/..." paths are expanded against the agent
 * workspace home.
 */
@Composable
fun ZoomableAsyncImage(
    model: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    contentScale: ContentScale = ContentScale.Fit,
    alpha: Float = DefaultAlpha,
) {
    val context = LocalContext.current
    val exporting = LocalExportContext.current
    val dark = LocalDarkMode.current
    val placeholderRes = if (dark) R.drawable.placeholder_dark else R.drawable.placeholder

    val resolver = LocalWorkspaceImageResolver.current
    val workspacePath = remember(model) { ChatImagePaths.workspacePathOf(model) }
    val displayModel by produceState(
        initialValue = if (workspacePath == null) expandAgentHome(model) else null,
        model,
        workspacePath,
        resolver,
    ) {
        value = if (workspacePath != null && resolver != null) {
            resolver.resolve(workspacePath) ?: model
        } else {
            expandAgentHome(model)
        }
    }

    val request = ImageRequest.Builder(context)
        .data(displayModel)
        .placeholder(placeholderRes)
        .error(placeholderRes)
        .crossfade(false)
        .allowHardware(!exporting)
        .build()

    var loading by remember { mutableStateOf(false) }
    var previewOpen by remember { mutableStateOf(false) }

    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        modifier = modifier
            .shimmer(isLoading = loading)
            .clickable { previewOpen = true },
        contentScale = contentScale,
        alpha = alpha,
        alignment = alignment,
        onLoading = { loading = true },
        onSuccess = { loading = false },
        onError = { loading = false },
    )

    if (previewOpen) {
        ImagePreviewDialog(images = listOf(displayModel ?: model ?: "")) {
            previewOpen = false
        }
    }
}

/** "~/a.png" refers to the agent workspace home; anything else is returned unchanged. */
private fun expandAgentHome(model: String?): String? {
    if (model == null || !model.startsWith("~/")) return model
    return runCatching { AgentWorkspace.expand(model) }.getOrDefault(model)
}
