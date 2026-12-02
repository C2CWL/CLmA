package com.clma.app.ui.pages.chat

import androidx.compose.ui.graphics.graphicsLayer
import com.clma.app.ui.motion.Motion
import android.os.SystemClock
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import org.koin.compose.koinInject

import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Tick01
import me.rerere.hugeicons.stroke.CursorPointer01
import me.rerere.hugeicons.stroke.Search01
import me.rerere.hugeicons.stroke.Cancel01
import com.clma.app.data.ai.privacy.ChatContactAliases
import com.clma.app.data.usage.TurnFooter
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.ai.ui.UIMessage
import com.clma.app.ui.pages.chat.botmode.BotAppCards
import com.clma.app.R
import com.clma.app.data.model.BotMascotChoice
import com.clma.app.ui.components.ui.GenerationPhase
import com.clma.app.ui.pages.bot.BotMascot
import com.clma.app.ui.pages.bot.BotMascotState
import com.clma.app.data.datastore.ChatLayout
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.effectiveChatLayout
import com.clma.app.data.ai.AssistantResolver
import com.clma.app.data.model.AssistantBackgroundMode
import com.clma.app.data.model.Conversation
import com.clma.app.data.model.MessageNode
import com.clma.app.data.botmode.actions.BotSkillRuns
import com.clma.app.data.model.isBot
import com.clma.app.ui.pages.bot.BotSkillRunCard
import com.clma.app.service.ChatError
import com.clma.app.ui.components.message.BotConversationDataAction
import com.clma.app.ui.components.message.ChatMessage
import com.clma.app.ui.components.message.LocalBotDataConversation
import com.clma.app.ui.components.message.ToolInteractionDialogHost
import com.clma.app.ui.components.ui.bounceOverscroll
import com.clma.app.ui.components.ui.ErrorCardsDisplay
import com.clma.app.ui.components.ui.ListSelectableItem
import com.clma.app.ui.components.ui.ChatLoadingIndicator
import com.clma.app.ui.components.ui.generationPhaseOf
import com.clma.app.ui.components.ui.Tooltip
import com.clma.app.ui.hooks.ImeLazyListAutoScroller
import com.clma.app.ui.theme.ChatFontProvider
import com.clma.app.ui.theme.LocalDarkMode
import com.clma.app.utils.plus
import kotlin.uuid.Uuid

private const val TAG = "ChatList"
private const val LoadingIndicatorKey = "LoadingIndicator"
private const val ScrollBottomKey = "ScrollBottomKey"

