// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/SuggestedReplyGhost.tsx, src/components/use-suggested-reply.ts
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE).
// Modified: ported to Kotlin and changed for CLmA.
// Adapted third-party code. See the repository’s third-party attribution for this file.

package com.clma.app.ui.components.ai

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import com.clma.app.data.datastore.clampInputModelIconSizeDp
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LookaheadScope
import androidx.compose.ui.layout.approachLayout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.dokar.sonner.ToastType
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import com.clma.ai.core.ReasoningLevel
import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelType
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.provider.nearestSupportedReasoningLevel
import com.clma.ai.provider.chatReasoningLevels
import com.clma.ai.provider.reasoningMinimumIsNotOff
import com.clma.ai.ui.UIMessagePart
import com.clma.asr.ASRStatus
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.Cpu
import me.rerere.hugeicons.stroke.ArrowUp02
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Fullscreen
import me.rerere.hugeicons.stroke.Zap
import com.clma.app.R
import com.clma.app.ui.components.ui.AppDropdownMenu
import com.clma.app.ui.components.ui.AppDropdownMenuItem
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.data.datastore.ChatLayout
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.findProvider
import com.clma.app.data.datastore.supportsSpeedTier
import com.clma.app.data.datastore.effectiveChatLayout
import com.clma.app.data.datastore.usesLiquidGlassChrome
import com.clma.app.data.datastore.getCurrentAssistant
import com.clma.app.data.datastore.resolveChatModel
import com.clma.app.data.datastore.getQuickMessagesOfAssistant
import com.clma.app.data.files.FilesManager
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.QuickMessage
import com.clma.app.service.MessageQueueState
import com.clma.app.service.QueuedMessage
import com.clma.app.ui.components.ai.completion.ChatCompletionContext
import com.clma.app.ui.components.ai.completion.ChatCompletionItem
import com.clma.app.ui.components.ai.completion.ChatCompletionList
import com.clma.app.ui.components.ai.completion.ChatCompletionProvider
import com.clma.app.ui.components.ui.AutoAIIconFill
import com.clma.app.ui.components.ui.CleanInputPaddingMaxDp
import com.clma.app.ui.components.ui.CleanInputPaddingMinDp
import com.clma.app.ui.components.ui.cleanPanelFill
import com.clma.app.ui.components.ui.cleanGlassFill
import com.clma.app.ui.components.ui.cleanPanelOutline
import com.clma.app.ui.components.ui.permission.PermissionManager
import com.clma.app.ui.components.ui.permission.PermissionRecordAudio
import com.clma.app.ui.components.ui.permission.rememberPermissionState
import com.clma.app.ui.components.ui.chatChromeGlass
import com.clma.app.ui.components.ui.LocalModernChatLayout
import com.clma.app.ui.components.ui.ModernCardCorner
import com.clma.app.ui.components.ui.ModernSmallCorner
import com.clma.app.ui.components.ui.modernDivider
import com.clma.app.ui.components.ui.modernPanelBase
import com.clma.app.ui.components.ui.modernPanelAlpha
import com.clma.app.ui.components.ui.modernGlassFillAlpha
import com.clma.app.ui.components.ui.modernShadowColor
import com.clma.app.ui.context.LocalASRState
import com.clma.app.ui.context.LocalSettings
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.hooks.ChatInputState
import com.clma.app.utils.SoundEffectPlayer
import org.koin.compose.koinInject
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.clma.app.ui.pages.chat.VoicePhase
import com.clma.app.ui.pages.chat.VoiceSessionState
import com.clma.app.ui.theme.LocalDarkMode
import kotlin.math.roundToInt
import kotlin.uuid.Uuid

