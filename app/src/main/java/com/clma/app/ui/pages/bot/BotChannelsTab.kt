package com.clma.app.ui.pages.bot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import com.clma.app.data.botmode.queue.CHANNEL_TIMEOUT_MINUTES
import com.clma.app.data.botmode.queue.DEFAULT_CHANNEL_TIMEOUT_MINUTES
import com.clma.app.data.botmode.queue.ChannelResponder
import com.clma.app.data.botmode.queue.channelLead
import com.clma.app.R
import com.clma.app.data.botmode.botMembers
import com.clma.app.data.datastore.BotChannel
import com.clma.app.data.datastore.BotWorkingFolder
import com.clma.app.data.datastore.Settings
import com.clma.app.data.model.Assistant
import com.clma.app.ui.components.miuix.miuixListGroup
import com.clma.app.ui.components.ui.AssistantAvatar
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Surface as MiuixSurface
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.uuid.Uuid

/** The Channels tab of the Bot home: every channel with its member avatars. */
@Composable
fun BotChannelsTab(
    settings: Settings,
    onOpen: (BotChannel) -> Unit,
    modifier: Modifier = Modifier,
    channels: List<BotChannel> = settings.displaySetting.botChannels,
) {
    if (channels.isEmpty()) {
        Column(
            modifier = modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.bot_channel_empty_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.size(8.dp))
            Text(
                stringResource(R.string.bot_channel_empty_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "channel-list-title") { SmallTitle(stringResource(R.string.bot_home_tab_channels)) }
        miuixListGroup(channels, key = { it.id.toString() }, dividerStart = 76.dp) { channel ->
            val members = channel.botMembers(settings)
            BasicComponent(
                onClick = { onOpen(channel) },
                startAction = {
                    MiuixSurface(shape = CircleShape, color = MiuixTheme.colorScheme.secondaryContainer) {
                        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                            MiuixText(
                                "#",
                                style = MiuixTheme.textStyles.title3,
                                color = MiuixTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                },
                endActions = { MemberAvatarStack(members, size = 28.dp) },
            ) {
                MiuixText(
                    channel.name.ifBlank { stringResource(R.string.bot_channel_untitled) },
                    style = MiuixTheme.textStyles.headline2,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                MiuixText(
                    channel.description.ifBlank { stringResource(R.string.bot_channel_members_count, members.size) },
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Overlapping member avatars (up to [max], then "+n"). */
@Composable
fun MemberAvatarStack(members: List<Assistant>, size: Dp, max: Int = 4) {
    val shown = members.take(max)
    val overlap = size / 3
    Row(verticalAlignment = Alignment.CenterVertically) {
        shown.forEachIndexed { index, bot ->
            Box(Modifier.offset(x = -overlap * index)) {
                AssistantAvatar(assistant = bot, modifier = Modifier.size(size))
            }
        }
        if (members.size > max) {
            Text(
                "+${members.size - max}",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.offset(x = -overlap * shown.size + 4.dp),
            )
        }
    }
}

/** Create or edit a channel. Members come from the Bot library only. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BotChannelEditDialog(
    initial: BotChannel?,
    bots: List<Assistant>,
    onDismiss: () -> Unit,
    onSave: (BotChannel) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var desc by rememberSaveable { mutableStateOf(initial?.description.orEmpty()) }
    var goal by rememberSaveable { mutableStateOf(initial?.goal.orEmpty()) }
    var instructions by rememberSaveable { mutableStateOf(initial?.instructions.orEmpty()) }
    var folder by rememberSaveable(stateSaver = WorkingFolderSaver) {
        mutableStateOf<BotWorkingFolder?>(initial?.workingFolder)
    }
    var responder by rememberSaveable { mutableStateOf(initial?.responder ?: ChannelResponder.EVERYONE) }
    var leadId by rememberSaveable { mutableStateOf(initial?.leadAssistantId?.toString()) }
    var timeout by rememberSaveable {
        mutableStateOf((initial?.turnTimeoutMinutes ?: DEFAULT_CHANNEL_TIMEOUT_MINUTES).toString())
    }
    val validTimeout = timeout.toIntOrNull()?.takeIf { it in CHANNEL_TIMEOUT_MINUTES }
    val botIds = remember(bots) { bots.map { it.id }.toSet() }
    var members by remember { mutableStateOf(initial?.memberAssistantIds.orEmpty().filter { it in botIds }.toSet()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (initial == null) R.string.bot_channel_new else R.string.bot_channel_edit))
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.bot_mode_channels_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text(stringResource(R.string.bot_mode_channels_desc_hint)) },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = goal,
                    onValueChange = { goal = it.take(com.clma.app.data.botmode.BOT_GOAL_MAX_LENGTH) },
                    label = { Text(stringResource(R.string.bot_goal_channel)) },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it.take(8_000) },
                    label = { Text(stringResource(R.string.bot_channel_instructions)) },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
                BotWorkingFolderControls(folder) { folder = it }
                Text(stringResource(R.string.bot_mode_channels_pick_members), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    bots.forEach { bot ->
                        val selected = bot.id in members
                        FilterChip(
                            selected = selected,
                            onClick = { members = if (selected) members - bot.id else members + bot.id },
                            leadingIcon = { AssistantAvatar(assistant = bot, modifier = Modifier.size(20.dp)) },
                            label = { Text(bot.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) }) },
                        )
                    }
                }
                Text(stringResource(R.string.bot_queue_responder), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChannelResponder.entries.forEach { mode ->
                        FilterChip(
                            selected = responder == mode,
                            onClick = { responder = mode },
                            label = {
                                Text(stringResource(when (mode) {
                                    ChannelResponder.EVERYONE -> R.string.bot_queue_everyone
                                    ChannelResponder.LEAD -> R.string.bot_queue_lead
                                    ChannelResponder.AUTO -> R.string.bot_queue_auto
                                }))
                            },
                        )
                    }
                }
                if (responder != ChannelResponder.EVERYONE && members.isNotEmpty()) {
                    val selected = channelLead(
                        bots.map { it.id }.filter { it in members },
                        leadId?.let { Uuid.parse(it) },
                    )
                    Text(stringResource(R.string.bot_queue_lead), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        bots.filter { it.id in members }.forEach { bot ->
                            FilterChip(
                                selected = selected == bot.id,
                                onClick = { leadId = bot.id.toString() },
                                label = { Text(bot.name) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = timeout,
                    onValueChange = { timeout = it },
                    label = { Text(stringResource(R.string.bot_queue_timeout)) },
                    supportingText = { if (validTimeout == null) Text(stringResource(R.string.bot_queue_timeout_range)) },
                    isError = validTimeout == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && validTimeout != null,
                onClick = {
                    // Keep the bot order of the library for a stable avatar row.
                    val ordered = bots.map { it.id }.filter { it in members }
                    onSave(
                        (initial ?: BotChannel(id = Uuid.random())).copy(
                            name = name.trim(),
                            description = desc.trim(),
                            memberAssistantIds = ordered,
                            instructions = instructions.trim(),
                            workingFolder = folder,
                            responder = responder,
                            leadAssistantId = channelLead(ordered, leadId?.let { Uuid.parse(it) }),
                            turnTimeoutMinutes = validTimeout ?: DEFAULT_CHANNEL_TIMEOUT_MINUTES,
                            goal = goal.trim(),
                            goalUpdatedAtMs = if (goal.trim() == initial?.goal.orEmpty()) {
                                initial?.goalUpdatedAtMs ?: 0
                            } else {
                                System.currentTimeMillis()
                            },
                        )
                    )
                },
            ) { Text(stringResource(R.string.bot_mode_channels_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.bot_home_cancel)) } },
    )
}
