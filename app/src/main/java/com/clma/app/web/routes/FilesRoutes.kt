package com.clma.app.web.routes

import android.content.Context
import androidx.core.net.toUri
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.db.entity.ManagedFileEntity
import com.clma.app.data.files.FileFolders
import com.clma.app.data.files.FilesManager
import com.clma.app.data.files.saveUploadFromBytes
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.web.BadRequestException
import com.clma.app.web.NotFoundException
import com.clma.app.web.dto.UploadFilesResponseDto
import com.clma.app.web.dto.UploadedFileDto
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.server.application.ApplicationCall
import io.ktor.server.http.content.LocalFileContent
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondOutputStream
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import java.io.ByteArrayOutputStream
import java.io.File

private const val UPLOAD_SIZE_LIMIT = 20 * 1024 * 1024 // 20 MB per uploaded file

/** Folders below filesDir that the web UI may read files from. */
private val WEB_READABLE_FOLDERS = setOf(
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

    fun fileIdParam(raw: String?): Long {
        if (raw == null) throw BadRequestException("Missing file id")
        return raw.toLongOrNull() ?: throw BadRequestException("Invalid file id")
    }

    route("/files") {
        // POST /api/files/upload (multipart). Non-file form fields are ignored.
        post("/upload") {
            val saved = mutableListOf<UploadedFileDto>()
            val multipart = call.receiveMultipart()
            while (true) {
                val part = multipart.readPart() ?: break
                try {
                    if (part is PartData.FileItem) {
                        val name = part.originalFileName?.takeIf { it.isNotBlank() } ?: "file"
                        val mime = part.contentType?.toString() ?: "application/octet-stream"
                        val bytes = part.provider().readUpTo(UPLOAD_SIZE_LIMIT)
                        if (bytes.isEmpty()) throw BadRequestException("Uploaded file is empty")
                        val entity = filesManager.saveUploadFromBytes(
                            bytes = bytes,
                            displayName = uploadDisplayName(name),
                            mimeType = mime,
                        )
                        saved += entity.toUploadedDto(filesManager)
                    }
                } finally {
                    part.dispose()
                }
            }
            if (saved.isEmpty()) throw BadRequestException("No files uploaded")
            call.respond(HttpStatusCode.Created, UploadFilesResponseDto(files = saved))
        }

        // DELETE /api/files/{id}: only files in the upload folder can be deleted.
        delete("/{id}") {
            val id = fileIdParam(call.pathParameters["id"])
            val entity = filesManager.get(id)?.takeIf { it.folder == FileFolders.UPLOAD }
                ?: throw NotFoundException("File not found")
            val file = resolveWebFile(context.filesDir, entity.folder, entity.relativePath)
            access.requireLibrary(file, deleting = true)
            if (!filesManager.delete(id, deleteFromDisk = true)) throw NotFoundException("File not found")
            call.respond(HttpStatusCode.OK, mapOf("status" to "deleted"))
        }

        // GET /api/files/id/{id}
        get("/id/{id}") {
            val id = fileIdParam(call.pathParameters["id"])
            val entity = filesManager.get(id)?.takeIf { it.folder in WEB_READABLE_FOLDERS }
                ?: throw NotFoundException("File not found")
            val file = resolveWebFile(context.filesDir, entity.folder, entity.relativePath)
            access.requireLibrary(file)
            call.respondWebFile(file, entity.mimeType)
        }

        // GET /api/files/path/{path...}
        get("/path/{path...}") {
            val relativePath = call.pathParameters.getAll("path")?.joinToString("/")
                ?: throw BadRequestException("Missing file path")
            if (relativePath.contains("..") || relativePath.startsWith("/")) {
                throw BadRequestException("Invalid file path")
            }
            val folder = relativePath.substringBefore("/")
            if (folder !in WEB_READABLE_FOLDERS) throw NotFoundException("File not found")
            val file = resolveWebFile(context.filesDir, folder, relativePath)
            access.requireLibrary(file)

            // Stored file names are UUIDs, so prefer the MIME type recorded for the file.
            val recordedMime = filesManager.getByRelativePath(relativePath)?.mimeType
            val mime = if (!recordedMime.isNullOrBlank()) recordedMime else mimeFromExtension(file.extension)
            call.respondWebFile(file, mime)
        }
    }
}

// GET /api/assets/{path...}: files bundled in the app assets.
fun Route.assetsRoutes(context: Context) {
    route("/assets") {
        get("/{path...}") {
            val relativePath = call.pathParameters.getAll("path")?.joinToString("/")
                ?: throw BadRequestException("Missing asset path")
            if (relativePath.contains("..") || relativePath.startsWith("/")) {
                throw BadRequestException("Invalid asset path")
            }
            val contentType = assetContentType(relativePath.substringAfterLast('.').lowercase())
            try {
                val stream = context.assets.open(relativePath)
                call.setWebFileHeaders()
                call.respondOutputStream(contentType = ContentType.parse(safeWebFileContentType(contentType.toString()))) {
                    stream.use { it.copyTo(this) }
                }
            } catch (_: Exception) {
                throw NotFoundException("Asset not found: $relativePath")
            }
        }
    }
}

private suspend fun ByteReadChannel.readUpTo(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        val n = readAvailable(buffer, 0, buffer.size)
        if (n <= 0) break
        if (out.size() + n > limit) {
            throw BadRequestException("File too large: max ${limit / (1024 * 1024)} MB")
        }
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}

/** Keeps only the last path segment and drops control characters. */
internal fun uploadDisplayName(fileName: String): String =
    fileName.substringAfterLast('/').substringAfterLast('\\')
        .filterNot { it.code < 0x20 || it.code == 0x7F }
        .ifBlank { "file" }

private fun ManagedFileEntity.toUploadedDto(filesManager: FilesManager) = UploadedFileDto(
    id = id,
    url = filesManager.getFile(this).toUri().toString(),
    fileName = displayName,
    mime = mimeType,
    size = sizeBytes,
)

private val CODE_AND_TEXT_EXTENSIONS = setOf(
    "ini", "toml", "env",
    "go", "py", "rs", "java", "kt", "c", "cpp", "h", "cs", "rb", "php",
    "swift", "dart", "scala", "sh", "bash", "zsh", "js", "ts", "tsx",
    "jsx", "vue", "scss", "less", "sql", "graphql", "proto",
)

internal fun mimeFromExtension(extension: String): String =
    when (extension.lowercase()) {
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
        in CODE_AND_TEXT_EXTENSIONS -> ContentType.Text.Plain.toString()
        "mp4" -> ContentType("video", "mp4").toString()
        "webm" -> ContentType("video", "webm").toString()
        "mp3" -> ContentType.Audio.MPEG.toString()
        "wav" -> ContentType("audio", "wav").toString()
        "ogg" -> ContentType("audio", "ogg").toString()
        else -> ContentType.Application.OctetStream.toString()
    }

private fun assetContentType(extension: String): ContentType =
    when (extension) {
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

/** Only inert media may be served with its real type; anything else is sent as a download-ish binary. */
internal fun safeWebFileContentType(mime: String): String {
    val type = mime.substringBefore(';').trim().lowercase()
    val inert = type == "text/plain" || type in INLINE_SAFE_MEDIA_TYPES
    return if (inert) type else ContentType.Application.OctetStream.toString()
}

private val INLINE_SAFE_MEDIA_TYPES = setOf(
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
