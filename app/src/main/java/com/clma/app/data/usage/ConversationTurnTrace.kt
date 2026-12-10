// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/usage-trace/spans.ts, server/usage-trace/recorder.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.usage

import android.content.Context
import android.os.SystemClock
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

@Serializable
internal data class ConversationTraceSpan(
    val name: String,
    val model: Boolean,
    val offsetMs: Long,
    val durationMs: Long,
    val interrupted: Boolean,
    val inputTokens: Int? = null,
    val outputTokens: Int? = null,
    val costUsd: Double? = null,
    val estimated: Boolean = false,
)

@Serializable
internal data class ConversationTraceRun(
    val startedAt: Long,
    val conversationId: String,
    val spans: List<ConversationTraceSpan>,
    val messageIds: Set<String> = emptySet(),
)

internal class ConversationTurnTrace(
    private val context: Context,
    private val botId: String,
    private val conversationId: String,
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<ConversationTurnTrace> {
        private const val RETAINED_RUNS = 50
        private val diskLock = Any()

        private fun directory(context: Context, botId: String): File =
            File(context.noBackupFilesDir, "bot-turn-traces/$botId")

        suspend fun list(context: Context, botId: String): List<ConversationTraceRun> =
            withContext(Dispatchers.IO) {
                synchronized(diskLock) {
                    directory(context, botId).listFiles().orEmpty()
                        .filter { it.extension == "json" }
                        .sortedByDescending { it.name }
                        .take(RETAINED_RUNS)
                        .mapNotNull { file ->
                            runCatching { Json.decodeFromString<ConversationTraceRun>(file.readText()) }.getOrNull()
                        }
                }
            }
    }

    private val startedAt = System.currentTimeMillis()
    private val origin = SystemClock.elapsedRealtime()
    private val spans = mutableListOf<ConversationTraceSpan>()

    fun start(): Long = SystemClock.elapsedRealtime()

    fun finish(
        name: String,
        model: Boolean,
        start: Long,
        interrupted: Boolean,
        inputTokens: Int? = null,
        outputTokens: Int? = null,
        costUsd: Double? = null,
        estimated: Boolean = false,
    ) {
        val span = ConversationTraceSpan(
            name, model, start - origin, SystemClock.elapsedRealtime() - start,
            interrupted, inputTokens, outputTokens, costUsd, estimated,
        )
        synchronized(spans) {
            if (spans.size < 512) spans.add(span)
        }
    }

    suspend fun save(messageIds: Set<String>) {
        val entries = synchronized(spans) { spans.sortedBy { it.offsetMs } }
        if (entries.isEmpty()) return
        withContext(NonCancellable + Dispatchers.IO) {
            runCatching {
                synchronized(diskLock) {
                    val directory = directory(context, botId)
                    check(directory.isDirectory || directory.mkdirs())
                    val file = AtomicFile(File(directory, "$startedAt-${UUID.randomUUID()}.json"))
                    val stream = file.startWrite()
                    try {
                        stream.write(Json.encodeToString(ConversationTraceRun(startedAt, conversationId, entries, messageIds)).toByteArray())
                        file.finishWrite(stream)
                    } catch (failure: Throwable) {
                        file.failWrite(stream)
                        throw failure
                    }
                    directory.listFiles().orEmpty()
                        .filter { it.extension == "json" }
                        .sortedByDescending { it.name }
                        .drop(RETAINED_RUNS)
                        .forEach { it.delete() }
                }
            }.onFailure { android.util.Log.w("ConversationTurnTrace", "Could not save run trace", it) }
        }
    }
}
