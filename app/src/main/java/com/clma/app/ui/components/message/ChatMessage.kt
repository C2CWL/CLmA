package com.clma.app.ui.components.message

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastAll
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import androidx.core.net.toUri
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.clma.ai.core.MessageRole
import com.clma.ai.provider.Model
import com.clma.ai.ui.ToolApprovalState
import dev.chrisbanes.haze.HazeState
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessageAnnotation
import com.clma.ai.ui.UIMessagePart
import com.clma.ai.ui.isEmptyUIMessage
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowUp01
import me.rerere.hugeicons.stroke.Copy01
import me.rerere.hugeicons.stroke.CheckmarkSquare02
import me.rerere.hugeicons.stroke.Edit01
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.File02
import me.rerere.hugeicons.stroke.MusicNote03
import me.rerere.hugeicons.stroke.Video01
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.datastore.ChatLayout
import com.clma.app.data.datastore.ToolCallStyle
import com.clma.app.data.datastore.effectiveChatLayout
import com.clma.app.data.datastore.usesGeminiChatUi
import com.clma.app.data.datastore.usesModernChatUi
import com.clma.app.ui.components.ui.ModernSurfaceCorner
import com.clma.app.ui.components.ui.ModernUserBubbleShape
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.AssistantAffectScope
import com.clma.app.data.model.AssistantBackgroundMode
import com.clma.app.data.model.MessageNode
import com.clma.app.data.usage.TurnFooter
import com.clma.app.data.model.isBot
import com.clma.app.data.model.replaceRegexes
import com.clma.app.ui.components.richtext.LocalChatContactAliases
import com.clma.app.ui.components.richtext.MarkdownBlock
import com.clma.app.ui.components.richtext.ProvideWorkspaceImageResolver
import com.clma.app.ui.components.richtext.ZoomableAsyncImage
import com.clma.app.ui.components.richtext.buildMarkdownPreviewHtml
import com.clma.app.ui.components.webview.WebViewContentCache
import com.clma.app.ui.components.ui.AppDropdownMenu
import com.clma.app.ui.components.ui.AppMenuEntry
import com.clma.app.ui.components.ui.ChainOfThought
import com.clma.app.ui.components.ui.Favicon
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.modifier.shimmer
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.pages.chat.PHOTO_TEXT_PLATE_ALPHA
import com.clma.app.ui.pages.chat.assistantTextNeedsPhotoPlate
import com.clma.app.ui.pages.chat.chatPhotoShown
import com.clma.app.ui.pages.chat.effectiveBackground
import com.clma.app.ui.theme.LocalChatFontFamily
import com.clma.app.ui.theme.LocalDarkMode
import com.clma.app.ui.theme.rememberChatFontFamily
import com.clma.app.ui.theme.extendColors
import com.clma.app.utils.copyMessageToClipboard
import com.clma.app.utils.FileOpenUtil
import com.clma.app.utils.JsonInstant
import com.clma.app.utils.openUrl
import com.clma.app.utils.urlDecode
import com.dokar.sonner.ToastType
import java.util.Locale
import kotlin.uuid.Uuid
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun ChatMessage(
    node: MessageNode,
    // Tolerant default: node.currentMessage throws when selectIndex is stale, and a default
    // argument is evaluated before the body runs, so the guard below could never catch it.
    displayMessage: UIMessage = node.messages.getOrNull(node.selectIndex)
        ?: node.messages.lastOrNull()
        ?: UIMessage.assistant(""),
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    // Whether a generation is running anywhere in this conversation, independent of
    // `loading` (which the caller narrows to this node being the last message) - see the
    // rerun-button gate in ChatMessageToolStep, which must not show while any generation
    // is in flight, not just one on this exact message.
    generationActive: Boolean = loading,
    model: Model? = null,
    assistant: Assistant? = null,
    lastMessage: Boolean = false,
    onFork: () -> Unit,
    onRegenerate: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onUpdate: (MessageNode) -> Unit,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    isPinnedMessage: Boolean = false,
    onTogglePin: (() -> Unit)? = null,
    onTranslate: ((UIMessage, Locale) -> Unit)? = null,
    onClearTranslation: (UIMessage) -> Unit = {},
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String, scope: com.clma.app.service.ChatService.ApprovalScope, toolName: String) -> Unit)? = null,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)? = null,
    onRerunTool: (suspend (toolCallId: String) -> com.clma.app.service.ChatService.RerunToolResult)? = null,
    turnFooter: TurnFooter? = null,
    // Chat page haze state; the usage line blurs the wallpaper source under its pill.
    hazeState: HazeState? = null,
    contactAliases: Map<String, String> = emptyMap(),
) {
    // node.selectIndex can be stale (e.g. after a branch/message was removed) or the
    // node can be empty; degrade to the last message, or render nothing, instead of
    // crashing with an IndexOutOfBoundsException.
    if (node.messages.isEmpty()) return
    val message = displayMessage
    val actionMessage = node.messages.getOrNull(node.selectIndex) ?: node.messages.last()
    val settings = LocalSettings.current.displaySetting
    val chatFontFamily = LocalChatFontFamily.current ?: rememberChatFontFamily(settings)
    val textStyle = LocalTextStyle.current.copy(
        fontSize = LocalTextStyle.current.fontSize * settings.fontSizeRatio,
        lineHeight = LocalTextStyle.current.lineHeight * settings.fontSizeRatio,
        fontFamily = chatFontFamily
    )
    var showActionsSheet by remember { mutableStateOf(false) }
    var showSelectCopySheet by remember { mutableStateOf(false) }
    val navController = LocalNavController.current
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = if (message.role == MessageRole.USER) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val modern = settings.usesModernChatUi
        // 现代布局：头像行里带上时间（助手：圆形图标 + 名字 + 时间；用户：我 + 时间 + 小圆头像）。
        if (!message.parts.isEmptyUIMessage() && modern) {
            val timeText = chatMessageTimeText(actionMessage)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                ChatMessageAssistantAvatar(
                    message = message,
                    model = model,
                    assistant = assistant,
                    loading = loading,
                    modifier = Modifier.weight(1f),
                    time = timeText,
                    avatarSize = 26.dp,
                )
                ChatMessageUserAvatar(
                    message = message,
                    avatar = settings.userAvatar,
                    nickname = settings.userNickname,
                    modifier = Modifier.weight(1f),
                    time = timeText,
                    avatarSize = 22.dp,
                )
            }
        } else
        // Gemini 布局：两侧都不再有头像行，用户消息只靠右对齐的胶囊区分。
        if (!message.parts.isEmptyUIMessage() && !settings.usesGeminiChatUi) {
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                ChatMessageAssistantAvatar(
                    message = message,
                    model = model,
                    assistant = assistant,
                    loading = loading,
                    modifier = Modifier.weight(1f)
                )
                ChatMessageUserAvatar(
                    message = message,
                    avatar = settings.userAvatar,
                    nickname = settings.userNickname,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        ProvideTextStyle(textStyle) {
            // 让消息里引用工作区路径的图片 (AI 在工作区生成的图) 能映射到真实文件
            ProvideWorkspaceImageResolver(workspaceId = assistant?.workspaceId?.toString()) {
                MessagePartsBlock(
                    assistant = assistant,
                    role = message.role,
                    contactAliases = contactAliases,
                    parts = message.parts,
                    annotations = message.annotations,
                    loading = loading,
                    generationActive = generationActive,
                    model = model,
                    onToolApproval = onToolApproval,
                    onToolAnswer = onToolAnswer,
                    onRerunTool = onRerunTool,
                    animatedMessageId = message.id.takeIf {
                        message.role == MessageRole.USER && message.parts.singleOrNull() is UIMessagePart.Text
                    },
                    userMessageMenuItems =
                        if (message.role == MessageRole.USER) {
                            listOf(
                                AppMenuEntry(
                                    text = stringResource(R.string.copy),
                                    icon = HugeIcons.Copy01,
                                    onClick = { context.copyMessageToClipboard(actionMessage) },
                                ),
                                AppMenuEntry(
                                    text = stringResource(R.string.select_and_copy),
                                    icon = HugeIcons.CheckmarkSquare02,
                                    onClick = { showSelectCopySheet = true },
                                ),
                                AppMenuEntry(
                                    text = stringResource(R.string.edit),
                                    icon = HugeIcons.Edit01,
                                    onClick = onEdit,
                                ),
                                AppMenuEntry(
                                    text = stringResource(R.string.delete),
                                    icon = HugeIcons.Delete01,
                                    destructive = true,
                                    onClick = onDelete,
                                ),
                            )
                        } else {
                            emptyList()
                        },
                )
            }

            if (assistant?.isBot == true && message.role == MessageRole.ASSISTANT) {
                BotMessageDataActions(message.getTools())
            }

            message.translation?.let { translation ->
                CollapsibleTranslationText(
                    content = translation,
                    onClickCitation = {}
                )
            }
        }

        // Photo wallpaper behind this message (in-app dark mode picks the light / dark image):
        // the action row and the usage line then sit on a plate.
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

        // 被插话打断的前半保持 finishedAt == null：它“话还没说完”，不出操作栏，
        // 避免在同一个回合中间出现“这条回复已结束”的视觉断裂。
        // 用户消息的 finishedAt 恒为 null（发出时不写），不能按同一条件隐藏，
        // 否则历史里的用户消息会丢整条操作栏（复制/重生成/编辑）。
        val showActions = if (lastMessage) {
            !loading
        } else {
            message.parts.isEmptyUIMessage().not() &&
                (message.role == MessageRole.USER || message.finishedAt != null)
        }

        // 时间戳默认跟着操作栏走（同一行右端，见 ChatMessageActionButtons）；
        // 操作栏不显示时（流式中、插话打断的前半）才在这里单独显示。
        // 空消息（首 token 之前）不显示。
        if (message.parts.isEmptyUIMessage().not() && !showActions && !modern) {
            ChatMessageTimestamp(
                message = actionMessage,
                photoShown = photoShown,
                hazeState = hazeState,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }

        AnimatedVisibility(
            visible = showActions,
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut()
        ) {
            Column(
                modifier = Modifier.animateContentSize()
            ) {
                ChatMessageActionButtons(
                    message = actionMessage,
                    onRegenerate = onRegenerate,
                    node = node,
                    onUpdate = onUpdate,
                    onOpenActionSheet = {
                        showActionsSheet = true
                    },
                    onTranslate = onTranslate,
                    onClearTranslation = onClearTranslation,
                    photoShown = photoShown,
                    hazeState = hazeState,
                    showTime = !modern,
                    trailing = if (modern && message.role == MessageRole.ASSISTANT) {
                        {
                            ProvideTextStyle(textStyle) {
                                ChatMessageNerdLine(
                                    message = message,
                                    turnFooter = turnFooter,
                                    photoShown = photoShown,
                                    hazeState = hazeState,
                                    chip = true,
                                    traceBotId = assistant?.takeIf { it.isBot }?.id?.toString(),
                                )
                            }
                        }
                    } else {
                        null
                    },
                )
            }
        }

        EditedFilesList(
            parts = message.parts,
            assistant = assistant,
        )

        // 现代布局下用量小方块在操作栏右端（点开弹出明细）；操作栏还没出来（生成中）时才单独显示。
        if (!(modern && showActions && message.role == MessageRole.ASSISTANT)) {
            ProvideTextStyle(textStyle) {
                ChatMessageNerdLine(
                    message = message,
                    turnFooter = turnFooter,
                    photoShown = photoShown,
                    hazeState = hazeState,
                    chip = modern,
                    traceBotId = assistant?.takeIf { it.isBot }?.id?.toString(),
                )
            }
        }

    }
    if (showActionsSheet) {
        ChatMessageActionsSheet(
            message = actionMessage,
            onEdit = onEdit,
            onDelete = onDelete,
            onShare = onShare,
            onFork = onFork,
            model = model,
            onSelectAndCopy = {
                showSelectCopySheet = true
            },
            isFavorite = isFavorite,
            onToggleFavorite = onToggleFavorite,
            isPinnedMessage = isPinnedMessage,
            onTogglePin = onTogglePin,
            onWebViewPreview = {
                val textContent = message.parts
                    .filterIsInstance<UIMessagePart.Text>()
                    .joinToString("\n\n") { it.text }
                    .trim()
                if (textContent.isNotBlank()) {
                    val htmlContent = buildMarkdownPreviewHtml(
                        context = context,
                        markdown = textContent,
                        colorScheme = colorScheme
                    )
                    val contentId = WebViewContentCache.store(context.cacheDir, htmlContent)
                    navController.navigate(Screen.WebView(contentId = contentId))
                }
            },
            onDismissRequest = {
                showActionsSheet = false
            }
        )
    }

    if (showSelectCopySheet) {
        ChatMessageCopySheet(
            message = message,
            onDismissRequest = {
                showSelectCopySheet = false
            }
        )
    }
}

@OptIn(FlowPreview::class)
@Composable
private fun MessagePartsBlock(
    assistant: Assistant?,
    role: MessageRole,
    model: Model?,
    parts: List<UIMessagePart>,
    annotations: List<UIMessageAnnotation>,
    contactAliases: Map<String, String>,
    loading: Boolean,
    generationActive: Boolean = loading,
    onToolApproval: ((toolCallId: String, approved: Boolean, reason: String, scope: com.clma.app.service.ChatService.ApprovalScope, toolName: String) -> Unit)? = null,
    onToolAnswer: ((toolCallId: String, answer: String) -> Unit)? = null,
    onRerunTool: (suspend (toolCallId: String) -> com.clma.app.service.ChatService.RerunToolResult)? = null,
    userMessageMenuItems: List<AppMenuEntry> = emptyList(),
    animatedMessageId: Uuid? = null,
) {
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)

    // 消息输出HapticFeedback
    val hapticFeedback = LocalHapticFeedback.current
    val settings = LocalSettings.current
    // Gemini / 现代布局：助手消息不带气泡，贴近安静的阅读栏（强制的，不跟开关走）。
    val modern = settings.displaySetting.usesModernChatUi
    val showAssistantBubble =
        settings.displaySetting.showAssistantBubble &&
            settings.displaySetting.effectiveChatLayout != ChatLayout.GEMINI &&
            !modern
    val partsState by rememberUpdatedState(parts)

    val handleClickCitation: (String) -> Unit = remember {
        handler@{ citationId ->
            partsState.forEach { part ->
                if (part is UIMessagePart.Tool && part.toolName == "search_web" && part.isExecuted) {
                    val outputText = part.output.filterIsInstance<UIMessagePart.Text>().joinToString("\n") { it.text }
                    val items =
                        runCatching { JsonInstant.parseToJsonElement(outputText).jsonObject["items"]?.jsonArray }.getOrNull()
                            ?: return@forEach
                    items.forEach { item ->
                        val id = item.jsonObject["id"]?.jsonPrimitive?.content ?: return@forEach
                        val url = item.jsonObject["url"]?.jsonPrimitive?.content ?: return@forEach
                        if (citationId == id) {
                            context.openUrl(url)
                            return@handler
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(settings.displaySetting) {
        snapshotFlow { partsState }
            .debounce(50.milliseconds)
            .collect { parts ->
                if (parts.isNotEmpty() && loading && settings.displaySetting.enableMessageGenerationHapticEffect) {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.KeyboardTap)
                }
            }
    }

    // Render parts in original order (group thinking/tool as chain-of-thought).
    //
    // The grouping is recomputed whenever ANY part changes, not only when the list grows or its
    // tail changes. Parts mutate in place at positions that are not the tail all the time: a tool
    // result or approval lands while another tool (or the next round's reasoning) already sits
    // after it, and a text/reasoning part can still be streaming with a later part appended. A key
    // built from `size + last.hashCode()` cannot see any of those, so the message kept rendering a
    // frozen snapshot - tools that never appeared, a reply that stopped mid-sentence, a reasoning
    // card stuck on "thinking" - until something else happened to change the tail, at which point
    // everything jumped forward at once.
    //
    // `remember(parts)` compares structurally, which is cheap here: these are data classes, and
    // the bulk of a streaming part is one string whose length differs on every delta, so the
    // comparison short-circuits without walking the text.
    val foldProcessNarration = settings.displaySetting.foldProcessNarration
    val groupedParts = remember(parts, foldProcessNarration) {
        parts.groupMessageParts(foldProcessNarration = foldProcessNarration)
    }
    groupedParts.fastForEach { block ->
        when (block) {
            is MessagePartBlock.ThinkingBlock -> {
                if (block.steps.isNotEmpty()) {
                    val isReasoningOnlyBlock = block.steps.fastAll { it is ThinkingStep.ReasoningStep }
                    val toolCallStyle = settings.displaySetting.toolCallStyle
                    // Capsule covers the whole step card. It used to require a pure tool group,
                    // but every reasoning model — and foldProcessNarration, which is on by
                    // default — puts a reasoning/narration step in the same group, so the style
                    // never actually applied and the setting looked like it did nothing.
                    val capsule = toolCallStyle == ToolCallStyle.CAPSULE
                    // Force-expand whenever any tool step is awaiting approval. Without
                    // this, on 3+ pending tool calls only the last 2 rows are visible
                    // and the first sits hidden behind the "show more" arrow — easy to
                    // miss when the agent is asking for the user's go-ahead.
                    val hasPendingApproval = block.steps.any {
                        it is ThinkingStep.ToolStep &&
                            it.tool.approvalState is ToolApprovalState.Pending
                    }
                    ChainOfThought(
                        // 流式期间思考链每来一个 token 就长一截，animateContentSize 每帧都要
                        // 重新测量并对高度做插值，和列表自动跟随滚动抢同一帧；生成结束、
                        // 内容稳定后再恢复动画。
                        modifier = if (loading) Modifier else Modifier.animateContentSize(),
                        steps = block.steps,
                        collapsedVisibleCount = thinkingStepsCollapsedVisibleCount(
                            setting = settings.displaySetting.thinkingStepsVisibleCount,
                            isStreamingTail = loading && block === groupedParts.lastOrNull(),
                        ),
                        collapsedAdaptiveWidth = isReasoningOnlyBlock,
                        forceExpanded = hasPendingApproval,
                        showTimeline = !capsule,
                        maskIcons = !capsule,
                        // 现代：12dp 方角；纯思考与带工具的步骤一样用中性浅灰底。此前纯思考用
                        // modernThinkFill()（alpha≈0.06），在背景上几乎透明，看起来没有气泡，
                        // 要等到第二步带工具时才出现底色。
                        shape = RoundedCornerShape(
                            when {
                                modern -> ModernSurfaceCorner
                                capsule -> 20.dp
                                else -> 16.dp
                            }
                        ),
                        toolCallStyle = toolCallStyle,
                        cardColors = CardDefaults.cardColors(
                            containerColor = if (modern || capsule) {
                                MaterialTheme.colorScheme.surfaceContainer
                                    .copy(alpha = settings.displaySetting.bubbleOpacity)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                                    .copy(alpha = settings.displaySetting.bubbleOpacity)
                            },
                        ),
                    ) { step ->
                        when (step) {
                            is ThinkingStep.ReasoningStep -> {
                                key(step.reasoning.createdAt) {
                                    ChatMessageReasoningStep(
                                        reasoning = step.reasoning,
                                        generationActive = loading,
                                        model = model,
                                        assistant = assistant,
                                        collapsedAdaptiveWidth = isReasoningOnlyBlock,
                                    )
                                }
                            }

                            is ThinkingStep.ToolStep -> {
                                key(step.tool.toolCallId.ifBlank { step.hashCode().toString() }) {
                                    ChatMessageToolStep(
                                        tool = step.tool,
                                        loading = loading && !step.tool.isExecuted,
                                        generationActive = generationActive,
                                        onToolApproval = onToolApproval,
                                        onToolAnswer = onToolAnswer,
                                        onRerunTool = onRerunTool,
                                        collapseInlineOutput = shellInlineOutputShouldCollapse(parts, step.tool),
                                    )
                                }
                            }

                            is ThinkingStep.ServerToolStep -> {
                                key(step.tool.toolCallId.ifBlank { step.hashCode().toString() }) {
                                    ChatMessageServerToolStep(tool = step.tool, generationActive = loading)
                                }
                            }

                            is ThinkingStep.NarrationStep -> {
                                key("narration-${step.index}") {
                                    ChatMessageNarrationStep(
                                        text = step.text,
                                        assistant = assistant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            is MessagePartBlock.InteractiveToolBlock -> key(block.index) {
                InteractiveToolCard(
                    tool = block.tool,
                    loading = loading && !block.tool.isExecuted,
                    onToolApproval = onToolApproval,
                    onToolAnswer = onToolAnswer,
                )
            }

            is MessagePartBlock.ContentBlock -> key(block.index) {
                when (val part = block.part) {
                    is UIMessagePart.Text -> {
                        // A Text part may carry a `rikkahub.webview` metadata block
                        // emitted by a JS skill. When present we render a tap-to-open
                        // card that routes into BrowserActivity instead of the standard
                        // markdown ("browser as the viewer"). The card returns true on
                        // render so we skip the markdown branch. Only consider for
                        // non-user messages: user messages don't carry this metadata.
                        val renderedAsWebviewCard =
                            role != MessageRole.USER && SkillWebviewCardOrNull(part)
                        // 插话卡片：合并渲染（AutoCompactionMessageGroup）把用户插话转成
                        // 带 `rikkahub.interjection` 标记的 Text part，这里画成内嵌卡片，
                        // 让前后两段 assistant 在视觉上是同一条连续消息。
                        val renderedAsInterjection =
                            !renderedAsWebviewCard && role != MessageRole.USER && InterjectionCard(part)
                        val textContent = @Composable {
                            if (role == MessageRole.USER) {
                                // Long pasted prompts collapse to a preview. The chevron
                                // expands in place; long-press opens the message menu.
                                UserMessageBubble(
                                    text = part.text.replaceRegexes(
                                        assistant = assistant,
                                        scope = AssistantAffectScope.USER,
                                        visual = true,
                                    ),
                                    // Use a tonal container so 100% opacity is solid in every layout.
                                    bubbleColor = (
                                        if (settings.displaySetting.usesGeminiChatUi) {
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer
                                        }
                                    ).copy(alpha = settings.displaySetting.bubbleOpacity),
                                    modifier = sendBubbleTarget(animatedMessageId),
                                    capsule = settings.displaySetting.usesGeminiChatUi,
                                    modern = modern,
                                    menuItems = userMessageMenuItems,
                                    onClickCitation = handleClickCitation,
                                )
                            } else {
                                // Light theme no longer fogs the photo, so bare onSurface text
                                // would sit on the picture. A plate stands in for the veil.
                                // A user-enabled bubble already is that plate.
                                val onPhoto = assistantTextNeedsPhotoPlate(
                                    darkTheme = LocalDarkMode.current,
                                    photoShown = chatPhotoShown(
                                        effectiveBackground(
                                            darkTheme = LocalDarkMode.current,
                                            background = assistant?.background,
                                            darkBackground = assistant?.darkBackground,
                                            lightBackground = assistant?.lightBackground,
                                            mode = assistant?.backgroundMode ?: AssistantBackgroundMode.AUTO,
                                        ),
                                        assistant?.useGradientBackground == true,
                                    ),
                                    showAssistantBubble = showAssistantBubble,
                                )
                                val aliases = if (role == MessageRole.ASSISTANT) contactAliases else emptyMap()
                                CompositionLocalProvider(LocalChatContactAliases provides aliases) {
                                    if (showAssistantBubble || onPhoto) {
                                        Surface(
                                            // 流式期间关掉高度动画：内容每个 token 都在长，
                                            // 动画每帧都要重测+插值，和自动跟随滚动抢帧。
                                            modifier = if (loading) Modifier else Modifier.animateContentSize(),
                                            shape = RoundedCornerShape(16.dp),
                                            color = if (showAssistantBubble) {
                                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(
                                                    alpha = settings.displaySetting.bubbleOpacity,
                                                )
                                            } else {
                                                MaterialTheme.colorScheme.surface.copy(alpha = PHOTO_TEXT_PLATE_ALPHA)
                                            },
                                        ) {
                                            Column(modifier = Modifier.padding(8.dp)) {
                                                MarkdownBlock(
                                                    content = part.text.replaceRegexes(
                                                        assistant = assistant,
                                                        scope = AssistantAffectScope.ASSISTANT,
                                                        visual = true,
                                                    ),
                                                    onClickCitation = handleClickCitation,
                                                )
                                            }
                                        }
                                    } else {
                                        MarkdownBlock(
                                            content = part.text.replaceRegexes(
                                                assistant = assistant,
                                                scope = AssistantAffectScope.ASSISTANT,
                                                visual = true,
                                            ),
                                            onClickCitation = handleClickCitation,
                                            // 同上：流式中不做高度动画，结束后恢复。
                                            modifier = if (loading) Modifier else Modifier.animateContentSize()
                                        )
                                    }
                                }
                            }
                        }

                        // 流式生成期间不启用 SelectionContainer：Markdown 在不断重渲染，
                        // 内部可选择的 Text 会频繁注册/注销，与 Compose 选择工具栏在绘制阶段
                        // 对 selectable 列表的排序产生并发修改，导致 ConcurrentModificationException。
                        // 生成结束后内容稳定，再启用文本选择。
                        if (!renderedAsWebviewCard && !renderedAsInterjection) {
                            // User text uses the long-press menu; selection lives in its copy sheet.
                            if (loading || role == MessageRole.USER) {
                                textContent()
                            } else {
                                SelectionContainer {
                                    textContent()
                                }
                            }
                        }
                    }

                    is UIMessagePart.Video -> {
                        Surface(
                            tonalElevation = 2.dp,
                            onClick = {
                                // 私有目录文件交给 FileOpenUtil：转 FileProvider content:// 再开，
                                // 失败弹提示而不是把异常抛到主线程
                                FileOpenUtil.openUri(context, part.url.toUri()).onFailure {
                                    toaster.show(
                                        message = context.getString(R.string.attachment_open_failed),
                                        type = ToastType.Error,
                                    )
                                }
                            },
                            modifier = Modifier,
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Box(modifier = Modifier.size(72.dp), contentAlignment = Alignment.Center) {
                                Icon(HugeIcons.Video01, null)
                            }
                        }
                    }

                    is UIMessagePart.Audio -> {
                        Surface(
                            tonalElevation = 2.dp,
                            onClick = {
                                // 私有目录文件交给 FileOpenUtil：转 FileProvider content:// 再开，
                                // 失败弹提示而不是把异常抛到主线程
                                FileOpenUtil.openUri(context, part.url.toUri()).onFailure {
                                    toaster.show(
                                        message = context.getString(R.string.attachment_open_failed),
                                        type = ToastType.Error,
                                    )
                                }
                            },
                            modifier = Modifier,
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            ProvideTextStyle(MaterialTheme.typography.labelSmall) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = HugeIcons.MusicNote03,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    is UIMessagePart.Image -> {
                        val isImageLoading =
                            part.url.isBlank() || part.url.matches(Regex("^data:image/[^;]*;base64,\\s*$"))
                        if (isImageLoading) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .shimmer(isLoading = loading)
                            )
                        } else {
                            ZoomableAsyncImage(
                                model = part.url,
                                contentDescription = null,
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.medium)
                                    .height(72.dp)
                            )
                        }
                    }

                    is UIMessagePart.Document -> {
                        Surface(
                            tonalElevation = 2.dp,
                            onClick = {
                                // 私有目录文件交给 FileOpenUtil：转 FileProvider content:// 再开，
                                // 失败弹提示而不是把异常抛到主线程
                                FileOpenUtil.openUri(context, part.url.toUri()).onFailure {
                                    toaster.show(
                                        message = context.getString(R.string.attachment_open_failed),
                                        type = ToastType.Error,
                                    )
                                }
                            },
                            modifier = Modifier,
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            ProvideTextStyle(MaterialTheme.typography.labelSmall) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    when (part.mime) {
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> {
                                            Icon(
                                                painter = painterResource(R.drawable.docx),
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                        "application/pdf" -> {
                                            Icon(
                                                painter = painterResource(R.drawable.pdf),
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                        else -> {
                                            Icon(
                                                imageVector = HugeIcons.File02,
                                                contentDescription = null,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }

                                    Text(
                                        text = part.fileName,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 200.dp)
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        // Skip unknown part types (e.g., deprecated ToolCall, ToolResult, Search)
                    }
                }
            }
        }
    }

    if (assistant?.isBot == true) {
        parts.filterIsInstance<UIMessagePart.Tool>()
            .filter { it.toolName == com.clma.app.data.ai.tools.local.BOT_VOICE_NOTE_TOOL }
            .forEach { tool ->
                tool.output.filterIsInstance<UIMessagePart.Document>().forEach { note ->
                    androidx.compose.runtime.key(note.url) { BotVoiceNote(note.url) }
                }
            }
    }

    val recalledThreads = annotations.filterIsInstance<UIMessageAnnotation.RecalledThread>()
        .distinctBy { it.conversationId }
    recalledThreads.forEach { thread ->
        Text(
            text = stringResource(R.string.bot_recall_source, thread.title, thread.date),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    val urlCitations = annotations.filterIsInstance<UIMessageAnnotation.UrlCitation>()
    if (urlCitations.isNotEmpty()) {
        Column(
            modifier = Modifier.animateContentSize(),
        ) {
            var expand by remember { mutableStateOf(false) }
            if (expand) {
                ProvideTextStyle(
                    MaterialTheme.typography.labelMedium.copy(
                        color = MaterialTheme.extendColors.gray8.copy(alpha = 0.65f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .drawWithContent {
                                drawContent()
                                drawRoundRect(
                                    color = contentColor.copy(alpha = 0.2f),
                                    size = Size(width = 10f, height = size.height),
                                )
                            }
                            .padding(start = 16.dp)
                            .padding(4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        urlCitations.fastForEachIndexed { index, annotation ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Favicon(annotation.url, modifier = Modifier.size(20.dp))
                                Text(
                                    text = buildAnnotatedString {
                                        append("${index + 1}. ")
                                        withLink(LinkAnnotation.Url(annotation.url)) {
                                            append(annotation.title.urlDecode())
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
            TextButton(
                onClick = {
                    expand = !expand
                }
            ) {
                Text(stringResource(R.string.citations_count, urlCitations.size))
            }
        }
    }
}

@Composable
internal fun UserMessageBubble(
    text: String,
    bubbleColor: Color,
    menuItems: List<AppMenuEntry>,
    onClickCitation: (String) -> Unit,
    modifier: Modifier = Modifier,
    // Gemini 风格：更大的圆角胶囊，右下角收一点，读起来像一语气泡而不是卡片。
    capsule: Boolean = false,
    // 现代：右上角收一个小尖角，四周留白多一点。
    modern: Boolean = false,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var showToggle by remember(text) { mutableStateOf(UserMessageCollapse.likelyOverflows(text)) }
    val limitPx = with(LocalDensity.current) { UserMessageCollapse.LIMIT_DP.dp.roundToPx() }
    val collapsed = showToggle && !expanded
    var menuExpanded by remember { mutableStateOf(false) }
    val bubbleShape =
        if (capsule) {
            RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomEnd = 6.dp, bottomStart = 22.dp)
        } else if (modern) {
            ModernUserBubbleShape
        } else {
            RoundedCornerShape(16.dp)
        }
    Box(modifier) {
        Surface(
            modifier = Modifier
                .animateContentSize()
                .clip(bubbleShape)
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                    onLongClick = { menuExpanded = true },
                ),
            shape = bubbleShape,
            color = bubbleColor,
        ) {
            Column(
                modifier = if (modern) {
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                } else {
                    Modifier.padding(if (capsule) 12.dp else 8.dp)
                }
            ) {
                Box(
                    modifier = Modifier
                        .clipToBounds()
                        .then(
                            if (collapsed) {
                                Modifier
                                    // Offscreen, or DstIn punches through the bubble color.
                                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                    .drawWithContent {
                                        drawContent()
                                        val fade = 28.dp.toPx()
                                        if (size.height > fade) {
                                            val stop = (size.height - fade) / size.height
                                            drawRect(
                                                brush = Brush.verticalGradient(
                                                    0f to Color.Black,
                                                    stop to Color.Black,
                                                    1f to Color.Transparent,
                                                ),
                                                blendMode = BlendMode.DstIn,
                                            )
                                        }
                                    }
                            } else {
                                Modifier
                            }
                        )
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(
                                constraints.copy(maxHeight = Constraints.Infinity),
                            )
                            val decision = UserMessageCollapse.layout(
                                fullHeightPx = placeable.height,
                                limitPx = limitPx,
                                expanded = expanded,
                            )
                            if (showToggle != decision.showToggle) showToggle = decision.showToggle
                            layout(placeable.width, decision.heightPx) {
                                placeable.place(0, 0)
                            }
                        },
                ) {
                    MarkdownBlock(
                        content = text,
                        onClickCitation = onClickCitation,
                    )
                }
                if (showToggle) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Surface(
                            onClick = { expanded = !expanded },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 1.dp,
                            modifier = Modifier.size(30.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (expanded) HugeIcons.ArrowUp01 else HugeIcons.ArrowDown01,
                                    contentDescription = stringResource(
                                        if (expanded) R.string.chat_message_collapse else R.string.chat_message_expand,
                                    ),
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                )
                            }
                        }
                    }
                }
            }
        }
        AppDropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            items = menuItems,
        )
    }
}

/**
 * 插话卡片：合并渲染（[com.clma.app.ui.pages.chat.groupAutomaticCompactionMessages] 把
 * 插话三明治并成一组）时，用户插话被转成带 `rikkahub.interjection` 标记的 Text part。
 * 这里把它画成内嵌在 assistant 消息里的小卡片——前后两段在视觉上是同一条连续消息，
 * 插话本身以缩进引用的形式可见。没有标记时返回 false，调用方回落到标准 markdown 渲染。
 */
@Composable
internal fun InterjectionCard(
    part: UIMessagePart.Text,
    modifier: Modifier = Modifier,
): Boolean {
    if (part.metadata?.get("rikkahub.interjection")?.jsonPrimitive?.booleanOrNull != true) return false
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.chat_interjection_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = part.text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
    return true
}