@Composable
fun ChatList(
    innerPadding: PaddingValues,
    conversation: Conversation,
    state: LazyListState,
    loading: Boolean,
    processingStatus: String? = null,
    previewMode: Boolean,
    settings: Settings,
    hazeState: HazeState,
    errors: List<ChatError> = emptyList(),
    onDismissError: (Uuid) -> Unit = {},
    onClearAllErrors: () -> Unit = {},
    onRegenerate: (UIMessage) -> Unit = {},
    onEdit: (UIMessage) -> Unit = {},
    onForkMessage: (UIMessage) -> Unit = {},
    onDelete: (UIMessage) -> Unit = {},
    onUpdateMessage: (MessageNode) -> Unit = {},
    onClickSuggestion: (String) -> Unit = {},
    onTranslate: ((UIMessage, java.util.Locale) -> Unit)? = null,
    onClearTranslation: (UIMessage) -> Unit = {},
    onJumpToMessage: (Uuid) -> Unit = {},
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String, scope: com.clma.app.service.ChatService.ApprovalScope, toolName: String) -> Unit)? = null,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)? = null,
    onRerunTool: (suspend (toolCallId: String) -> com.clma.app.service.ChatService.RerunToolResult)? = null,
    onToggleFavorite: ((MessageNode) -> Unit)? = null,
    onConversationSystemPromptChange: ((String?) -> Unit)? = null,
    turnFooters: Map<String, TurnFooter> = emptyMap(),
    /** 换会话时列表的显现透明度：落到底之前保持 0，避免露出半截列表再跳。 */
    revealAlpha: () -> Float = { 1f },
    botMessageContent: (@Composable (UIMessage) -> Unit)? = null,
    botMascot: BotMascotChoice = BotMascotChoice.NONE,
    pinnedMessageIds: Set<Uuid> = emptySet(),
    onTogglePin: ((Uuid) -> Unit)? = null,
) {
    ToolInteractionDialogHost(
        conversation,
        onToolApproval,
        onToolAnswer,
        botModeEnabled = settings.displaySetting.botModeEnabled,
        isBotConversation = settings.assistants.any { it.id == conversation.assistantId && it.isBot },
    ) {
        AnimatedContent(
            targetState = previewMode,
            label = "ChatListMode",
            transitionSpec = {
                (fadeIn(Motion.enter(Motion.FAST)) togetherWith fadeOut(Motion.exit(Motion.FAST)))
            }
        ) { target ->
            if (target) {
                ChatListPreview(
                    innerPadding = innerPadding,
                    conversation = conversation,
                    settings = settings,
                    hazeState = hazeState,
                    onJumpToMessage = onJumpToMessage,
                    animatedVisibilityScope = this@AnimatedContent,
                )
            } else {
                ChatListNormal(
                    innerPadding = innerPadding,
                    conversation = conversation,
                    state = state,
                    loading = loading,
                    processingStatus = processingStatus,
                    settings = settings,
                    hazeState = hazeState,
                    errors = errors,
                    onDismissError = onDismissError,
                    onClearAllErrors = onClearAllErrors,
                    onRegenerate = onRegenerate,
                    onEdit = onEdit,
                    onForkMessage = onForkMessage,
                    onDelete = onDelete,
                    onUpdateMessage = onUpdateMessage,
                    onClickSuggestion = onClickSuggestion,
                    onTranslate = onTranslate,
                    onClearTranslation = onClearTranslation,
                    turnFooters = turnFooters,
                    revealAlpha = revealAlpha,
                    botMessageContent = botMessageContent,
                    botMascot = botMascot,
                    pinnedMessageIds = pinnedMessageIds,
                    onTogglePin = onTogglePin,
                    animatedVisibilityScope = this@AnimatedContent,
                    onToolApproval = onToolApproval,
                    onToolAnswer = onToolAnswer,
                    onRerunTool = onRerunTool,
                    onToggleFavorite = onToggleFavorite,
                    onConversationSystemPromptChange = onConversationSystemPromptChange,
                )
            }
        }
    }
}

