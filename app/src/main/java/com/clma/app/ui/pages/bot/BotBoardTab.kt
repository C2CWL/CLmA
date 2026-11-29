// Adapted from the Bot mode upstream project, docs/team-board.md, src/lib/room-work.ts, server/routes/board.ts,
// Copyright 2026 Milind Soni and upstream contributors, Apache License 2.0 (see the license and attribution in third_party/).
// Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.botmode.board.BOARD_MAX_ATTEMPTS
import com.clma.app.data.botmode.board.BoardStatus
import com.clma.app.data.botmode.board.BoardTask
import com.clma.app.data.botmode.board.BotBoard
import com.clma.app.data.botmode.board.BotBoardStore
import com.clma.app.data.botmode.board.BotBoardWorker
import com.clma.app.data.botmode.board.blockedBy
import com.clma.app.data.botmode.board.defer
import com.clma.app.data.botmode.board.findBoardTask
import com.clma.app.data.botmode.board.needsDispatch
import com.clma.app.data.botmode.botMembers
import com.clma.app.data.datastore.Settings
import com.clma.app.data.model.isBot
import com.clma.app.ui.components.miuix.miuixListGroup
import com.clma.app.ui.context.LocalNavController
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.LayoutGrid
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Plus
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.HorizontalDivider as MiuixHorizontalDivider
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException
import java.text.DateFormat
import java.util.Date

