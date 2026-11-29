package com.clma.app.ui.pages.bot

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import com.clma.app.data.botmode.botsHiddenForManage
import com.clma.app.ui.pages.assistant.AssistantVM
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.ui.context.LocalNavController
import com.clma.app.data.botmode.botAssistants
import com.clma.app.data.botmode.BotPlace
import com.clma.app.data.botmode.BOT_ROLE_NAME_LIMIT
import com.clma.app.data.botmode.BOT_ROLE_PROMPT_LIMIT
import com.clma.app.ui.pages.bot.settings.BotHomeAnnouncement
import com.clma.app.data.files.SkillManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import com.composables.icons.lucide.Bot
import com.composables.icons.lucide.List as LucideList
import com.composables.icons.lucide.LayoutGrid
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Mail
import com.composables.icons.lucide.Plus
import com.composables.icons.lucide.Users
import com.composables.icons.lucide.Settings as LucideSettings
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Calendar03
import org.koin.androidx.compose.koinViewModel
import com.clma.app.ui.components.miuix.MiuixBottomBar
import com.clma.app.ui.components.miuix.MiuixBottomBarItem
import com.clma.app.ui.components.miuix.MiuixPageScaffold
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import kotlin.uuid.Uuid

private enum class BotHomeTab { BOTS, CHANNELS, AUTOMATIONS, BOARD, APPS }

/**
 * Bot mode root, separate from the classic chat page and drawer: a chat-app style bot list,
 * channels, automations, and a team board in a bottom bar, with apps reached from the top bar and
 * a settings shortcut. Classic mode never reaches this screen.
 */
