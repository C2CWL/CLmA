package com.clma.app.ui.pages.chat

import com.clma.app.data.ai.HandoffMode
import com.clma.app.data.ai.canReceiveHandoff
import com.clma.app.ui.hooks.readStringPreference
import kotlinx.coroutines.flow.first
import com.clma.app.data.assistant.isBotAssistantId
import com.clma.app.data.model.isBot
import android.app.Application
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.serialization.json.JsonObject
import com.clma.ai.core.MessageRole
import com.clma.ai.core.ReasoningLevel
import com.clma.ai.provider.Model
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.ai.ui.isEmptyInputMessage
import com.clma.app.R
import com.clma.app.data.ai.AssistantResolver
import com.clma.app.data.ai.GenerationDiagnostics
import com.clma.app.data.ai.ConversationHandoff
import com.clma.app.data.ai.HandoffDraft
import com.clma.app.data.ai.tools.SearchMode
import com.clma.app.data.ai.tools.withSearchMode
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.streamingPaceWindowMs
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.datastore.resolveChatModel
import com.clma.app.data.usage.TurnFooter
import com.clma.app.data.usage.TurnNode
import com.clma.app.data.usage.UsageLedger
import com.clma.app.data.usage.UsageTurnViewFactory
import com.clma.app.data.files.FilesManager
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.Avatar
import com.clma.app.data.model.Conversation
import com.clma.app.data.model.MessageNode
import com.clma.app.data.model.NodeFavoriteTarget
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.data.repository.FavoriteRepository
import com.clma.app.service.ChatError
import com.clma.app.service.ChatService
import com.clma.app.service.ConversationSteers
import com.clma.app.ui.hooks.writeStringPreference
import com.clma.app.ui.hooks.ChatInputState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collect
import com.clma.app.data.chat.ChatDrafts
import java.util.Locale
import kotlin.uuid.Uuid

private const val TAG = "ChatVM"

/** D6 — how often the footer re-reads the ledger while a turn is running. */
private const val TURN_FOOTER_LIVE_REFRESH_MS = 1_000L

/** 草稿写盘前的静默期: 停手 400ms 才落一次, 打字过程中不产生 IO。 */
private const val DRAFT_SAVE_DEBOUNCE_MS = 400L

