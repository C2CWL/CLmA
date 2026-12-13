package com.clma.app.web.routes

import androidx.core.net.toUri
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.assistant.activeLibraryScope
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.files.FileFolders
import com.clma.app.data.files.FilesManager
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.web.NotFoundException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

internal class WebFileAccess(
    private val filesManager: FilesManager,
    private val filesDir: File,
    private val conversationRepo: ConversationRepository,
    private val settingsStore: SettingsStore,
) {
    suspend fun requireLibrary(file: File, deleting: Boolean = false) {
        val owners = conversationRepo.getFileReferenceAssistantIds(file.toUri().toString())
        val scope = settingsStore.settingsFlow.first { !it.init }.activeLibraryScope()
        if (owners.isNotEmpty() && (owners.none(scope::allows) || (deleting && !owners.all(scope::allows)))) {
            throw NotFoundException("File not found")
        }
    }

    suspend fun resolveUpload(id: Long): UIMessagePart = withContext(Dispatchers.IO) {
        val entity = filesManager.get(id)?.takeIf { it.folder == FileFolders.UPLOAD }
            ?: throw NotFoundException("Attachment not found")
        val file = resolveWebFile(filesDir, FileFolders.UPLOAD, entity.relativePath)
        requireLibrary(file)
        val uri = file.toUri().toString()
        val metadata = buildJsonObject { put("fileId", entity.id) }
        when (entity.mimeType.substringBefore('/').lowercase()) {
            "image" -> UIMessagePart.Image(uri, metadata)
            "video" -> UIMessagePart.Video(uri, metadata)
            "audio" -> UIMessagePart.Audio(uri, metadata)
            else -> UIMessagePart.Document(uri, entity.displayName, entity.mimeType, metadata)
        }
    }
}

/** Check the root too: a symlinked upload directory is not the upload trust boundary. */
internal fun resolveWebFile(filesDir: File, folder: String, relativePath: String): File {
    val root = File(filesDir.canonicalFile, folder)
    val file = File(filesDir, relativePath).canonicalFile
    if (root.canonicalFile != root || !file.toPath().startsWith(root.toPath()) || !file.isFile) {
        throw NotFoundException("File not found")
    }
    return file
}