@Composable
fun ChatInput(
    state: ChatInputState,
    loading: Boolean,
    settings: Settings,
    hazeState: HazeState,
    onUpdateAssistant: (Assistant) -> Unit,
    conversationChatModelId: Uuid? = null,
    onUpdateChatModel: (Model) -> Unit,
    onUpdateModelReasoningLevel: (Model, ReasoningLevel) -> Unit,
    onUpdateModelServiceTier: (Model, String?) -> Unit,
    onMoreClick: () -> Unit,
    onCancelClick: () -> Unit,
    onSendClick: () -> Unit,
    onLongSendClick: () -> Unit,
    onSendWithReasoning: ((ReasoningLevel) -> Unit)? = null,
    // 生成中且输入框非空时的发送动作（插话）。为 null 时退回 onSendClick（排队），
    // 保证未接入插话的调用方行为不变。
    onInterjectClick: (() -> Unit)? = null,
    // 插话暂存后的一次性撤销入口；仅在提供了回调且有 pending 插话时显示。
    pendingInterject: Boolean = false,
    onCancelInterject: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    completionProviders: List<ChatCompletionProvider> = emptyList(),
    messageQueue: MessageQueueState = MessageQueueState(),
    onRemoveQueuedMessage: (Uuid) -> Unit = {},
    onBeginEditQueuedMessage: (Uuid) -> QueuedMessage? = { null },
    onFinishEditQueuedMessage: (Uuid, List<UIMessagePart>?) -> Unit = { _, _ -> },
    onResumeMessageQueue: () -> Unit = {},
    onStartVoiceMode: (() -> Unit)? = null,
    voiceState: VoiceSessionState = VoiceSessionState(),
    onStopVoiceMode: () -> Unit = {},
    onToggleVoiceProgress: (() -> Unit)? = null,
    // Reports the text field's focus to the page, e.g. so opening the drawer only clears focus
    // when the field really holds it. Defaults to a no-op for callers that do not care.
    onInputFocusChanged: (Boolean) -> Unit = {},
    botReplySuggestion: String? = null,
    statusContent: (@Composable () -> Unit)? = null,
) {
    val toaster = LocalToaster.current
    val assistant = settings.getCurrentAssistant()
    val effectiveChatModel = settings.resolveChatModel(conversationChatModelId, assistant.id)

    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    // A single horizontal bar: it stays a pill while it only carries a one-line draft, and relaxes
    // into the regular input box the moment it is focused or grows (attachments, multi-line text).
    var isFocused by remember { mutableStateOf(false) }
    var isFullScreen by remember { mutableStateOf(false) }

    // Android can hide the IME on Back without clearing the focused text field.
    // Ignore the initial hidden state so a fresh tap and hardware keyboard input still work.
    val imeInsets = WindowInsets.ime
    val density = LocalDensity.current
    LaunchedEffect(imeInsets, density, focusManager) {
        var wasVisible = false
        snapshotFlow { imeInsets.getBottom(density) > 0 }.collectLatest { visible ->
            val shouldClear = shouldClearComposerFocusAfterIme(wasVisible, visible, isFocused)
            wasVisible = visible
            if (shouldClear) focusManager.clearFocus(force = true)
        }
    }

    fun sendMessage() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        val interject = onInterjectClick
        when {
            loading && state.isEmpty() -> onCancelClick()
            // 生成中且有内容：插话（并入当前回合），而不是排进 MessageQueue。
            loading && interject != null -> interject()
            else -> onSendClick()
        }
    }

    fun sendMessageWithoutAnswer() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        if (loading && state.isEmpty()) onCancelClick() else onLongSendClick()
    }

    fun sendMessageWithReasoning(level: ReasoningLevel) {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        // Explicit effort belongs to a new turn, not to a pending interjection.
        onSendWithReasoning?.invoke(level)
    }

    val asr = LocalASRState.current
    val asrState by asr.state.collectAsState()
    val hapticFeedback = LocalHapticFeedback.current
    val soundEffectPlayer: SoundEffectPlayer = koinInject()
    LaunchedEffect(Unit) {
        soundEffectPlayer.preload(R.raw.asr_start, R.raw.asr_stop)
    }
    val asrPermission = rememberPermissionState(PermissionRecordAudio)
    PermissionManager(permissionState = asrPermission)
    var asrBaseText by remember { mutableStateOf("") }
    LaunchedEffect(asrState.status) {
        when (asrState.status) {
            ASRStatus.Listening -> {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                soundEffectPlayer.play(R.raw.asr_start)
            }

            ASRStatus.Stopping -> {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.GestureEnd)
                soundEffectPlayer.play(R.raw.asr_stop)
            }

            else -> {}
        }
    }
    LaunchedEffect(asrState.errorMessage) {
        asrState.errorMessage?.takeIf { it.isNotBlank() }?.let { message ->
            toaster.show(message = message, type = ToastType.Error)
        }
    }

    val onAsrClick: () -> Unit = {
        when (asrState.status) {
            ASRStatus.Listening -> asr.stop()
            ASRStatus.Idle, ASRStatus.Error -> {
                if (!asrPermission.allRequiredPermissionsGranted) {
                    asrPermission.requestPermissions()
                } else {
                    asrBaseText = state.textContent.text.toString()
                    asr.start { transcript ->
                        val spacer =
                            if (asrBaseText.isBlank() || transcript.isBlank()) "" else " "
                        state.setMessageText(asrBaseText + spacer + transcript)
                    }
                }
            }

            ASRStatus.Connecting, ASRStatus.Stopping -> {}
        }
    }

    // Collapsed = a one-line pill. It opens into a taller multi-line box as soon as it is focused,
    // carries attachments, or holds a multi-line draft.
    val multiLineDraft by remember(state) {
        derivedStateOf { state.textContent.text.contains('\n') }
    }
    val naturallyExpanded = chatInputExpanded(
        focused = isFocused,
        hasAttachments = state.messageContent.isNotEmpty(),
        multiLineDraft = multiLineDraft,
    )
    // Every layout rests as the one-line pill and opens the same way. Once open, CLEAN / MODERN
    // put the full-width field on top and the tools underneath, with "+" on the right next to
    // send; they keep their own button order and corners while collapsed too. (They used to stay
    // open all the time, which made the empty box ~44dp taller than ORIGINAL's.)
    val chatLayout = settings.displaySetting.effectiveChatLayout
    val cleanLayout = chatLayout != ChatLayout.ORIGINAL
    // Gemini：同样走扁平顶栏/扁平输入条，但收起为胶囊、展开为圆角容器，不做玻璃。
    val geminiLayout = chatLayout == ChatLayout.GEMINI
    // 现代：20dp 悬浮卡片、无描边、柔和阴影；底部工具栏方形按钮 + 圆形模型胶囊。
    val modernLayout = chatLayout == ChatLayout.MODERN
    // 液态玻璃由 DisplaySetting.cleanLayoutGlass 单独控制，输入条和顶栏同一把开关
    // （见 usesLiquidGlassChrome）。不要再和「模糊效果」(enableBlurEffect) 取与：
    // 那个开关在另一页、默认关闭，取与之后这里永远是实心卡片，液态玻璃看起来像没生效。
    val useGlass = settings.displaySetting.usesLiquidGlassChrome
    // Only boolean draft changes affect the surrounding composer.
    val hasDraftContent by remember(state) {
        derivedStateOf { !state.isEmpty() }
    }
    val expanded = naturallyExpanded
    // Animate the corner along with the layout change below, so the pill does not snap between
    // its 28dp and 16dp radii while the bar is growing. Clean = flatter 14dp; Modern = 20dp card.
    val containerCorner by animateDpAsState(
        targetValue = when {
            geminiLayout -> if (expanded) 24.dp else 28.dp
            modernLayout -> ModernCardCorner
            cleanLayout -> 14.dp
            expanded -> 16.dp
            else -> 28.dp
        },
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "chatInputCorner",
    )
    val containerShape = RoundedCornerShape(containerCorner)
    // Clean non-glass branch: a flat card with a hairline. Fill and rim come from the
    // shared clean-panel helpers, so the header above is made of exactly the same pair.
    // The opacity slider scales both materials: the flat fill directly; glass through
    // rikkaGlassStyle's tintStrength plus cleanGlassFill laid over the backdrop (0 = clear).
    val darkTheme = LocalDarkMode.current
    val cleanOpacity = if (cleanLayout) settings.displaySetting.cleanLayoutBottomOpacity else 1f
    // Gemini：输入条是一块安静的实色胶囊（surfaceContainerHigh），不跟随简洁布局的面板浓度
    // 滑块，也没有描边——那是 CLEAN 的卡片语言。
    val modernBase = modernPanelBase()
    val cleanCardColor = when {
        geminiLayout -> MaterialTheme.colorScheme.surfaceContainerHigh
        modernLayout -> modernBase.copy(alpha = modernPanelAlpha(cleanOpacity))
        else -> cleanPanelFill(cleanOpacity)
    }
    val modernShadow = modernShadowColor()
    val cleanCardOutline = cleanPanelOutline(darkTheme)
    val powerFocus = LocalReasoningPowerFocus.current

    Surface(
        color = Color.Transparent,
    ) {
        Column(
            modifier = modifier
                .imePadding()
                .navigationBarsPadding()
                .then(
                    if (geminiLayout) Modifier
                        .fillMaxWidth()
                        .wrapContentWidth(Alignment.CenterHorizontally)
                        .widthIn(max = 800.dp)
                        .fillMaxWidth()
                    else Modifier
                )
                .padding(horizontal = if (cleanLayout) 12.dp else 24.dp)
                .padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            statusContent?.invoke()
            MessageQueuePanel(
                state = messageQueue,
                onRemove = onRemoveQueuedMessage,
                onBeginEdit = onBeginEditQueuedMessage,
                onFinishEdit = onFinishEditQueuedMessage,
                onResume = onResumeMessageQueue,
            )
            // Clean and modern toggle between liquid glass and a flat solid card via
            // DisplaySetting.cleanLayoutGlass (see useGlass / usesLiquidGlassChrome above).
            val composerFill = when {
                // Modern glass uses the same clear-to-near-solid scale as clean, not
                // modernPanelAlpha (that 55% floor is for the flat card and would cover
                // the glass — at the default 40% slider the fill was already 66% opaque).
                useGlass && modernLayout -> modernBase.copy(alpha = modernGlassFillAlpha(cleanOpacity))
                useGlass && cleanLayout -> cleanGlassFill(cleanOpacity)
                useGlass -> Color.Transparent
                else -> cleanCardColor
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coordinates ->
                        val top = coordinates.positionInWindow().y
                        if (top.isFinite()) powerFocus?.composerTop = top.toInt()
                    }
                    .then(
                        // 现代：卡片悬浮在内容之上，靠一层很淡的阴影而不是描边与背景分开。
                        // 半透明/玻璃时阴影会透出卡片内部变成灰雾，所以只给不透明卡片加。
                        if (modernLayout && !useGlass && modernPanelAlpha(cleanOpacity) >= 0.9f) {
                            Modifier.shadow(
                                elevation = 10.dp,
                                shape = containerShape,
                                clip = false,
                                ambientColor = modernShadow,
                                spotColor = modernShadow,
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clip(containerShape)
                    .then(
                        if (useGlass) {
                            Modifier.chatChromeGlass(
                                hazeState, containerShape, cleanOpacity,
                            )
                        } else {
                            Modifier
                        }
                    )
                    .background(composerFill)
                    .then(
                        if (useGlass || geminiLayout || modernLayout) Modifier
                        else Modifier.border(1.dp, cleanCardOutline, containerShape)
                    ),
                propagateMinConstraints = true,
            ) {
              CompositionLocalProvider(
                  LocalModernChatLayout provides modernLayout,
                  LocalContentColor provides contentColorFor(composerFill),
              ) {
                Column(
                    // Extra inset so the round buttons stay clear of the capsule's edge; the
                    // middle (text) column gives up that space instead.
                    modifier = if (cleanLayout) {
                        // Vertical inset is the user's call (DisplaySetting.cleanLayoutBottomPadding,
                        // 0..24dp). It only grows the card; the field and the buttons keep their place.
                        Modifier.padding(
                            horizontal = 14.dp,
                            vertical = settings.displaySetting.cleanLayoutBottomPadding
                                .coerceIn(CleanInputPaddingMinDp, CleanInputPaddingMaxDp).dp,
                        )
                    } else {
                        Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    },
                    verticalArrangement = Arrangement.spacedBy(if (cleanLayout) 6.dp else 2.dp)
                ) {
                    if (voiceState.phase != VoicePhase.Off) {
                        VoiceModeRow(
                            state = voiceState,
                            onStop = onStopVoiceMode,
                            onRetry = { onStartVoiceMode?.invoke() },
                            onToggleProgress = onToggleVoiceProgress,
                        )
                        Spacer(
                            Modifier.fillMaxWidth().height(1.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        )
                    }
                    if (state.messageContent.isNotEmpty()) {
                        MediaFileInputRow(state = state)
                    }
                    if (pendingInterject && onCancelInterject != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Text(
                                text = stringResource(R.string.chat_interject_pending),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(8.dp))
                            DialogSecondaryButton(onClick = onCancelInterject) {
                                Text(stringResource(R.string.chat_interject_cancel))
                            }
                        }
                    }

                    // One composition, two arrangements: as a pill the buttons flank the one-line
                    // field, and once the bar opens (focus / attachments / multi-line draft) the
                    // field takes the full width with the buttons on a row underneath it, the way
                    // the input was laid out before it became a pill.
                    //
                    // The two arrangements go through ONE custom layout instead of an if/else on
                    // purpose: an if/else moves the field to a different composition slot, and a
                    // moved field is re-created, which drops the focus that had just arrived - the
                    // bar flashed open and shut the moment it was tapped.
                    val moreButton: @Composable () -> Unit = {
                        // Attachments / tools / workspace panel (the bar's "drawer").
                        ActionIconButton(onClick = onMoreClick) {
                            Icon(
                                imageVector = HugeIcons.Add01,
                                contentDescription = stringResource(R.string.more_options)
                            )
                        }
                    }
                    val currentReasoningLevel = effectiveChatModel?.reasoningLevel ?: assistant.reasoningLevel
                    val reasoningProvider = effectiveChatModel?.findProvider(settings.providers)
                    val supportedReasoningLevelsForModel = remember(effectiveChatModel, reasoningProvider) {
                        chatReasoningLevels(reasoningProvider, effectiveChatModel)
                    }
                    val displayReasoningLevel =
                        nearestSupportedReasoningLevel(currentReasoningLevel, supportedReasoningLevelsForModel)
                    val reasoningButton: @Composable () -> Unit = {
                        ReasoningPickerButton(
                            reasoningLevel = displayReasoningLevel,
                            onUpdateReasoningLevel = {
                                if (effectiveChatModel != null) onUpdateModelReasoningLevel(effectiveChatModel, it)
                            },
                            showCodexSpeed = effectiveChatModel?.supportsSpeedTier(settings.providers) == true,
                            codexServiceTier = effectiveChatModel?.serviceTier,
                            onUpdateCodexServiceTier = { tier ->
                                if (effectiveChatModel != null) onUpdateModelServiceTier(effectiveChatModel, tier)
                            },
                            supportedLevels = supportedReasoningLevelsForModel,
                            modelKey = effectiveChatModel?.id,
                            modelName = effectiveChatModel?.displayName?.takeIf(String::isNotBlank)
                                ?: effectiveChatModel?.modelId,
                            useMinimalLabel = reasoningMinimumIsNotOff(reasoningProvider, effectiveChatModel),
                            useFloatingPowerSlider = true,
                        )
                    }
                    ChatInputBar(
                        expanded = expanded,
                        modifier = Modifier.fillMaxWidth(),
                        left = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (!cleanLayout) moreButton()

                                // Model selection. The name is capped so a
                                // long id cannot push the field off the pill; the sheet shows the full one.
                                ModelReasoningChip(
                                    settings = settings,
                                    assistant = assistant,
                                    conversationChatModelId = conversationChatModelId,
                                    expanded = expanded,
                                    onUpdateChatModel = onUpdateChatModel,
                                    onUpdateModelReasoningLevel = onUpdateModelReasoningLevel,
                                    onUpdateModelServiceTier = onUpdateModelServiceTier,
                                )

                                // Clean layout groups the tools on the left: model, then reasoning.
                                if (cleanLayout) reasoningButton()
                            }
                        },
                        center = {
                            TextInputRow(
                                state = state,
                                botReplySuggestion = botReplySuggestion?.takeIf {
                                    !loading && state.isEmpty() && !state.isEditing() && messageQueue.messages.none { it.isEditing }
                                },
                                completionProviders = completionProviders,
                                onSendMessage = { sendMessage() },
                                onFocusChanged = {
                                    isFocused = it
                                    onInputFocusChanged(it)
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        right = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                // Full screen only once the bar is open. The collapsed pill has no room,
                                // and a double-tap on the field would steal word selection.
                                if (naturallyExpanded) {
                                    ActionIconButton(onClick = { isFullScreen = true }) {
                                        Icon(
                                            imageVector = HugeIcons.Fullscreen,
                                            contentDescription = stringResource(R.string.text_area_fullscreen_edit),
                                        )
                                    }
                                }

                                if (!cleanLayout) reasoningButton()

                                // 现代：+ 与发送键前面一条短竖线，把它们和左边的工具分成两组。
                                if (modernLayout) {
                                    Box(
                                        modifier = Modifier
                                            .padding(horizontal = 4.dp)
                                            .width(1.dp)
                                            .height(20.dp)
                                            .background(modernDivider()),
                                    )
                                }

                                if (cleanLayout) moreButton()

                                // One slot, two faces: the send arrow while there is something to send, the
                                // microphone when the draft is empty and speech input is available. While
                                // recording the microphone stays (the transcript itself would otherwise
                                // flip the slot to "send" and strand the recording).
                                val voiceAvailable =
                                    !voiceState.isActive && (asrState.isAvailable || asrState.isRecording)
                                // Extra cancel only while the slot below is taken by Send (a draft) or
                                // the mic (recording). An empty draft already uses that slot as cancel;
                                // drawing it here too shows two cancel buttons.
                                if (loading && (hasDraftContent || asrState.isRecording)) {
                                    SendButton(
                                        loading = true,
                                        empty = true,
                                        onClick = onCancelClick,
                                        onLongClick = onCancelClick,
                                        modifier = Modifier.testTag("chat_stop_button"),
                                    )
                                }
                                when {
                                    asrState.isRecording -> AsrButton(state = asrState, onClick = onAsrClick)

                                    loading && !hasDraftContent -> SendButton(
                                        loading = true,
                                        empty = true,
                                        onClick = { sendMessage() },
                                        onLongClick = { sendMessageWithoutAnswer() },
                                    )

                                    hasDraftContent -> SendButton(
                                        loading = loading,
                                        empty = false,
                                        onClick = { sendMessage() },
                                        onLongClick = { sendMessageWithoutAnswer() },
                                        reasoningLevels = supportedReasoningLevelsForModel,
                                        reasoningModelId = effectiveChatModel?.id,
                                        currentReasoning = displayReasoningLevel,
                                        useMinimalLabel = reasoningMinimumIsNotOff(reasoningProvider, effectiveChatModel),
                                        onSendWithReasoning = if (onSendWithReasoning != null && !state.isEditing()) {
                                            { level -> sendMessageWithReasoning(level) }
                                        } else null,
                                    )

                                    voiceAvailable -> AsrButton(state = asrState, onClick = onAsrClick)

                                    else -> SendButton(
                                        loading = false,
                                        empty = true,
                                        onClick = { sendMessage() },
                                        onLongClick = { sendMessageWithoutAnswer() },
                                    )
                                }
                            }
                        },
                    )
                }
              }
            }
        }
    }

    if (isFullScreen) {
        FullScreenEditor(state = state) {
            isFullScreen = false
        }
    }
}

