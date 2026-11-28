// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/routes/tasks.ts, src/components/RoomWorkingFolder.tsx
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.clma.ai.core.InputSchema
import com.clma.ai.core.Tool
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.datastore.BotWorkingFolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import java.io.InputStreamReader
import java.nio.charset.CharacterCodingException

internal const val BOT_WORKING_FOLDER_TOOL = "bot_working_folder"

internal fun createBotWorkingFolderTool(
    context: Context,
    folder: BotWorkingFolder,
    currentFolder: () -> BotWorkingFolder?,
): Tool = Tool(
    name = BOT_WORKING_FOLDER_TOOL,
    description = "List a directory or read a UTF-8 text file in this conversation's working folder. " +
        "Use a relative path, or omit path to list the root. Use next_offset to continue.",
    parameters = {
        InputSchema.Obj(properties = buildJsonObject {
            put("path", buildJsonObject { put("type", "string") })
            put("offset", buildJsonObject {
                put("type", "integer")
                put("minimum", 0)
                put("maximum", 1_000_000)
            })
        })
    },
    execute = { input ->
        val args = input as? JsonObject
        val pathValue = args?.get("path")
        val path = when {
            pathValue == null -> emptyList()
            pathValue is JsonPrimitive && pathValue.isString -> workingFolderPath(pathValue.content)
            else -> null
        }
        val offsetValue = args?.get("offset")
        val offset = if (offsetValue == null) 0 else
            (offsetValue as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull

        val result = withContext(Dispatchers.IO) {
            when {
                args == null || path == null || offset == null || offset !in 0..1_000_000 -> folderError("Invalid relative path or offset")
                currentFolder() != folder -> folderError("The working folder changed. Start a new turn.")
                else -> readWorkingFolder(context, folder, path, offset)
            }
        }
        listOf(UIMessagePart.Text(result.toString()))
    },
)

private fun readWorkingFolder(
    context: Context,
    folder: BotWorkingFolder,
    path: List<String>,
    offset: Int,
): JsonObject = runCatching {
    val uri = Uri.parse(folder.uri)
    val resolver = context.contentResolver
    if (resolver.persistedUriPermissions.none { it.uri == uri && it.isReadPermission }) {
        return folderError("Working folder permission is unavailable. Ask the user to choose it again.")
    }
    var document = DocumentFile.fromTreeUri(context, uri)
        ?: return folderError("Working folder is unavailable")
    for (segment in path) {
        if (!document.isDirectory) return folderError("Directory not found")
        document = document.findFile(segment) ?: return folderError("Path not found")
    }
    if (!document.canRead()) return folderError("Path is unavailable")
    if (document.isDirectory) {
        val entries = document.listFiles().sortedBy { it.name.orEmpty() }
        val page = entries.drop(offset).take(100)
        buildJsonObject {
            put("entries", buildJsonArray {
                page.forEach { file ->
                    add(buildJsonObject {
                        put("name", file.name.orEmpty())
                        put("directory", file.isDirectory)
                    })
                }
            })
            if (offset + page.size < entries.size) put("next_offset", offset + page.size)
        }
    } else {
        val input = resolver.openInputStream(document.uri) ?: return folderError("File is unavailable")
        InputStreamReader(input, Charsets.UTF_8.newDecoder()).buffered().use { reader ->
            // Reader.skip may return fewer characters than requested.
            var remaining = offset.toLong()
            while (remaining > 0) {
                val skipped = reader.skip(remaining)
                if (skipped == 0L) break
                remaining -= skipped
            }
            val text = StringBuilder()
            repeat(8_001) {
                val char = reader.read()
                if (char < 0) return@use buildJsonObject { put("text", text.toString()) }
                if (char == 0) return folderError("File is not UTF-8 text")
                text.append(char.toChar())
            }
            val pageLength = if (text[7_999].isHighSurrogate()) 7_999 else 8_000
            buildJsonObject {
                put("text", text.substring(0, pageLength))
                put("next_offset", offset + pageLength)
            }
        }
    }
}.getOrElse { error ->
    if (error is CharacterCodingException) folderError("File is not UTF-8 text")
    else folderError("Could not read the working folder")
}

private fun folderError(message: String): JsonObject = buildJsonObject { put("error", message) }
