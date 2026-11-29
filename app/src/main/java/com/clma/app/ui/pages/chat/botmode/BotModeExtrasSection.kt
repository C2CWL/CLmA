package com.clma.app.ui.pages.chat.botmode

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.botmode.botAssistants
import com.clma.app.data.botmode.parseBotTeamPackMarkdown
import com.clma.app.data.botmode.withBotChannelRemoved
import com.clma.app.data.botmode.withBotChannelUpserted
import com.clma.app.data.botmode.withImportedBotTeam
import com.clma.app.data.datastore.BotChannel
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.data.datastore.Settings
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.pages.bot.BotButton
import com.clma.app.ui.pages.bot.BotFilterButton
import com.clma.app.ui.pages.bot.BotTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text as MiuixText

/** Channel management, connected apps and team import for the Bot settings page. */
@Composable
fun BotModeExtrasSection(
    settings: Settings,
    displaySetting: DisplaySetting,
    updateDisplaySetting: (DisplaySetting) -> Unit,
    updateSettings: (Settings) -> Unit,
) {
    val nav = LocalNavController.current
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        BotChannelsCard(
            settings = settings,
            displaySetting = displaySetting,
            updateDisplaySetting = updateDisplaySetting,
        )

        BotAppsConnectionsCard(
            settings = settings,
            onOpenMcp = { nav.navigate(Screen.SettingMcp) },
        )

        BotTeamPackImportCard(
            settings = settings,
            updateSettings = updateSettings,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BotChannelsCard(
    settings: Settings,
    displaySetting: DisplaySetting,
    updateDisplaySetting: (DisplaySetting) -> Unit,
) {
    var draftName by remember { mutableStateOf("") }
    var draftDesc by remember { mutableStateOf("") }
    var draftMembers by remember { mutableStateOf<Set<Uuid>>(emptySet()) }

    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        SmallTitle(stringResource(R.string.bot_mode_channels_title))
        MiuixCard(insideMargin = PaddingValues(16.dp)) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MiuixText(stringResource(R.string.bot_mode_channels_desc))
                if (displaySetting.botChannels.isEmpty()) {
                    MiuixText(
                        stringResource(R.string.bot_mode_channels_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    displaySetting.botChannels.forEach { ch ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        ) {
                            MiuixText(ch.name, style = MaterialTheme.typography.titleSmall)
                            if (ch.description.isNotBlank()) {
                                MiuixText(
                                    ch.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            MiuixText(
                                stringResource(
                                    R.string.bot_mode_channels_members,
                                    ch.memberAssistantIds.size,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                            )
                            BotButton(
                                onClick = {
                                    updateDisplaySetting(
                                        displaySetting.withBotChannelRemoved(ch.id),
                                    )
                                },
                            ) {
                                MiuixText(stringResource(R.string.bot_mode_channels_delete))
                            }
                        }
                    }
                }
                BotTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    label = stringResource(R.string.bot_mode_channels_name_hint),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                BotTextField(
                    value = draftDesc,
                    onValueChange = { draftDesc = it },
                    label = stringResource(R.string.bot_mode_channels_desc_hint),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
                MiuixText(
                    stringResource(R.string.bot_mode_channels_pick_members),
                    style = MaterialTheme.typography.labelMedium,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    settings.botAssistants().forEach { bot ->
                        val selected = bot.id in draftMembers
                        BotFilterButton(
                            selected = selected,
                            onClick = {
                                draftMembers = if (selected) {
                                    draftMembers - bot.id
                                } else {
                                    draftMembers + bot.id
                                }
                            },
                            label = {
                                MiuixText(
                                    bot.name.ifBlank {
                                        stringResource(R.string.assistant_page_default_assistant)
                                    },
                                )
                            },
                        )
                    }
                }
                BotButton(
                    onClick = {
                        val name = draftName.trim()
                        if (name.isEmpty()) return@BotButton
                        val channel = BotChannel(
                            name = name,
                            description = draftDesc.trim(),
                            memberAssistantIds = draftMembers.toList(),
                        )
                        updateDisplaySetting(displaySetting.withBotChannelUpserted(channel))
                        draftName = ""
                        draftDesc = ""
                        draftMembers = emptySet()
                    },
                    enabled = draftName.isNotBlank(),
                ) {
                    MiuixText(stringResource(R.string.bot_mode_channels_save))
                }
            }
        }
    }
}

@Composable
private fun BotAppsConnectionsCard(
    settings: Settings,
    onOpenMcp: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        SmallTitle(stringResource(R.string.bot_mode_apps_title))
        MiuixCard(insideMargin = PaddingValues(16.dp)) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MiuixText(stringResource(R.string.bot_mode_apps_desc))
                if (settings.mcpServers.isEmpty()) {
                    MiuixText(
                        stringResource(R.string.bot_mode_apps_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    settings.mcpServers.forEach { server ->
                        val name = server.commonOptions.name.ifBlank {
                            server.id.toString().take(8)
                        }
                        val status = if (server.commonOptions.enable) {
                            stringResource(R.string.bot_mode_apps_enabled)
                        } else {
                            stringResource(R.string.bot_mode_apps_disabled)
                        }
                        MiuixText(
                            "$name · $status",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                BotButton(onClick = onOpenMcp) {
                    MiuixText(stringResource(R.string.bot_mode_apps_open_settings))
                }
            }
        }
    }
}

@Composable
private fun BotTeamPackImportCard(
    settings: Settings,
    updateSettings: (Settings) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var previewText by remember { mutableStateOf<String?>(null) }
    var previewError by remember { mutableStateOf<String?>(null) }
    val preview = remember(previewText) {
        previewText?.let { parseBotTeamPackMarkdown(it) }
    }
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }
            if (text.isNullOrBlank()) {
                previewError = context.getString(R.string.bot_mode_team_empty)
                previewText = null
            } else {
                previewError = null
                previewText = text
            }
        }
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        SmallTitle(stringResource(R.string.bot_mode_team_title))
        MiuixCard(insideMargin = PaddingValues(16.dp)) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MiuixText(stringResource(R.string.bot_mode_team_desc))
                BotButton(onClick = { picker.launch(arrayOf("text/*", "text/markdown", "*/*")) }) {
                    MiuixText(stringResource(R.string.bot_mode_team_pick))
                }
                previewError?.let {
                    MiuixText(it, color = MaterialTheme.colorScheme.error)
                }
                preview?.let { pack ->
                    if (pack.members.isEmpty()) {
                        MiuixText(stringResource(R.string.bot_mode_team_empty))
                    } else {
                        MiuixText(
                            stringResource(
                                R.string.bot_mode_team_preview,
                                pack.teamName.ifBlank { "Team" },
                                pack.members.size,
                            ),
                        )
                        pack.members.forEach { m ->
                            MiuixText(
                                "· ${m.name}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        BotButton(
                            onClick = {
                                updateSettings(settings.withImportedBotTeam(pack))
                                previewText = null
                            },
                        ) {
                            MiuixText(stringResource(R.string.bot_mode_team_confirm))
                        }
                    }
                }
            }
        }
    }
}