/**
 * Whether the input bar is open (field on its own row, tools underneath) rather than the
 * one-line pill. Same rule for every chat layout: open while focused, carrying attachments, or
 * holding a multi-line draft.
 */
internal fun shouldClearComposerFocusAfterIme(wasVisible: Boolean, visible: Boolean, focused: Boolean): Boolean =
    wasVisible && !visible && focused

internal fun chatInputExpanded(focused: Boolean, hasAttachments: Boolean, multiLineDraft: Boolean): Boolean =
    focused || hasAttachments || multiLineDraft

private val modelDateSuffix = Regex("""[-_](\d{8}|\d{4}-\d{2}-\d{2})$""")

/** Drop a trailing build date (`-20250929`, `-2024-08-06`). Never invents a nickname. */
internal fun compactModelLabel(name: String): String =
    name.replace(modelDateSuffix, "").ifBlank { name }

/**
 * Model selection entry; thinking depth has its own button beside it.
 * Collapsed, only the icon: the name was what wrapped a five-character hint onto two lines.
 * The name comes back once the bar opens and the field has its own row. The sheet is the model
 * list (conversation search/agent controls live in the top-bar settings panel).
 */
@Composable
private fun ModelReasoningChip(
    settings: Settings,
    assistant: Assistant,
    conversationChatModelId: Uuid? = null,
    expanded: Boolean,
    onUpdateChatModel: (Model) -> Unit,
    onUpdateModelReasoningLevel: (Model, ReasoningLevel) -> Unit,
    onUpdateModelServiceTier: (Model, String?) -> Unit,
) {
    val model = settings.resolveChatModel(conversationChatModelId, assistant.id)
    val effectiveModelId = model?.id
    val modelListState = rememberModelListState(
        modelId = effectiveModelId,
        providers = settings.providers,
        type = ModelType.CHAT,
    )
    val fullName = model?.displayName?.takeIf { it.isNotBlank() }
        ?: model?.modelId?.takeIf { it.isNotBlank() }
    val label = fullName?.let(::compactModelLabel)?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.model_list_select_model)

    // 输入栏模型按钮：只显示模型 logo，没有圆形底和淡边（所有布局）。
    // logo 大小由设置决定（12..48dp，默认 26）。按钮本身至少保持原来的 32dp（非现代 30dp）；
    // logo 比这更大时按钮跟着变大，所以不会被裁切。左侧那一行上下居中，旁边的思考按钮不会被挤歪。
    val modern = LocalModernChatLayout.current
    val baseSide = if (modern) InputModelButtonBaseModern else InputModelButtonBaseOther
    val logoSize = clampInputModelIconSizeDp(settings.displaySetting.inputModelIconSizeDp).dp
    val buttonSide = maxOf(baseSide, logoSize)
    // Preserve the 48 dp horizontal target without making the compact composer taller.
    // The padded width is transparent and keeps the logo centered in the collapsed bar.
    val chooseModelLabel = stringResource(R.string.model_list_select_model)
    Box(
        modifier = Modifier.height(buttonSide).widthIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = chooseModelLabel) { modelListState.open() }
            .semantics {
                if (!expanded) contentDescription = fullName ?: chooseModelLabel
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .then(
                    if (expanded) {
                        Modifier.padding(end = if (modern) 6.dp else 2.dp)
                    } else {
                        Modifier.width(buttonSide)
                    }
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = if (expanded) Modifier.size(logoSize) else Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                if (model != null) {
                    AutoAIIconFill(
                        name = model.modelId.ifBlank { model.displayName },
                        modifier = Modifier.size(logoSize),
                        color = Color.Transparent,
                        iconPadding = 0.dp,
                        fixedFill = inputModelIconFixedFill(),
                    )
                } else {
                    Icon(
                        imageVector = HugeIcons.Cpu,
                        contentDescription = null,
                        modifier = Modifier.size(logoSize),
                        tint = inputModelIconFixedFill(),
                    )
                }
            }
            // Name only on the open bar. On the pill it stole the hint's line.
            if (expanded) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 128.dp),
                )
            }
        }
    }

    ModelListSheet(
        state = modelListState,
        onSelect = onUpdateChatModel,
    )
}

