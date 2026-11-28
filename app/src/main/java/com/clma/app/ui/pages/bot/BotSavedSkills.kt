package com.clma.app.ui.pages.bot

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
import com.clma.app.R
import com.clma.app.data.botmode.actions.BotSkill
import com.clma.app.data.botmode.actions.BotSkillLibrary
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
    onRun: (String) -> Unit,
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
                    TextButton(enabled = canDistil, onClick = { close(); onRun(distilPrompt) }) {
                        Text(stringResource(R.string.bot_skills_distil))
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
                val prefix = stringResource(R.string.bot_skills_run_prompt)
                TextButton(
                    enabled = selected.inputs.all { !values[it].isNullOrBlank() },
                    onClick = { close(); onRun(prefix + "\n\n" + selected.runInstructions(values)) },
                ) { Text(stringResource(R.string.bot_skills_run)) }
            }
        },
    )
}

@Composable
private fun SkillSteps(skill: BotSkill) {
    skill.steps.forEachIndexed { index, step -> Text("${index + 1}. $step") }
    if (skill.inputs.isNotEmpty()) {
        Text(stringResource(R.string.bot_skills_fields, skill.inputs.joinToString(", ")))
    }
}
