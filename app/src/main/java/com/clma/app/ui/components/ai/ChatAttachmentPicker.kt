package com.clma.app.ui.components.ai

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.dokar.sonner.ToastType
import com.clma.ai.ui.UIMessagePart
import com.clma.common.android.appTempFolder
import com.clma.app.R
import com.clma.app.data.datastore.Settings
import com.clma.app.data.files.FilesManager
import com.clma.app.ui.components.ui.permission.PermissionCamera
import com.clma.app.ui.components.ui.permission.PermissionManager
import com.clma.app.ui.components.ui.permission.rememberPermissionState
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.hooks.ChatInputState
import com.clma.app.utils.ChatAttachmentKind
import com.clma.app.utils.ImageUtils
import com.clma.app.utils.classifyChatAttachment
import com.clma.app.utils.guessMimeFromFileName
import org.koin.compose.koinInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.uuid.Uuid

private const val MAX_VIDEO_ATTACHMENT_BYTES = 100L * 1024 * 1024
private const val MAX_AUDIO_ATTACHMENT_BYTES = 20L * 1024 * 1024

internal data class ChatAttachmentPickerActions(
    val onTakePicture: () -> Unit,
    val onPickVisualMedia: () -> Unit,
    val onPickAudio: () -> Unit,
    val onPickFile: () -> Unit,
)

