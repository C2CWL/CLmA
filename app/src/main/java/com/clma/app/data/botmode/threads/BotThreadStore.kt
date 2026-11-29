// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/main-thread.ts, server/thread-notes.ts, server/routes/threads.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.threads

import android.util.AtomicFile
import com.clma.app.data.model.Conversation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileNotFoundException
import kotlin.uuid.Uuid

@Serializable
internal data class BotThreadMetadata(
    val botId: String,
    val archivedAt: Long? = null,
    val openedByBot: Boolean = false,
    val notes: String = "",
)

@Serializable
internal data class BotThreadState(
    val threads: Map<String, BotThreadMetadata> = emptyMap(),
    val main: Map<String, String> = emptyMap(),
    val retentionDays: Map<String, Int> = emptyMap(),
) {
    fun metadata(botId: Uuid, id: Uuid): BotThreadMetadata? =
        threads[id.toString()]?.takeIf { it.botId == botId.toString() }

    fun isArchived(conversation: Conversation): Boolean =
        metadata(conversation.assistantId, conversation.id)?.archivedAt != null

    fun mainThread(botId: Uuid, conversations: List<Conversation>): Conversation? {
        val active = conversations.filter { it.assistantId == botId && it.isBotThread() && !isArchived(it) }
        val oldestFirst = compareBy<Conversation> { it.createAt }.thenBy { it.id.toString() }
        return active.find { it.id.toString() == main[botId.toString()] }
            ?: active.filterNot { metadata(botId, it.id)?.openedByBot == true }.minWithOrNull(oldestFirst)
            ?: active.minWithOrNull(oldestFirst)
    }
}

internal fun Conversation.isBotThread(): Boolean =
    parentConversationId == null && !isDelegatedConversation && !isTemporary &&
        !title.startsWith("[Scheduled]")

internal fun threadNotesFit(notes: String): Boolean =
    notes.toByteArray(Charsets.UTF_8).size <= 12_000 && notes.lineSequence().take(101).count() <= 100

internal fun archiveExpired(archivedAt: Long?, days: Int?, now: Long): Boolean =
    archivedAt != null && days != null && days in 1..3650 && archivedAt <= now - days * 86_400_000L

internal class BotThreadStore(filesDir: File) {
    private val file = AtomicFile(File(filesDir, "bot-threads.json"))
    private val mutex = Mutex()
    private val current = MutableStateFlow(BotThreadState())
    val state = current.asStateFlow()
    private var loaded = false

    // Keep reads, writes and decisions such as restore versus cleanup in the same critical section.
    suspend fun <T> transaction(block: suspend Transaction.() -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!loaded) {
                current.value = try {
                    Json.decodeFromString<BotThreadState>(file.readFully().decodeToString())
                } catch (e: FileNotFoundException) {
                    if (file.baseFile.exists()) throw e
                    BotThreadState()
                }
                loaded = true
            }
            Transaction().block()
        }
    }

    inner class Transaction {
        val snapshot: BotThreadState get() = current.value

        fun write(next: BotThreadState) {
            if (next == snapshot) return
            val stream = file.startWrite()
            try {
                stream.write(Json.encodeToString(next).encodeToByteArray())
                file.finishWrite(stream)
            } catch (e: Exception) {
                file.failWrite(stream)
                throw e
            }
            current.value = next
        }

        fun edit(botId: Uuid, id: Uuid, change: (BotThreadMetadata) -> BotThreadMetadata) {
            val metadata = snapshot.metadata(botId, id) ?: BotThreadMetadata(botId.toString())
            write(snapshot.copy(threads = snapshot.threads + (id.toString() to change(metadata))))
        }
    }
}
