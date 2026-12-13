package com.clma.app.web.routes

import android.content.Context
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.repository.ConversationRepository
import androidx.core.net.toUri
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.server.http.content.LocalFileContent
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondOutputStream
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.utils.io.readAvailable
import com.clma.app.data.db.entity.ManagedFileEntity
import com.clma.app.data.files.FileFolders
import com.clma.app.data.files.FilesManager
import com.clma.app.data.files.saveUploadFromBytes
import com.clma.app.web.BadRequestException
import com.clma.app.web.NotFoundException
import com.clma.app.web.dto.UploadFilesResponseDto
import com.clma.app.web.dto.UploadedFileDto
import java.io.ByteArrayOutputStream
import java.io.File

private const val MAX_UPLOAD_FILE_SIZE_BYTES = 20 * 1024 * 1024 // 20 MB

private val ALLOWED_RELATIVE_PATH_ROOT_FOLDERS = setOf(
    FileFolders.UPLOAD,
    FileFolders.IMAGES,
    FileFolders.VIDEOS,
    FileFolders.SKILLS,
    FileFolders.FONTS,
    FileFolders.TOOL_OUTPUTS,
)

fun Route.filesRoutes(
    filesManager: FilesManager,
    context: Context,
    conversationRepo: ConversationRepository,
    settingsStore: SettingsStore,
) {
    val access = WebFileAccess(filesManager, context.filesDir, conversationRepo, settingsStore)
    route("/files") {
        // POST /api/files/upload - Upload files
        post("/upload") {
            val multipart = call.receiveMultipart()
            val uploadedFiles = mutableListOf<UploadedFileDto>()

            while (true) {
                val part = multipart.readPart() ?: break
                try {
                    when (part) {
                        is PartData.FileItem -> {
                            val originalFileName = part.originalFileName
                                ?.takeIf { it.isNotBlank() }
                                ?: "file"
                            val displayName = sanitizeDisplayName(originalFileName)
                            val mimeType = part.contentType?.toString() ?: "application/octet-stream"
                            val bytes = readPartBytes(part, MAX_UPLOAD_FILE_SIZE_BYTES)
                            if (bytes.isEmpty()) {
                                throw BadRequestException("Uploaded file is empty")
                            }

                            val entity = filesManager.saveUploadFromBytes(
                                bytes = bytes,
                                displayName = displayName,
                                mimeType = mimeType,
                            )
                            uploadedFiles.add(entity.toUploadedFileDto(filesManager))
                        }

                        else -> {
                            // Ignore non-file fields.
                        }
                    }
                } finally {
                    part.dispose()
                }
            }

            if (uploadedFiles.isEmpty()) {
                throw BadRequestException("No files uploaded")
            }

            call.respond(
                status = HttpStatusCode.Created,
                message = UploadFilesResponseDto(files = uploadedFiles)
            )
        }

        // DELETE /api/files/{id} - Delete uploaded file
        delete("/{id}") {
            val idParam = call.pathParameters["id"]
                ?: throw BadRequestException("Missing file id")
            val id = idParam.toLongOrNull()
                ?: throw BadRequestException("Invalid file id")

            val entity = filesManager.get(id) ?: throw NotFoundException("File not found")
            if (entity.folder != FileFolders.UPLOAD) throw NotFoundException("File not found")
            val file = resolveWebFile(context.filesDir, entity.folder, entity.relativePath)
            access.requireLibrary(file, deleting = true)
            val deleted = filesManager.delete(id, deleteFromDisk = true)
            if (!deleted) {
                throw NotFoundException("File not found")
            }

            call.respond(HttpStatusCode.OK, mapOf("status" to "deleted"))
        }

        // GET /api/files/id/{id} - Get file by ID
        get("/id/{id}") {
            val idParam = call.pathParameters["id"]
                ?: throw BadRequestException("Missing file id")
            val id = idParam.toLongOrNull()
                ?: throw BadRequestException("Invalid file id")

            val entity = filesManager.get(id)
                ?: throw NotFoundException("File not found")

            if (entity.folder !in ALLOWED_RELATIVE_PATH_ROOT_FOLDERS) throw NotFoundException("File not found")
            val file = resolveWebFile(context.filesDir, entity.folder, entity.relativePath)
            access.requireLibrary(file)
            call.respondWebFile(file, entity.mimeType)
        }

        // GET /api/files/path/{...} - Get file by relative path
        get("/path/{path...}") {
            val relativePath = call.pathParameters.getAll("path")?.joinToString("/")
                ?: throw BadRequestException("Missing file path")

            // Validate path to prevent directory traversal attacks
            if (relativePath.contains("..") || relativePath.startsWith("/")) {
                throw BadRequestException("Invalid file path")
            }

            val rootFolder = relativePath.substringBefore("/")
            if (rootFolder !in ALLOWED_RELATIVE_PATH_ROOT_FOLDERS) throw NotFoundException("File not found")
            val file = resolveWebFile(context.filesDir, rootFolder, relativePath)
            access.requireLibrary(file)

            // Use managed file MIME type first because on-disk file names are UUID-only.
            val managedFileMime = filesManager.getByRelativePath(relativePath)?.mimeType
            val contentType = if (!managedFileMime.isNullOrBlank()) {
                managedFileMime
            } else {
                when (file.extension.lowercase()) {
                    "jpg", "jpeg" -> ContentType.Image.JPEG.toString()
                    "png" -> ContentType.Image.PNG.toString()
                    "gif" -> ContentType.Image.GIF.toString()
                    "webp" -> ContentType("image", "webp").toString()
                    "svg" -> ContentType.Image.SVG.toString()
                    "pdf" -> ContentType.Application.Pdf.toString()
                    "json" -> ContentType.Application.Json.toString()
                    "txt", "log", "conf", "config", "diff", "patch" -> ContentType.Text.Plain.toString()
                    "md" -> ContentType("text", "markdown").toString()
                    "html", "htm" -> ContentType.Text.Html.toString()
                    "css" -> ContentType.Text.CSS.toString()
                    "xml" -> ContentType.Text.Xml.toString()
                    "csv" -> ContentType.Text.CSV.toString()
                    "yml", "yaml" -> ContentType("text", "yaml").toString()
                    "ini", "toml", "env" -> ContentType.Text.Plain.toString()
                    "go", "py", "rs", "java", "kt", "c", "cpp", "h", "cs", "rb", "php",
                    "swift", "dart", "scala", "sh", "bash", "zsh", "js", "ts", "tsx",
                    "jsx", "vue", "scss", "less", "sql", "graphql", "proto" -> ContentType.Text.Plain.toString()
                    "mp4" -> ContentType("video", "mp4").toString()
                    "webm" -> ContentType("video", "webm").toString()
                    "mp3" -> ContentType.Audio.MPEG.toString()
                    "wav" -> ContentType("audio", "wav").toString()
                    "ogg" -> ContentType("audio", "ogg").toString()
                    else -> ContentType.Application.OctetStream.toString()
                }
            }

            call.respondWebFile(file, contentType)
        }
    }
}

