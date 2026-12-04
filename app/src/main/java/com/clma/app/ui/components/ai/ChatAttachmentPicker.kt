package com.clma.app.ui.components.ai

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

/**
 * D3 — a pragmatic client-side ceiling on a single clip, chosen so an attachment cannot be
 * copied into the app's private dir and then base64-inflated (~1.33x) into a request the
 * provider would reject anyway. NOT a provider-published limit; adjust freely.
 */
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

    var cameraOutputUri by remember { mutableStateOf<Uri?>(null) }
    var cameraOutputFile by remember { mutableStateOf<File?>(null) }
    val (_, launchCameraCrop) = useCropLauncher(
        onCroppedImageReady = { croppedUri ->
            inputState.addImages(filesManager.createChatFilesByContents(listOf(croppedUri)))
            onAttachmentAdded()
        },
        onCleanup = {
            cameraOutputFile?.delete()
            cameraOutputFile = null
            cameraOutputUri = null
        }
    )
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captureSuccessful ->
        if (captureSuccessful && cameraOutputUri != null) {
            if (setting.displaySetting.skipCropImage) {
                val capturedUri = cameraOutputUri!!
                scope.launch {
                    inputState.addImages(filesManager.createChatFilesByContents(listOf(capturedUri)))
                    cameraOutputFile?.delete()
                    cameraOutputFile = null
                    cameraOutputUri = null
                    onAttachmentAdded()
                }
            } else {
                launchCameraCrop(cameraOutputUri!!)
            }
        } else {
            cameraOutputFile?.delete()
            cameraOutputFile = null
            cameraOutputUri = null
        }
    }
    val onTakePicture: () -> Unit = {
        if (cameraPermission.allRequiredPermissionsGranted) {
            cameraOutputFile = context.cacheDir.resolve("camera_${Uuid.random()}.jpg")
            cameraOutputUri = FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", cameraOutputFile!!
            )
            cameraLauncher.launch(cameraOutputUri!!)
        } else {
            cameraPermission.requestPermissions()
        }
    }

    var preCropTempFile by remember { mutableStateOf<File?>(null) }
    val (_, launchImageCrop) = useCropLauncher(
        onCroppedImageReady = { croppedUri ->
            inputState.addImages(filesManager.createChatFilesByContents(listOf(croppedUri)))
            onAttachmentAdded()
        },
        onCleanup = {
            preCropTempFile?.delete()
            preCropTempFile = null
        }
    )
    val visualMediaPickerLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { selectedUris ->
            if (selectedUris.isEmpty()) return@rememberLauncherForActivityResult
            scope.launch {
                val selected = withContext(Dispatchers.IO) {
                    selectedUris.map { uri ->
                        val name = filesManager.getFileNameFromUri(uri)
                            ?: uri.lastPathSegment?.substringAfterLast('/')
                            ?: "file"
                        val mime = filesManager.getFileMimeType(uri)
                            ?: guessMimeFromFileName(name)
                            ?: "application/octet-stream"
                        PickedVisual(uri, name, classifyChatAttachment(name, mime))
                    }
                }
                val only = selected.singleOrNull()
                if (only?.kind == ChatAttachmentKind.IMAGE && !setting.displaySetting.skipCropImage) {
                    val tempFile = File(context.appTempFolder, "pick_temp_${System.currentTimeMillis()}.jpg")
                    try {
                        withContext(Dispatchers.IO) {
                            val converted = ImageUtils.isHeifImage(context, only.uri) &&
                                ImageUtils.convertHeifToJpeg(context, only.uri, tempFile)
                            if (!converted) {
                                context.contentResolver.openInputStream(only.uri)?.use { input ->
                                    tempFile.outputStream().use { output -> input.copyTo(output) }
                                } ?: error("Failed to open picked image")
                            }
                        }
                        preCropTempFile?.delete()
                        preCropTempFile = tempFile
                        launchImageCrop(tempFile.toUri())
                    } catch (e: CancellationException) {
                        tempFile.delete()
                        throw e
                    } catch (e: Exception) {
                        tempFile.delete()
                        Log.e(TAG, "Failed to prepare picked image for cropping", e)
                        launchImageCrop(only.uri)
                    }
                } else {
                    // The picker can return images and videos interleaved. Never group by MIME.
                    // Import one item at a time so a failed copy cannot shift types or order.
                    val attachments = selected.mapNotNull { entry ->
                        if (entry.kind != ChatAttachmentKind.IMAGE && entry.kind != ChatAttachmentKind.VIDEO) {
                            toaster.show(
                                resources.getString(R.string.chat_input_file_read_failed, entry.name),
                                type = ToastType.Error,
                            )
                            return@mapNotNull null
                        }
                        if (entry.kind == ChatAttachmentKind.VIDEO) {
                            val size = withContext(Dispatchers.IO) { filesManager.getFileSize(entry.uri) }
                            if (size != null && size > MAX_VIDEO_ATTACHMENT_BYTES) {
                                toaster.show(
                                    resources.getString(
                                        R.string.chat_input_attachment_too_large,
                                        resources.getString(R.string.video),
                                        size / (1024 * 1024),
                                    ),
                                    type = ToastType.Error,
                                )
                                return@mapNotNull null
                            }
                        }
                        val localUri = filesManager.createChatFilesByContents(listOf(entry.uri)).firstOrNull()
                        if (localUri == null) {
                            toaster.show(
                                resources.getString(R.string.chat_input_file_read_failed, entry.name),
                                type = ToastType.Error,
                            )
                            return@mapNotNull null
                        }
                        if (entry.kind == ChatAttachmentKind.IMAGE) UIMessagePart.Image(localUri.toString())
                        else UIMessagePart.Video(localUri.toString())
                    }
                    if (attachments.isNotEmpty()) {
                        inputState.messageContent = inputState.messageContent + attachments
                        onAttachmentAdded()
                    }
                }
            }
        }

    val audioPickerLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { selectedUris ->
            scope.launch {
                val accepted = selectedUris.filterNot { uri ->
                    val size = withContext(Dispatchers.IO) { filesManager.getFileSize(uri) }
                    if (size != null && size > MAX_AUDIO_ATTACHMENT_BYTES) {
                        toaster.show(
                            resources.getString(
                                R.string.chat_input_attachment_too_large,
                                resources.getString(R.string.audio),
                                size / (1024 * 1024),
                            ),
                            type = ToastType.Error,
                        )
                        true
                    } else {
                        false
                    }
                }
                if (accepted.isNotEmpty()) {
                    inputState.addAudios(filesManager.createChatFilesByContents(accepted))
                    onAttachmentAdded()
                }
            }
        }

    // Keep GetMultipleContents for the generic file entry: some OEM document UIs
    // mishandle ACTION_OPEN_DOCUMENT + */*. Media selected here is still reclassified.
    val filePickerLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
            if (uris.isEmpty()) {
                Log.d(TAG, "File picker: no files selected")
                return@rememberLauncherForActivityResult
            }
            Log.d(TAG, "File picker: selected ${uris.size} uri(s)")
            scope.launch {
                val attachments = mutableListOf<UIMessagePart>()

                uris.forEach { uri ->
                    val fileName = filesManager.getFileNameFromUri(uri)
                        ?: uri.lastPathSegment?.substringAfterLast('/')
                        ?: "file"
                    val mime = filesManager.getFileMimeType(uri)
                        ?: guessMimeFromFileName(fileName)
                        ?: "application/octet-stream"
                    val size = withContext(Dispatchers.IO) { filesManager.getFileSize(uri) }
                    val kind = classifyChatAttachment(fileName, mime)
                    val limit = when (kind) {
                        ChatAttachmentKind.VIDEO -> MAX_VIDEO_ATTACHMENT_BYTES
                        ChatAttachmentKind.AUDIO -> MAX_AUDIO_ATTACHMENT_BYTES
                        else -> null
                    }
                    if (limit != null && size != null && size > limit) {
                        toaster.show(
                            resources.getString(
                                R.string.chat_input_attachment_too_large,
                                resources.getString(if (kind == ChatAttachmentKind.VIDEO) R.string.video else R.string.audio),
                                size / (1024 * 1024),
                            ),
                            type = ToastType.Error,
                        )
                        return@forEach
                    }
                    val localUri = filesManager.createChatFilesByContents(listOf(uri)).firstOrNull()
                        ?: run {
                            toaster.show(
                                resources.getString(R.string.chat_input_file_read_failed, fileName),
                                type = ToastType.Error,
                            )
                            return@forEach
                        }

                    when (kind) {
                        ChatAttachmentKind.IMAGE -> attachments.add(UIMessagePart.Image(localUri.toString()))
                        ChatAttachmentKind.VIDEO -> attachments.add(UIMessagePart.Video(localUri.toString()))
                        ChatAttachmentKind.AUDIO -> attachments.add(UIMessagePart.Audio(localUri.toString()))
                        ChatAttachmentKind.DOCUMENT -> {
                            attachments.add(
                                UIMessagePart.Document(
                                    url = localUri.toString(),
                                    fileName = fileName,
                                    mime = mime,
                                )
                            )
                        }
                    }
                }

                if (attachments.isNotEmpty()) {
                    inputState.messageContent = inputState.messageContent + attachments
                    onAttachmentAdded()
                }
            }
        }

    return ChatAttachmentPickerActions(
        onTakePicture = onTakePicture,
        onPickVisualMedia = {
            visualMediaPickerLauncher.launch(
                PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                    .setOrderedSelection(true)
                    .build()
            )
        },
        onPickAudio = { audioPickerLauncher.launch("audio/*") },
        onPickFile = { filePickerLauncher.launch("*/*") },
    )
}

private data class PickedVisual(val uri: Uri, val name: String, val kind: ChatAttachmentKind)

private const val TAG = "ChatAttachmentPicker"