@Composable
internal fun BotBoardTab(
    settings: Settings,
    modifier: Modifier = Modifier,
    channelId: String? = null,
) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { BotBoardStore(context) }
    val defaultBotName = stringResource(R.string.assistant_page_default_assistant)
    val nav = LocalNavController.current
    val channels = settings.displaySetting.botChannels.associateBy { it.id.toString() }
    val allBots = settings.assistants.filter { it.isBot }
    val bots = if (channelId == null) allBots else channels[channelId]?.botMembers(settings).orEmpty()
    val roster = bots.associate { it.id.toString() to it.name.ifBlank { defaultBotName } }
    val board = BotBoard(roster.keys)
    val scope = rememberCoroutineScope()
    var tasks by remember { mutableStateOf<List<BoardTask>?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var loadAttempt by remember { mutableStateOf(0) }
    var saveFailed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf<BoardStatus?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(store, loadAttempt) {
        store.tasks.catch { error ->
            if (error !is IOException && error !is IllegalArgumentException) throw error
            loadFailed = true
        }.collect { tasks = it }
    }

    fun save(transform: (List<BoardTask>) -> BoardTask, onSuccess: () -> Unit = {}) {
        if (saving) return
        saving = true
        saveFailed = false
        scope.launch {
            try {
                store.mutate(transform)
                if (store.tasks.first().any { it.needsDispatch() }) {
                    BotBoardWorker.schedule(context)
                }
                onSuccess()
            } catch (_: IOException) {
                saveFailed = true
            } catch (_: IllegalArgumentException) {
                saveFailed = true
            } finally {
                saving = false
            }
        }
    }

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "board-controls") {
            BotInsetGroup(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                var filterOpen by remember { mutableStateOf(false) }
                Box {
                    BotInsetRow(
                        title = stringResource(filter?.label ?: R.string.bot_board_all),
                        onClick = { filterOpen = true },
                        trailing = { MiuixIcon(Lucide.ChevronDown, null, Modifier.size(18.dp)) },
                    )
                    BotMenu(expanded = filterOpen, onDismissRequest = { filterOpen = false }) {
                        BotMenuItem(text = { MiuixText(stringResource(R.string.bot_board_all)) }, onClick = {
                            filter = null
                            filterOpen = false
                        })
                        BoardStatus.entries.forEach { status ->
                            BotMenuItem(text = { MiuixText(stringResource(status.label)) }, onClick = {
                                filter = status
                                filterOpen = false
                            })
                        }
                    }
                }
                if (tasks != null && !loadFailed) {
                    BotInsetDivider()
                    BotInsetRow(stringResource(R.string.bot_board_new), icon = Lucide.Plus, onClick = {
                        saveFailed = false
                        creating = true
                    })
                }
            }
        }

        val visible = tasks.orEmpty().filter {
            (channelId == null || it.channelId == channelId) && (filter == null || it.status == filter)
        }
        when {
            loadFailed -> item {
                BotButton(
                    onClick = {
                        loadFailed = false
                        loadAttempt++
                    },
                    modifier = Modifier.padding(16.dp),
                ) {
                    MiuixText(stringResource(R.string.bot_board_load_retry))
                }
            }
            tasks == null -> item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            visible.isEmpty() -> item {
                BotEmptyState(Lucide.LayoutGrid, stringResource(R.string.bot_board_empty))
            }
            else -> {
                miuixListGroup(visible, key = { it.id }, horizontalInset = 16.dp) { task ->
                    val label = when {
                        task.awaitingApproval -> R.string.bot_board_awaiting_approval
                        task.blockedBy(tasks.orEmpty()).isNotEmpty() -> R.string.bot_board_blocked
                        else -> task.status.label
                    }
                    BasicComponent(
                        onClick = {
                            saveFailed = false
                            selectedId = task.id
                        },
                    ) {
                        MiuixText(
                            task.title,
                            style = MiuixTheme.textStyles.headline2,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        MiuixText(
                            stringResource(
                                R.string.bot_board_row,
                                stringResource(label),
                                ownerName(task.ownerBotId, roster),
                            ),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceSecondary,
                        )
                        if (channelId == null && task.channelId != null) {
                            MiuixText(
                                channels[task.channelId]?.name?.takeIf { it.isNotBlank() }
                                    ?: stringResource(R.string.bot_board_channel),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                            )
                        }
                    }
                }
            }
        }
    }

    if (creating && tasks != null && !loadFailed) {
        NewTaskDialog(
            saving = saving,
            saveFailed = saveFailed,
            candidates = tasks.orEmpty().filter { it.channelId == channelId },
            onDismiss = { creating = false },
            onCreate = { title, description, dependencies, autoDispatch ->
                save({ board.create(it, null, title, description, channelId, dependencies, autoDispatch) }) {
                    creating = false
                    filter = null
                }
            },
        )
    }

    tasks?.firstOrNull { it.id == selectedId }?.let { task ->
        val taskRoster = if (task.channelId == null) roster
            else channels[task.channelId]?.botMembers(settings).orEmpty()
                .associate { it.id.toString() to it.name.ifBlank { defaultBotName } }
        val taskBoard = BotBoard(taskRoster.keys)
        TaskDialog(
            task = task,
            allTasks = tasks.orEmpty(),
            roster = taskRoster,
            saving = saving,
            saveFailed = saveFailed,
            onDismiss = { selectedId = null },
            onAssign = { target ->
                save({ taskBoard.assign(it.findBoardTask(task.id), null, target) })
            },
            onMove = { status ->
                save({ taskBoard.update(it, it.findBoardTask(task.id), null, status, null, null) })
            },
            onDependency = { id, add ->
                save({ list ->
                    val current = list.findBoardTask(task.id)
                    val ids = if (add) current.dependencies + id else current.dependencies - id
                    taskBoard.update(list, current, null, null, null, null, dependencies = ids)
                })
            },
            onAutoDispatch = { enabled ->
                save({ list ->
                    val current = list.findBoardTask(task.id)
                    require(!current.running && !current.awaitingApproval)
                    current.copy(autoDispatch = enabled, retryAt = current.retryAt.takeIf { enabled })
                })
            },
            onRetry = {
                save({ list -> list.findBoardTask(task.id).defer(list, System.currentTimeMillis()) })
            },
            runAvailable = task.runConversationId != null && allBots.any { it.id.toString() == task.runBotId },
            onOpenRun = {
                val owner = task.runBotId
                val topic = task.runConversationId
                if (owner != null && topic != null) {
                    selectedId = null
                    nav.navigate(Screen.BotChat(owner, topic))
                }
            },
            onComment = { text, onSuccess ->
                save({ taskBoard.comment(it.findBoardTask(task.id), null, text) }, onSuccess)
            },
        )
    }
}

