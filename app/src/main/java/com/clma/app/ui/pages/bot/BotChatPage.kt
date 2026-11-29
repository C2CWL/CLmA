package com.clma.app.ui.pages.bot

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessagePart
import com.clma.ai.ui.ToolApprovalState
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.botmode.botTopicContext
import com.clma.app.data.botmode.botWorkingFolder
import com.clma.app.data.botmode.BotTaskStepStatus
import com.clma.app.data.botmode.botChatLocalModels
import com.clma.app.data.botmode.botTaskChipSummary
import com.clma.app.data.botmode.latestReplyBoundary
import com.clma.app.data.botmode.questionBefore
import com.clma.app.data.botmode.BotBriefStore
import com.clma.app.data.botmode.goalChannel
import com.clma.app.data.model.isBot
import com.clma.app.ui.hooks.rememberSharedPreferenceString
import com.clma.app.ui.pages.chat.displayIndexForNode
import com.clma.app.ui.pages.chat.groupAutomaticCompactionMessages
import com.clma.app.data.botmode.buildBotTaskSteps
import com.clma.app.data.botmode.isDailyBriefTopic
import com.clma.app.data.botmode.threads.BotThreadState
import com.clma.app.data.datastore.getCurrentAssistant
import com.clma.app.service.ChatService
import com.clma.app.subagent.SubAgentRegistry
import com.clma.app.ui.components.ui.AssistantAvatar
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.pages.chat.ChatPageContent
import com.clma.app.ui.pages.chat.ChatVM
import com.clma.app.data.files.FilesManager
import com.clma.app.ui.pages.chat.applyInitialChatInput
import com.clma.app.ui.pages.chat.botmode.BotModelPickerButton
import com.clma.app.ui.pages.chat.botmode.BotTaskProgressSheet
import com.clma.app.ui.pages.chat.rememberVoiceModeStarter
import com.clma.app.ui.pages.chat.subAgentStatusLine
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Info
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Mail
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowLeft01
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf
import kotlin.uuid.Uuid

/** How long the task chip stays after a run finishes before it folds away. */
private const val TaskChipLingerMs = 2_500L

/**
 * One bot's long conversation, separate from the classic chat page: back / avatar / name /
 * model (tap to switch) / info in the bar, a task chip under it that takes its own space, inline
 * approval cards in the flow. Sending, streaming and attachments are the shared chat surface.
 */
