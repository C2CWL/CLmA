// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/chat-apps.ts, server/local-apps/service.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.apps

import android.util.AtomicFile
import java.io.File
import kotlin.uuid.Uuid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val MAX_APP_BYTES = 512 * 1024

@Serializable
internal data class BotApp(
    val id: String,
    val conversation: String,
    val title: String,
    val pages: List<String>,
    val revision: Int = 1,
)

internal class BotAppStore(private val root: File) {
    private val mutex = Mutex()
    private val changes = MutableStateFlow(0L)
    val updates = changes.asStateFlow()

    suspend fun list(bot: Uuid): List<BotApp> = withContext(Dispatchers.IO) {
        mutex.withLock {
            dir(bot).listFiles { file -> file.name.endsWith(".json") }.orEmpty()
                .sortedByDescending { it.lastModified() }
                .mapNotNull { read(AtomicFile(it)) }
        }
    }

    suspend fun get(bot: Uuid, id: Uuid): BotApp? = withContext(Dispatchers.IO) {
        mutex.withLock { read(file(bot, id)) }
    }

    suspend fun save(
        bot: Uuid,
        conversation: Uuid,
        id: Uuid?,
        expectedRevision: Int?,
        title: String,
        html: String,
        eligible: () -> Boolean,
    ): BotApp = withContext(Dispatchers.IO) {
        mutex.withLock {
            check(eligible()) { "Apps are unavailable for this conversation" }
            require(title.isNotBlank() && title.length <= 120) { "Use a title of 1–120 characters" }
            require(html.isNotBlank() && html.encodeToByteArray().size <= MAX_APP_BYTES) {
                "Provide a self-contained HTML page up to 512 KiB"
            }
            val key = id ?: Uuid.random()
            val file = file(bot, key)
            val previous = if (id != null) {
                requireNotNull(read(file)) { "App not found" }.also {
                    require(it.conversation == conversation.toString()) { "Revise the app in its original conversation" }
                    require(it.revision == expectedRevision) { "App changed. Read the latest revision before saving." }
                }
            } else {
                require(dir(bot).listFiles { entry -> entry.name.endsWith(".json") }.orEmpty().size < 50) {
                    "This bot has reached its 50-app limit"
                }
                null
            }
            if (previous?.title == title && previous.pages.last() == html) return@withLock previous
            val app = BotApp(
                id = key.toString(),
                conversation = conversation.toString(),
                title = title,
                pages = (previous?.pages.orEmpty() + html).takeLast(5),
                revision = (previous?.revision ?: 0) + 1,
            )
            val stream = file.startWrite()
            try {
                stream.write(Json.encodeToString(app).encodeToByteArray())
                file.finishWrite(stream)
                changes.value++
            } catch (failure: Throwable) {
                file.failWrite(stream)
                throw failure
            }
            app
        }
    }

    private fun dir(bot: Uuid) = File(root, "bot-apps/$bot")
    private fun file(bot: Uuid, id: Uuid) = AtomicFile(File(dir(bot), "$id.json"))
    private fun read(file: AtomicFile): BotApp? =
        runCatching { Json.decodeFromString<BotApp>(file.readFully().decodeToString()) }.getOrNull()
}