@Composable
private fun ChatListNormal(
    innerPadding: PaddingValues,
    conversation: Conversation,
    state: LazyListState,
    loading: Boolean,
    processingStatus: String? = null,
    settings: Settings,
    hazeState: HazeState,
    errors: List<ChatError>,
    onDismissError: (Uuid) -> Unit,
    onClearAllErrors: () -> Unit,
    onRegenerate: (UIMessage) -> Unit,
    onEdit: (UIMessage) -> Unit,
    onForkMessage: (UIMessage) -> Unit,
    onDelete: (UIMessage) -> Unit,
    onUpdateMessage: (MessageNode) -> Unit,
    onClickSuggestion: (String) -> Unit,
    onTranslate: ((UIMessage, java.util.Locale) -> Unit)?,
    onClearTranslation: (UIMessage) -> Unit,
    pinnedMessageIds: Set<Uuid>,
    onTogglePin: ((Uuid) -> Unit)?,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String, scope: com.clma.app.service.ChatService.ApprovalScope, toolName: String) -> Unit)? = null,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)? = null,
    onRerunTool: (suspend (toolCallId: String) -> com.clma.app.service.ChatService.RerunToolResult)? = null,
    onToggleFavorite: ((MessageNode) -> Unit)? = null,
    onConversationSystemPromptChange: ((String?) -> Unit)? = null,
    turnFooters: Map<String, TurnFooter> = emptyMap(),
    revealAlpha: () -> Float = { 1f },
    botMessageContent: (@Composable (UIMessage) -> Unit)? = null,
    botMascot: BotMascotChoice = BotMascotChoice.NONE,
) {
    val scope = rememberCoroutineScope()
    val loadingState by rememberUpdatedState(loading)
    val conversationUpdated by rememberUpdatedState(conversation)
    val aliasesStore = koinInject<ChatContactAliases>()
    val aliasFlow = remember(aliasesStore, conversation.id) { aliasesStore.observe(conversation.id.toString()) }
    val aliases by key(conversation.id) { aliasFlow.collectAsStateWithLifecycle(initialValue = emptyMap()) }
    val visibleContacts = if (settings.cloudTextMasking && settings.cloudMaskRules.showContactsInChat) aliases else emptyMap()
    val density = LocalDensity.current
    val activity = LocalContext.current as? com.clma.app.RouteActivity

    DisposableEffect(Unit) {
        val listener: (Boolean) -> Boolean = { isVolumeUp ->
            if (settings.displaySetting.enableVolumeKeyScroll) {
                val bottomPaddingPx = with(density) {
                    (32.dp + innerPadding.calculateBottomPadding()).toPx()
                }
                val scrollAmount = (state.layoutInfo.viewportSize.height - bottomPaddingPx) *
                    settings.displaySetting.volumeKeyScrollRatio
                scope.launch { state.scrollBy(if (isVolumeUp) -scrollAmount else scrollAmount) }
                true
            } else false
        }
        activity?.volumeKeyListeners?.add(listener)
        onDispose {
            activity?.volumeKeyListeners?.remove(listener)
        }
    }

    // 聊天选择
    val selectedItems = remember { mutableStateListOf<Uuid>() }
    var selecting by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }

    // 自动跟随键盘滚动
    ImeLazyListAutoScroller(lazyListState = state)

    // 对话大小警告对话框
    val sizeInfo = rememberConversationSizeInfo(conversation)
    var showSizeWarningDialog by rememberSaveable(conversation.id) { mutableStateOf(true) }
    if (sizeInfo.showWarning && showSizeWarningDialog) {
        ConversationSizeWarningDialog(
            sizeInfo = sizeInfo,
            onDismiss = { showSizeWarningDialog = false }
        )
    }

    val assistant = remember(settings.assistants, conversation.assistantId) {
        AssistantResolver.byId(settings, conversation.assistantId)
    }
    val modelById = remember(settings.providers) {
        settings.providers
            .flatMap { it.models }
            .associateBy { it.id }
    }
    val displayGroups = remember(conversation.messageNodes) {
        conversation.messageNodes.groupAutomaticCompactionMessages()
    }
    val skillProgress = remember(assistant?.isBot, conversation.messageNodes, loading) {
        if (assistant?.isBot == true) BotSkillRuns.progress(conversation.currentMessages, loading) else emptyMap()
    }
    val lastMessageNodeId = conversation.messageNodes.lastOrNull()?.id

    Box(
        modifier = Modifier
            .fillMaxSize(),
    ) {
        // 自动滚动到底部
        // 只在「本来就在跟随、且用户没有接管过滚动」时跟随流式输出：任何滚动一开始就暂停跟随，
        // 直到列表真正停在末尾才恢复。判定见 ChatAutoFollow.kt —— 不能退化成「离底部近」，
        // 那会在「拖动结束 → 惯性滑行开始」的那一帧把用户的快速滑动拽回底部
        // （requestScrollToItem 会取消同优先级的 fling）。
        if (settings.displaySetting.enableAutoScroll) {
            var following by remember { mutableStateOf(false) }

            LaunchedEffect(state) {
                var lastFollowAt: Long? = null
                var trailing: Job? = null
                // 四个信号必须在同一个快照里读：拆成两个 collector 时，同一个 apply 里会读到
                // 彼此错位的值（正是上面说的那一帧）。
                snapshotFlow {
                    AutoFollowSample(
                        scrolling = state.isScrollInProgress,
                        canScrollForward = state.canScrollForward,
                        itemCount = state.layoutInfo.totalItemsCount,
                        loading = loadingState,
                    )
                }.collect { sample ->
                    when (autoFollowAction(sample, following)) {
                        AutoFollowAction.PAUSE -> {
                            following = false
                            trailing?.cancel()
                            trailing = null
                        }
                        AutoFollowAction.RESUME -> following = true
                        AutoFollowAction.FOLLOW -> {
                            val wait = followScrollDelayMs(SystemClock.uptimeMillis(), lastFollowAt)
                            if (wait == 0L) {
                                trailing?.cancel()
                                trailing = null
                                lastFollowAt = SystemClock.uptimeMillis()
                                state.requestScrollToItem(conversationUpdated.messageNodes.size + 10)
                            } else if (trailing?.isActive != true) {
                                trailing = launch {
                                    delay(wait)
                                    trailing = null
                                    // 延迟期间用户可能开始拖动，滚动前重新读取同一快照。
                                    val latest = AutoFollowSample(
                                        state.isScrollInProgress, state.canScrollForward,
                                        state.layoutInfo.totalItemsCount, loadingState,
                                    )
                                    if (autoFollowAction(latest, following) == AutoFollowAction.FOLLOW) {
                                        lastFollowAt = SystemClock.uptimeMillis()
                                        state.requestScrollToItem(conversationUpdated.messageNodes.size + 10)
                                    }
                                }
                            }
                        }
                        AutoFollowAction.NONE -> {
                            trailing?.cancel()
                            trailing = null
                        }
                    }
                }
            }
        }

        ChatFontProvider(displaySetting = settings.displaySetting) {
            val bounceEnabled = settings.displaySetting.enableBounceOverscroll
            // Gemini：消息限宽居中（阅读栏），因为它是"没有气泡、纯文本流"的排版。
            val chatLayout = settings.displaySetting.effectiveChatLayout
            val geminiReading = chatLayout == ChatLayout.GEMINI
            val centeredReading = geminiReading
            val messageModifier = if (centeredReading) {
                Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxWidth()
            } else {
                Modifier.fillMaxWidth()
            }
            val defaultOverscrollFactory = LocalOverscrollFactory.current
            CompositionLocalProvider(
                LocalOverscrollFactory provides if (bounceEnabled) null else defaultOverscrollFactory,
                LocalBotDataConversation provides conversation.takeIf { assistant?.isBot == true },
            ) {
                LazyColumn(
                    state = state,
                    // The top inset is content padding rather than a modifier padding, so the messages
                    // can scroll UNDER the title bar (where they fade out) instead of being clipped by it.
                    contentPadding = PaddingValues(
                        horizontal = if (centeredReading) 20.dp else 16.dp,
                        vertical = 0.dp,
                    ) + PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        bottom = 32.dp + innerPadding.calculateBottomPadding(),
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(
                        when {
                            geminiReading -> 24.dp
                            else -> 12.dp
                        }
                    ),
                    modifier = Modifier
                        .fillMaxSize()
                        // 只在绘制层改透明度，不触发重组；换会话落底前为 0。
                        .graphicsLayer { alpha = revealAlpha() }
                        .bounceOverscroll(state, enabled = bounceEnabled)
                        .hazeSource(state = hazeState),
                ) {
            items(
                items = displayGroups,
                key = { it.id },
            ) { group ->
                val node = group.terminalNode
                // 新消息淡入、删消息淡出、上方变高时下方平滑让位（统一节拍）。
                Column(
                    modifier = messageModifier.animateItem(
                        fadeInSpec = Motion.enter(Motion.FAST),
                        placementSpec = Motion.placementSpring,
                        fadeOutSpec = Motion.exit(Motion.FAST),
                    )
                ) {
                    ListSelectableItem(
                        key = group.id,
                        onSelectChange = {
                            if (group.nodes.any { it.id !in selectedItems }) {
                                selectedItems.addAll(group.nodes.map { it.id }.filterNot(selectedItems::contains))
                            } else {
                                selectedItems.removeAll(group.nodes.map { it.id }.toSet())
                            }
                        },
                        selectedKeys = selectedItems,
                        enabled = selecting,
                    ) {
                        ChatMessage(
                            node = node,
                            displayMessage = group.displayMessage,
                            contactAliases = visibleContacts,
                            turnFooter = turnFooters[group.displayMessage.id.toString()],
                            hazeState = hazeState,
                            model = node.currentMessage.modelId?.let(modelById::get),
                            assistant = assistant,
                            loading = loading && node.id == lastMessageNodeId,
                            // Un-narrowed: whether ANY generation is running in this
                            // conversation, not just one targeting this message - the
                            // rerun button in an older message's tool-call sheet must stay
                            // hidden while a newer message is still streaming.
                            generationActive = loading,
                            onRegenerate = {
                                onRegenerate(node.currentMessage)
                            },
                            onEdit = {
                                onEdit(node.currentMessage)
                            },
                            onFork = {
                                onForkMessage(node.currentMessage)
                            },
                            onDelete = {
                                onDelete(node.currentMessage)
                            },
                            onShare = {
                                selecting = true  // 使用 CoroutineScope 延迟状态更新
                                selectedItems.clear()
                                selectedItems.addAll(conversation.messageNodes.map { it.id }
                                    .subList(0, conversation.messageNodes.indexOf(node) + 1))
                            },
                            onUpdate = {
                                onUpdateMessage(it)
                            },
                            isFavorite = node.isFavorite,
                            isPinnedMessage = node.currentMessage.id in pinnedMessageIds,
                            onTogglePin = onTogglePin?.let { toggle -> { toggle(node.currentMessage.id) } },
                            onToggleFavorite = {
                                onToggleFavorite?.invoke(node)
                            },
                            onTranslate = onTranslate,
                            onClearTranslation = onClearTranslation,
                            onToolApproval = onToolApproval,
                            onToolAnswer = onToolAnswer,
                            onRerunTool = onRerunTool,
                            lastMessage = node.id == lastMessageNodeId,
                        )
                        if (assistant?.isBot == true) {
                            if (!selecting) {
                                BotAppCards(group.displayMessage, assistant.id, conversation.id, settings.displaySetting)
                            }
                            group.nodes.forEach { source ->
                                skillProgress[source.currentMessage.id]?.let { BotSkillRunCard(it) }
                                botMessageContent?.invoke(source.currentMessage)
                            }
                        }
                    }
                }
            }

            if (!loading && assistant?.allowConversationSystemPrompt == true && onConversationSystemPromptChange != null) {
                item(key = "ConversationSystemPrompt") {
                    Box(
                        modifier = Modifier.animateItem(
                            fadeInSpec = Motion.enter(Motion.FAST),
                            placementSpec = null,
                            fadeOutSpec = Motion.exit(Motion.FAST),
                        )
                    ) {
                        ConversationSystemPromptButton(
                            customSystemPrompt = conversation.customSystemPrompt,
                            onSystemPromptChange = onConversationSystemPromptChange,
                        )
                    }
                }
            }

            if (loading) {
                item(LoadingIndicatorKey) {
                    // Same wallpaper test as the message's usage line: plate only over a photo.
                    val photoShown = chatPhotoShown(
                        effectiveBackground(
                            darkTheme = LocalDarkMode.current,
                            background = assistant?.background,
                            darkBackground = assistant?.darkBackground,
                            lightBackground = assistant?.lightBackground,
                            mode = assistant?.backgroundMode ?: AssistantBackgroundMode.AUTO,
                        ),
                        assistant?.useGradientBackground == true,
                    )
                    // 当前阶段（思考中 / 回复中 / 工作中）：看最后一条消息的最后一个部分。
                    val lastNode = conversation.messageNodes.lastOrNull()
                    val generationPhase = generationPhaseOf(
                        lastNode?.messages?.getOrNull(lastNode.selectIndex)
                    )
                    // 思考行跟消息同宽、左对齐，不居中漂浮。
                    // 只做淡入淡出，不做位移动画：流式时它每帧都在往下挪，位移动画会拖影。
                    Box(
                        modifier = messageModifier.animateItem(
                            fadeInSpec = Motion.enter(Motion.FAST),
                            placementSpec = null,
                            fadeOutSpec = Motion.exit(Motion.FAST),
                        )
                    ) {
                        val indicator: @Composable () -> Unit = {
                            ChatLoadingIndicator(
                                processingStatus = processingStatus,
                                phase = generationPhase,
                                photoShown = photoShown,
                                hazeState = hazeState,
                            )
                        }
                        if (botMascot == BotMascotChoice.NONE) {
                            indicator()
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BotMascot(
                                    if (generationPhase == GenerationPhase.THINKING) BotMascotState.THINKING
                                    else BotMascotState.WORKING,
                                    botMascot,
                                    Modifier.padding(end = 4.dp).size(32.dp),
                                    bob = true,
                                )
                                indicator()
                            }
                        }
                    }
                }
            }

            // 为了能正确滚动到这
            item(ScrollBottomKey) {
                if (!selecting && !LocalScrollCaptureInProgress.current) {
                    BotConversationDataAction()
                }
                if (!loading && conversation.messageNodes.isEmpty() && botMascot != BotMascotChoice.NONE) {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        BotMascot(BotMascotState.IDLE, botMascot, Modifier.size(96.dp))
                    }
                }
                Spacer(
                    Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                )
            }
            }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // 错误消息卡片
            ErrorCardsDisplay(
                errors = errors,
                onDismissError = onDismissError,
                onClearAllErrors = onClearAllErrors,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(5f)
            )

            // 完成选择
            AnimatedVisibility(
                visible = selecting,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = -(48).dp),
                enter = slideInVertically(
                    initialOffsetY = { it * 2 },
                ),
                exit = slideOutVertically(
                    targetOffsetY = { it * 2 },
                ),
            ) {
                HorizontalFloatingToolbar(
                    expanded = true,
                ) {
                    Tooltip(
                        tooltip = {
                            Text("Clear selection")
                        }
                    ) {
                        IconButton(
                            onClick = {
                                selecting = false
                                selectedItems.clear()
                            }
                        ) {
                            Icon(HugeIcons.Cancel01, null)
                        }
                    }
                    Tooltip(
                        tooltip = {
                            Text("Select all")
                        }
                    ) {
                        IconButton(
                            onClick = {
                                if (selectedItems.isNotEmpty()) {
                                    selectedItems.clear()
                                } else {
                                    selectedItems.addAll(conversation.messageNodes.map { it.id })
                                }
                            }
                        ) {
                            Icon(HugeIcons.CursorPointer01, null)
                        }
                    }
                    Tooltip(
                        tooltip = {
                            Text("Confirm")
                        }
                    ) {
                        FilledIconButton(
                            onClick = {
                                selecting = false
                                val messages = conversation.messageNodes.filter { it.id in selectedItems }
                                if (messages.isNotEmpty()) {
                                    showExportSheet = true
                                }
                            }
                        ) {
                            Icon(HugeIcons.Tick01, null)
                        }
                    }
                }
            }

            // 导出对话框
            ChatExportSheet(
                visible = showExportSheet,
                onDismissRequest = {
                    showExportSheet = false
                    selectedItems.clear()
                },
                conversation = conversation,
                selectedMessages = conversation.messageNodes.filter { it.id in selectedItems }
                    .map { it.currentMessage }
            )

            val captureProgress = LocalScrollCaptureInProgress.current

            // 消息快速跳转
            MessageJumper(
                enabled = settings.displaySetting.showMessageJumper && !captureProgress,
                onLeft = settings.displaySetting.messageJumperOnLeft,
                state = state,
                conversationId = conversation.id,
                groups = displayGroups,
            )

            // Suggestion
            if (conversation.chatSuggestions.isNotEmpty() && !captureProgress) {
                ChatSuggestionsRow(
                    conversation = conversation,
                    onClickSuggestion = onClickSuggestion,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}

/**
 * 提取包含搜索词的文本片段，确保匹配词在开头可见
 */
private fun extractMatchingSnippet(
    text: String,
    query: String
): String {
    if (query.isBlank()) {
        return text
    }

    val matchIndex = text.indexOf(query, ignoreCase = true)
    if (matchIndex == -1) {
        return text
    }

    // 直接从匹配词开始显示，确保匹配词在最前面
    val snippet = text.substring(matchIndex)

    // 只在前面有内容时添加省略号
    return if (matchIndex > 0) {
        "...$snippet"
    } else {
        snippet
    }
}

private fun buildHighlightedText(
    text: String,
    query: String,
    highlightColor: Color
): AnnotatedString {
    if (query.isBlank()) {
        return AnnotatedString(text)
    }

    return buildAnnotatedString {
        var startIndex = 0
        var index = text.indexOf(query, startIndex, ignoreCase = true)

        while (index >= 0) {
            // 添加高亮前的文本
            append(text.substring(startIndex, index))

            // 添加高亮文本
            withStyle(
                style = SpanStyle(
                    background = highlightColor,
                    color = Color.Black
                )
            ) {
                append(text.substring(index, index + query.length))
            }

            startIndex = index + query.length
            index = text.indexOf(query, startIndex, ignoreCase = true)
        }

        // 添加剩余文本
        if (startIndex < text.length) {
            append(text.substring(startIndex))
        }
    }
}

@Composable
private fun ChatListPreview(
    innerPadding: PaddingValues,
    conversation: Conversation,
    settings: Settings,
    hazeState: HazeState,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onJumpToMessage: (Uuid) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }

    val filteredMessages = remember(conversation.messageNodes, searchQuery) {
        if (searchQuery.isBlank()) {
            conversation.messageNodes
        } else {
            conversation.messageNodes.filter { node ->
                node.currentMessage.toText().contains(searchQuery, ignoreCase = true)
            }
        }
    }

    Column(
        modifier = Modifier
            .padding(top = innerPadding.calculateTopPadding())
            .fillMaxSize()
            .hazeSource(state = hazeState),
    ) {
        // 搜索框
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text(stringResource(R.string.history_page_search)) },
            leadingIcon = {
                Icon(
                    imageVector = HugeIcons.Search01,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            imageVector = HugeIcons.Cancel01,
                            contentDescription = stringResource(R.string.accessibility_clear_text),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            },
            singleLine = true,
            shape = CircleShape,
            maxLines = 1,
        )

        // 消息预览
        LazyColumn(
            contentPadding = PaddingValues(16.dp) + PaddingValues(bottom = 32.dp + innerPadding.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            items(
                items = filteredMessages,
                key = { node -> node.id },
            ) { node ->
                val message = node.currentMessage
                val isUser = message.role == com.clma.ai.core.MessageRole.USER
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (!isUser) Modifier.padding(end = 24.dp) else Modifier
                        ),
                    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Row(
                            modifier = Modifier
                                .clickable {
                                    onJumpToMessage(node.id)
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val highlightColor = MaterialTheme.colorScheme.tertiaryContainer
                            val highlightedText = remember(searchQuery, message) {
                                val fullText = message.toText().trim().ifBlank { "[...]" }
                                val messageText = extractMatchingSnippet(
                                    text = fullText,
                                    query = searchQuery
                                )
                                buildHighlightedText(
                                    text = messageText,
                                    query = searchQuery,
                                    highlightColor = highlightColor
                                )
                            }
                            Text(
                                text = highlightedText,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatSuggestionsRow(
    modifier: Modifier = Modifier,
    conversation: Conversation,
    onClickSuggestion: (String) -> Unit
) {
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(conversation.chatSuggestions) { suggestion ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable {
                        onClickSuggestion(suggestion)
                    }
                    .background(MaterialTheme.colorScheme.surfaceColorAtElevation(2.dp))
                    .padding(vertical = 4.dp, horizontal = 8.dp),
            ) {
                Text(
                    text = suggestion,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
