// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/data/engine.ts, src/components/data/data-format.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

internal data class BotDataSource(val name: String, val card: BotDataCard, val toolId: String? = null)

internal object BotDataFiles {
    private const val FILE_LIMIT = 1_500_000
    const val IMPORT_LIMIT = 16
    private val lock = Mutex()

    private fun store(context: Context, botId: String, conversationId: String) =
        AtomicFile(File(context.filesDir, "bot-data/$botId/$conversationId.json"))

    private fun read(file: AtomicFile): JsonArray = try {
        Json.parseToJsonElement(file.readFully().decodeToString()).jsonArray
    } catch (_: FileNotFoundException) {
        JsonArray(emptyList())
    }

    private fun sources(records: JsonArray) = records.mapIndexed { index, record ->
        BotDataSource("import_${index + 1}", requireNotNull(BotDataCard.parse(record)))
    }

    suspend fun load(context: Context, botId: String, conversationId: String): List<BotDataSource> =
        withContext(Dispatchers.IO) {
            lock.withLock { sources(read(store(context, botId, conversationId))) }
        }

    suspend fun importFile(
        context: Context,
        botId: String,
        conversationId: String,
        uri: Uri,
    ): List<BotDataSource> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val title = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()
        val content = requireNotNull(resolver.openInputStream(uri)).use { input ->
            val bytes = ByteArrayOutputStream()
            val buffer = ByteArray(8_192)
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                require(bytes.size() + count <= FILE_LIMIT)
                bytes.write(buffer, 0, count)
            }
            bytes.toByteArray().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
        }
        val record = BotDataFormats.parse(title, resolver.getType(uri), content)
        requireNotNull(BotDataCard.parse(record))

        lock.withLock {
            val file = store(context, botId, conversationId)
            val existing = read(file)
            check(existing.size < IMPORT_LIMIT)
            val updated = JsonArray(existing + listOf(record))
            val tables = sources(updated)
            val stream = file.startWrite()
            try {
                stream.write(updated.toString().encodeToByteArray())
                file.finishWrite(stream)
            } catch (error: Exception) {
                file.failWrite(stream)
                throw error
            }
            tables
        }
    }

    private fun exportDirectory(context: Context) = File(context.cacheDir, "data-exports")

    suspend fun saveCsv(context: Context, uri: Uri, stagedName: String) = withContext(Dispatchers.IO) {
        require(UUID.fromString(stagedName.removeSuffix(".csv")).toString() + ".csv" == stagedName)
        File(exportDirectory(context), stagedName).inputStream().use { input ->
            requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { output ->
                input.copyTo(output)
            }
        }
    }

    suspend fun stageCsv(context: Context, table: BotDataTable): File = withContext(Dispatchers.IO) {
        val directory = exportDirectory(context).apply { mkdirs() }
        val cutoff = System.currentTimeMillis() - 86_400_000
        directory.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
        File(directory, "${UUID.randomUUID()}.csv").apply { writeText(BotDataFormats.csv(table)) }
    }
}