@Composable
private fun NewTaskDialog(
    saving: Boolean,
    saveFailed: Boolean,
    onDismiss: () -> Unit,
    candidates: List<BoardTask>,
    onCreate: (String, String, Set<String>, Boolean) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var autoDispatch by rememberSaveable { mutableStateOf(false) }
    var dependencies by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    BotDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = stringResource(R.string.bot_board_new),
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BotTextField(
                    value = title,
                    onValueChange = { title = it.take(BotBoard.MAX_TITLE) },
                    label = stringResource(R.string.bot_board_title),
                    enabled = !saving,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                BotTextField(
                    value = description,
                    onValueChange = { description = it.take(BotBoard.MAX_TEXT) },
                    label = stringResource(R.string.bot_board_description),
                    enabled = !saving,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
                BoardDependencies(candidates, dependencies.toSet(), !saving) { id, add ->
                    dependencies = ArrayList(if (add) dependencies + id else dependencies - id)
                }
                BoardAutoDispatch(autoDispatch, !saving) { autoDispatch = it }
                if (saveFailed) BoardSaveError()
            }
        },
        confirmButton = {
            BotButton(enabled = title.isNotBlank() && !saving, onClick = { onCreate(title, description, dependencies.toSet(), autoDispatch) }) {
                MiuixText(stringResource(R.string.bot_board_add))
            }
        },
        dismissButton = {
            BotButton(enabled = !saving, onClick = onDismiss) { MiuixText(stringResource(R.string.bot_board_cancel)) }
        },
    )
}

@Composable
private fun TaskDialog(
    task: BoardTask,
    allTasks: List<BoardTask>,
    roster: Map<String, String>,
    saving: Boolean,
    saveFailed: Boolean,
    onDismiss: () -> Unit,
    onAssign: (String?) -> Unit,
    onMove: (BoardStatus) -> Unit,
    onComment: (String, () -> Unit) -> Unit,
    onDependency: (String, Boolean) -> Unit,
    onAutoDispatch: (Boolean) -> Unit,
    onRetry: () -> Unit,
    runAvailable: Boolean,
    onOpenRun: () -> Unit,
) {
    var comment by rememberSaveable(task.id) { mutableStateOf("") }
    val hasOwner = task.ownerBotId in roster
    val blocked = task.blockedBy(allTasks)
    val canEdit = !saving && !task.running && !task.awaitingApproval
    val canRetry = canEdit && task.retryAt == null && task.attempts < BOARD_MAX_ATTEMPTS &&
        (task.status == BoardStatus.FAILED || task.status == BoardStatus.TODO && blocked.isNotEmpty())
    val statuses = BoardStatus.entries.filter {
        it == task.status || it == BoardStatus.TODO || it == BoardStatus.FAILED ||
            blocked.isEmpty() && (hasOwner || it == BoardStatus.DONE)
    }
    BotDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = task.title,
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MiuixText(stringResource(R.string.bot_board_created_by, authorName(task.createdByBotId, roster)),
                    style = MaterialTheme.typography.bodySmall)
                if (task.description.isNotEmpty()) MiuixText(task.description)
                BoardPicker(
                    label = stringResource(R.string.bot_board_status, stringResource(task.status.label)),
                    options = statuses.map { it to stringResource(it.label) },
                    enabled = canEdit,
                    onSelect = { if (it != task.status) onMove(it) },
                )
                BoardPicker(
                    label = stringResource(R.string.bot_board_owner, ownerName(task.ownerBotId, roster)),
                    options = listOf(null to stringResource(R.string.bot_board_unassigned)) + roster.toList(),
                    enabled = canEdit && task.status != BoardStatus.DONE,
                    onSelect = { if (it != task.ownerBotId) onAssign(it) },
                )
                if (blocked.isNotEmpty()) MiuixText(stringResource(R.string.bot_board_blocked))
                BoardDependencies(
                    allTasks.filter { it.channelId == task.channelId && it.id != task.id },
                    task.dependencies, canEdit, onDependency,
                )
                BoardAutoDispatch(task.autoDispatch, canEdit && task.status != BoardStatus.DONE, onAutoDispatch)
                if (task.retryAt != null) {
                    MiuixText(stringResource(R.string.bot_board_retry_at,
                        DateFormat.getDateTimeInstance().format(Date(task.retryAt))))
                }
                if (task.attempts > 0) {
                    MiuixText(stringResource(R.string.bot_board_attempts, task.attempts, BOARD_MAX_ATTEMPTS))
                }
                if (task.awaitingApproval) MiuixText(stringResource(R.string.bot_board_awaiting_approval))
                if (runAvailable) {
                    BotButton(onClick = onOpenRun) { MiuixText(stringResource(R.string.bot_board_open_run)) }
                }
                if (canRetry) {
                    BotButton(onClick = onRetry) { MiuixText(stringResource(R.string.bot_board_retry_later)) }
                }
                for (entry in task.comments) {
                    MiuixHorizontalDivider()
                    MiuixText(authorName(entry.botId, roster), style = MaterialTheme.typography.labelMedium)
                    MiuixText(entry.text)
                }
                BotTextField(
                    value = comment,
                    onValueChange = { comment = it.take(BotBoard.MAX_TEXT) },
                    label = stringResource(R.string.bot_board_comment),
                    enabled = !saving,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                BotButton(enabled = comment.isNotBlank() && !saving, onClick = {
                    onComment(comment) { comment = "" }
                }) { MiuixText(stringResource(R.string.bot_board_add_comment)) }
                if (saveFailed) BoardSaveError()
            }
        },
        confirmButton = {
            BotButton(enabled = !saving, onClick = onDismiss) { MiuixText(stringResource(R.string.bot_board_close)) }
        },
    )
}

