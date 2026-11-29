package com.clma.app.ui.pages.chat

import com.clma.app.ui.motion.DrawerMotionScheme
import com.clma.app.ui.motion.Motion
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.core.Animatable
import com.clma.app.diagnostics.FunctionalDiagnostics
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import com.clma.app.ui.components.ui.AppDropdownMenu
import com.clma.app.ui.components.ui.AppMenuEntry
import me.rerere.hugeicons.stroke.Shield01
import android.net.Uri
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import com.clma.app.data.botmode.isBotAssistantId
import com.clma.app.ui.pages.chat.botmode.BotQuotaCard
import com.clma.app.ui.pages.chat.botmode.BotHandoffDetails
import com.clma.app.data.botmode.settings.availableBotChatModel
import com.clma.app.data.botmode.settings.fallbackLabel
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.adaptive.currentWindowDpSize
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dokar.sonner.ToastType
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import com.clma.app.ui.components.ui.rikkaGlassStyle
import com.clma.app.ui.components.ui.frostedPlate
import com.clma.app.ui.components.ui.frostedPlateSpec
import com.clma.app.ui.components.message.WallpaperOnlySelection
import com.clma.app.ui.theme.LocalDarkMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.clma.ai.provider.Model
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.ui.UIMessagePart
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.LeftToRightListBullet
import me.rerere.hugeicons.stroke.PlusSign
import com.clma.app.R
import com.clma.app.data.model.BotMascotChoice
import com.clma.app.costguards.TokenBudgetTracker
import com.clma.app.data.usage.TurnFooter
import com.clma.app.data.datastore.ChatLayout
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.effectiveChatLayout
import com.clma.app.data.ai.AssistantResolver
import com.clma.app.data.datastore.findProvider
import com.clma.app.data.datastore.getCurrentAssistant
import com.clma.app.data.datastore.getSelectedASRProvider
import com.clma.app.data.datastore.resolveChatModel
import com.clma.app.data.files.FilesManager
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.Conversation
import com.clma.app.data.repository.WorkspaceRepository
import com.clma.app.service.ChatError
import com.clma.app.ui.components.ai.ChatAttachmentPickerActions
import com.clma.app.Screen
import com.clma.app.data.datastore.shouldKeepScreenOn
import com.clma.app.ui.components.ai.ChatInput
import com.clma.app.ui.components.ai.ChatConversationSettingsPanel
import com.clma.app.data.botmode.withBotUnreadClearedConversation
import com.clma.app.ui.pages.bot.BotChatChrome
import com.clma.app.data.botmode.withBotUnreadClearedForAssistant
import com.composables.icons.lucide.MessageSquare
import com.composables.icons.lucide.EllipsisVertical
import com.composables.icons.lucide.X
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.SlidersHorizontal
import com.clma.app.ui.components.ui.KeepScreenOn
import com.clma.app.ui.components.ai.FilesPicker
import com.clma.app.ui.components.ai.completion.WorkspaceCompletionProvider
import com.clma.app.ui.components.ai.rememberChatAttachmentPickerActions
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.context.Navigator
import com.clma.app.ui.hooks.ChatInputState
import com.clma.app.subagent.SubAgentRegistry
import com.clma.app.subagent.SubAgentRun
import com.clma.app.subagent.SubAgentStatus
import com.clma.app.utils.base64Decode
import com.clma.app.utils.classifyChatAttachment
import com.clma.app.utils.guessMimeFromFileName
import com.clma.app.utils.navigateToChatPage
import com.clma.app.utils.toMessagePart
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

