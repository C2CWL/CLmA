package com.clma.app.data.botmode.settings

import com.clma.app.data.ai.tools.RetiredChatToolIds
import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import androidx.datastore.preferences.core.Preferences
import kotlinx.serialization.json.Json

private val Context.botSettingsDataStore by preferencesDataStore(name = "bot_mode_settings")
private val Context.botProfilesDataStore by preferencesDataStore(name = "bot_profiles")
private val documentKey = stringPreferencesKey("settings")

class BotModeSettingsStore(context: Context) {
    private val dataStore = context.applicationContext.botSettingsDataStore
    val settings: Flow<BotModeSettings> = dataStore.data
        .map { BotSettingsCodec.decodeSettings(it[documentKey]) }.distinctUntilChanged()

    suspend fun update(transform: (BotModeSettings) -> BotModeSettings) {
        dataStore.edit { preferences ->
            val previous = BotSettingsCodec.decodeSettings(preferences[documentKey])
            val next = transform(previous)
            if (next != previous) preferences[documentKey] = BotSettingsCodec.encodeSettings(next)
        }
    }
}

class BotProfileStore(context: Context) {
    private val dataStore = context.applicationContext.botProfilesDataStore
    val profiles: Flow<Map<String, BotProfile>> = dataStore.data
        .map { BotSettingsCodec.decodeProfiles(it[documentKey]) }.distinctUntilChanged()

    suspend fun profile(botId: String): BotProfile = profiles.first()[botId] ?: BotProfile()

    suspend fun update(botId: String, transform: (BotProfile) -> BotProfile) {
        dataStore.edit { preferences ->
            val previous = BotSettingsCodec.decodeProfiles(preferences[documentKey])
            val current = previous[botId] ?: BotProfile()
            val next = transform(current)
            require(next.soul.length <= BOT_SOUL_MAX_LENGTH)
            require(next.description.length <= BOT_DESCRIPTION_MAX_LENGTH)
            require(next.alwaysAllow.size <= BOT_ALWAYS_ALLOW_MAX)
            require(next.reportsTo != botId)
            val updated = withBotProfile(previous, botId, next)
            if (updated != previous) preferences[documentKey] = BotSettingsCodec.encodeProfiles(updated)
            if (current.profileText() != next.profileText()) {
                val key = changesKey(botId)
                preferences[key] = Json.encodeToString(
                    changes(preferences, botId).record(ProfileChange(current.profileText(), next.profileText())),
                )
            }
        }
    }

    private fun changesKey(botId: String) = stringPreferencesKey("profile_changes_$botId")

    private fun changes(preferences: Preferences, botId: String): ProfileChanges =
        preferences[changesKey(botId)]?.let { Json.decodeFromString<ProfileChanges>(it) } ?: ProfileChanges()

    internal fun observeChanges(botId: String) =
        dataStore.data.map { changes(it, botId) }.distinctUntilChanged()

    internal suspend fun propose(botId: String, soul: String?, description: String?, reason: String): String {
        require(reason.isNotBlank() && reason.length <= 500) { "Provide a reason of up to 500 characters." }
        require(soul == null || soul.length <= BOT_SOUL_MAX_LENGTH) { "Role instructions are too long." }
        require(description == null || description.length <= BOT_DESCRIPTION_MAX_LENGTH) { "Description is too long." }
        var id = ""
        dataStore.edit { preferences ->
            val before = (BotSettingsCodec.decodeProfiles(preferences[documentKey])[botId] ?: BotProfile()).profileText()
            val after = ProfileText(soul ?: before.soul, description ?: before.description)
            require(before != after) { "Provide at least one changed field." }
            val state = changes(preferences, botId)
            val existing = state.proposals.firstOrNull { it.after == after && it.baseVersion == state.version }
            if (existing != null) {
                id = existing.id
                return@edit
            }
            require(state.proposals.size < 8) { "The owner must review existing proposals first." }
            val proposal = ProfileChange(before, after, reason.trim(), state.version)
            id = proposal.id
            preferences[changesKey(botId)] = Json.encodeToString(state.copy(proposals = listOf(proposal) + state.proposals))
        }
        return id
    }

    internal suspend fun resolve(botId: String, id: String, action: ProfileAction): Boolean {
        var changed = false
        dataStore.edit { preferences ->
            val state = changes(preferences, botId)
            val profiles = BotSettingsCodec.decodeProfiles(preferences[documentKey])
            val current = profiles[botId] ?: BotProfile()
            val change = if (action == ProfileAction.UNDO) state.history.firstOrNull()
                else state.proposals.find { it.id == id }
            if (change?.id != id) return@edit
            val next = when (action) {
                ProfileAction.DISMISS -> state.copy(proposals = state.proposals.filterNot { it.id == id })
                ProfileAction.APPROVE -> {
                    if (state.version != change.baseVersion || current.profileText() != change.before) return@edit
                    preferences[documentKey] = BotSettingsCodec.encodeProfiles(profiles + (botId to change.after.applyTo(current)))
                    state.copy(proposals = state.proposals.filterNot { it.id == id }).record(
                        ProfileChange(change.before, change.after, change.reason, kind = ProfileChangeKind.APPROVED),
                    )
                }
                ProfileAction.UNDO -> {
                    if (change.kind != ProfileChangeKind.APPROVED || current.profileText() != change.after) return@edit
                    preferences[documentKey] = BotSettingsCodec.encodeProfiles(profiles + (botId to change.before.applyTo(current)))
                    state.record(ProfileChange(change.after, change.before, kind = ProfileChangeKind.UNDO))
                }
            }
            preferences[changesKey(botId)] = Json.encodeToString(next)
            changed = true
        }
        return changed
    }

    suspend fun allow(botId: String, toolName: String): Boolean {
        var accepted = false
        update(botId) { profile ->
            val next = withAlwaysAllowTool(profile.alwaysAllow, toolName)
            accepted = next != null
            if (next == null) profile else profile.copy(alwaysAllow = next)
        }
        return accepted
    }
}

// A settings read failure must not turn a completed generation or routine into a failed run.
internal suspend fun BotModeSettingsStore.notificationSettings(): BotModeSettings =
    try {
        settings.first()
    } catch (e: java.io.IOException) {
        android.util.Log.w("BotModeSettingsStore", "Could not read notification settings", e)
        BotModeSettings(
            notifyReplies = false,
            notifyRoutineResults = false,
            notifyApprovals = false,
            notifyFailures = false,
        )
    }

internal fun requiresBotToolConsent(toolName: String): Boolean =
    RetiredChatToolIds.requiresHistoricalConfirmation(toolName) ||
    com.clma.app.connectors.ConnectorWriteApproval.requiresApproval(toolName) ||
        toolName in com.clma.app.data.ai.tools.ToolApprovalDefaults.NO_ALWAYS_ALLOW

internal fun com.clma.ai.ui.UIMessagePart.Tool.canGrantForBot(): Boolean =
    !BotToolNames.asksHuman(toolName) && !BotToolNames.isOutbound(toolName) && !requiresBotToolConsent(toolName) &&
        !com.clma.app.data.ai.tools.HardlineCommandGuard.requiresSshPowerApproval(toolName, input)