// GET /api/assets/{...} - Get file from app assets
fun Route.assetsRoutes(context: Context) {
    route("/assets") {
        get("/{path...}") {
            val relativePath = call.pathParameters.getAll("path")?.joinToString("/")
                ?: throw BadRequestException("Missing asset path")

            if (relativePath.contains("..") || relativePath.startsWith("/")) {
                throw BadRequestException("Invalid asset path")
            }

            val contentType = when (relativePath.substringAfterLast('.').lowercase()) {
                "jpg", "jpeg" -> ContentType.Image.JPEG
                "png" -> ContentType.Image.PNG
                "gif" -> ContentType.Image.GIF
                "webp" -> ContentType("image", "webp")
                "svg" -> ContentType.Image.SVG
                "json" -> ContentType.Application.Json
                "html" -> ContentType.Text.Html
                "txt" -> ContentType.Text.Plain
                else -> ContentType.Application.OctetStream
            }

            try {
                val inputStream = context.assets.open(relativePath)
                call.setWebFileHeaders()
                call.respondOutputStream(contentType = ContentType.parse(safeWebFileContentType(contentType.toString()))) {
                    inputStream.use { it.copyTo(this) }
                }
            } catch (_: Exception) {
                throw NotFoundException("Asset not found: $relativePath")
            }
        }
    }
}

private suspend fun readPartBytes(part: PartData.FileItem, maxBytes: Int): ByteArray {
    val input = part.provider()
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var totalBytes = 0

    while (true) {
        val read = input.readAvailable(buffer, 0, buffer.size)
        if (read <= 0) break

        totalBytes += read
        if (totalBytes > maxBytes) {
            throw BadRequestException("File too large: max ${maxBytes / (1024 * 1024)} MB")
        }

        output.write(buffer, 0, read)
    }

    return output.toByteArray()
}

private fun sanitizeDisplayName(fileName: String): String {
    val normalized = fileName.substringAfterLast('/').substringAfterLast('\\')
    return normalized
        .replace(Regex("[\\u0000-\\u001F\\u007F]"), "")
        .ifBlank { "file" }
}

private fun ManagedFileEntity.toUploadedFileDto(filesManager: FilesManager) = UploadedFileDto(
    id = id,
    url = filesManager.getFile(this).toUri().toString(),
    fileName = displayName,
    mime = mimeType,
    size = sizeBytes,
)

// Only permit inert media to be rendered inline or re-created as a same-origin blob.
internal fun safeWebFileContentType(mime: String): String {
    val type = mime.substringBefore(';').trim().lowercase()
    return when {
        type in safeWebMediaTypes || type == "text/plain" -> type
        else -> ContentType.Application.OctetStream.toString()
    }
}

private val safeWebMediaTypes = setOf(
    "image/png", "image/jpeg", "image/gif", "image/webp", "image/bmp", "image/avif", "image/x-icon", "image/vnd.microsoft.icon",
    "audio/mpeg", "audio/mp4", "audio/aac", "audio/wav", "audio/x-wav", "audio/ogg", "audio/flac", "audio/webm",
    "video/mp4", "video/webm", "video/quicktime", "video/ogg", "video/x-matroska",
)

private fun ApplicationCall.setWebFileHeaders() {
    response.header(HttpHeaders.CacheControl, "no-store")
    response.header("X-Content-Type-Options", "nosniff")
    response.header("Content-Security-Policy", "sandbox; default-src 'none'")
}

private suspend fun ApplicationCall.respondWebFile(file: File, mime: String) {
    setWebFileHeaders()
    respond(LocalFileContent(file, ContentType.parse(safeWebFileContentType(mime))))
}
