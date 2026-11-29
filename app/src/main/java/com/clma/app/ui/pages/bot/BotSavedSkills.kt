// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/SkillRequestPreview.tsx
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE).
// Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.ai.ui.UIMessagePart
import com.clma.app.R
import com.clma.app.data.botmode.actions.BotSkill
import com.clma.app.data.botmode.actions.BotSkillLibrary
import com.clma.app.data.botmode.actions.BotSkillPackages
import com.clma.app.data.botmode.actions.BotSkillRuns
import com.clma.app.data.botmode.actions.BotSkills
import com.clma.app.data.model.Assistant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.IOException
import kotlin.uuid.Uuid

@Composable
internal fun BotSavedSkills(
    bot: Assistant,
    chat: Uuid,
    recipients: List<Assistant>,
    canDistil: Boolean,
    canRun: Boolean,
    onRun: (UIMessagePart.Text) -> Unit,
) {
    val context = LocalContext.current
    val skills = remember(context) { BotSkills(context) }
    val library by remember(skills, bot.id) { skills.observe(bot.id) }
        .collectAsStateWithLifecycle(initialValue = BotSkillLibrary())
    val scope = rememberCoroutineScope()
    var open by rememberSaveable(bot.id.toString(), chat.toString()) { mutableStateOf(false) }
    var selectedId by rememberSaveable(bot.id.toString()) { mutableStateOf<String?>(null) }
    var sharing by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Int?>(null) }
    var importing by remember { mutableStateOf(false) }
    var export by rememberSaveable { mutableStateOf<String?>(null) }

    fun update(success: Int, action: suspend () -> Unit) {
        scope.launch {
            feedback = try {
                action()
                success
            } catch (_: IOException) {
                R.string.bot_skills_error
            } catch (_: IllegalStateException) {
                R.string.bot_skills_conflict
            } catch (_: SecurityException) {
                R.string.bot_skills_error
            }
        }
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val payload = export
        export = null
        if (uri != null && payload != null) {
            update(R.string.bot_skills_exported) {
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openOutputStream(uri) ?: throw IOException()
                    stream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                }
            }
        }
    }

    fun importPackage(uri: Uri?, folder: Boolean) {
        if (uri == null || importing) return
        importing = true
        scope.launch {
            try {
                val (name, files) = withContext(Dispatchers.IO) { BotSkillPackages(context).read(uri, folder) }
                skills.importPackage(bot.id, name, files)
                feedback = R.string.bot_skill_package_queued
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                feedback = R.string.bot_skill_package_error
            } finally {
                importing = false
            }
        }
    }

    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { importPackage(it, false) }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { importPackage(it, true) }

    TextButton(onClick = {
        selectedId = null
        sharing = false
        feedback = null
        open = true
    }) {
        Text(stringResource(R.string.bot_skills_title))
    }
    if (!open) return

    val draft = library.pending.find { it.skill.id == selectedId }
    val selected = draft?.skill ?: library.saved.find { it.id == selectedId }
    val oldSkill = library.saved.find { it.id == draft?.replaces }
    val values = remember(selected?.id) { mutableStateMapOf<String, String>() }
    val distilPrompt = stringResource(R.string.bot_skills_distil_prompt)
    val close = { open = false }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(selected?.name ?: stringResource(R.string.bot_skills_title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (selected == null) {
                    TextButton(enabled = canDistil, onClick = { close(); onRun(UIMessagePart.Text(distilPrompt)) }) {
                        Text(stringResource(R.string.bot_skills_distil))
                    }
                    TextButton(enabled = !importing, onClick = { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }) {
                        Text(stringResource(R.string.bot_skill_package_zip))
                    }
                    TextButton(enabled = !importing, onClick = { folderPicker.launch(null) }) {
                        Text(stringResource(R.string.bot_skill_package_folder))
                    }
                    if (library.pending.isNotEmpty()) {
                        Text(stringResource(R.string.bot_skills_pending), style = MaterialTheme.typography.titleSmall)
                        library.pending.forEach { proposal ->
                            TextButton(onClick = { selectedId = proposal.skill.id; feedback = null }) {
                                Text(proposal.skill.name)
                            }
                        }
                    }
                    if (library.saved.isEmpty()) Text(stringResource(R.string.bot_skills_empty))
                    library.saved.forEach { skill ->
                        TextButton(onClick = { selectedId = skill.id; feedback = null }) { Text(skill.name) }
                    }
                } else {
                    if (oldSkill != null) {
                        Text(stringResource(R.string.bot_skills_previous), style = MaterialTheme.typography.titleSmall)
                        SkillSteps(oldSkill)
                    }
                    if (draft != null) {
                        Text(stringResource(R.string.bot_skills_proposed), style = MaterialTheme.typography.titleSmall)
                    }
                    if (draft != null && selected.files.isNotEmpty()) {
                        Text(stringResource(R.string.bot_skill_package_review))
                    }
                    SkillSteps(selected)
                    if (draft != null) {
                        TextButton(onClick = {
                            update(R.string.bot_skills_rejected) { skills.reject(bot.id, selected.id) }
                        }) { Text(stringResource(R.string.bot_skills_reject)) }
                    } else {
                        selected.inputs.forEach { field ->
                            OutlinedTextField(
                                value = values[field].orEmpty(),
                                onValueChange = { if (it.length <= 1_000) values[field] = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text(field) },
                            )
                        }
                        TextButton(onClick = {
                            export = Json.encodeToString(selected)
                            exporter.launch("bot-skill.json")
                        }) { Text(stringResource(R.string.bot_skills_export)) }
                        if (recipients.isNotEmpty()) {
                            TextButton(onClick = { sharing = !sharing }) {
                                Text(stringResource(R.string.bot_skills_share))
                            }
                        }
                        if (sharing) recipients.forEach { destination ->
                            TextButton(onClick = {
                                sharing = false
                                update(R.string.bot_skills_shared) { skills.share(bot.id, destination.id, selected.id) }
                            }) {
                                Text(destination.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) })
                            }
                        }
                    }
                }
                feedback?.let { Text(stringResource(it)) }
            }
        },
        dismissButton = {
            TextButton(onClick = {
                if (selected != null) {
                    selectedId = null
                    sharing = false
                    feedback = null
                } else close()
            }) { Text(stringResource(if (selected != null) R.string.back else R.string.bot_skills_close)) }
        },
        confirmButton = {
            if (draft != null) {
                TextButton(onClick = {
                    update(R.string.bot_skills_accepted) { skills.accept(bot.id, draft.skill.id) }
                }) { Text(stringResource(R.string.bot_skills_accept)) }
            } else if (selected != null) {
                val prefix = listOfNotNull(
                    stringResource(R.string.bot_skills_run_prompt),
                    stringResource(R.string.bot_skill_run_prompt),
                    if (selected.files.isNotEmpty()) {
                        stringResource(R.string.bot_skill_package_run_prompt, selected.id)
                    } else null,
                ).joinToString("\n")
                TextButton(
                    enabled = canRun && selected.inputs.all { !values[it].isNullOrBlank() },
                    onClick = { close(); onRun(BotSkillRuns.request(prefix, selected, values)) },
                ) { Text(stringResource(R.string.bot_skills_run)) }
            }
        },
    )
}

@Composable
private fun SkillSteps(skill: BotSkill) {
    if (skill.files.isEmpty()) {
        skill.steps.forEachIndexed { index, step -> Text("${index + 1}. $step") }
    }
    skill.files.forEach { (path, file) ->
        Text(path, style = MaterialTheme.typography.titleSmall)
        var expanded by remember(skill.id, path) { mutableStateOf(path == "SKILL.md") }
        if (file.base64) Text(stringResource(R.string.bot_skill_package_binary))
        if (path != "SKILL.md") {
            TextButton(onClick = { expanded = !expanded }) {
                Text(stringResource(if (expanded) R.string.bot_skill_package_hide_file else R.string.bot_skill_package_show_file))
            }
        }
        if (expanded) Text(file.content, style = MaterialTheme.typography.bodySmall)
    }
    if (skill.inputs.isNotEmpty()) {
        Text(stringResource(R.string.bot_skills_fields, skill.inputs.joinToString(", ")))
    }
}
