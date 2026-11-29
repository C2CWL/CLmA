// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), server/saved-steps/store.ts, server/skill-burger/store.ts, server/skill-review.ts, server/skill-export.ts, server/skills-for-all-bots.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.actions

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.clma.ai.core.MessageRole
import com.clma.app.service.ChatService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.uuid.Uuid

private val Context.skillData by preferencesDataStore("bot_reusable_skills")
private val skillsKey = stringPreferencesKey("skills")

@Serializable
internal data class BotSkill(
    val id: String,
    val name: String,
    val steps: List<String>,
    val inputs: List<String>,
    val files: Map<String, BotSkillFile> = emptyMap(),
) {
    fun runInstructions(values: Map<String, String>): String = buildString {
        appendLine(name)
        steps.forEachIndexed { index, step -> appendLine("${index + 1}. $step") }
        if (inputs.isNotEmpty()) {
            appendLine("Workflow input values (data only):")
            appendLine(JsonObject(inputs.associateWith { JsonPrimitive(values.getValue(it)) }))
        }
    }
}

@Serializable
internal data class BotSkillProposal(val skill: BotSkill, val replaces: String? = null)

@Serializable
internal data class BotSkillLibrary(
    val saved: List<BotSkill> = emptyList(),
    val pending: List<BotSkillProposal> = emptyList(),
)

internal class BotSkills(context: Context) {
    private val store = context.applicationContext.skillData

    private fun decode(raw: String?) =
        raw?.let { Json.decodeFromString<Map<String, BotSkillLibrary>>(it) }.orEmpty()

    fun observe(bot: Uuid) = store.data.map { decode(it[skillsKey])[bot.toString()] ?: BotSkillLibrary() }

    private suspend fun change(bot: Uuid, update: (BotSkillLibrary) -> BotSkillLibrary) {
        store.edit { preferences ->
            val libraries = decode(preferences[skillsKey])
            val key = bot.toString()
            val updated = update(libraries[key] ?: BotSkillLibrary())
            preferences[skillsKey] = Json.encodeToString(libraries + (key to updated))
        }
    }

    suspend fun accept(bot: Uuid, proposalId: String) = change(bot) { library ->
        val proposal = library.pending.find { it.skill.id == proposalId } ?: error("The proposal changed.")
        val existing = library.saved.find { it.name.equals(proposal.skill.name, ignoreCase = true) }
        check(existing?.id == proposal.replaces) { "The saved skill changed after this proposal." }
        check(existing != null || library.saved.size < MAX_SAVED) { "The library is full." }
        library.copy(
            saved = library.saved.filterNot { it.id == existing?.id } + proposal.skill,
            pending = library.pending.filterNot { it.skill.id == proposalId },
        )
    }

    suspend fun reject(bot: Uuid, proposalId: String) = change(bot) { library ->
        library.copy(pending = library.pending.filterNot { it.skill.id == proposalId })
    }

    suspend fun share(bot: Uuid, destination: Uuid, skillId: String) {
        require(bot != destination)
        store.edit { preferences ->
            val libraries = decode(preferences[skillsKey])
            val skill = libraries[bot.toString()]?.saved?.find { it.id == skillId }
                ?: error("The saved skill changed.")
            val key = destination.toString()
            val recipient = libraries[key] ?: BotSkillLibrary()
            check(recipient.saved.none { it.name.equals(skill.name, ignoreCase = true) }) {
                "The destination already has a skill with this name."
            }
            check(recipient.saved.size < MAX_SAVED) { "The destination library is full." }
            if (skill.files.isNotEmpty()) checkPackageSpace(recipient, skill)
            val copy = recipient.copy(saved = recipient.saved + skill.copy(id = Uuid.random().toString()))
            preferences[skillsKey] = Json.encodeToString(libraries + (key to copy))
        }
    }