private val InputModelButtonBaseModern = 32.dp
private val InputModelButtonBaseOther = 30.dp

/** 输入栏模型 logo 的固定颜色：浅色近黑 #111111，深色白，不跟主题或动态取色走。 */
@Composable
private fun inputModelIconFixedFill(): Color =
    if (LocalDarkMode.current) Color.White else Color(0xFF111111)

/**
 * Places the bar's three slots ([left], [center], [right]) either on one line - the buttons
 * flanking the field - or on two storeys with the field on top and the buttons underneath.
 *
 * This is a [Layout] rather than two branches of an `if`: switching branches would put the text
 * field in a different composition slot, re-creating it and losing the focus that just arrived,
 * so tapping the bar made it flash open and immediately close again.
 */
@Composable
internal fun ChatInputBar(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    left: @Composable () -> Unit,
    center: @Composable () -> Unit,
    right: @Composable () -> Unit,
) {
    val progress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "chatInputBarExpanded",
    )
    val geometry = remember { InputBarGeometry() }
    LookaheadScope {
        Layout(
            modifier = modifier.approachLayout(
                isMeasurementApproachInProgress = { progress != (if (expanded) 1f else 0f) },
            ) { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            },
            content = { left(); center(); right() },
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val gap = 4.dp.roundToPx().coerceAtMost(width / 2)
            val actionBudget = inputBarActionBudget(expanded, width, gap, 64.dp.roundToPx())
            val rightPlaceable = measurables[2].measure(constraints.copy(minWidth = 0, maxWidth = actionBudget))
            val leftPlaceable = measurables[0].measure(
                constraints.copy(minWidth = 0, maxWidth = (actionBudget - rightPlaceable.width).coerceAtLeast(0))
            )
            val centerPlaceable: Placeable
            val frame: InputBarEndpoint
            if (isLookingAhead) {
                // Predict the real endpoint independently of intermediate text wrapping. This
                // is the SAME field in a predictive measure pass, not a duplicate composition.
                val fieldWidth = inputBarFieldWidth(expanded, width, leftPlaceable.width, rightPlaceable.width, gap)
                centerPlaceable = measurables[1].measure(constraints.copy(minWidth = fieldWidth, maxWidth = fieldWidth))
                frame = inputBarEndpoint(
                    expanded, width, leftPlaceable.width, rightPlaceable.width,
                    leftPlaceable.height, rightPlaceable.height, centerPlaceable.height, gap,
                )
                geometry.update(expanded, frame)
            } else {
                frame = geometry.frame(progress)
                // The real field sees its ACTUAL animated viewport constraints. Do not draw a
                // full-width field through a narrower clip: that leaves the caret, selection,
                // accessibility bounds and IME bring-into-view using an invisible wider area.
                centerPlaceable = measurables[1].measure(constraints.copy(
                    minWidth = frame.centerWidth, maxWidth = frame.centerWidth,
                    minHeight = 0, maxHeight = minOf(frame.centerHeight, constraints.maxHeight),
                ))
            }
            layout(width, frame.height) {
                centerPlaceable.place(frame.centerX, frame.centerY)
                // Only action labels/buttons are revealed; the text field has no extra clip,
                // graphics transform, scaling or manual input-session/selection manipulation.
                leftPlaceable.placeWithLayer(0, frame.leftY) {
                    clip = true
                    shape = InputBarActionViewport(frame.leftWidth, leftPlaceable.height)
                }
                rightPlaceable.placeWithLayer(width - rightPlaceable.width, frame.rightY) {
                    clip = true
                    shape = InputBarActionViewport(frame.rightWidth, rightPlaceable.height, alignEnd = true)
                }
            }
        }
    }
}