@Composable
fun ChatPage(id: Uuid, text: String?, files: List<Uri>, nodeId: Uuid? = null, isTemporary: Boolean = false, messageId: Uuid? = null) {
    val vm: ChatVM = koinViewModel(
        parameters = {
            parametersOf(id.toString(), isTemporary)
        }
    )
    val filesManager: FilesManager = koinInject()
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()

    val setting by vm.settings.collectAsStateWithLifecycle()
    val conversation by vm.conversationForUi.collectAsStateWithLifecycle()
    val loadingJob by vm.conversationJob.collectAsStateWithLifecycle()
    LaunchedEffect(loadingJob) {
        if (loadingJob == null) vm.clearPendingInterject()
    }
    LaunchedEffect(conversation.currentMessages) {
        vm.prunePendingInterject()
    }
    val processingStatus by vm.processingStatus.collectAsStateWithLifecycle()
    val currentChatModel by vm.currentChatModel.collectAsStateWithLifecycle()
    val enableWebSearch by vm.enableWebSearch.collectAsStateWithLifecycle()
    val errors by vm.errors.collectAsStateWithLifecycle()
    // U4 — the sub-agent registry is not collected anywhere in the UI today, so a parent turn that
    // dispatched background work had no live signal at all. Fold it into the status line the chat
    // already shows instead of adding a second surface.
    val subAgentRegistry: SubAgentRegistry = koinInject()
    val subAgentRuns by subAgentRegistry.runs.collectAsStateWithLifecycle()
    val subAgentStatus = subAgentStatusLine(subAgentRuns, conversation.id)
    val mergedStatus = listOfNotNull(processingStatus, subAgentStatus)
        .joinToString(separator = "  ·  ")
        .ifBlank { null }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val drawerCommands = rememberDrawerCommands(drawerState)
    val requestDrawerOpen = {
        FunctionalDiagnostics.event("drawer.open.request", System.identityHashCode(drawerState))
        drawerCommands.open()
    }
    // 与抽屉共享同一个 activity 级 ChatDrawerVM，返回键才能先退出多选而不是关掉抽屉。
    val activity = LocalContext.current as ComponentActivity
    val drawerVm: ChatDrawerVM = koinViewModel(viewModelStoreOwner = activity)
    val multiSelectActive by drawerVm.multiSelectActive.collectAsStateWithLifecycle()

    // Shared Haze state between the chat page and the drawer: the page marks its background +
    // message list as the blur source (hazeSource), so the drawer's glass panel refracts the
    // page sitting behind it instead of showing an opaque block.
    val hazeState = rememberHazeState()
    val softwareKeyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    // Whether the chat text field holds focus, reported up from ChatInput.
    var isTextInputFocused by remember { mutableStateOf(false) }

    // Hide the keyboard as soon as the drawer starts opening so popup transitions cannot reopen it.
    // Focus is only cleared when the text field actually holds it: an unconditional
    // clearFocus(force = true) also drops the window's view focus on every open, which the drawer's
    // own requestFocus() then takes back right as it settles, and on a fresh window that IME/insets
    // round trip showed up as a one-frame flash of the fully opened drawer.
    LaunchedEffect(drawerState.targetValue) {
        if (drawerState.targetValue == DrawerValue.Open) {
            softwareKeyboardController?.hide()
            if (shouldClearFocusOnDrawerOpen(drawerState.targetValue, isTextInputFocused)) {
                focusManager.clearFocus()
            }
        }
    }

    @Suppress("DEPRECATION")  // LocalWindowInfo replaces this in a future Compose bump
    val windowAdaptiveInfo = currentWindowDpSize()
    val isBigScreen =
        windowAdaptiveInfo.width > windowAdaptiveInfo.height && windowAdaptiveInfo.width >= 1100.dp

    // 进入大屏（永久抽屉）模式时重置抽屉状态为关闭，
    // 避免从横屏旋转回竖屏后，模态抽屉残留为打开状态且无法关闭（#1304）
    LaunchedEffect(isBigScreen) {
        if (isBigScreen && drawerState.isOpen) {
            drawerCommands.close()
        }
    }

    val startVoiceMode = rememberVoiceModeStarter(vm, setting)

    val inputState = vm.inputState

    // 初始化输入状态（处理传入的 files 和 text 参数）
    LaunchedEffect(files, text) {
        applyInitialChatInput(inputState, filesManager, files, text)
    }

    val chatListState = rememberLazyListState()
    LaunchedEffect(nodeId, messageId, conversation.messageNodes.size) {
        if (!vm.chatListInitialized && conversation.messageNodes.isNotEmpty()) {
            if (nodeId != null) {
                val node = conversation.messageNodes.find { it.id == nodeId }
                // Group index does not depend on the selected branch, so pick the branch and
                // scroll in the same pass instead of waiting for the conversation to re-emit.
                val branch = node?.messages?.indexOfFirst { it.id == messageId } ?: -1
                if (node != null && branch >= 0 && node.selectIndex != branch) {
                    vm.selectMessageBranch(nodeId, branch)
                }
                conversation.messageNodes.groupAutomaticCompactionMessages()
                    .displayIndexForNode(nodeId)?.let { chatListState.scrollToItem(it) }
            } else {
                chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
            }
            vm.chatListInitialized = true
        }
    }

    when {
        isBigScreen -> {
            PermanentNavigationDrawer(
                drawerContent = {
                    ChatDrawerContent(
                        navController = navController,
                        current = conversation,
                        vm = vm,
                        settings = setting,
                        hazeState = hazeState,
                    )
                }
            ) {
                ChatPageContent(
                    onStartVoiceMode = startVoiceMode,
                    inputState = inputState,
                    loadingJob = loadingJob,
                    processingStatus = mergedStatus,
                    setting = setting,
                    conversation = conversation,
                    drawerState = drawerState,
                    navController = navController,
                    vm = vm,
                    chatListState = chatListState,
                    hazeState = hazeState,
                    enableWebSearch = enableWebSearch,
                    currentChatModel = currentChatModel,
                    bigScreen = true,
                    errors = errors,
                    onDismissError = { vm.dismissError(it) },
                    onClearAllErrors = { vm.clearAllErrors() },
                    onOpenDrawer = requestDrawerOpen,
                    onInputFocusChanged = { isTextInputFocused = it },
                )
            }
        }

        else -> {
            val parentMotionScheme = MaterialTheme.motionScheme
            // The drawer gets a font-scale-independent density so a font size change (e.g. the UI
            // font size loading after the cold-start layout) can't reset its anchor state; the
            // app's real density is provided again inside. See drawerAnchorDensity.
            val appDensity = LocalDensity.current
            val drawerDensity = remember(appDensity.density) { drawerAnchorDensity(appDensity) }
            CompositionLocalProvider(LocalDensity provides drawerDensity) {
                MaterialTheme(motionScheme = DrawerMotionScheme) {
                    ModalNavigationDrawer(
                        drawerState = drawerState,
                        drawerContent = {
                            CompositionLocalProvider(LocalDensity provides appDensity) {
                                MaterialTheme(motionScheme = parentMotionScheme) {
                                    ChatDrawerContent(
                                        navController = navController,
                                        current = conversation,
                                        vm = vm,
                                        settings = setting,
                                        hazeState = hazeState,
                                    )
                                }
                            }
                        }
                    ) {
                        CompositionLocalProvider(LocalDensity provides appDensity) {
                            MaterialTheme(motionScheme = parentMotionScheme) {
                                ChatPageContent(
                                    onStartVoiceMode = startVoiceMode,
                                    inputState = inputState,
                                    loadingJob = loadingJob,
                                    processingStatus = mergedStatus,
                                    setting = setting,
                                    conversation = conversation,
                                    drawerState = drawerState,
                                    navController = navController,
                                    vm = vm,
                                    chatListState = chatListState,
                                    hazeState = hazeState,
                                    enableWebSearch = enableWebSearch,
                                    currentChatModel = currentChatModel,
                                    bigScreen = false,
                                    errors = errors,
                                    onDismissError = { vm.dismissError(it) },
                                    onClearAllErrors = { vm.clearAllErrors() },
                                    onOpenDrawer = requestDrawerOpen,
                                    onInputFocusChanged = { isTextInputFocused = it },
                                )
                            }
                        }
                    }
                }
            }
            DrawerBackHandlers(
                drawerState = drawerState,
                multiSelectActive = multiSelectActive,
                onExitMultiSelect = { drawerVm.requestExitMultiSelect() },
                onCloseDrawer = {
                    FunctionalDiagnostics.event("drawer.close.back", System.identityHashCode(drawerState))
                    drawerCommands.close()
                },
            )
        }
    }
}

/**
 * Back handling while the modal drawer is open: first leave multi-select, otherwise close the
 * drawer. State is read only here; Back can also cancel opening, and repeated Back during
 * closing is consumed rather than navigating away underneath the animation.
 */
@Composable
private fun DrawerBackHandlers(
    drawerState: DrawerState,
    multiSelectActive: Boolean,
    onExitMultiSelect: () -> Unit,
    onCloseDrawer: () -> Unit,
) {
    val drawerOpen = drawerBackEnabled(drawerState.currentValue, drawerState.targetValue, drawerState.isAnimationRunning)
    BackHandler(enabled = drawerOpen && multiSelectActive) {
        onExitMultiSelect()
    }
    BackHandler(enabled = drawerOpen && !multiSelectActive) {
        onCloseDrawer()
    }
}

/**
 * U4 — a one-line live summary of the sub-agent runs in flight, folded into the chat's existing
 * status line. Shows how many are running and how long the oldest has been going, and re-composes
 * once a second so the elapsed time keeps moving — the moving clock is the "still alive" signal
 * that was missing while a parent turn waited on background work. Returns null when none are
 * active, so the status line is exactly as before on an install that never dispatches.
 */