@Composable
internal fun rememberChatAttachmentPickerActions(
    inputState: ChatInputState,
    setting: Settings,
    onAttachmentAdded: () -> Unit,
): ChatAttachmentPickerActions {
    val context = LocalContext.current
    val resources = LocalResources.current
    val toaster = LocalToaster.current
    val filesManager: FilesManager = koinInject()
    val scope = rememberCoroutineScope()
    val cameraPermission = rememberPermissionState(PermissionCamera)
    PermissionManager(permissionState = cameraPermission)

    var captureUri by remember { mutableStateOf<Uri?>(null) }
    var captureFile by remember { mutableStateOf<File?>(null) }

    fun releaseCapture() {
        captureFile?.delete()
        captureFile = null
        captureUri = null
    }

    suspend fun importImage(uri: Uri) {
        inputState.addImages(filesManager.createChatFilesByContents(listOf(uri)))
    }

    val acceptCrop: suspend (Uri) -> Unit = {
        importImage(it)
        onAttachmentAdded()
    }
    val (_, cropCapture) = useCropLauncher(acceptCrop, ::releaseCapture)
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val source = if (success) captureUri else null
        when {
            source == null -> releaseCapture()
            !setting.displaySetting.skipCropImage -> cropCapture(source)
            else -> scope.launch {
                importImage(source)
                releaseCapture()
                onAttachmentAdded()
            }
        }
    }
    val takePicture: () -> Unit = {
        if (!cameraPermission.allRequiredPermissionsGranted) {
            cameraPermission.requestPermissions()
        } else {
            captureFile = context.cacheDir.resolve("camera_${Uuid.random()}.jpg")
            captureUri = FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", captureFile!!
            )
            camera.launch(captureUri!!)
        }
    }

    var staged by remember { mutableStateOf<File?>(null) }
    val (_, cropSelection) = useCropLauncher(acceptCrop, onCleanup = {
        staged?.delete()
        staged = null
    })

    suspend fun prepareCrop(uri: Uri) {
        val file = File(context.appTempFolder, "pick_temp_${System.currentTimeMillis()}.jpg")
        try {
            withContext(Dispatchers.IO) { stageImage(context, uri, file) }
            staged?.delete()
            staged = file
            cropSelection(file.toUri())
        } catch (e: CancellationException) {
            file.delete()
            throw e
        } catch (e: Exception) {
            file.delete()
            Log.e(TAG, "Failed to prepare picked image for cropping", e)
            cropSelection(uri)
        }
    }

    suspend fun sizeOf(uri: Uri) = withContext(Dispatchers.IO) { filesManager.getFileSize(uri) }

    fun tooLarge(kind: ChatAttachmentKind, bytes: Long?): Boolean {
        if (bytes == null || !exceedsAttachmentLimit(kind, bytes)) return false
        val label = if (kind == ChatAttachmentKind.VIDEO) R.string.video else R.string.audio
        toaster.show(
            resources.getString(
                R.string.chat_input_attachment_too_large, resources.getString(label), bytes / (1024 * 1024),
            ),
            type = ToastType.Error,
        )
        return true
    }

    fun failed(name: String): UIMessagePart? {
        toaster.show(resources.getString(R.string.chat_input_file_read_failed, name), type = ToastType.Error)
        return null
    }

    suspend fun importPart(source: SourceFile, kind: ChatAttachmentKind): UIMessagePart? {
        val local = filesManager.createChatFilesByContents(listOf(source.uri)).firstOrNull()
            ?: return failed(source.name)
        return when (kind) {
            ChatAttachmentKind.IMAGE -> UIMessagePart.Image(local.toString())
            ChatAttachmentKind.AUDIO -> UIMessagePart.Audio(local.toString())
            ChatAttachmentKind.VIDEO -> UIMessagePart.Video(local.toString())
            ChatAttachmentKind.DOCUMENT -> UIMessagePart.Document(
                url = local.toString(), fileName = source.name, mime = source.mime,
            )
        }
    }

    fun append(parts: List<UIMessagePart>) {
        if (parts.isEmpty()) return
        inputState.messageContent = inputState.messageContent + parts
        onAttachmentAdded()
    }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val choices = withContext(Dispatchers.IO) {
                uris.map { uri ->
                    val file = filesManager.describeSource(uri)
                    file to file.classify()
                }
            }
            val single = choices.singleOrNull()
            if (single?.second == ChatAttachmentKind.IMAGE && !setting.displaySetting.skipCropImage) {
                prepareCrop(single.first.uri)
                return@launch
            }
            append(choices.mapNotNull { (file, kind) ->
                when (kind) {
                    ChatAttachmentKind.IMAGE -> importPart(file, kind)
                    ChatAttachmentKind.VIDEO -> if (tooLarge(kind, sizeOf(file.uri))) null else importPart(file, kind)
                    else -> failed(file.name)
                }
            })
        }
    }
    val audio = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        scope.launch {
            val batch = uris.filterNot { tooLarge(ChatAttachmentKind.AUDIO, sizeOf(it)) }
            if (batch.isEmpty()) return@launch
            inputState.addAudios(filesManager.createChatFilesByContents(batch))
            onAttachmentAdded()
        }
    }
    val documents = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isEmpty()) {
            Log.d(TAG, "File picker: no files selected")
            return@rememberLauncherForActivityResult
        }
        Log.d(TAG, "File picker: selected ${uris.size} uri(s)")
        scope.launch {
            append(uris.mapNotNull { uri ->
                val file = filesManager.describeSource(uri)
                val bytes = sizeOf(uri)
                val kind = file.classify()
                if (tooLarge(kind, bytes)) null else importPart(file, kind)
            })
        }
    }

    return ChatAttachmentPickerActions(
        onTakePicture = takePicture,
        onPickVisualMedia = {
            val request = PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                .setOrderedSelection(true)
                .build()
            gallery.launch(request)
        },
        onPickAudio = { audio.launch("audio/*") },
        onPickFile = { documents.launch("*/*") },
    )
}

private data class SourceFile(val uri: Uri, val name: String, val mime: String) {
    fun classify() = classifyChatAttachment(name, mime)
}

private fun FilesManager.describeSource(uri: Uri): SourceFile {
    val name = getFileNameFromUri(uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    val type = getFileMimeType(uri) ?: guessMimeFromFileName(name) ?: "application/octet-stream"
    return SourceFile(uri, name, type)
}

internal fun exceedsAttachmentLimit(kind: ChatAttachmentKind, bytes: Long?): Boolean {
    if (bytes == null) return false
    return when (kind) {
        ChatAttachmentKind.AUDIO -> bytes > MAX_AUDIO_ATTACHMENT_BYTES
        ChatAttachmentKind.VIDEO -> bytes > MAX_VIDEO_ATTACHMENT_BYTES
        else -> false
    }
}

private fun stageImage(context: Context, uri: Uri, destination: File) {
    if (ImageUtils.isHeifImage(context, uri) && ImageUtils.convertHeifToJpeg(context, uri, destination)) return
    val stream = context.contentResolver.openInputStream(uri) ?: error("Failed to open picked image")
    stream.use { input -> destination.outputStream().use { output -> input.copyTo(output) } }
}

private const val TAG = "ChatAttachmentPicker"