/** Action bounds reveal only; never used to clip the editable text field. */
private data class InputBarActionViewport(
    val width: Int,
    val height: Int,
    val alignEnd: Boolean = false,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val w = width.toFloat().coerceIn(0f, size.width)
        val h = height.toFloat().coerceIn(0f, size.height)
        val left = if (alignEnd) size.width - w else 0f
        return Outline.Rectangle(Rect(left, 0f, left + w, h))
    }
}

@Composable
private fun SendButton(
    loading: Boolean,
    empty: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    reasoningLevels: List<ReasoningLevel> = emptyList(),
    reasoningModelId: Uuid? = null,
    currentReasoning: ReasoningLevel = ReasoningLevel.AUTO,
    useMinimalLabel: Boolean = false,
    onSendWithReasoning: ((ReasoningLevel) -> Unit)? = null,
) {
    val showStop = loading && empty
    // Every layout follows the theme's primary, so the visual style decides the
    // send colour: coral under Claude warm, blue under Gemini cool.
    val containerColor = when {
        showStop -> MaterialTheme.colorScheme.errorContainer
        empty -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.primary
    }
    val contentColor = when {
        showStop -> MaterialTheme.colorScheme.onErrorContainer
        empty -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        else -> MaterialTheme.colorScheme.onPrimary
    }
    val buttonModifier = modifier.size(36.dp).testTag("chat_send_button").clip(CircleShape)
    val face: @Composable () -> Unit = {
        Box(
            Modifier.size(if (LocalModernChatLayout.current) 32.dp else 26.dp)
                .background(containerColor, CircleShape),
        )
        Image(
            imageVector = if (showStop) HugeIcons.Cancel01 else HugeIcons.ArrowUp02,
            contentDescription = stringResource(if (showStop) R.string.stop else R.string.send),
            colorFilter = ColorFilter.tint(contentColor),
            modifier = Modifier.size(16.dp),
        )
    }
    if (!empty && onSendWithReasoning != null && reasoningLevels.size > 1) {
        ReasoningSendMenu(
            modelId = reasoningModelId,
            levels = reasoningLevels,
            currentLevel = currentReasoning,
            useMinimalLabel = useMinimalLabel,
            onSend = onClick,
            onSendWithoutAnswer = onLongClick,
            onSendWithReasoning = onSendWithReasoning,
            modifier = buttonModifier,
            content = face,
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = buttonModifier.combinedClickable(
                enabled = showStop || !empty,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        ) { face() }
    }
}

@Composable
private fun ActionIconButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    // 现代：工具按钮是 8dp 小圆角方块，不是圆。
    val modern = LocalModernChatLayout.current
    Box(
        modifier = Modifier.size(if (modern) 32.dp else 30.dp)
            .clip(if (modern) RoundedCornerShape(ModernSmallCorner) else CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** Short prompts cycled through for the empty bar, picked at random on every composition. */
private val chatInputHints = listOf(
    R.string.chat_input_hint_1,
    R.string.chat_input_hint_2,
    R.string.chat_input_hint_3,
    R.string.chat_input_hint_4,
    R.string.chat_input_hint_5,
)

@Composable
private fun rememberChatInputHint(): Int = remember { chatInputHints.random() }

@Composable
private fun TextInputRow(
    state: ChatInputState,
    botReplySuggestion: String?,
    completionProviders: List<ChatCompletionProvider>,
    onSendMessage: () -> Unit,
    modifier: Modifier = Modifier,
    onFocusChanged: (Boolean) -> Unit = {},
) {
    val settings = LocalSettings.current
    val assistant = settings.getCurrentAssistant()
    val quickMessages = remember(settings.quickMessages, assistant.quickMessageIds) {
        settings.getQuickMessagesOfAssistant(assistant)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (state.isEditing()) {
            EditingDraftBanner(onCancel = { state.clearInput() })
        }

        var isFocused by remember { mutableStateOf(false) }
        var completionList by remember { mutableStateOf<ChatCompletionList?>(null) }
        // The draft only fades at the top/bottom edges once it actually wraps onto several lines —
        // a single line keeps full contrast.
        val multilineDraft by remember(state) {
            derivedStateOf { state.textContent.text.contains('\n') }
        }
        val hasDraftContent by remember(state) {
            derivedStateOf { !state.isEmpty() }
        }
        val receiveContentListener = rememberPasteLongTextAsFileListener(state)
        RememberPasteLongTextAsFileFallback(state)

        LaunchedEffect(completionProviders, isFocused) {
            if (!isFocused || completionProviders.isEmpty()) {
                completionList = null
                return@LaunchedEffect
            }

            // 每次按键只读取文本的不可变快照引用（不复制整段字符串）；等 120ms 防抖结束后
            // 才转成 String，并在后台线程跑补全，主线程打字不再被匹配/排序拖慢。
            snapshotFlow {
                state.textContent.text to state.textContent.selection
            }.debounce(120).collectLatest { (draftText, draftSelection) ->
                val lists = withContext(Dispatchers.Default) {
                    val context = ChatCompletionContext(
                        text = draftText.toString(),
                        selection = draftSelection,
                    )
                    completionProviders.mapNotNull { provider ->
                        try {
                            provider.complete(context)
                                ?.takeIf { it.items.isNotEmpty() }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
                val primary = lists.firstOrNull()
                completionList = primary?.let { list ->
                    val mergedItems = lists
                        .filter { it.replacementRange == list.replacementRange }
                        .flatMap { it.items }
                        .distinctBy { it.label to it.insertText }
                        .sortedWith(
                            compareByDescending<ChatCompletionItem> { it.sortScore }
                                .thenBy { it.label.length }
                                .thenBy { it.label.lowercase() }
                        )
                        .take(8)
                    list.copy(items = mergedItems)
                }
            }
        }

        completionList?.takeIf { it.items.isNotEmpty() }?.let { list ->
            CompletionPopup(
                completionList = list,
                onItemClick = { item ->
                    state.applyCompletion(list.replacementRange, item)
                    completionList = null
                },
            )
        }

        val hint = rememberChatInputHint()

        val colors = MiuixTheme.colorScheme
        val inputStyle = MiuixTheme.textStyles.main
        val urlCaret = remember(state.textContent) { WrappedUrlCaret() }
        BasicTextField(
            state = state.textContent,
            inputTransformation = urlCaret.input,
            outputTransformation = urlCaret.output,
            onTextLayout = { urlCaret.layout = it },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("chat_input")
                .then(
                    if (multilineDraft) Modifier
                        // An offscreen layer keeps the DstIn below from punching through whatever
                        // was already drawn behind the field.
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithCache {
                            // 渐变只创建一次（不再每帧新建），画面与原来完全一致。
                            val fadeBrush = Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.14f to Color.Black,
                                0.86f to Color.Black,
                                1f to Color.Transparent,
                            )
                            onDrawWithContent {
                                drawContent()
                                // Fade the first/last visible line into the bar so a long draft reads as
                                // scrollable rather than clipped.
                                drawRect(
                                    brush = fadeBrush,
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                        } else Modifier
                )
                .contentReceiver(receiveContentListener)
                .onFocusChanged {
                    isFocused = it.isFocused
                    onFocusChanged(it.isFocused)
                },
            textStyle = inputStyle.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                // Only show the Send action when there is something to send; otherwise let the
                // IME use its default (newline) so the user can start a new line.
                imeAction = if (settings.displaySetting.sendOnEnter && hasDraftContent) ImeAction.Send else ImeAction.Default
            ),
            // null when sendOnEnter is off — a non-null handler (even an empty one) tells the IME
            // the Enter key is an IME action, which blocks newline insertion in multi-line mode.
            onKeyboardAction = if (settings.displaySetting.sendOnEnter) {
                {
                    if (!state.isEmpty()) {
                        onSendMessage()
                    }
                }
            } else null,
            decorator = { innerTextField ->
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (quickMessages.isNotEmpty()) {
                        QuickMessageButton(quickMessages = quickMessages, state = state)
                    }
                    Box(
                        modifier = Modifier.weight(1f).padding(
                            start = if (quickMessages.isEmpty()) 16.dp else 4.dp,
                            top = 16.dp,
                            end = 16.dp,
                            bottom = 16.dp,
                        ),
                        propagateMinConstraints = true,
                    ) {
                        if (state.textContent.text.isEmpty()) {
                            if (botReplySuggestion == null) {
                                Text(
                                    text = stringResource(hint),
                                    style = inputStyle,
                                    color = colors.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            } else {
                                Text(
                                    text = botReplySuggestion,
                                    style = inputStyle,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = colors.onSurfaceVariantSummary,
                                    modifier = Modifier.clickable(
                                        onClickLabel = stringResource(R.string.bot_reply_use),
                                    ) {
                                        if (state.isEmpty() && !state.isEditing()) state.setMessageText(botReplySuggestion)
                                    },
                                )
                            }
                        }
                        innerTextField()
                    }
                }
            },
        )
    }
}

@Composable
private fun EditingDraftBanner(onCancel: () -> Unit) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceContainerHigh)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.editing),
            color = colors.onSurfaceContainerHigh,
            style = MiuixTheme.textStyles.main,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier.size(48.dp).clip(CircleShape)
                .clickable(role = Role.Button, onClick = onCancel),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                imageVector = HugeIcons.Cancel01,
                contentDescription = stringResource(R.string.cancel_edit),
                modifier = Modifier.size(24.dp),
                colorFilter = ColorFilter.tint(colors.onSurfaceContainerHigh),
            )
        }
    }
}