@Composable
internal fun subAgentStatusLine(runs: Map<String, SubAgentRun>, conversationId: Uuid): String? {
    // Only THIS conversation's runs: the registry is process-wide and spans every assistant,
    // so an unfiltered read made an unrelated chat announce "N sub-agents running".
    val active = runs.values.filter {
        (it.status == SubAgentStatus.RUNNING || it.status == SubAgentStatus.PENDING) &&
            it.parentChatId == conversationId.toString()
    }
    if (active.isEmpty()) return null
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active.size) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1_000)
        }
    }
    val oldestStartMs = active.minOf { it.startedAtMs }
    val elapsedSeconds = ((nowMs - oldestStartMs) / 1_000L).coerceAtLeast(0L)
    return stringResource(
        R.string.chat_page_subagents_running,
        active.size,
        formatElapsed(elapsedSeconds),
    )
}

private fun formatElapsed(seconds: Long): String {
    val minutes = seconds / 60
    val remaining = seconds % 60
    return "%d:%02d".format(minutes, remaining)
}

/**
 * The chat surface itself (list, input, sheets). Classic [ChatPage] calls it with its own title
 * bars; Bot mode's BotChatPage passes [botChrome] to swap only the chrome — no drawer, its own
 * bar — while sending, streaming, approvals and attachments stay exactly the same code.
 */
