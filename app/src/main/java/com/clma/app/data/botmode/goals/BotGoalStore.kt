// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/host/goal-cards.ts, server/host/one-on-one-goals.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.goals

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val Context.goalDataStore by preferencesDataStore("bot_goals")

@Serializable
internal enum class GoalStatus {
    WORKING, COMPLETED, BLOCKED, NEEDS_INPUT, LIMIT, STOPPED, INTERRUPTED, APPROVAL, UNAVAILABLE, TIMEOUT
}

@Serializable
internal data class BotGoalRun(
    val id: String,
    val goal: String,
    val coordinatorId: String,
    val coordinatorName: String,
    val status: GoalStatus = GoalStatus.WORKING,
    val turns: Int = 0,
    val detail: String = "",
    val conversationId: String? = null,
    val turnBotId: String? = null,
)

@Serializable
internal data class BotGoalRecord(val goal: String = "", val run: BotGoalRun? = null)

internal class BotGoalStore(context: Context) {
    private val store = context.applicationContext.goalDataStore
    private val json = Json { ignoreUnknownKeys = true }
    private fun key(scope: String) = stringPreferencesKey(scope)
    private fun decode(value: String?) = value?.let { json.decodeFromString<BotGoalRecord>(it) } ?: BotGoalRecord()

    fun observe(scope: String) = store.data.map { decode(it[key(scope)]) }

    suspend fun update(scope: String, transform: (BotGoalRecord) -> BotGoalRecord) {
        store.edit {
            val key = key(scope)
            it[key] = json.encodeToString(transform(decode(it[key])))
        }
    }
}