@Composable
private fun BoardDependencies(
    candidates: List<BoardTask>,
    selected: Set<String>,
    enabled: Boolean,
    onChange: (String, Boolean) -> Unit,
) {
    for (dependency in candidates.filter { it.id in selected }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MiuixText(dependency.title, modifier = Modifier.weight(1f))
            BotButton(enabled = enabled, onClick = { onChange(dependency.id, false) }) {
                MiuixText(stringResource(R.string.bot_board_remove_dependency))
            }
        }
    }
    val available = candidates.filter { it.id !in selected }
    if (available.isNotEmpty()) BoardPicker(
        label = stringResource(R.string.bot_board_add_dependency),
        options = available.map { it.id to it.title },
        enabled = enabled && selected.size < 20,
        onSelect = { onChange(it, true) },
    )
}

@Composable
private fun BoardAutoDispatch(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, enabled = enabled, onCheckedChange = onChange)
        MiuixText(stringResource(R.string.bot_board_auto_dispatch))
    }
}

@Composable
private fun <T> BoardPicker(label: String, options: List<Pair<T, String>>, enabled: Boolean, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        BotButton(enabled = enabled, onClick = { expanded = true }) { MiuixText(label) }
        BotMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for ((value, name) in options) {
                BotMenuItem(text = { MiuixText(name) }, onClick = {
                    expanded = false
                    onSelect(value)
                })
            }
        }
    }
}

@Composable
private fun BoardSaveError() {
    MiuixText(stringResource(R.string.bot_board_save_failed), color = MaterialTheme.colorScheme.error)
}

@Composable
private fun ownerName(id: String?, roster: Map<String, String>): String =
    if (id == null) stringResource(R.string.bot_board_unassigned)
    else roster[id] ?: stringResource(R.string.bot_board_missing_bot)

@Composable
private fun authorName(id: String?, roster: Map<String, String>): String =
    if (id == null) stringResource(R.string.bot_board_user)
    else roster[id] ?: stringResource(R.string.bot_board_missing_bot)

private val BoardStatus.label: Int
    get() = when (this) {
        BoardStatus.TODO -> R.string.bot_board_todo
        BoardStatus.IN_PROGRESS -> R.string.bot_board_in_progress
        BoardStatus.REVIEW -> R.string.bot_board_review
        BoardStatus.FAILED -> R.string.bot_board_failed
        BoardStatus.DONE -> R.string.bot_board_done
    }
