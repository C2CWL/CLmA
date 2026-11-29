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
import androidx.compose.material3.MaterialTheme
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
import top.yukonga.miuix.kmp.basic.Text as MiuixText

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
    BotDialog(
        onDismissRequest = close,
        title = selected?.name ?: stringResource(R.string.bot_skills_title),
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (selected == null) {
                    BotButton(enabled = canDistil, onClick = { close(); onRun(UIMessagePart.Text(distilPrompt)) }) {
                        MiuixText(stringResource(R.string.bot_skills_distil))
                    }
                    BotButton(enabled = !importing, onClick = { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }) {
                        MiuixText(stringResource(R.string.bot_skill_package_zip))
                    }
                    BotButton(enabled = !importing, onClick = { folderPicker.launch(null) }) {
                        MiuixText(stringResource(R.string.bot_skill_package_folder))
                    }
                    if (library.pending.isNotEmpty()) {
                        MiuixText(stringResource(R.string.bot_skills_pending), style = MaterialTheme.typography.titleSmall)
                        library.pending.forEach { proposal ->
                            BotButton(onClick = { selectedId = proposal.skill.id; feedback = null }) {
                                MiuixText(proposal.skill.name)
                            }
                        }
                    }
                    if (library.saved.isEmpty()) MiuixText(stringResource(R.string.bot_skills_empty))
                    library.saved.forEach { skill ->
                        BotButton(onClick = { selectedId = skill.id; feedback = null }) { MiuixText(skill.name) }
                    }
                } else {
                    if (oldSkill != null) {
                        MiuixText(stringResource(R.string.bot_skills_previous), style = MaterialTheme.typography.titleSmall)
                        SkillSteps(oldSkill)
                    }
                    if (draft != null) {
                        MiuixText(stringResource(R.string.bot_skills_proposed), style = MaterialTheme.typography.titleSmall)
                    }
                    if (draft != null && selected.files.isNotEmpty()) {
                        MiuixText(stringResource(R.string.bot_skill_package_review))
                    }
                    SkillSteps(selected)
                    if (draft != null) {
                        BotButton(onClick = {
                            update(R.string.bot_skills_rejected) { skills.reject(bot.id, selected.id) }
                        }) { MiuixText(stringResource(R.string.bot_skills_reject)) }
                    } else {
                        selected.inputs.forEach { field ->
                            BotTextField(
                                value = values[field].orEmpty(),
                                onValueChange = { if (it.length <= 1_000) values[field] = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = field,
                            )
                        }
                        BotButton(onClick = {
                            export = Json.encodeToString(selected)
                            exporter.launch("bot-skill.json")
                        }) { MiuixText(stringResource(R.string.bot_skills_export)) }
                        if (recipients.isNotEmpty()) {
                            BotButton(onClick = { sharing = !sharing }) {
                                MiuixText(stringResource(R.string.bot_skills_share))
                            }
                        }
                        if (sharing) recipients.forEach { destination ->
                            BotButton(onClick = {
                                sharing = false
                                update(R.string.bot_skills_shared) { skills.share(bot.id, destination.id, selected.id) }
                            }) {
                                MiuixText(destination.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) })
                            }
                        }
                    }
                }
                feedback?.let { MiuixText(stringResource(it)) }
            }
        },
        dismissButton = {
            BotButton(onClick = {
                if (selected != null) {
                    selectedId = null
                    sharing = false
                    feedback = null
                } else close()
            }) { MiuixText(stringResource(if (selected != null) R.string.back else R.string.bot_skills_close)) }
        },
        confirmButton = {
            if (draft != null) {
                BotButton(onClick = {
                    update(R.string.bot_skills_accepted) { skills.accept(bot.id, draft.skill.id) }
                }) { MiuixText(stringResource(R.string.bot_skills_accept)) }
            } else if (selected != null) {
                val prefix = listOfNotNull(
                    stringResource(R.string.bot_skills_run_prompt),
                    stringResource(R.string.bot_skill_run_prompt),
                    if (selected.files.isNotEmpty()) {
                        stringResource(R.string.bot_skill_package_run_prompt, selected.id)
                    } else null,
                ).joinToString("\n")
                BotButton(
                    enabled = canRun && selected.inputs.all { !values[it].isNullOrBlank() },
                    onClick = { close(); onRun(BotSkillRuns.request(prefix, selected, values)) },
                ) { MiuixText(stringResource(R.string.bot_skills_run)) }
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