@Composable
internal fun ChatPageContent(
    onStartVoiceMode: () -> Unit,
    inputState: ChatInputState,
    loadingJob: Job?,
    processingStatus: String? = null,
    setting: Settings,
    bigScreen: Boolean,
    conversation: Conversation,
    drawerState: DrawerState,
    hazeState: HazeState,
    navController: Navigator,
    vm: ChatVM,
    chatListState: LazyListState,
    enableWebSearch: Boolean,
    currentChatModel: Model?,
    errors: List<ChatError>,
    onDismissError: (Uuid) -> Unit,
    onClearAllErrors: () -> Unit,
    onInputFocusChanged: (Boolean) -> Unit = {},
    botChrome: BotChatChrome? = null,
    onOpenDrawer: () -> Unit = {}, // Bot chat intentionally has no left drawer.
) {
    val scope = rememberCoroutineScope()
    // 换会话「先藏 → 落到底 → 再露」（学 Kelivo）：旧会话随页面淡出，新会话的消息列表
    // 在滚到底之前保持透明，落定后再用 180ms 淡入，避免先露半截列表再跳到底。
    // 每个会话是独立的导航条目 / ViewModel，所以中途再切走也只是丢弃这个条目，不会串台。
    val listReveal = remember { Animatable(if (vm.chatListInitialized) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (listReveal.value >= 1f) return@LaunchedEffect
        // 空会话永远不会 initialized，超时后直接显现。
        withTimeoutOrNull(ChatRevealTimeoutMs) {
            snapshotFlow { vm.chatListInitialized }.first { it }
        }
        // requestScrollToItem 在下一次布局才生效：等两帧确保已经落到底。
        withFrameNanos { }
        withFrameNanos { }
        listReveal.animateTo(1f, Motion.enter(Motion.FAST))
    }
    val toaster = LocalToaster.current
    val context = LocalContext.current
    val workspaceRepository: WorkspaceRepository = koinInject()
    val turnFooters by vm.turnFooters.collectAsStateWithLifecycle()
    var previewMode by rememberSaveable { mutableStateOf(false) }
    val assistant = AssistantResolver.forConversation(setting, conversation.assistantId).assistant
    val botChat = setting.isBotAssistantId(conversation.assistantId)
    val reviewAnchor = if (botChat) vm.botReviewAnchor.collectAsStateWithLifecycle(initialValue = null).value else null
    val displayedConversation = remember(conversation, reviewAnchor) {
        val anchorIndex = if (reviewAnchor == null) -1 else conversation.messageNodes.indexOfFirst {
            it.currentMessage.id == reviewAnchor
        }
        if (anchorIndex < 0) conversation else conversation.copy(
            messageNodes = conversation.messageNodes.mapIndexed { index, node ->
                if (index <= anchorIndex || node.role != com.clma.ai.core.MessageRole.ASSISTANT) node
                else node.copy(messages = node.messages.map { message ->
                    message.copy(parts = message.getTools(), translation = null, annotations = emptyList())
                })
            },
        )
    }
    val geminiLayout = botChrome == null && setting.displaySetting.effectiveChatLayout == ChatLayout.GEMINI
    val compressAndContinueLabel = stringResource(R.string.chat_suggestion_compress_continue)
    var showFilesSheet by remember { mutableStateOf(false) }
    var showConversationSettings by remember { mutableStateOf(false) }
    // Clear Bot-mode unread for this conversation / assistant while the chat is open.
    LaunchedEffect(conversation.id, setting.assistantId, setting.displaySetting.botModeEnabled) {
        if (botChrome != null || !setting.displaySetting.botModeEnabled) return@LaunchedEffect
        val ds = setting.displaySetting
        val cleared = ds
            .withBotUnreadClearedConversation(conversation.id)
            .withBotUnreadClearedForAssistant(setting.assistantId)
        if (cleared != ds) {
            vm.updateSettings(setting.copy(displaySetting = cleared))
        }
    }
    val attachmentPickerActions = rememberChatAttachmentPickerActions(
        inputState = inputState,
        setting = setting,
        onAttachmentAdded = { showFilesSheet = false },
    )
    val allowAudioVideoAttachments =
        currentChatModel?.findProvider(setting.providers) is ProviderSetting.Google

    val completionProviders = remember(assistant.workspaceId, conversation.workspaceCwd, workspaceRepository) {
        assistant.workspaceId?.let { workspaceId ->
            listOf(
                WorkspaceCompletionProvider(
                    workspaceId = workspaceId.toString(),
                    repository = workspaceRepository,
                    currentCwd = conversation.workspaceCwd,
                )
            )
        }.orEmpty()
    }

    // Model and search live on the input bar (model chip, search icon). The handlers stay here.
    val onUpdateChatModel: (Model) -> Unit = { model ->
        vm.setConversationChatModel(model)
    }

    TTSAutoPlay(vm = vm, setting = setting, conversation = conversation)

    val keepScreenOn = setting.displaySetting.keepScreenOnMode.shouldKeepScreenOn(
        inChat = true,
        generating = loadingJob != null,
    )
    if (keepScreenOn) {
        KeepScreenOn()
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        AssistantBackground(
            setting = setting,
            emptyConversation = conversation.messageNodes.isEmpty(),
            // Keyed so the usage line under replies can blur the wallpaper alone.
            modifier = Modifier.hazeSource(hazeState, key = CHAT_WALLPAPER_HAZE_KEY),
        )
        GeminiChatDrawer(
            enabled = geminiLayout,
            settings = setting,
            conversation = conversation,
            turnFooters = turnFooters,
            previewMode = previewMode,
            onTogglePreview = { previewMode = !previewMode },
            onNewChat = { navigateToChatPage(navController) },
            onNewTemporaryChat = { navigateToChatPage(navController, isTemporary = true) },
        ) { openChatDrawer ->
            Scaffold(
                // The title bar is drawn inside the content instead (see the overlay below): Scaffold
                // places its content over the top bar, and the conversation has to scroll UNDER the
                // title and fade out behind it.
                topBar = {},
                bottomBar = composer@{
                    if (botChrome?.archived == true) {
                        Text(
                            text = stringResource(R.string.bot_threads_restore_before_sending),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        return@composer
                    }
                    val messageQueue by vm.messageQueue.collectAsStateWithLifecycle()
                    val voiceState by vm.voiceSession.state.collectAsStateWithLifecycle()
                    val modelSwitchNotice = if (botChat) vm.botModelSwitchNotice.collectAsStateWithLifecycle().value else null
                    val quotaWait = if (botChat) vm.botQuotaWait.collectAsStateWithLifecycle(initialValue = null).value else null
                    val visibleQuotaWait = remember(quotaWait, conversation.assistantId, conversation.messageNodes) {
                        quotaWait?.takeIf { it.matches(conversation) }
                    }
                    val botPaused = if (botChat) {
                        val pauseState = remember(vm, conversation.assistantId) { vm.observeBotPaused(conversation.assistantId) }
                        pauseState.collectAsStateWithLifecycle(initialValue = false).value
                    } else false
                    ChatInput(
                        statusContent = {
                            if (botChat) {
                                val handoffs = remember(vm, conversation.assistantId) {
                                    vm.observeBotHandoffs(conversation.assistantId)
                                }.collectAsStateWithLifecycle(initialValue = emptyList()).value
                                BotHandoffDetails(
                                    handoffs = handoffs,
                                    conversationId = conversation.id,
                                    assistants = setting.assistants,
                                    canOpen = vm::canOpenBotHandoff,
                                    onOpen = { botId, chatId ->
                                        navController.navigate(Screen.BotChat(botId.toString(), chatId.toString()))
                                    },
                                )
                            }
                            if (botChat && conversation.chatModelId != null &&
                                setting.availableBotChatModel(conversation.chatModelId) == null
                            ) {
                                val fallback = setting.resolveChatModel(conversation.chatModelId, conversation.assistantId)
                                Text(
                                    if (fallback == null) stringResource(R.string.bot_fallback_no_default)
                                    else stringResource(R.string.bot_fallback_using_default, fallback.fallbackLabel()),
                                )
                            }
                            modelSwitchNotice?.let { Text(it) }
                            if (botPaused) Text(stringResource(R.string.bot_quota_paused_message))
                            visibleQuotaWait?.let { wait ->
                                BotQuotaCard(
                                    wait = wait,
                                    busy = loadingJob != null || botPaused,
                                    onCancel = { vm.cancelBotQuotaWait(wait.id) },
                                    onRetry = { vm.retryBotQuotaWait(wait.id) },
                                )
                            }
                        },
                        onStartVoiceMode = onStartVoiceMode,
                        onInputFocusChanged = onInputFocusChanged,
                        voiceState = voiceState,
                        onStopVoiceMode = vm.voiceSession::stop,
                        onToggleVoiceProgress = vm.voiceSession::toggleProgress,
                        state = inputState,
                        messageQueue = messageQueue,
                        onRemoveQueuedMessage = vm::removeQueuedMessage,
                        onBeginEditQueuedMessage = vm::beginEditQueuedMessage,
                        onFinishEditQueuedMessage = vm::finishEditQueuedMessage,
                        onResumeMessageQueue = vm::resumeMessageQueue,
                        loading = loadingJob != null,
                        settings = setting,
                        hazeState = hazeState,
                        completionProviders = completionProviders,
                        botReplySuggestion = botChrome?.replySuggestion,
                        onCancelClick = {
                            vm.stopGeneration()
                        },
                        onSendClick = {
                            // Settings.dummy() is still standing in for the real settings: nothing
                            // resolves yet, so do nothing (the draft stays) rather than misreport.
                            if (setting.init || (botPaused && !inputState.isEditing())) return@ChatInput
                            if (currentChatModel == null) {
                                toaster.show(
                                    context.getString(R.string.chat_select_model_first),
                                    type = ToastType.Error,
                                )
                                // Dead-end fix: instead of only refusing, take the user to the
                                // first-run checklist so they can see everything that still needs
                                // setting up — and land on the "add a model" step.
                                navController.navigate(Screen.GettingStarted)
                                return@ChatInput
                            }
                            if (inputState.isEditing()) {
                                vm.handleMessageEdit(
                                    parts = inputState.getContents(),
                                    messageId = inputState.editingMessage!!,
                                )
                            } else {
                                vm.handleMessageSend(inputState.getContents())
                                scope.launch {
                                    delay(100.milliseconds)
                                    chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
                                }
                            }
                            inputState.clearInput()
                        },
                        onLongSendClick = {
                            if (botPaused && !inputState.isEditing()) return@ChatInput
                            if (inputState.isEditing()) {
                                vm.handleMessageEdit(
                                    parts = inputState.getContents(),
                                    messageId = inputState.editingMessage!!,
                                )
                            } else {
                                vm.handleMessageSend(content = inputState.getContents(), answer = false)
                                scope.launch {
                                    chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
                                }
                            }
                            inputState.clearInput()
                        },
                        onInterjectClick = if (setting.displaySetting.enableInterject) {
                            {
                                // 生成中插话：并入当前回合，而不是排队等本轮结束。
                                // 竞态下（生成刚好结束）保留草稿并提示，不静默吞掉输入。
                                if (vm.interjectMessage(inputState.getContents())) {
                                    inputState.clearInput()
                                    scope.launch {
                                        delay(100.milliseconds)
                                        chatListState.requestScrollToItem(conversation.currentMessages.size + 5)
                                    }
                                } else {
                                    toaster.show(context.getString(R.string.chat_interject_unavailable))
                                }
                            }
                        } else null,
                        pendingInterject = vm.pendingInterject != null,
                        onCancelInterject = vm::cancelInterject,
                        onUpdateAssistant = {
                            vm.updateSettings(
                                setting.copy(
                                    assistants = setting.assistants.map { assistant ->
                                        if (assistant.id == it.id) {
                                            it
                                        } else {
                                            assistant
                                        }
                                    }
                                )
                            )
                        },
                        conversationChatModelId = conversation.chatModelId,
                        onUpdateChatModel = onUpdateChatModel,
                        onUpdateModelReasoningLevel = { model, level ->
                            vm.setModelReasoningLevel(model, level)
                        },
                        onUpdateModelServiceTier = { model, tier ->
                            vm.setModelServiceTier(model, tier)
                        },
                        onMoreClick = {
                            showFilesSheet = true
                        },
                    )
                },
                containerColor = Color.Transparent,
            ) { innerPadding ->
                // The title bar rides above the message list, so its measured height is what the list
                // has to stay clear of at rest; the rest of the inset becomes content padding, which is
                // what lets messages scroll underneath the bar.
                var topBarHeightPx by remember { mutableStateOf(0) }
                val topBarHeight = with(LocalDensity.current) { topBarHeightPx.toDp() }
                val layoutDirection = LocalLayoutDirection.current
                val listInset = PaddingValues(
                    start = innerPadding.calculateLeftPadding(layoutDirection),
                    top = if (topBarHeightPx > 0) {
                        topBarHeight
                    } else {
                        innerPadding.calculateTopPadding() + 64.dp
                    },
                    end = innerPadding.calculateRightPadding(layoutDirection),
                    bottom = innerPadding.calculateBottomPadding(),
                )

                Box(modifier = Modifier.fillMaxSize()) {
                    ChatList(
                        revealAlpha = { listReveal.value },
                        botMessageContent = if (botChrome != null) {
                            { message ->
                                BotChatMessageContent(
                                    message = message,
                                    conversation = conversation,
                                    loading = loadingJob != null,
                                    onReaction = vm::toggleBotReaction,
                                    onWidgetResponse = vm::submitBotWidget,
                                )
                            }
                        } else null,
                        botMascot = botChrome?.mascot ?: BotMascotChoice.NONE,
                        innerPadding = listInset,
                        conversation = displayedConversation,
                        turnFooters = turnFooters,
                        state = chatListState,
                        loading = loadingJob != null,
                        processingStatus = processingStatus,
                        previewMode = previewMode,
                        // Bot chat: user bubbles, plain-text replies.
                        settings = if (botChrome == null) {
                            setting
                        } else {
                            setting.copy(displaySetting = setting.displaySetting.copy(showAssistantBubble = false))
                        },
                        hazeState = hazeState,
                        errors = errors,
                        onDismissError = onDismissError,
                        onClearAllErrors = onClearAllErrors,
                        onRegenerate = {
                            vm.regenerateAtMessage(it)
                        },
                        onEdit = {
                            inputState.editingMessage = it.id
                            inputState.setContents(it.parts)
                        },
                        onForkMessage = {
                            scope.launch {
                                val fork = vm.forkMessage(message = it)
                                if (botChrome != null) {
                                    botChrome.onOpenConversation(fork.id)
                                } else {
                                    navigateToChatPage(navController, chatId = fork.id, isTemporary = fork.isTemporary)
                                }
                            }
                        },
                        onDelete = {
                            // Deletion is persisted by ChatService and must not be blocked by a
                            // stale UI job reference (especially after an offline/disconnected turn).
                            vm.deleteMessage(it)
                        },
                        onUpdateMessage = { newNode ->
                            vm.selectMessageBranch(newNode.id, newNode.selectIndex)
                            vm.saveConversationAsync()
                        },
                        onClickSuggestion = { suggestion ->
                            if (suggestion == compressAndContinueLabel) {
                                // Not a message: compress the history, then resume the turn.
                                vm.compressAndContinue()
                            } else {
                                inputState.editingMessage = null
                                inputState.setMessageText(suggestion)
                            }
                        },
                        onTranslate = { message, locale ->
                            vm.translateMessage(message, locale)
                        },
                        onClearTranslation = { message ->
                            vm.clearTranslationField(message.id)
                        },
                        onJumpToMessage = { targetNodeId ->
                            previewMode = false
                            conversation.messageNodes.groupAutomaticCompactionMessages()
                                .displayIndexForNode(targetNodeId)?.let { index ->
                                    scope.launch { chatListState.requestScrollToItem(index) }
                                }
                        },
                        onToolApproval = { toolCallId, approved, reason, scope, toolName ->
                            vm.handleToolApproval(toolCallId, approved, reason, scope, toolName)
                        },
                        onToolAnswer = { toolCallId, answer ->
                            vm.handleToolAnswer(toolCallId, answer)
                        },
                        onRerunTool = { toolCallId ->
                            vm.rerunTool(toolCallId)
                        },
                        pinnedMessageIds = botChrome?.pinnedMessageIds.orEmpty(),
                        onTogglePin = botChrome?.onTogglePin,
                        onToggleFavorite = { node ->
                            vm.toggleMessageFavorite(node)
                        },
                        onConversationSystemPromptChange = { newPrompt ->
                            vm.updateCustomSystemPrompt(newPrompt)
                            vm.saveConversationAsync()
                        },
                    )
                    val darkTheme = LocalDarkMode.current
                    // Fade scrims over the list: content dissolves as it slides under the top bar
                    // (top dissolve) and down into the floating input bar (bottom dissolve), while
                    // the liquid glass controls refract whatever passes behind them.
                    val photoShown = chatPhotoShown(
                        effectiveBackground(
                            darkTheme = darkTheme,
                            background = assistant.background,
                            darkBackground = assistant.darkBackground,
                            lightBackground = assistant.lightBackground,
                            mode = assistant.backgroundMode,
                        ),
                        assistant.useGradientBackground,
                    )
                    val topFade = titleBarFade(
                        darkTheme = darkTheme,
                        photoShown = photoShown,
                    )
                    val bottomFade = bottomBarFade(darkTheme = darkTheme, photoShown = photoShown)
                    val fadeColor = MaterialTheme.colorScheme.background
                    // CLEAN 与 MODERN 都走顶栏面板，不需要顶部溶解。
                    val chatLayout = setting.displaySetting.effectiveChatLayout
                    val cleanLayout = chatLayout != ChatLayout.ORIGINAL
                    // Bot chat's bar is an opaque panel of its own, like the clean layouts.
                    val topDissolve = !cleanLayout && botChrome == null

                    // Top dissolve: extends below the title bar so incoming/outgoing messages
                    // fade in/out smoothly instead of clipping abruptly at the bar's bottom edge.
                    // The clean layout has a real panel up there (CleanTopBarPanel) with an edge and a
                    // fill of its own, so it needs no dissolve — and the dissolve was the white haze
                    // that made the top look wrong over a photo.
                    val topFadeExtension = 40.dp
                    val topFadeHeight = if (topBarHeightPx > 0) {
                        topBarHeight + topFadeExtension
                    } else {
                        innerPadding.calculateTopPadding() + 64.dp + topFadeExtension
                    }
                    // 现代的顶栏是一块悬浮卡片，和屏幕顶边之间留了状态栏那一条；
                    // 给那一条一层很短的淡出，免得消息文字滚到状态栏图标底下。
                    if (chatLayout == ChatLayout.MODERN && botChrome == null) {
                        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(statusBarTop + 12.dp)
                                .background(
                                    Brush.verticalGradient(
                                        0f to fadeColor.copy(alpha = topFade.topAlpha),
                                        0.7f to fadeColor.copy(alpha = topFade.topAlpha * 0.6f),
                                        1f to Color.Transparent,
                                    )
                                )
                        )
                    }
                    if (topDissolve) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(topFadeHeight)
                                .background(
                                    Brush.verticalGradient(
                                        0f to fadeColor.copy(alpha = topFade.topAlpha),
                                        (if (topBarHeightPx > 0) (topBarHeight / topFadeHeight).coerceIn(0.3f, 0.7f) else 0.5f) to
                                            fadeColor.copy(alpha = topFade.midAlpha),
                                        1f to Color.Transparent,
                                    )
                                )
                        )
                    }

                    // Bottom dissolve: smooth fade-out as messages slide down toward the bottom bar.
                    val bottomBarHeight = innerPadding.calculateBottomPadding()
                    val bottomFadeExtension = 48.dp
                    val bottomFadeHeight = bottomBarHeight + bottomFadeExtension
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(bottomFadeHeight)
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    (bottomFadeExtension / bottomFadeHeight).coerceIn(0.2f, 0.6f) to
                                        fadeColor.copy(alpha = bottomFade.midAlpha),
                                    1f to fadeColor.copy(alpha = bottomFade.bottomAlpha),
                                )
                            )
                    )

                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .onSizeChanged { topBarHeightPx = it.height },
                    ) {
                        if (botChrome != null) {
                            // Measured like every bar here, so whatever the bot bar shows under
                            // itself (the task chip) pushes the list down instead of covering it.
                            botChrome.topBar()
                        } else if (geminiLayout) {
                            Row(
                                modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (!bigScreen) {
                                    IconButton(onClick = onOpenDrawer) {
                                        Icon(Lucide.MessageSquare, stringResource(R.string.menu), Modifier.size(24.dp))
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                IconButton(
                                    onClick = {
                                        if (previewMode) {
                                            previewMode = false
                                        } else {
                                            showConversationSettings = true
                                        }
                                    },
                                ) {
                                    Icon(
                                        if (previewMode) Lucide.X else Lucide.SlidersHorizontal,
                                        stringResource(
                                            if (previewMode) R.string.chat_conversation_settings_exit_preview
                                            else R.string.chat_conversation_settings_a11y,
                                        ),
                                    )
                                }
                                IconButton(onClick = openChatDrawer) {
                                    Icon(Lucide.EllipsisVertical, stringResource(R.string.accessibility_chat_options), Modifier.size(24.dp))
                                }
                            }
                        } else if (chatLayout != ChatLayout.ORIGINAL) {
                            CleanTopBarPanel(settings = setting, hazeState = hazeState) {
                                CleanTopBar(
                                    settings = setting,
                                    conversation = conversation,
                                    turnFooters = turnFooters,
                                    onOpenDrawer = onOpenDrawer,
                                    bigScreen = bigScreen,
                                    previewMode = previewMode,
                                    onOpenConversationSettings = { showConversationSettings = true },
                                    onExitPreview = { previewMode = false },
                                    onNewChat = { navigateToChatPage(navController) },
                                    onNewTemporaryChat = { navigateToChatPage(navController, isTemporary = true) },
                                )
                            }
                        } else TopBar(
                            settings = setting,
                            conversation = conversation,
                            turnFooters = turnFooters,
                            bigScreen = bigScreen,
                            onOpenDrawer = onOpenDrawer,
                            hazeState = hazeState,
                            previewMode = previewMode,
                            onNewChat = {
                                navigateToChatPage(navController)
                            },
                            onNewTemporaryChat = {
                                navigateToChatPage(navController, isTemporary = true)
                            },
                            onOpenConversationSettings = { showConversationSettings = true },
                            onExitPreview = { previewMode = false },
                        )
                    }

                    ChatConversationSettingsPanel(
                        visible = showConversationSettings,
                        onDismiss = { showConversationSettings = false },
                        conversation = conversation,
                        assistant = assistant,
                        settings = setting,
                        enableSearch = enableWebSearch,
                        model = currentChatModel,
                        mcpManager = vm.mcpManager,
                        onUpdateSearchMode = vm::setSearchMode,
                        onUpdateSearchService = vm::setSearchService,
                        onUpdateAssistant = { updated ->
                            vm.updateSettings(
                                setting.copy(
                                    assistants = setting.assistants.map { a ->
                                        if (a.id == updated.id) updated else a
                                    }
                                )
                            )
                        },
                        onUpdateConversation = { edited ->
                            vm.applyStreamingSafeConversationEdit { current ->
                                current.copy(
                                    workspaceCwd = if (edited.workspaceCwd != conversation.workspaceCwd) {
                                        edited.workspaceCwd
                                    } else {
                                        current.workspaceCwd
                                    },
                                    modeInjectionIds = if (edited.modeInjectionIds != conversation.modeInjectionIds) {
                                        edited.modeInjectionIds
                                    } else {
                                        current.modeInjectionIds
                                    },
                                    lorebookIds = if (edited.lorebookIds != conversation.lorebookIds) {
                                        edited.lorebookIds
                                    } else {
                                        current.lorebookIds
                                    },
                                )
                            }
                            vm.saveConversationAsync()
                        },
                        onCompressContext = { additionalPrompt, targetTokens, keepRecentMessages ->
                            vm.handleCompressContext(additionalPrompt, targetTokens, keepRecentMessages)
                        },
                        onOpenMessageOutline = { previewMode = true },
                        modifier = Modifier.padding(top = topBarHeight),
                    )
                }
            }
        }

        if (showFilesSheet) {
            ChatFilesPickerSheet(
                inputState = inputState,
                setting = setting,
                conversation = conversation,
                assistant = assistant,
                vm = vm,
                attachmentPickerActions = attachmentPickerActions,
                onStartVoiceMode = onStartVoiceMode,
                onDismiss = { showFilesSheet = false },
            )
        }
    }
}