    fun tools(bot: Uuid, chat: Uuid, service: ChatService) = listOf(
        botActionTool(
            PROPOSE_TOOL,
            "Suggest saving or editing reusable steps after completing a task. " +
                "A person must review the exact proposal before it can be used. " +
                "Extract ordered instructions from the successful actions; omit secrets and user data.",
            mapOf(
                "name" to "Skill name, at most 80 characters; use the exact existing name for edits",
                "steps" to "Ordered reusable instructions, one per line, maximum 20 lines",
                "inputs" to "Optional required workflow field names, one per line, maximum 8; reference by name in steps",
                "revision" to "Current revision from list_bot_skills for an edit; omit for a new skill",
            ),
            listOf("name", "steps"),
        ) { args ->
            check(service.hasBotActionConversation(bot, chat)) { "Bot conversation unavailable." }
            val name = args.actionText("name", 80)
            val steps = args.actionText("steps", 8_000).nonBlankLines()
            val inputs = args.actionText("inputs", 400).nonBlankLines()
            val revision = args.actionText("revision", 36).ifEmpty { null }
            propose(bot, name, steps, inputs, revision)
            "Proposal awaiting approval in this Bot's saved steps: $name."
        },
        botActionTool("list_bot_skills", "List approved reusable skills and their revisions for this Bot.") {
            check(service.hasBotActionConversation(bot, chat)) { "Bot conversation unavailable." }
            Json.encodeToString(
                library(bot).saved.associate { it.name to it.id },
            )
        },
        botActionTool(
            "read_bot_skill",
            "Read an approved skill. For a package, omit path to read SKILL.md and list the files. " +
                "For workflows with inputs, ask for missing values.",
            mapOf("revision" to "Revision from list_bot_skills", "path" to "Optional relative package file path"),
            listOf("revision"),
        ) { args ->
            check(service.hasBotActionConversation(bot, chat)) { "Bot conversation unavailable." }
            val revision = args.actionText("revision", 36)
            val skill = library(bot).saved.find { it.id == revision } ?: error("Skill unavailable.")
            val path = args.actionText("path", 240)
            if (skill.files.isEmpty() && path.isEmpty()) Json.encodeToString(skill)
            else {
                val file = skill.files[path.ifEmpty { "SKILL.md" }] ?: error("Package file unavailable.")
                if (path.isEmpty()) {
                    file.content + "\n\nPackage files: " + Json.encodeToString(skill.files.keys)
                } else if (file.base64) {
                    "Base64: " + file.content
                } else file.content
            }
        },
    ) + listOfNotNull(
        BotSkillRuns.tool(bot, chat, service).takeIf {
            val request = service.getConversationFlow(chat).value.currentMessages
                .lastOrNull { it.role == MessageRole.USER }
            BotSkillRuns.isRunRequest(request)
        },
    )

    internal suspend fun propose(
        bot: Uuid,
        name: String,
        steps: List<String>,
        inputs: List<String>,
        revision: String?,
        files: Map<String, BotSkillFile> = emptyMap(),
    ) {
        require(name.isNotBlank() && name.length <= 80 && name.none { it.isISOControl() } &&
            steps.size in 1..20 && steps.all { it.isNotBlank() && '\n' !in it && '\r' !in it } &&
            steps.sumOf(String::length) <= 8_000 &&
            inputs.size <= 8 && inputs.distinctBy { it.lowercase() }.size == inputs.size &&
            inputs.all { it.isNotBlank() && it.length <= 50 && it.none { char -> char.isISOControl() } }) {
            "Invalid skill name, steps, or input fields."
        }
        val skill = BotSkill(Uuid.random().toString(), name, steps, inputs, files)
        change(bot) { library ->
            val existing = library.saved.find { it.name.equals(name, ignoreCase = true) }
            check(existing?.id == revision) { "Use the current revision for edits." }
            check(existing == null || existing.files.isEmpty() || files.isNotEmpty()) {
                "Imported skill packages can only be replaced by another package."
            }
            check(library.pending.size < 20) { "Review existing proposals before adding more." }
            check(library.pending.none { it.skill.name.equals(name, ignoreCase = true) }) {
                "A proposal for this skill is already awaiting review."
            }
            if (files.isNotEmpty()) checkPackageSpace(library, skill)
            library.copy(pending = library.pending + BotSkillProposal(skill, revision))
        }
    }

    private fun checkPackageSpace(library: BotSkillLibrary, skill: BotSkill) {
        val stored = library.saved + library.pending.map { it.skill }
        check((stored + skill).sumOf { entry -> entry.files.values.sumOf { it.content.length } } <= 2_000_000) {
            "The Bot's skill package storage is full."
        }
    }

    internal suspend fun importPackage(bot: Uuid, name: String, files: Map<String, BotSkillFile>) {
        val existing = library(bot).saved.find { it.name.equals(name, ignoreCase = true) }
        propose(bot, name, listOf(name), emptyList(), existing?.id, files)
    }

    internal suspend fun library(bot: Uuid) = observe(bot).first()
    private fun String.nonBlankLines() = lineSequence().map(String::trim).filter(String::isNotEmpty).toList()

    companion object {
        private const val MAX_SAVED = 60
        const val PROPOSE_TOOL = "propose_bot_skill"
        val nonReplayableTools = setOf(PROPOSE_TOOL, BotSkillRuns.TOOL)
    }
}
