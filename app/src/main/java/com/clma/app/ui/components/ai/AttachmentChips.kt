package com.clma.app.ui.components.ai

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toFile
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import com.dokar.sonner.ToastType
import com.clma.ai.ui.UIMessagePart
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Files02
import me.rerere.hugeicons.stroke.MusicNote03
import me.rerere.hugeicons.stroke.Video01
import com.clma.app.data.files.FilesManager
import com.clma.app.ui.components.ui.ImagePreviewDialog
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.hooks.ChatInputState
import org.koin.compose.koinInject
import androidx.compose.ui.res.stringResource
import com.clma.app.R

private data class ChipMedia(val url: String, val fallback: String, val icon: ImageVector?)

private fun UIMessagePart.chipMedia(): ChipMedia? = when (this) {
    is UIMessagePart.Image -> ChipMedia(url, "image", null)
    is UIMessagePart.Audio -> ChipMedia(url, "audio", HugeIcons.MusicNote03)
    is UIMessagePart.Document -> ChipMedia(url, fileName, HugeIcons.Files02)
    is UIMessagePart.Video -> ChipMedia(url, "video", HugeIcons.Video01)
    else -> null
}

internal inline fun attachmentLabel(
    path: String?,
    fallback: String,
    paths: Map<String, String>,
    names: Map<String, String>,
    lastSegment: () -> String?,
): String {
    val relative = path?.substringAfter("/files/", "")
    if (!relative.isNullOrBlank()) paths[relative]?.let { return it }
    val name = lastSegment()?.substringAfterLast('/')
    return if (name.isNullOrBlank()) fallback else names[name] ?: name
}

@Composable
internal fun MediaFileInputRow(
    state: ChatInputState,
) {
    val manager = koinInject<FilesManager>()
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val files by manager.observe().collectAsState(initial = emptyList())
    val paths = remember(files) { files.associate { it.relativePath to it.displayName } }
    val names = remember(files) { files.associate { it.relativePath.substringAfterLast('/') to it.displayName } }
    var page by remember { mutableStateOf<Int?>(null) }
    val images = remember(state.messageContent) {
        state.messageContent.mapNotNull { (it as? UIMessagePart.Image)?.url }
    }

    fun open(media: ChipMedia) {
        if (media.icon == null) {
            page = images.indexOf(media.url).coerceAtLeast(0)
            return
        }
        runCatching {
            val view = Intent(Intent.ACTION_VIEW).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                data = FileProvider.getUriForFile(
                    context, "${context.packageName}.fileprovider", media.url.toUri().toFile()
                )
            }
            context.startActivity(Intent.createChooser(view, null))
        }.onFailure {
            toaster.show(message = context.getString(R.string.attachment_open_failed), type = ToastType.Error)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.messageContent.forEachIndexed { index, part ->
            Column {
                part.chipMedia()?.let { media ->
                    val uri = runCatching { media.url.toUri() }.getOrNull()
                    MediaChip(
                        media = media,
                        label = attachmentLabel(uri?.path, media.fallback, paths, names) { uri?.lastPathSegment },
                        open = { open(media) },
                        remove = {
                            state.messageContent = state.messageContent.filterNot { it == part }
                            if (state.shouldDeleteFileOnRemove(part)) {
                                manager.deleteChatFiles(listOf(media.url.toUri()))
                            }
                        },
                    )
                }
                AttachmentOrder(state, index)
            }
        }
    }
    page?.let { ImagePreviewDialog(images = images, initialPage = it, onDismissRequest = { page = null }) }
}

@Composable
private fun AttachmentOrder(state: ChatInputState, index: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text((index + 1).toString(), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelMedium)
        if (state.messageContent.size > 1) {
            TextButton(enabled = index > 0, onClick = { state.moveAttachment(index, index - 1) }) {
                Text(stringResource(R.string.attachment_move_earlier))
            }
            TextButton(
                enabled = index < state.messageContent.lastIndex,
                onClick = { state.moveAttachment(index, index + 1) },
            ) { Text(stringResource(R.string.attachment_move_later)) }
        }
    }
}

@Composable
private fun MediaChip(media: ChipMedia, label: String, open: () -> Unit, remove: () -> Unit) {
    val palette = MaterialTheme.colorScheme
    Surface(
        onClick = open,
        color = palette.surface,
        border = BorderStroke(1.dp, palette.outlineVariant.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(18.dp),
        shadowElevation = 0.dp,
        tonalElevation = 1.dp,
    ) {
        Row(
            Modifier.height(44.dp).padding(start = 8.dp, end = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MediaThumbnail(media)
            Text(
                label,
                Modifier.widthIn(min = 40.dp, max = 180.dp),
                style = MaterialTheme.typography.bodyMedium,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
            )
            Box(Modifier.clip(CircleShape).size(26.dp).clickable(onClick = remove), contentAlignment = Alignment.Center) {
                Icon(
                    HugeIcons.Cancel01,
                    stringResource(R.string.accessibility_remove_attachment),
                    modifier = Modifier.size(16.dp),
                    tint = palette.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MediaThumbnail(media: ChipMedia) {
    Surface(
        modifier = Modifier.size(34.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(10.dp),
    ) {
        if (media.icon == null) {
            AsyncImage(
                model = media.url,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(media.icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
