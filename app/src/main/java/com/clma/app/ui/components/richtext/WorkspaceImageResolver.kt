package com.clma.app.ui.components.richtext

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.clma.app.data.repository.WorkspaceRepository
import org.koin.compose.koinInject

/** Maps an absolute path inside the workspace rootfs to a readable host file path, or null. */
fun interface WorkspaceImageResolver {
    suspend fun resolve(rootfsPath: String): String?
}

/** Provided inside chat messages so [ZoomableAsyncImage] can show images the AI made in a workspace. */
val LocalWorkspaceImageResolver = staticCompositionLocalOf<WorkspaceImageResolver?> { null }

/** Provides a resolver for the assistant's bound workspace; provides nothing when [workspaceId] is null. */
@Composable
fun ProvideWorkspaceImageResolver(
    workspaceId: String?,
    content: @Composable () -> Unit,
) {
    if (workspaceId == null) {
        content()
        return
    }
    val repository = koinInject<WorkspaceRepository>()
    val resolver = remember(workspaceId, repository) {
        WorkspaceImageResolver { rootfsPath ->
            runCatching {
                repository.resolveRootfsFileOrNull(workspaceId, rootfsPath)?.absolutePath
            }.getOrNull()
        }
    }
    CompositionLocalProvider(LocalWorkspaceImageResolver provides resolver, content = content)
}