class ChatVM(
    id: String,
    val isTemporary: Boolean = false,
    private val context: Application,
    private val settingsStore: SettingsStore,
    private val conversationRepo: ConversationRepository,
    private val chatService: ChatService,
    private val filesManager: FilesManager,
    private val favoriteRepository: FavoriteRepository,
    private val usageLedger: UsageLedger,
    freshLaunch: Boolean = false,
) : ViewModel() {
    private val _conversationId: Uuid = Uuid.parse(id)
    val conversation: StateFlow<Conversation> = chatService.getConversationFlow(_conversationId)
    // 用户设置。必须早于 init 块初始化：init 里启动的 handoff 草稿收集器可能在构造
    // 尚未结束时同步跑到 captureHandoffSource，读到未初始化的 `settings` 后备字段会 NPE。
    val settings: StateFlow<Settings> = settingsStore.settingsFlow
    // Append-only text is batched per the chosen pace; immediate publishes every token.
    // 省电模式生效时固定用「省电」节奏，但不改用户保存的值。
    val conversationForUi: StateFlow<Conversation> = combine(
        settingsStore.settingsFlow.map { it.displaySetting.streamingPace },
        com.clma.app.powersave.PowerSaving.effective,
    ) { saved, powerSaving -> com.clma.app.powersave.effectiveStreamingPace(saved, powerSaving) }
        .distinctUntilChanged()
        .flatMapLatest { pace ->
            conversation.throttleAppendOnlyStreaming(windowMs = streamingPaceWindowMs(pace))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), conversation.value)

    var initialConversationLoaded by mutableStateOf(false)
        private set

    var chatListInitialized by mutableStateOf(false) // 聊天列表是否已经滚动到底部

    // 聊天输入状态 - 保存在 ViewModel 中避免 TransactionTooLargeException
    val inputState = ChatInputState()

    /** 未发送的输入按对话持久化; VM 随对话销毁, 只有落到 prefs 才不会丢。 */
    private val drafts = ChatDrafts(context)

    internal var handoffState by mutableStateOf<HandoffUiState?>(null)
        private set
    private var handoffJob: Job? = null
    private var handoffSource: Conversation? = null
    private var handoffWorkspaceId: Uuid? = null
    private var handoffFocus = ""
    private var handoffMode = HandoffMode.REVIEW

    /**
     * 已暂存但尚未被模型消费的插话；用于提供一次撤销入口。
     *
     * 真相源在 [ConversationSteers] / ChatService（进程级）：ChatVM 随对话切换销毁重建，
     * 若把状态留在 VM 里，切回来时撤销入口会消失、但插话仍在队列里被消费，用户再次输入
     * 就变成重复发送。这里只订阅服务状态，不持有副本。
     */
    val pendingInterject: StateFlow<ConversationSteers.UndoInterject?> =
        chatService.pendingInterjectFlow(_conversationId)
            .stateIn(
                viewModelScope,
                SharingStarted.Eagerly,
                chatService.currentPendingInterject(_conversationId),
            )

    val voiceSession = VoiceSessionController(viewModelScope, context::getString) {
        chatService.enqueueVoiceMessage(_conversationId, it)
    }

    // 异步任务 (从ChatService获取，响应式)
    val conversationJob: StateFlow<Job?> =
        chatService
            .getGenerationJobStateFlow(_conversationId)
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * P2-12b / D6 - the ledger rows folded into a per-turn footer, keyed by assistant message id.
     *
     * Attribution is by time window: a node owns `[its createdAt, the next node's createdAt)`.
     * The window ends at the next node, not at `message.finishedAt`, because a streamed call
     * writes its ledger row just after the `Finish` chunk stamped `finishedAt` - a window
     * closed there would miss the whole default streaming path. Windows are recomputed only
     * when the node timestamps change, not on every streamed token, and a read failure simply
     * yields an empty map so the footer renders nothing rather than stale numbers.
     *
     * Two things make the footer real-time (D6):
     *  - while a turn is running the ledger is re-read on a short tick, so a call that just
     *    completed shows up without waiting for the whole turn (tool loop and all) to end;
     *  - the just-finished turn is re-read once `conversationJob` goes idle, because its last row
     *    lands after the message's `finishedAt` was persisted.
     *
     * `TurnFooter.startedAtMs` is the wall clock of the round the user started, so the UI can
     * count the turn's elapsed time up from there and freeze it when the reply ends.
     */
    val turnFooters: StateFlow<Map<String, TurnFooter>> =
        combine(
            conversation.map { conv ->
                val zone = TimeZone.currentSystemDefault()
                conv.messageNodes.mapNotNull { node ->
                    val message = runCatching { node.currentMessage }.getOrNull()
                        ?: return@mapNotNull null
                    TurnNode(
                        messageId = message.id.toString(),
                        role = message.role,
                        createdAtMs = message.createdAt.toInstant(zone).toEpochMilliseconds(),
                        finishedAtMs = message.finishedAt?.let { finished ->
                            runCatching { finished.toInstant(zone).toEpochMilliseconds() }.getOrNull()
                        },
                    )
                }
            },
            conversationJob.map { it != null },
        ) { nodes, busy -> nodes to busy }
            .distinctUntilChanged()
            .flatMapLatest { (nodes, busy) ->
                flow {
                    // Only an assistant node can be the turn being generated right now.
                    val liveMessageId = if (busy) {
                        nodes.lastOrNull()?.takeIf { it.role == MessageRole.ASSISTANT }?.messageId
                    } else {
                        null
                    }
                    suspend fun snapshot(): Map<String, TurnFooter> {
                        val records = runCatching {
                            usageLedger.recordsForConversation(_conversationId.toString())
                        }.getOrDefault(emptyList())
                        return UsageTurnViewFactory.footersFor(nodes, records, liveMessageId)
                    }
                    emit(snapshot())
                    while (busy) {
                        delay(TURN_FOOTER_LIVE_REFRESH_MS)
                        emit(snapshot())
                    }
                }
            }
            // Opening a long chat maps all turn timestamps and folds its usage ledger.
            // Initial composition and wallpaper handoff must not wait on this UI-thread work.
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyMap())

    val processingStatus: StateFlow<String?> =
        chatService
            .getProcessingStatusFlow(_conversationId)

    val conversationJobs = chatService
        .getConversationJobs()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    init {
        // 添加对话引用
        chatService.addConversationReference(_conversationId)

        // 初始化对话
        viewModelScope.launch {
            chatService.initializeConversation(_conversationId, isTemporary = isTemporary, freshLaunch = freshLaunch)
            initialConversationLoaded = true
            if (!isTemporary) {
                // 记住对话ID, 方便下次启动恢复。库隔离：只记经典会话，Bot 会话不会被恢复到经典聊天页。
                val settings = settingsStore.settingsFlow.first { !it.init }
                if (!settings.isBotAssistantId(chatService.getConversationFlow(_conversationId).value.assistantId)) {
                    context.writeStringPreference("lastConversationId", _conversationId.toString())
                }
            }
        }

        if (!isTemporary) {
            viewModelScope.launch {
                chatService.handoffDrafts(_conversationId).collect { draft ->
                    if (draft == null) return@collect
                    if (handoffState == null) {
                        captureHandoffSource("")
                        showHandoff(draft, allowDirect = false)
                    }
                    chatService.dismissHandoffDraft(_conversationId, draft)
                }
            }
        }

        if (!isTemporary) {

            // 恢复上次未发送的草稿 (只恢复文本; 附件不猜)
            if (!freshLaunch) drafts.get(_conversationId).takeIf { it.isNotBlank() }?.let(inputState::setMessageText)

            // 边打边存: collectLatest + delay 即防抖, 避免每键一次 IO。
            // 编辑历史消息时不写草稿, 否则会把别人的消息当成草稿存下来。
            viewModelScope.launch {
                // 每次按键只取文本的不可变快照引用；停手 400ms 后才转成 String 并在后台线程写盘，
                // 打字过程中主线程不做整段字符串复制。
                snapshotFlow { inputState.textContent.text }
                    .collectLatest { snapshot ->
                        delay(DRAFT_SAVE_DEBOUNCE_MS)
                        if (!inputState.isEditing()) {
                            withContext(Dispatchers.Default) {
                                drafts.save(_conversationId, snapshot.toString())
                            }
                        }
                    }
            }
        }
    }

    override fun onCleared() {
        voiceSession.stop()
        if (!isTemporary) {
            if (!inputState.isEditing()) {
                drafts.save(_conversationId, inputState.textContent.text.toString())
            }
        }
        super.onCleared()
        // 移除对话引用
        chatService.removeConversationReference(_conversationId)
        if (isTemporary) {
            chatService.dropSession(_conversationId)
        }
    }

    // 网络搜索(每个助手独立)
    val enableWebSearch = combine(settings, conversation) { settings, conversation ->
        AssistantResolver.forConversation(settings, conversation.assistantId).assistant.enableWebSearch
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    // 当前模型: 与输入栏模型选择器同一条解析链 (对话覆盖 → 对话所属助手 → 全局默认),
    // 发送拦截据此判断, 不能只看助手/全局默认而漏掉对话覆盖
    val currentChatModel: StateFlow<Model?> = combine(settings, conversation) { s, conv ->
        s.resolveChatModel(conv.chatModelId, conv.assistantId)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // 错误状态
    val errors: StateFlow<List<ChatError>> = chatService.errors

    fun dismissError(id: Uuid) = chatService.dismissError(id)

    fun clearAllErrors() = chatService.clearAllErrors()

    val messageQueue = chatService.getMessageQueueFlow(_conversationId)

    fun removeQueuedMessage(id: Uuid) = chatService.removeQueuedMessage(_conversationId, id)

    fun beginEditQueuedMessage(id: Uuid) = chatService.beginEditQueuedMessage(_conversationId, id)

    fun finishEditQueuedMessage(id: Uuid, parts: List<UIMessagePart>?) =
        chatService.finishEditQueuedMessage(_conversationId, id, parts)

    fun resumeMessageQueue() = chatService.resumeMessageQueue(_conversationId)

    // 生成完成
    val generationDoneFlow: SharedFlow<Uuid> = chatService.generationDoneFlow

    // MCP管理器
    val mcpManager = chatService.mcpManager

    // 更新设置
    fun updateSettings(newSettings: Settings): Job {
        return viewModelScope.launch {
            val oldSettings = settings.value
            // 检查用户头像是否有变化，如果有则删除旧头像
            checkUserAvatarDelete(oldSettings, newSettings)
            settingsStore.update(newSettings)
        }
    }

    internal suspend fun clearBotChatUnread(entry: com.clma.app.data.datastore.BotUnreadEntry) {
        if (entry.conversationId != _conversationId) return
        settingsStore.update { settings ->
            val display = settings.displaySetting
            settings.copy(displaySetting = display.copy(botUnreadEntries = display.botUnreadEntries - entry))
        }
    }

    fun setSearchMode(mode: SearchMode) {
        val target = conversation.value
        viewModelScope.launch {
            settingsStore.update { it.withSearchMode(target, mode) }
        }
    }

    fun setSearchService(index: Int) {
        viewModelScope.launch {
            settingsStore.update { it.copy(searchServiceSelected = index) }
        }
    }

    // 检查用户头像删除
    private fun checkUserAvatarDelete(oldSettings: Settings, newSettings: Settings) {
        val oldAvatar = oldSettings.displaySetting.userAvatar
        val newAvatar = newSettings.displaySetting.userAvatar

        if (oldAvatar is Avatar.Image && oldAvatar != newAvatar) {
            filesManager.deleteChatFiles(listOf(oldAvatar.url.toUri()))
        }
    }

    // 设置聊天模型（全局，影响助手的默认模型）
    fun setChatModel(assistant: Assistant, model: Model) {
        viewModelScope.launch {
            settingsStore.update { settings ->
                settings.copy(
                    assistants = settings.assistants.map {
                        if (it.id == assistant.id) {
                            it.copy(
                                chatModelId = model.id
                            )
                        } else {
                            it
                        }
                    })
            }
        }
    }

    // 为当前对话单独设置模型，不影响助手默认模型或其他对话
    fun setConversationChatModel(model: Model) {
        viewModelScope.launch {
            chatService.updateConversationState(_conversationId) { conversation ->
                conversation.copy(chatModelId = model.id)
            }
        }
    }

    /**
     * 当前会话是否为 Agent 模式（带工具）。侧边栏切换入口请读 [conversation].agentModeEnabled，
     * 并通过本方法 / [toggleAgentMode] 写入；默认 `true`。
     *
     * 聊天模式（`false`）下 [com.clma.app.service.ChatService] 不组装任何工具，也不发送
     * 模型内置工具（Search / UrlContext 等）。
     */
    fun setAgentModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            chatService.setAgentModeEnabled(_conversationId, enabled)
        }
    }

    /** 在 Agent / 聊天模式之间切换；见 [setAgentModeEnabled]。 */
    fun toggleAgentMode() {
        val next = !conversation.value.agentModeEnabled
        setAgentModeEnabled(next)
    }

    fun setModelReasoningLevel(model: Model, reasoningLevel: ReasoningLevel) {
        viewModelScope.launch {
            settingsStore.updateModelReasoningLevel(model.id, reasoningLevel)
        }
    }

    fun setModelServiceTier(model: Model, serviceTier: String?) {
        viewModelScope.launch {
            settingsStore.updateModelServiceTier(model.id, serviceTier)
        }
    }

    /**
     * 处理消息发送
     *
     * @param content 消息内容
     * @param answer 是否触发消息生成，如果为false，则仅添加消息到消息列表中
     */
    fun handleMessageSend(
        content: List<UIMessagePart>,
        answer: Boolean = true,
        reasoningOverride: ReasoningLevel? = null,
    ) {
        if (content.isEmptyInputMessage()) return

        GenerationDiagnostics.sendPath("vm_send_begin", "parts=${content.size} answer=$answer")
        chatService.sendMessage(_conversationId, content, answer, reasoningOverride = reasoningOverride)
        GenerationDiagnostics.sendPath("vm_send_enqueued")
        drafts.clear(_conversationId)
        GenerationDiagnostics.sendPath("vm_send_end")
    }

    /**
     * 生成中插话：并入当前回合的下一次模型请求。
     *
     * @return true 已暂存；false 当前没有进行中的生成，调用方保留草稿并提示。
     */
    fun interjectMessage(content: List<UIMessagePart>): Boolean {
        if (content.isEmptyInputMessage()) return false

        val steerId = chatService.interjectMessage(_conversationId, content)
        if (steerId != null) drafts.clear(_conversationId)
        return steerId != null
    }

    /** 撤销尚未并入生成的插话；成功撤销时把原输入放回输入框。 */
    fun cancelInterject() {
        val pending = pendingInterject.value ?: return
        if (chatService.cancelInterject(_conversationId, pending.id)) {
            inputState.setContents(pending.content)
        }
    }

    fun handleMessageEdit(parts: List<UIMessagePart>, messageId: Uuid) {
        if (parts.isEmptyInputMessage()) return

        viewModelScope.launch {
            chatService.editMessage(_conversationId, messageId, parts)
        }
        // 编辑历史消息不是草稿: 清掉编辑框残留, 避免 onCleared 把别人的话存成草稿。
        drafts.clear(_conversationId)
    }

    fun handleCompressContext(additionalPrompt: String, targetTokens: Int, keepRecentMessages: Int): Deferred<Result<Unit>> {
        return chatService.compressConversationAsync(
            conversationId = _conversationId,
            conversation = conversation.value,
            additionalPrompt = additionalPrompt,
            targetTokens = targetTokens,
            keepRecentMessages = keepRecentMessages,
        )
    }

    internal val canStartHandoff: Boolean
        get() = initialConversationLoaded && conversation.value.messageNodes.isNotEmpty() &&
            ConversationHandoff.canOfferDraft(conversation.value, isHeadless = false)

    /** Only standalone, explicit requests bypass the regular send path. Never intercept edits or attachments. */
    internal fun tryStartHandoff(parts: List<UIMessagePart>): Boolean {
        val text = (parts.singleOrNull() as? UIMessagePart.Text)?.text ?: return false
        val focus = ConversationHandoff.requestedFocus(text) ?: return false
        if (!canStartHandoff) {
            chatService.addError(IllegalStateException(context.getString(R.string.chat_handoff_unavailable)), _conversationId)
        } else {
            startHandoff(focus, ConversationHandoff.requestsDraftOnly(text))
        }
        return true
    }

    internal fun startHandoff(focus: String = "", draftOnly: Boolean = false) {
        if (!canStartHandoff || handoffState != null) return
        captureHandoffSource(focus)
        if (draftOnly) handoffMode = HandoffMode.DRAFT
        generateHandoff()
    }

    private fun captureHandoffSource(focus: String) {
        val source = conversation.value
        handoffMode = HandoffMode.read(context.readStringPreference(HandoffMode.KEY))
        val modelId = source.chatModelId ?: settings.value.resolveChatModel(null, source.assistantId)?.id
        handoffSource = source.copy(chatModelId = modelId)
        handoffWorkspaceId = AssistantResolver.byId(settings.value, source.assistantId)?.workspaceId
        handoffFocus = focus
    }

    internal fun generateHandoff() {
        if (handoffState != null && handoffState !is HandoffUiState.Failed) return
        val source = handoffSource ?: return
        handoffState = HandoffUiState.Preparing
        handoffJob = viewModelScope.launch {
            try {
                showHandoff(chatService.generateHandoffDraft(source, handoffFocus), allowDirect = true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                handoffState = HandoffUiState.Failed(source.chatModelId)
            }
        }
    }

    internal fun retryHandoff(modelId: Uuid) {
        if (handoffState !is HandoffUiState.Failed) return
        if (handoffMode == HandoffMode.DIRECT && modelId != handoffSource?.chatModelId) {
            handoffMode = HandoffMode.REVIEW
        }
        handoffSource = handoffSource?.copy(chatModelId = modelId) ?: return
        generateHandoff()
    }

    private fun showHandoff(draft: HandoffDraft, allowDirect: Boolean) {
        val modelId = handoffSource?.chatModelId
        handoffState = HandoffUiState.Review(draft, modelId, send = handoffMode != HandoffMode.DRAFT)
        if (allowDirect && handoffMode == HandoffMode.DIRECT && settings.value.canReceiveHandoff(modelId)) {
            confirmHandoff(draft.body, modelId, true)
        }
    }

    internal fun confirmHandoff(body: String, modelId: Uuid?, send: Boolean) {
        val review = handoffState as? HandoffUiState.Review ?: return
        if (review.saving) return
        val source = handoffSource ?: return
        val draft = ConversationHandoff.draft(review.draft.title, body) ?: return
        val selection = HandoffUiState.Review(draft, modelId, send)
        handoffState = selection.copy(saving = true)
        handoffJob = viewModelScope.launch {
            try {
                val id = chatService.createHandoffConversation(source, draft, handoffWorkspaceId, modelId, send)
                handoffState = HandoffUiState.Created(id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                handoffState = selection.copy(saveFailed = true)
            }
        }
    }

    internal fun closeHandoff() {
        if ((handoffState as? HandoffUiState.Review)?.saving == true) return
        handoffJob?.cancel()
        handoffJob = null
        handoffSource = null
        handoffWorkspaceId = null
        handoffFocus = ""
        handoffState = null
    }

    /** 「压缩后继续」 chip: compress the history, then resume the turn (see ChatService). */
    fun compressAndContinue() {
        chatService.compressAndContinue(_conversationId)
    }

    suspend fun forkMessage(message: UIMessage): Conversation {
        return chatService.forkConversationAtMessage(_conversationId, message.id)
    }

    fun deleteMessage(message: UIMessage) {
        viewModelScope.launch {
            chatService.deleteMessage(_conversationId, message)
        }
    }

    fun showDeleteBlockedWhileGeneratingError() {
        chatService.addError(
            error = IllegalStateException(context.getString(R.string.chat_stop_generation_before_delete)),
            conversationId = _conversationId,
            title = context.getString(R.string.error_title_operation)
        )
    }

    fun regenerateAtMessage(
        message: UIMessage,
        regenerateAssistantMsg: Boolean = true
    ) {
        chatService.regenerateAtMessage(_conversationId, message, regenerateAssistantMsg)
    }

    fun handleToolApproval(
        toolCallId: String,
        approved: Boolean,
        reason: String = "",
        scope: com.clma.app.service.ChatService.ApprovalScope =
            com.clma.app.service.ChatService.ApprovalScope.Once,
        toolName: String? = null,
    ) {
        chatService.handleToolApproval(
            conversationId = _conversationId,
            toolCallId = toolCallId,
            approved = approved,
            reason = reason,
            scope = scope,
            toolName = toolName,
        )
    }

    fun handleToolAnswer(
        toolCallId: String,
        answer: String,
    ) {
        chatService.handleToolApproval(_conversationId, toolCallId, approved = true, answer = answer)
    }

    suspend fun rerunTool(toolCallId: String): com.clma.app.service.ChatService.RerunToolResult =
        chatService.rerunTool(_conversationId, toolCallId)

    fun stopGeneration() {
        viewModelScope.launch {
            chatService.stopGeneration(_conversationId)
        }
    }

    fun saveConversationAsync() {
        viewModelScope.launch {
            chatService.saveConversation(_conversationId, conversation.value)
        }
    }

    fun deleteConversation(conversation: Conversation): Job =
        viewModelScope.launch {
            conversationRepo.deleteConversation(conversation)
        }

    fun updatePinnedStatus(conversation: Conversation) {
        viewModelScope.launch {
            conversationRepo.togglePinStatus(conversation.id)
        }
    }

    fun moveConversationToAssistant(conversation: Conversation, targetAssistantId: Uuid) {
        viewModelScope.launch {
            val conversationFull = (if (isTemporary) conversation else conversationRepo.getConversationById(conversation.id)) ?: return@launch
            // Folders are per-assistant groupings; after switching assistant the old folder is
            // not visible under the new one, so clear the assignment to avoid losing the chat.
            val updatedConversation = conversationFull.copy(
                assistantId = targetAssistantId,
                folderId = null,
            )
            // Drop any "Allow for this chat" grants the user gave the previous assistant.
            // The grants apply to a tool surface the new assistant may use very differently
            // (different prompt, different tool list), and the user authorised them under
            // the old persona's behaviour, not this one's. Persistent "Always Allow" grants
            // stay (they were granted globally) but ChatScope is reset.
            com.clma.app.data.ai.tools.ToolApprovalAllowList.clearChat(conversation.id)
            if (conversation.id == _conversationId) {
                chatService.saveConversation(_conversationId, updatedConversation)
                settingsStore.updateAssistant(targetAssistantId)
            } else {
                conversationRepo.updateConversation(updatedConversation)
            }
        }
    }

    fun translateMessage(message: UIMessage, targetLanguage: Locale) {
        chatService.translateMessage(_conversationId, message, targetLanguage)
    }

    fun generateTitle(conversation: Conversation, force: Boolean = false) {
        viewModelScope.launch {
            val conversationFull = (if (isTemporary) conversation else conversationRepo.getConversationById(conversation.id)) ?: return@launch
            chatService.generateTitle(_conversationId, conversationFull, force)
        }
    }

    fun generateSuggestion(conversation: Conversation) {
        viewModelScope.launch {
            chatService.generateSuggestion(_conversationId, conversation)
        }
    }

    fun clearTranslationField(messageId: Uuid) {
        chatService.clearTranslationField(_conversationId, messageId)
    }

    fun updateConversation(newConversation: Conversation) {
        chatService.updateConversationState(_conversationId) {
            newConversation
        }
    }

    fun selectMessageBranch(nodeId: Uuid, selectIndex: Int) {
        applyStreamingSafeConversationEdit { current ->
            current.copy(messageNodes = current.messageNodes.map { node ->
                if (node.id == nodeId && selectIndex in node.messages.indices) {
                    node.copy(selectIndex = selectIndex)
                } else node
            })
        }
    }

    fun updateCustomSystemPrompt(prompt: String?) {
        applyStreamingSafeConversationEdit { it.copy(customSystemPrompt = prompt) }
    }

    fun applyStreamingSafeConversationEdit(edit: (Conversation) -> Conversation) {
        chatService.updateConversationState(_conversationId, edit)
    }

    fun toggleMessageFavorite(node: MessageNode) {
        viewModelScope.launch {
            val currentlyFavorited = favoriteRepository.isNodeFavorited(_conversationId, node.id)
            if (currentlyFavorited) {
                favoriteRepository.removeNodeFavorite(_conversationId, node.id)
            } else {
                favoriteRepository.addNodeFavorite(
                    NodeFavoriteTarget(
                        conversationId = _conversationId,
                        conversationTitle = conversation.value.title,
                        nodeId = node.id,
                        node = node
                    )
                )
            }

            chatService.updateConversationState(_conversationId) { currentConversation ->
                currentConversation.copy(
                    messageNodes = currentConversation.messageNodes.map { existingNode ->
                        if (existingNode.id == node.id) {
                            existingNode.copy(isFavorite = !currentlyFavorited)
                        } else {
                            existingNode
                        }
                    }
                )
            }
        }
    }

}
