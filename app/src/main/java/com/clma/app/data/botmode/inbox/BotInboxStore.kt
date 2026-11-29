// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/routes/threads.ts, server/host/person-waits.ts, server/routes/waits.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE).
// Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.inbox

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private val Context.inboxDataStore by preferencesDataStore(name = "bot_inbox")
private val inboxKey = stringPreferencesKey("inbox")

@Serializable
internal data class BotInboxState(
    val snoozes: Map<String, InboxSnooze> = emptyMap(),
    val followUps: Map<String, PersonFollowUp> = emptyMap(),
)

internal class BotInboxStore(context: Context) {
    private val dataStore = context.applicationContext.inboxDataStore
    val state = dataStore.data.map { decode(it[inboxKey]) }.distinctUntilChanged()

    suspend fun update(transform: (BotInboxState) -> BotInboxState) {
        dataStore.edit { preferences ->
            val current = decode(preferences[inboxKey])
            val next = transform(current)
            if (current != next) preferences[inboxKey] = Json.encodeToString(next)
        }
    }

    private fun decode(raw: String?): BotInboxState =
        raw?.let { Json.decodeFromString<BotInboxState>(it) } ?: BotInboxState()
}
