// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/board/store.ts, server/board/host.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE).
// Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.board

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val Context.botBoardDataStore by preferencesDataStore(name = "bot_team_board")
private val boardKey = stringPreferencesKey("board")

@Serializable
private data class BoardDocument(val tasks: List<BoardTask> = emptyList())

internal class BotBoardStore(context: Context) {
    private val dataStore = context.applicationContext.botBoardDataStore
    private val json = Json { ignoreUnknownKeys = true }
    val tasks = dataStore.data.map { decode(it[boardKey]).tasks }.distinctUntilChanged()

    suspend fun mutate(transform: (List<BoardTask>) -> BoardTask): BoardTask =
        requireNotNull(edit(transform))

    suspend fun edit(transform: (List<BoardTask>) -> BoardTask?): BoardTask? {
        var changed: BoardTask? = null
        dataStore.edit { preferences ->
            val current = decode(preferences[boardKey])
            val task = transform(current.tasks) ?: return@edit
            changed = task
            val next = if (current.tasks.any { it.id == task.id }) {
                current.tasks.map { if (it.id == task.id) task else it }
            } else {
                current.tasks + task
            }
            preferences[boardKey] = json.encodeToString(BoardDocument(next))
        }
        return changed
    }

    private fun decode(raw: String?): BoardDocument =
        raw?.let { json.decodeFromString<BoardDocument>(it) } ?: BoardDocument()
}

internal fun List<BoardTask>.findBoardTask(id: String): BoardTask =
    requireNotNull(firstOrNull { it.id == id }) { "Task not found." }