@Composable
fun BotHomePage(vm: BotHomeVM = koinViewModel()) {
    val nav = LocalNavController.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(BotHomeTab.BOTS) }
    var tabBeforeApps by rememberSaveable { mutableStateOf(BotHomeTab.BOTS) }
    val assistantVm: AssistantVM = koinViewModel()
    var showNewBot by rememberSaveable { mutableStateOf(false) }
    var showNewChannel by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<BotHomeItem?>(null) }
    var selectedPlaceId by rememberSaveable { mutableStateOf<String?>(null) }
    val places = settings.displaySetting.botPlaces
    val selectedPlace = places.firstOrNull { it.id.toString() == selectedPlaceId }
    var editorId by remember { mutableStateOf<Uuid?>(null) }
    var editingPlace by remember { mutableStateOf<BotPlace?>(null) }

    MiuixPageScaffold(
        title = stringResource(
            when (tab) {
                BotHomeTab.BOTS -> R.string.bot_home_title
                BotHomeTab.CHANNELS -> R.string.bot_home_tab_channels
                BotHomeTab.AUTOMATIONS -> R.string.bot_calendar_title
                BotHomeTab.BOARD -> R.string.bot_board_heading
                BotHomeTab.APPS -> R.string.bot_apps_title
            },
        ),
        actions = {
            MiuixIconButton(
                onClick = {
                    if (tab == BotHomeTab.APPS) tab = tabBeforeApps
                    else {
                        tabBeforeApps = tab
                        tab = BotHomeTab.APPS
                    }
                },
                minWidth = 48.dp,
                minHeight = 48.dp,
            ) {
                MiuixIcon(
                    Lucide.LayoutGrid,
                    contentDescription = stringResource(
                        if (tab == BotHomeTab.APPS) R.string.back else R.string.bot_apps_title
                    ),
                )
            }
            MiuixIconButton(
                onClick = { nav.navigate(Screen.BotInbox) },
                minWidth = 48.dp,
                minHeight = 48.dp,
            ) {
                MiuixIcon(Lucide.Mail, contentDescription = stringResource(R.string.bot_inbox_title))
            }
            MiuixIconButton(
                onClick = { nav.navigate(Screen.BotSettings) },
                minWidth = 48.dp,
                minHeight = 48.dp,
            ) {
                MiuixIcon(Lucide.LucideSettings, contentDescription = stringResource(R.string.bot_settings_title))
            }
            if (tab == BotHomeTab.BOTS || tab == BotHomeTab.CHANNELS) {
                val isBots = tab == BotHomeTab.BOTS
                MiuixIconButton(
                    onClick = { if (isBots) showNewBot = true else showNewChannel = true },
                    minWidth = 48.dp,
                    minHeight = 48.dp,
                ) {
                    MiuixIcon(
                        Lucide.Plus,
                        contentDescription = stringResource(if (isBots) R.string.bot_home_new_bot else R.string.bot_channel_new),
                    )
                }
            }
        },
        bottomBar = {
            MiuixBottomBar(
                items = listOf(
                    MiuixBottomBarItem(stringResource(R.string.bot_home_tab_bots), Lucide.Bot),
                    MiuixBottomBarItem(stringResource(R.string.bot_home_tab_channels), Lucide.Users),
                    MiuixBottomBarItem(stringResource(R.string.bot_calendar_title), HugeIcons.Calendar03),
                    MiuixBottomBarItem(stringResource(R.string.bot_board_tab), Lucide.LucideList),
                    MiuixBottomBarItem(stringResource(R.string.bot_home_tab_settings), Lucide.LucideSettings),
                ),
                selectedIndex = if (tab == BotHomeTab.APPS) -1 else tab.ordinal,
                onItemClick = { index ->
                    if (index == BotHomeTab.entries.size - 1) nav.navigate(Screen.Setting)
                    else tab = BotHomeTab.entries[index]
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize()) {
            if (tab == BotHomeTab.BOTS || tab == BotHomeTab.CHANNELS) {
                BotPlacesNavigation(
                    places = places,
                    selected = selectedPlace,
                    onSelect = { selectedPlaceId = it?.id?.toString() },
                    onAdd = {
                        editingPlace = null
                        editorId = Uuid.random()
                    },
                    onEdit = {
                        editingPlace = it
                        editorId = it.id
                    },
                    enabled = !settings.init,
                )
            }
            when (tab) {
                BotHomeTab.BOTS -> BotListTab(
                    announcement = { BotHomeAnnouncement() },
                    items = selectedPlace?.let { place -> items.filter { it.bot.id in place.botIds } } ?: items,
                    hiddenCount = settings.botsHiddenForManage().size,
                    onOpen = { item ->
                        vm.open(item.row) { conversationId ->
                            nav.navigate(Screen.BotChat(item.bot.id.toString(), conversationId.toString()))
                        }
                    },
                    onTogglePin = { vm.togglePin(it.bot) },
                    onToggleUnread = { vm.toggleUnread(it.row) },
                    onHide = { vm.hide(it.bot) },
                    onDetail = { nav.navigate(Screen.BotInfo(botId = it.bot.id.toString())) },
                    onSetMain = { vm.setMain(it.bot) },
                    onDelete = { deleting = it },
                    onManageHidden = { nav.navigate(Screen.SettingChatLayout) },
                    modifier = Modifier.weight(1f),
                )

                BotHomeTab.APPS -> BotAppsTab(
                    bots = settings.botAssistants(),
                    display = settings.displaySetting,
                    onConversation = { bot, conversation -> nav.navigate(Screen.BotChat(bot.id.toString(), conversation)) },
                    modifier = Modifier.weight(1f),
                )

                BotHomeTab.AUTOMATIONS -> BotAutomationCalendar(
                    settings = settings,
                    modifier = Modifier.weight(1f),
                )

                BotHomeTab.BOARD -> BotBoardTab(
                    settings = settings,
                    modifier = Modifier.weight(1f),
                )

                BotHomeTab.CHANNELS -> BotChannelsTab(
                    settings = settings,
                    channels = settings.displaySetting.botChannels.filter { selectedPlace == null || it.id in selectedPlace.channelIds },
                    onOpen = { channel -> nav.navigate(Screen.BotChannel(channel.id.toString())) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    editorId?.let { id ->
        val initial = editingPlace
        BotPlaceEditor(
            draftId = id,
            initial = initial,
            settings = settings,
            onDismiss = { editorId = null },
            onSave = { draft, onResult ->
                vm.savePlace(initial, draft) { saved ->
                    onResult(saved)
                    if (saved) {
                        selectedPlaceId = id.toString()
                        editorId = null
                    }
                }
            },
            onRemove = {
                vm.removePlace(it)
                selectedPlaceId = null
                editorId = null
            },
        )
    }

    if (showNewBot) {
        NewBotDialog(
            onDismiss = { showNewBot = false },
            onCreate = { name, prompt, makeMain, skills ->
                showNewBot = false
                vm.createBot(name, prompt, makeMain, skills, selectedPlace?.id) { id ->
                    // Avatar, model and the rest are set on the bot's info page.
                    nav.navigate(Screen.BotInfo(botId = id.toString()))
                }
            },
        )
    }

    if (showNewChannel) {
        BotChannelEditDialog(
            initial = null,
            bots = settings.botAssistants(),
            onDismiss = { showNewChannel = false },
            onSave = { channel ->
                showNewChannel = false
                vm.createChannel(channel, selectedPlace?.id) {
                    nav.navigate(Screen.BotChannel(channel.id.toString()))
                }
            },
        )
    }

    deleting?.let { item ->
        val name = item.bot.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) }
        BotDialog(
            onDismissRequest = { deleting = null },
            title = stringResource(R.string.bot_home_delete_title),
            text = { MiuixText(stringResource(R.string.bot_home_delete_confirm, name)) },
            confirmButton = {
                BotButton(onClick = {
                    deleting = null
                    assistantVm.removeAssistant(item.bot)
                }) {
                    MiuixText(stringResource(R.string.bot_home_menu_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                BotButton(onClick = { deleting = null }) { MiuixText(stringResource(R.string.bot_home_cancel)) }
            },
        )
    }
}

@Composable
private fun NewBotDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, systemPrompt: String, makeMain: Boolean, skills: Set<String>) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var prompt by rememberSaveable { mutableStateOf("") }
    var makeMain by rememberSaveable { mutableStateOf(false) }
    var skillNames by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var enableSkills by rememberSaveable { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    val skillManager = koinInject<SkillManager>()
    var installedSkills by remember(skillNames) { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(skillManager, skillNames) {
        installedSkills = if (skillNames.isEmpty()) emptySet() else withContext(Dispatchers.IO) {
            skillNames.filterTo(mutableSetOf()) { skillManager.getSkillMetadata(it) != null }
        }
    }
    val available = skillNames.filter(installedSkills.orEmpty()::contains)
    val unavailable = installedSkills?.let { skillNames - it }.orEmpty()
    BotDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.bot_new_title),
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BotRolePresetPicker(onImporting = { importing = it }) { preset ->
                    name = preset.name
                    prompt = preset.prompt
                    skillNames = ArrayList(preset.skills.distinct())
                    enableSkills = false
                }
                if (available.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BotCheckbox(checked = enableSkills, onCheckedChange = { enableSkills = it })
                        MiuixText(stringResource(R.string.bot_presets_enable_skills, available.joinToString(", ")))
                    }
                }
                if (unavailable.isNotEmpty()) {
                    MiuixText(
                        stringResource(R.string.bot_presets_missing_skills, unavailable.joinToString(", ")),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                BotTextField(
                    value = name,
                    onValueChange = { if (it.length <= BOT_ROLE_NAME_LIMIT) name = it },
                    label = stringResource(R.string.bot_new_name),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                BotTextField(
                    value = prompt,
                    onValueChange = { if (it.length <= BOT_ROLE_PROMPT_LIMIT) prompt = it },
                    label = stringResource(R.string.bot_new_prompt),
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BotCheckbox(checked = makeMain, onCheckedChange = { makeMain = it })
                    MiuixText(stringResource(R.string.bot_new_set_main), style = MaterialTheme.typography.bodyMedium)
                }
                MiuixText(
                    stringResource(R.string.bot_new_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            BotButton(
                onClick = { onCreate(name, prompt, makeMain, if (enableSkills) available.toSet() else emptySet()) },
                enabled = name.isNotBlank() && !importing && (skillNames.isEmpty() || installedSkills != null),
            ) {
                MiuixText(stringResource(R.string.bot_new_create))
            }
        },
        dismissButton = {
            BotButton(onClick = onDismiss) { MiuixText(stringResource(R.string.bot_home_cancel)) }
        },
    )
}