// Note: keyboard clipboard-chip insertions go through commitText, which bypasses
// Compose's content receiver; only long-press Paste and Ctrl+V trigger this listener.
@Composable
private fun rememberPasteLongTextAsFileListener(state: ChatInputState): ReceiveContentListener {
    val settings = LocalSettings.current
    val filesManager: FilesManager = koinInject()
    val scope = rememberCoroutineScope()
    return remember(
        settings.displaySetting.pasteLongTextAsFile, settings.displaySetting.pasteLongTextThreshold
    ) {
        ReceiveContentListener { transferableContent ->
            when {
                transferableContent.hasMediaType(MediaType.Image) -> {
                    transferableContent.consume { item ->
                        val uri = item.uri
                        if (uri != null) {
                            scope.launch {
                                state.addImages(
                                    filesManager.createChatFilesByContents(
                                        listOf(uri)
                                    )
                                )
                            }
                        }
                        uri != null
                    }
                }

                settings.displaySetting.pasteLongTextAsFile && transferableContent.hasMediaType(MediaType.Text) -> {
                    transferableContent.consume { item ->
                        val text = item.text?.toString()
                        if (text != null && text.length > settings.displaySetting.pasteLongTextThreshold) {
                            val document = filesManager.createChatTextFile(text)
                            state.addFiles(listOf(document))
                            true
                        } else {
                            false
                        }
                    }
                }

                else -> transferableContent
            }
        }
    }
}