@Composable
fun BotChatPage(botId: Uuid, conversationId: Uuid, text: String? = null, files: List<Uri> = emptyList()) {
    if (isDailyBriefTopic(conversationId)) {
        BotBriefConversationPage(botId, conversationId)
        return
    }
    val vm: ChatVM = koinViewModel(parameters = { parametersOf(conversationId.toString(), false) })
    val filesManager: FilesManager = koinInject()
    LaunchedEffect(files, text) {
        applyInitialChatInput(vm.inputState, filesManager, files, text)
    }
    val nav = LocalNavController.current

    val setting by vm.settings.collectAsStateWithLifecycle()
    val conversation by vm.conversationForUi.collectAsStateWithLifecycle()
    val loadingJob by vm.conversationJob.collectAsStateWithLifecycle()
    val processingStatus by vm.processingStatus.collectAsStateWithLifecycle()
    val currentChatModel by vm.currentChatModel.collectAsStateWithLifecycle()
    val enableWebSearch by vm.enableWebSearch.collectAsStateWithLifecycle()
    val errors by vm.errors.collectAsStateWithLifecycle()
    val subAgentRegistry: SubAgentRegistry = koinInject()
    val subAgentRuns by subAgentRegistry.runs.collectAsStateWithLifecycle()
    val subAgentStatus = subAgentStatusLine(subAgentRuns, conversation.id)
    val mergedStatus = listOfNotNull(processingStatus, subAgentStatus).joinToString("  ·  ").ifBlank { null }

    // The conversation decides the bot; fall back to the route's bot while it loads.
    val bot = setting.assistants.find { it.id == conversation.assistantId }
        ?: setting.assistants.find { it.id == botId }
        ?: setting.getCurrentAssistant()
    val ownedBotChat = bot.isBot && bot.id == botId &&
        conversation.assistantId == botId && conversation.id == conversationId
    val channelContext = if (ownedBotChat) setting.botTopicContext(bot.id, conversationId) else null
    val folder = if (ownedBotChat) setting.botWorkingFolder(bot.id, conversationId) else null
    var showFolder by rememberSaveable(botId, conversationId) { mutableStateOf(false) }
    if (showFolder && ownedBotChat && channelContext == null) {
        AlertDialog(
            onDismissRequest = { showFolder = false },
            title = { Text(stringResource(R.string.bot_working_folder)) },
            text = { BotWorkingFolderControls(folder) { vm.setBotWorkingFolder(bot.id, it) } },
            confirmButton = {
                TextButton(onClick = { showFolder = false }) { Text(stringResource(R.string.bot_working_folder_done)) }
            },
        )
    }
    val context = LocalContext.current
    val goals by remember(context) { BotBriefStore(context).conversationGoals() }
        .collectAsStateWithLifecycle(initialValue = emptyMap())
    var showInbox by remember(bot.id) { mutableStateOf(false) }
    if (showInbox && bot.isBot) BotInboxDialog(bot.id.toString()) { showInbox = false }
    val botName = bot.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) }

    val hazeState = rememberHazeState()
    val chatListState = rememberLazyListState()
    val startVoiceMode = rememberVoiceModeStarter(vm, setting)
    LaunchedEffect(conversation.messageNodes.size) {
        if (!vm.chatListInitialized && conversation.messageNodes.isNotEmpty()) {
            chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
            vm.chatListInitialized = true
        }
    }

    val scope = rememberCoroutineScope()
    var storedPin by androidx.compose.runtime.key(botId, conversationId) {
        rememberSharedPreferenceString("bot_message_pin/$botId/$conversationId")
    }
    val pinnedIds = remember(storedPin) {
        storedPin.orEmpty().split(',').mapNotNull { runCatching { Uuid.parse(it) }.getOrNull() }.toSet()
    }
    val pinnedMessages = remember(ownedBotChat, conversation.messageNodes, pinnedIds) {
        if (ownedBotChat && pinnedIds.isNotEmpty()) {
            conversation.messageNodes.flatMap { node -> node.messages.filter { it.id in pinnedIds } }
        } else emptyList()
    }
    fun unpin(id: Uuid) {
        storedPin = (pinnedIds - id).joinToString(",").ifEmpty { null }
    }
    fun jumpToNode(nodeId: Uuid) {
        val current = vm.conversation.value
        current.messageNodes.groupAutomaticCompactionMessages().displayIndexForNode(nodeId)?.let { index ->
            scope.launch { chatListState.requestScrollToItem(index) }
        }
    }

    fun jumpToMessage(id: Uuid) {
        val node = vm.conversation.value.getMessageNodeByMessageId(id) ?: return
        if (node.currentMessage.id != id) {
            vm.selectMessageBranch(node.id, node.messages.indexOfFirst { it.id == id })
        }
        jumpToNode(node.id)
    }

    val unread = setting.displaySetting.botUnreadEntries.firstOrNull {
        it.conversationId == conversationId && it.assistantId == botId
    }
    var contextNodeId by rememberSaveable(botId, conversationId) { mutableStateOf<String?>(null) }
    val hasMessages = conversation.messageNodes.isNotEmpty()
    LaunchedEffect(ownedBotChat, unread, hasMessages) {
        if (ownedBotChat && unread != null && hasMessages) {
            val messages = conversation.currentMessages
            val boundary = unread.firstReplyId ?: messages.latestReplyBoundary()?.id
            val boundaryNode = boundary?.let(conversation::getMessageNodeByMessageId)
            val boundaryIndex = conversation.messageNodes.indexOfFirst { it.id == boundaryNode?.id }
            val question = messages.questionBefore(boundaryIndex)
            contextNodeId = question?.let { conversation.getMessageNodeByMessageId(it.id)?.id?.toString() }
            vm.clearBotChatUnread(unread)
        }
    }
    val contextNode = contextNodeId?.let { id -> conversation.messageNodes.find { it.id.toString() == id } }
    val contextIndex = remember(conversation.messageNodes, contextNode?.id) {
        contextNode?.let { conversation.messageNodes.groupAutomaticCompactionMessages().displayIndexForNode(it.id) }
    }
    val showUnreadContext by remember(chatListState, contextIndex) {
        derivedStateOf {
            val layout = chatListState.layoutInfo
            contextIndex != null && layout.visibleItemsInfo.isNotEmpty() &&
                layout.visibleItemsInfo.none {
                    it.index == contextIndex && it.offset + it.size > 0 &&
                        it.offset < layout.viewportEndOffset - layout.afterContentPadding
                }
        }
    }

    val latestMessage = conversation.messageNodes.lastOrNull()?.currentMessage
    val localModels = remember(setting.providers) { setting.botChatLocalModels() }
    val maySuggest = ownedBotChat && localModels.isNotEmpty() && setting.enableSuggestion &&
        loadingJob == null && vm.inputState.isEmpty() && !vm.inputState.isEditing()
    val latestQuestion = remember(conversation.messageNodes) {
        conversation.currentMessages.run { questionBefore(lastIndex) }
    }
    var replySuggestion by remember(conversationId, latestMessage, latestQuestion, localModels) { mutableStateOf<String?>(null) }
    var suggestionRequested by remember(conversationId, latestMessage, latestQuestion, localModels) { mutableStateOf(false) }
    LaunchedEffect(conversationId, maySuggest, latestMessage, latestQuestion, localModels) {
        if (maySuggest && latestMessage != null && latestQuestion != null && !suggestionRequested) {
            delay(400)
            replySuggestion = vm.suggestBotReply(conversation)
            suggestionRequested = true
        }
    }

    // Task progress
    val isGenerating = loadingJob != null
    var showTasks by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    LaunchedEffect(isGenerating) { if (isGenerating) paused = false }
    val generatingLabel = stringResource(R.string.bot_mode_task_generating)
    val idleLabel = stringResource(R.string.bot_mode_task_idle)
    val steps = remember(conversation.messageNodes, conversation.id, mergedStatus, subAgentRuns, isGenerating) {
        buildBotTaskSteps(conversation, mergedStatus, subAgentRuns.values, isGenerating, generatingLabel, idleLabel)
    }
    val waitingApproval = steps.any { it.id.startsWith("tool:") && it.status == BotTaskStepStatus.PENDING }
    val active = isGenerating || waitingApproval
    // Shown while working, kept briefly after it finishes, then folded away.
    var chipVisible by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (active) {
            chipVisible = true
        } else if (chipVisible) {
            delay(TaskChipLingerMs)
            chipVisible = false
        }
    }
    val summary = botTaskChipSummary(steps, isGenerating)

    val openConversation: (Uuid) -> Unit = { id -> nav.navigate(Screen.BotChat(botId.toString(), id.toString())) }
    val service: ChatService = koinInject()
    val threadStateFlow = remember(service) { service.botThreads.observeState() }
    val threadState by threadStateFlow.collectAsStateWithLifecycle(initialValue = BotThreadState())
    val archived = bot.isBot && threadState.isArchived(conversation)
    val showThreadsButton = bot.isBot && bot.id == botId && service.botThreads.eligible(conversation)
    var showThreads by remember { mutableStateOf(false) }
    if (showThreads) {
        BotThreadPicker(botId, conversationId, openConversation, onDismiss = { showThreads = false })
    }
    val topBar: @Composable () -> Unit = {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
            Column(Modifier.fillMaxWidth().statusBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { nav.popBackStack() }) {
                        Icon(HugeIcons.ArrowLeft01, contentDescription = stringResource(R.string.back))
                    }
                    AssistantAvatar(assistant = bot, name = botName, modifier = Modifier.size(36.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = botName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        BotModelPickerButton(
                            modelId = bot.chatModelId,
                            modelLabel = currentChatModel?.displayName,
                            providers = setting.providers,
                            onSelect = { model -> vm.setChatModel(bot, model) },
                        ) { label, open ->
                            Row(
                                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClick = open),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(
                                    Lucide.ChevronDown,
                                    contentDescription = stringResource(R.string.bot_chat_switch_model),
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    if (bot.isBot) IconButton(onClick = { showInbox = true }) {
                        Icon(Lucide.Mail, contentDescription = stringResource(R.string.bot_connections_inbox))
                    }
                    if (bot.isBot && conversation.assistantId == bot.id && !conversation.isTemporary) {
                        val lastTurn = conversation.currentMessages.asReversed().takeWhile { it.role != MessageRole.USER }
                        val tools = lastTurn.flatMap { it.parts }.filterIsInstance<UIMessagePart.Tool>()
                        BotSavedSkills(
                            bot = bot,
                            chat = conversation.id,
                            recipients = setting.assistants.filter { it.isBot && it.id != bot.id },
                            canRun = conversation.agentModeEnabled,
                            canDistil = conversation.agentModeEnabled && !active && tools.isNotEmpty() &&
                                tools.all { it.isExecuted && it.approvalState !is ToolApprovalState.Denied },
                            onRun = { vm.handleMessageSend(listOf(it)) },
                        )
                    }
                    if (ownedBotChat) {
                        BotHistoryMenu(
                            nodes = conversation.messageNodes,
                            pinnedMessages = pinnedMessages,
                            onJumpToMessage = ::jumpToMessage,
                            onUnpin = ::unpin,
                        )
                    }
                    IconButton(onClick = { nav.navigate(Screen.BotInfo(botId = bot.id.toString(), conversationId = conversation.id.toString())) }) {
                        Icon(Lucide.Info, contentDescription = stringResource(R.string.bot_chat_info))
                    }
                }
                if (ownedBotChat && channelContext == null) {
                    TextButton(
                        onClick = { showFolder = true },
                        modifier = Modifier.padding(horizontal = 8.dp),
                    ) {
                        Text(
                            if (folder == null) stringResource(R.string.bot_working_folder)
                            else stringResource(R.string.bot_working_folder_selected, folder.name),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else if (channelContext != null && folder != null) {
                    Text(
                        stringResource(R.string.bot_working_folder_selected, folder.name),
                        modifier = Modifier.padding(start = 16.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (showThreadsButton) {
                    TextButton(onClick = { showThreads = true }, modifier = Modifier.padding(horizontal = 12.dp)) {
                        Text(
                            text = stringResource(
                                if (archived) R.string.bot_threads_archived else R.string.bot_threads_title,
                            ) + " · " + conversation.title.ifBlank {
                                stringResource(R.string.bot_info_untitled_conversation)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (bot.isBot && !conversation.isTemporary && setting.goalChannel(bot.id, conversationId) == null) {
                    BotGoalRunCard(
                        key = "chat:$conversationId",
                        goal = goals[conversationId]?.text.orEmpty(),
                        start = { it.startConversationGoal(bot.id, conversationId) },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        canStart = !active,
                    )
                }
                if (ownedBotChat && showUnreadContext && contextNode != null) {
                    BotUnreadContextCard(
                        message = contextNode.currentMessage,
                        onJump = {
                            contextNodeId = null
                            jumpToNode(contextNode.id)
                        },
                        onDismiss = { contextNodeId = null },
                    )
                }
                AnimatedVisibility(
                    visible = chipVisible && summary != null,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    summary?.let {
                        BotTaskChip(
                            current = it.current,
                            total = it.total,
                            title = it.title,
                            done = !active && it.allDone,
                            paused = paused,
                            onClick = { showTasks = true },
                        )
                    }
                }
            }
        }
    }

    ChatPageContent(
        onStartVoiceMode = startVoiceMode,
        inputState = vm.inputState,
        loadingJob = loadingJob,
        processingStatus = mergedStatus,
        setting = setting,
        bigScreen = false,
        conversation = conversation,
        hazeState = hazeState,
        navController = nav,
        vm = vm,
        chatListState = chatListState,
        enableWebSearch = enableWebSearch,
        currentChatModel = currentChatModel,
        errors = errors,
        onDismissError = { vm.dismissError(it) },
        onClearAllErrors = { vm.clearAllErrors() },
        botChrome = BotChatChrome(
            topBar = topBar,
            onOpenConversation = openConversation,
            archived = archived,
            mascot = bot.botMascot,
            pinnedMessageIds = pinnedIds,
            onTogglePin = if (ownedBotChat) {
                { id ->
                    if (id in pinnedIds) unpin(id) else storedPin = (pinnedIds + id).joinToString(",")
                }
            } else null,
            replySuggestion = replySuggestion.takeIf { maySuggest },
        ),
    )

    BotTaskProgressSheet(
        visible = showTasks,
        botName = botName,
        steps = steps,
        paused = paused,
        isGenerating = isGenerating,
        onDismiss = { showTasks = false },
        onPauseToggle = {
            if (paused) {
                paused = false
            } else {
                if (isGenerating) vm.stopGeneration()
                paused = true
            }
        },
        onTakeOver = {
            if (isGenerating) vm.stopGeneration()
            paused = true
            showTasks = false
        },
        onOpenVirtualDisplayManage = {
            showTasks = false
            nav.navigate(Screen.VirtualDisplays)
        },
    )
}

/** Small progress chip under the bar; it occupies its own row, never overlapping the messages. */
@Composable
private fun BotTaskChip(
    current: Int,
    total: Int,
    title: String,
    done: Boolean,
    paused: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!done && !paused) {
                    CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = when {
                        paused -> stringResource(R.string.bot_chat_task_paused)
                        done -> stringResource(R.string.bot_chat_task_done)
                        else -> stringResource(R.string.bot_chat_task_running, current, total, title)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.bot_chat_task_details),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.size(6.dp))
            LinearProgressIndicator(
                progress = { if (done) 1f else ((current - 1).coerceAtLeast(0) / total.toFloat().coerceAtLeast(1f)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