@Composable
private fun ChatFilesPickerSheet(
    inputState: ChatInputState,
    setting: Settings,
    conversation: Conversation,
    assistant: Assistant,
    vm: ChatVM,
    attachmentPickerActions: ChatAttachmentPickerActions,
    onStartVoiceMode: () -> Unit,
    onDismiss: () -> Unit,
) {
    val voiceState by vm.voiceSession.state.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val filesSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(
        sheetState = filesSheetState,
        onDismissRequest = onDismiss,
    ) {
        FilesPicker(
            conversation = conversation,
            state = inputState,
            assistant = assistant,
            onDismiss = onDismiss,
            onTakePic = attachmentPickerActions.onTakePicture,
            onPickImage = attachmentPickerActions.onPickImage,
            onPickVideo = attachmentPickerActions.onPickVideo,
            onPickAudio = attachmentPickerActions.onPickAudio,
            onPickFile = attachmentPickerActions.onPickFile,
            onStartVoiceMode = if (
                setting.getSelectedASRProvider()?.supportsServerVadVoiceMode == true &&
                voiceState.phase == VoicePhase.Off
            ) {
                {
                    onDismiss()
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    onStartVoiceMode()
                }
            } else null,
        )
    }
}

@Composable
private fun TopBar(
    settings: Settings,
    conversation: Conversation,
    turnFooters: Map<String, TurnFooter>,
    onOpenDrawer: () -> Unit,
    hazeState: HazeState,
    bigScreen: Boolean,
    previewMode: Boolean,
    onOpenConversationSettings: () -> Unit,
    onExitPreview: () -> Unit,
    onNewChat: () -> Unit,
    onNewTemporaryChat: () -> Unit = {},
) {
    val toaster = LocalToaster.current
    // 与抽屉的 Rename 菜单项共享同一个重命名对话框状态，见 ChatDrawerVM.conversationToRename
    val activity = LocalContext.current as ComponentActivity
    val drawerVm: ChatDrawerVM = koinViewModel(viewModelStoreOwner = activity)
    var showNewChatMenu by remember { mutableStateOf(false) }

    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
        navigationIcon = {
            if (!bigScreen) {
                GlassTopBarButton(
                    onClick = onOpenDrawer,
                    hazeState = hazeState,
                    glass = settings.displaySetting.effectiveChatLayout.let { it != ChatLayout.CLEAN && it != ChatLayout.MODERN },
                ) {
                    Icon(HugeIcons.LeftToRightListBullet, stringResource(R.string.menu))
                }
            }
        },
        title = {
            val editTitleWarning = stringResource(R.string.chat_page_edit_title_warning)
            val assistant = settings.getCurrentAssistant()
            val titleOnPhoto = looseTextNeedsPhotoPlate(
                darkTheme = LocalDarkMode.current,
                photoShown = chatPhotoShown(
                    effectiveBackground(
                        darkTheme = LocalDarkMode.current,
                        background = assistant.background,
                        darkBackground = assistant.darkBackground,
                        lightBackground = assistant.lightBackground,
                        mode = assistant.backgroundMode,
                    ),
                    assistant.useGradientBackground,
                ),
            )
            // API 31+: a frosted pill, the same full rounding as the glass buttons beside it.
            // Older devices keep the flat 0.86 plate.
            val titleFrost = frostedPlateSpec(titleOnPhoto, Build.VERSION.SDK_INT)
            val titleShape = if (titleFrost != null) RoundedCornerShape(percent = 50) else RoundedCornerShape(12.dp)
            Surface(
                onClick = {
                    if (conversation.messageNodes.isNotEmpty()) {
                        drawerVm.requestRenameConversation(conversation)
                    } else {
                        toaster.show(editTitleWarning, type = ToastType.Warning)
                    }
                },
                modifier = if (titleFrost != null) {
                    Modifier.frostedPlate(hazeState, titleShape, titleFrost)
                } else {
                    Modifier
                },
                shape = titleShape,
                color = if (titleOnPhoto && titleFrost == null) {
                    MaterialTheme.colorScheme.surface.copy(alpha = PHOTO_TITLE_PLATE_ALPHA)
                } else {
                    Color.Transparent
                },
            ) {
                Column(
                    modifier = when {
                        titleFrost != null -> Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
                        titleOnPhoto -> Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                        else -> Modifier
                    },
                ) {
                    val model = settings.resolveChatModel(conversation.chatModelId, conversation.assistantId)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (conversation.isTemporary && conversation.title.isBlank()) {
                                stringResource(R.string.chat_page_temporary_chat)
                            } else {
                                conversation.title.ifBlank { stringResource(R.string.chat_page_new_chat) }
                            },
                            maxLines = 1,
                            style = MaterialTheme.typography.bodyMedium,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (conversation.isTemporary) {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                HugeIcons.Shield01,
                                contentDescription = stringResource(R.string.chat_page_temporary_chat),
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (model != null) {
                        // Aggregate conversation token consumption across all turns and tool calls.
                        // UsageLedger (turnFooters) is the ground truth (includes all tool loop steps);
                        // fallback to TokenBudgetTracker for legacy or imported conversations without ledger rows.
                        val usedTokens = remember(turnFooters, conversation) {
                            conversationUsedTokens(turnFooters, conversation)
                        }
                        // One Text ellipsizes from the end, so a long assistant or model name
                        // clips the count ("0 t..."). Same split as CleanTopBar: only the name may
                        // ellipsize. Custom measure, not weight, so the frosted pill still hugs the
                        // text instead of stretching to the title slot.
                        TopBarSubtitleLine(
                            assistantName = assistant.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) },
                            modelName = model.displayName,
                            usedTokens = usedTokens,
                            color = LocalContentColor.current.copy(0.65f),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.sp,
                            ),
                        )
                    }
                }
            }
        },
        actions = {
            GlassTopBarButton(
                onClick = {
                    if (previewMode) onExitPreview() else onOpenConversationSettings()
                },
                hazeState = hazeState,
                glass = settings.displaySetting.effectiveChatLayout.let { it != ChatLayout.CLEAN && it != ChatLayout.MODERN },
            ) {
                Icon(
                    if (previewMode) HugeIcons.Cancel01 else Lucide.SlidersHorizontal,
                    stringResource(
                        if (previewMode) R.string.chat_conversation_settings_exit_preview
                        else R.string.chat_conversation_settings_a11y,
                    ),
                )
            }

            Box {
                GlassTopBarButton(
                    onClick = {
                        showNewChatMenu = true
                    },
                    hazeState = hazeState,
                    glass = settings.displaySetting.effectiveChatLayout.let { it != ChatLayout.CLEAN && it != ChatLayout.MODERN },
                ) {
                    Icon(HugeIcons.PlusSign, stringResource(R.string.chat_page_new_message))
                }
                AppDropdownMenu(
                    expanded = showNewChatMenu,
                    onDismissRequest = { showNewChatMenu = false },
                    softMotion = true,
                    // Keep the temporary-chat description from widening the popup.
                    modifier = Modifier.widthIn(max = 240.dp),
                    items = listOf(
                        AppMenuEntry(
                            text = stringResource(R.string.chat_page_new_chat),
                            icon = HugeIcons.PlusSign,
                            onClick = {
                                showNewChatMenu = false
                                onNewChat()
                            }
                        ),
                        AppMenuEntry(
                            text = stringResource(R.string.chat_page_temporary_chat),
                            icon = HugeIcons.Shield01,
                            supporting = stringResource(R.string.chat_page_temporary_chat_desc),
                            onClick = {
                                showNewChatMenu = false
                                onNewTemporaryChat()
                            }
                        )
                    )
                )
            }
        },
    )
}