/**
 * Fallback for IME clipboard-chip paste, which goes through commitText and bypasses
 * [ReceiveContentListener]. A single inserted block over the configured threshold is
 * almost certainly a paste; turn it into the same file attachment and remove the raw text.
 */
@Composable
private fun RememberPasteLongTextAsFileFallback(state: ChatInputState) {
    val settings = LocalSettings.current
    val filesManager: FilesManager = koinInject()
    val enabled = settings.displaySetting.pasteLongTextAsFile
    val threshold = settings.displaySetting.pasteLongTextThreshold
    // 只保存文本的不可变快照引用（不复制）；每次按键只比较长度，
    // 只有一次新增字符数超过阈值时才转成 String 做差异比较。
    val lastText = remember { arrayOf<CharSequence>(state.textContent.text) }
    LaunchedEffect(state, enabled, threshold) {
        snapshotFlow { state.textContent.text }.collect { newSnapshot ->
            val oldSnapshot = lastText[0]
            lastText[0] = newSnapshot
            if (!enabled) return@collect
            if (!mayBeLongPaste(oldSnapshot.length, newSnapshot.length, threshold)) return@collect
            val newText = newSnapshot.toString()
            val oldText = oldSnapshot.toString()
            val inserted = insertedTextIfSingleBlock(oldText, newText) ?: return@collect
            val (start, text) = inserted
            if (text.length <= threshold || text.isBlank()) return@collect
            state.addFiles(listOf(filesManager.createChatTextFile(text)))
            state.textContent.edit { replace(start, start + text.length, "") }
        }
    }
}

/** 一次新增的字符数超过阈值才可能是整段粘贴；普通打字只增加 1～几个字符，直接跳过。 */
internal fun mayBeLongPaste(oldLength: Int, newLength: Int, threshold: Int): Boolean =
    newLength - oldLength > threshold

/** Returns the contiguous block inserted into [new] relative to [old], if any. */
private fun insertedTextIfSingleBlock(old: String, new: String): Pair<Int, String>? {
    if (new.length <= old.length) return null
    var prefix = 0
    while (prefix < old.length && prefix < new.length && old[prefix] == new[prefix]) prefix++
    var suffix = 0
    while (suffix < old.length - prefix && suffix < new.length - prefix &&
        old[old.lastIndex - suffix] == new[new.lastIndex - suffix]
    ) suffix++
    return prefix to new.substring(prefix, new.length - suffix)
}

@Composable
private fun CompletionPopup(
    completionList: ChatCompletionList,
    onItemClick: (ChatCompletionItem) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val styles = MiuixTheme.textStyles
    val shape = RoundedCornerShape(18.dp)
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 280.dp)
            .clip(shape)
            .background(colors.surfaceContainerHigh)
            .border(1.dp, colors.outline.copy(alpha = 0.5f), shape)
            .padding(vertical = 4.dp),
    ) {
        items(
            items = completionList.items,
            key = { item -> "${item.label}:${item.insertText}" },
        ) { item ->
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { onItemClick(item) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item.icon?.let { icon ->
                    Image(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        colorFilter = ColorFilter.tint(colors.primary),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = item.label,
                        style = styles.body2,
                        color = colors.onSurfaceContainerHigh,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    item.detail?.let { detail ->
                        Text(
                            text = detail,
                            style = styles.footnote1,
                            color = colors.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private fun ChatInputState.applyCompletion(
    replacementRange: TextRange,
    item: ChatCompletionItem,
) {
    val textLength = textContent.text.length
    val start = replacementRange.min.coerceIn(0, textLength)
    val end = replacementRange.max.coerceIn(start, textLength)
    textContent.edit {
        replace(start, end, item.insertText)
        selection = TextRange(start + item.insertText.length)
    }
}

@Composable
private fun QuickMessageButton(
    quickMessages: List<QuickMessage>,
    state: ChatInputState,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Box(
            modifier = Modifier.size(48.dp).clip(CircleShape)
                .clickable(role = Role.Button) { expanded = !expanded },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                HugeIcons.Zap,
                contentDescription = stringResource(R.string.assistant_page_quick_messages),
            )
        }
        AppDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 200.dp, max = 360.dp),
        ) {
            quickMessages.forEach { quickMessage ->
                AppDropdownMenuItem(
                    text = {
                        Text(quickMessage.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    supportingText = {
                        Text(quickMessage.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    onClick = {
                        state.appendText(quickMessage.content)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun FullScreenEditor(
    state: ChatInputState, onDone: () -> Unit
) {
    BasicAlertDialog(
        onDismissRequest = {
            onDone()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false, decorFitsSystemWindows = false
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding(),
            verticalArrangement = Arrangement.Bottom
        ) {
            val colors = MiuixTheme.colorScheme
            Box(
                modifier = Modifier
                    .widthIn(max = 800.dp)
                    .fillMaxHeight(0.9f)
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    .background(colors.surface),
            ) {
                Column(
                    modifier = Modifier
                        .padding(8.dp)
                        .fillMaxSize(),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row {
                        DialogSecondaryButton(onClick = onDone) {
                            Text(stringResource(R.string.chat_page_save))
                        }
                    }
                    val receiveContentListener = rememberPasteLongTextAsFileListener(state)
                    RememberPasteLongTextAsFileFallback(state)
                    val hint = rememberChatInputHint()

                    val editorStyle = MiuixTheme.textStyles.main
                    val urlCaret = remember(state.textContent) { WrappedUrlCaret() }
                    BasicTextField(
                        state = state.textContent,
                        inputTransformation = urlCaret.input,
                        outputTransformation = urlCaret.output,
                        onTextLayout = { urlCaret.layout = it },
                        modifier = Modifier
                            .padding(bottom = 2.dp)
                            .fillMaxSize()
                            .contentReceiver(receiveContentListener),
                        textStyle = editorStyle.copy(color = colors.onSurface),
                        cursorBrush = SolidColor(colors.primary),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                        ),
                        decorator = { innerTextField ->
                            Box(Modifier.fillMaxSize().padding(16.dp)) {
                                if (state.textContent.text.isEmpty()) {
                                    Text(
                                        text = stringResource(hint),
                                        style = editorStyle,
                                        color = colors.onSurfaceVariantSummary,
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )
                }
            }
        }
    }
}