/**
 * The title bar keeps its transparent background (the conversation shows through); only the three
 * buttons get a glass disc each, so they stay legible over whatever scrolls behind them.
 */
@Composable
private fun GlassTopBarButton(
    onClick: () -> Unit,
    hazeState: HazeState,
    glass: Boolean = false,
    content: @Composable () -> Unit,
) {
    // 液态玻璃是动态折射材质:每个挂载点都在每个 vsync 重新捕获源层并重算折射。
    // 干净/现代布局的顶栏本身已经是一块玻璃面板,再给每个按钮各叠一块,等于把同一次
    // 重算做三遍——聊天页完全静止也会持续出帧。只有顶栏没有面板兜底的布局(Gemini)
    // 才保留按钮玻璃,其余退回静态半透明圆盘,视觉差异很小但不再逐帧重算。
    Surface(
        onClick = onClick,
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .size(40.dp)
            .clip(CircleShape)
            .then(
                if (glass) {
                    Modifier.hazeGlass(
                        input = HazeInput.Sources(hazeState, selection = WallpaperOnlySelection),
                        style = rikkaGlassStyle(CircleShape, blurRadius = 12.dp, depth = 0.4f),
                    )
                } else {
                    Modifier
                }
            ),
        shape = CircleShape,
        color = if (glass) Color.Transparent else MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        tonalElevation = 0.dp,
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

/**
 * Regular-bar subtitle: "assistant / model" plus " / N tokens".
 *
 * A single [Text] with [TextOverflow.Ellipsis] clips the end, so a long assistant or model
 * name turns the count into "0 t...". The token suffix is measured first and always placed;
 * only the name gets the remaining width. The layout reports the sum of the two, not the
 * incoming max width, so the frosted title pill keeps hugging the text. A weighted
 * Row would stretch that pill to the title slot.
 */
@Composable
private fun TopBarSubtitleLine(
    assistantName: String,
    modelName: String,
    usedTokens: Long,
    color: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    Layout(
        modifier = modifier,
        content = {
            Text(
                text = topBarSubtitleName(assistantName, modelName),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                color = color,
                style = style,
            )
            Text(
                text = topBarTokenSuffix(usedTokens),
                maxLines = 1,
                softWrap = false,
                // Last resort only: the suffix is given the full width first, so this clips
                // solely when " / N tokens" itself is wider than the title slot.
                overflow = TextOverflow.Ellipsis,
                color = color,
                style = style,
            )
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val token = measurables[1].measure(loose.copy(maxWidth = constraints.maxWidth))
        val nameMax = if (constraints.hasBoundedWidth) {
            (constraints.maxWidth - token.width).coerceAtLeast(0)
        } else {
            constraints.maxWidth
        }
        val name = measurables[0].measure(loose.copy(maxWidth = nameMax))
        val width = (name.width + token.width).coerceAtLeast(constraints.minWidth).let { raw ->
            if (constraints.hasBoundedWidth) raw.coerceAtMost(constraints.maxWidth) else raw
        }
        val height = maxOf(name.height, token.height).coerceAtLeast(constraints.minHeight).let { raw ->
            if (constraints.hasBoundedHeight) raw.coerceAtMost(constraints.maxHeight) else raw
        }
        layout(width, height) {
            name.placeRelative(0, (height - name.height) / 2)
            token.placeRelative(name.width, (height - token.height) / 2)
        }
    }
}

/** 换会话时等待列表落底的上限；空会话或加载慢时到点直接显现。 */
private const val ChatRevealTimeoutMs = 180L

/** Fills the composer with shared / prefilled [files] and base64 [text]; also used by the Bot chat page. */
internal suspend fun applyInitialChatInput(
    inputState: ChatInputState,
    filesManager: FilesManager,
    files: List<Uri>,
    text: String?,
) {
    if (files.isNotEmpty()) {
        // Pair each source URI with its copied local file. createChatFilesByContents may
        // skip failures, so zip by successful copies in order rather than assuming 1:1.
        val localFiles = filesManager.createChatFilesByContents(files)
        val parts = buildList {
            // Best-effort: walk sources and locals in parallel when counts match; otherwise
            // classify each local file from its on-disk name.
            if (localFiles.size == files.size) {
                localFiles.forEachIndexed { index, local ->
                    val source = files[index]
                    val fileName = filesManager.getFileNameFromUri(source)
                        ?: local.lastPathSegment
                        ?: "file"
                    val mime = filesManager.getFileMimeType(source)
                        ?: guessMimeFromFileName(fileName)
                        ?: "application/octet-stream"
                    add(
                        classifyChatAttachment(fileName, mime).toMessagePart(
                            localUri = local.toString(),
                            fileName = fileName,
                            mime = mime,
                        )
                    )
                }
            } else {
                localFiles.forEach { local ->
                    val fileName = local.lastPathSegment ?: "file"
                    val mime = guessMimeFromFileName(fileName)
                        ?: "application/octet-stream"
                    add(
                        classifyChatAttachment(fileName, mime).toMessagePart(
                            localUri = local.toString(),
                            fileName = fileName,
                            mime = mime,
                        )
                    )
                }
            }
        }
        inputState.messageContent = parts
    }
    text?.base64Decode()?.let { decodedText ->
        if (decodedText.isNotEmpty()) {
            inputState.setMessageText(decodedText)
        }
    }
}
