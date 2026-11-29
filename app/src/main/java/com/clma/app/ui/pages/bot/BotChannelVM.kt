package com.clma.app.ui.pages.bot

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clma.app.data.botmode.botMembers
import com.clma.app.data.botmode.botPreviewLine
import com.clma.app.data.botmode.channelConversationId
import com.clma.app.data.botmode.channelMessageText
import com.clma.app.data.botmode.channelTargets
import com.clma.app.data.botmode.hasTopic
import com.clma.app.data.botmode.hasPendingApproval
import com.clma.app.data.botmode.withBotChannelRemoved
import com.clma.app.data.datastore.BotChannel
import com.clma.app.data.datastore.BotChannelTopic
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.Conversation
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.service.ChatService
import com.clma.app.ui.pages.chat.BotVoiceCall
import com.clma.app.ui.pages.chat.VoiceSessionController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

/** One member of a channel with its real latest-conversation state (nothing made up). */
data class BotChannelMemberRow(
    val bot: Assistant,
    val topicId: Uuid,
    val conversationId: Uuid?,
    val preview: String,
    val updatedAt: java.time.Instant?,
    val generating: Boolean,
    val pendingApproval: Boolean,
)

@OptIn(ExperimentalCoroutinesApi::class)
class BotChannelVM(
    channelId: String,
    private val settingsStore: SettingsStore,
    private val conversationRepo: ConversationRepository,
    private val chatService: ChatService,
    private val context: Context,
) : ViewModel() {
    private val id = Uuid.parse(channelId)

    private val _selectedTopic = MutableStateFlow(id)
    val selectedTopic = _selectedTopic.asStateFlow()

    val settings: StateFlow<Settings> = settingsStore.settingsFlow

    val channel: StateFlow<BotChannel?> = settingsStore.settingsFlow
        .map { s -> s.displaySetting.botChannels.find { it.id == id } }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, settingsStore.settingsFlow.value.displaySetting.botChannels.find { it.id == id })

    private val members: Flow<List<Assistant>> = settingsStore.settingsFlow
        .map { s -> s.displaySetting.botChannels.find { it.id == id }?.botMembers(s).orEmpty() }
        .distinctUntilChanged()

    private val generatingIds: Flow<Set<Uuid>> = chatService.getConversationJobs()
        .map { jobs -> jobs.filterValues { it?.isActive == true }.keys }
        .distinctUntilChanged()

    val rows: StateFlow<List<BotChannelMemberRow>> = combine(members, selectedTopic) { bots, topic -> bots to topic }
        .flatMapLatest { (bots, topic) ->
            if (bots.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(bots.map { bot -> channelTopic(bot.id, topic).map { Triple(bot, topic, it) } }) { it.toList() }
            }
        }
        .let { latest ->
            combine(latest, generatingIds) { pairs, generating ->
                pairs.map { (bot, topic, conv) ->
                    BotChannelMemberRow(
                        bot = bot,
                        topicId = topic,
                        conversationId = conv?.id,
                        preview = botPreviewLine(conv),
                        updatedAt = conv?.updateAt,
                        generating = conv?.id != null && conv.id in generating,
                        pendingApproval = hasPendingApproval(conv),
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private fun channelTopic(botId: Uuid, topicId: Uuid): Flow<Conversation?> =
        conversationRepo.getConversationsOfAssistant(botId)
            .map { conversations -> conversations.find { it.id == channelConversationId(id, topicId, botId) } }
            .distinctUntilChanged { a, b -> a?.id == b?.id && a?.updateAt == b?.updateAt }
            .mapLatest { summary ->
                summary?.let { runCatching { conversationRepo.getConversationById(it.id) }.getOrNull() ?: it }
            }

    private val queue = chatService.channelDispatch.queue

    internal val rounds = combine(queue.entries, queue.lastRound, selectedTopic) { pending, completed, topicId ->
        val last = completed[id]
        pending.filter { it.channelId == id && it.topicId == topicId && it.id != last?.id } +
            listOfNotNull(last?.takeIf { it.topicId == topicId })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    internal fun send(text: String, topicId: Uuid) {
        val snapshot = settings.value
        val current = snapshot.displaySetting.botChannels.find { it.id == id } ?: return
        if (current.hasTopic(topicId) && current.botMembers(snapshot).isNotEmpty()) queue.enqueue(id, text, topicId)
    }

    val voiceSession = VoiceSessionController(viewModelScope, context::getString) {
        error("Channel calls require a Bot turn")
    }

    internal fun createVoiceCall(): BotVoiceCall {
        val topicId = selectedTopic.value
        return BotVoiceCall(
            context, chatService,
            targets = { text ->
                val settings = settingsStore.settingsFlow.value
                val current = settings.displaySetting.botChannels.find { it.id == id }
                if (current == null || !current.hasTopic(topicId)) {
                    emptyList()
                } else {
                    val bots = current.botMembers(settings)
                    val topic = current.topics.find { it.id == topicId }
                    val message = channelMessageText(current, bots.map { it.name }, text, topic?.title)
                    val named = bots.filter { bot ->
                        bot.name.isNotBlank() && (
                            text.startsWith(bot.name + " ", ignoreCase = true) ||
                                listOf(',', '，', ':', '：').any { text.startsWith(bot.name + it, ignoreCase = true) }
                            )
                    }
                    val targets = named.ifEmpty {
                        val ids = channelTargets(text, bots).toSet()
                        bots.filter { it.id in ids }
                    }
                    targets.mapNotNull { bot ->
                        chatService.openBotChannelTopic(bot.id, channelConversationId(id, topicId, bot.id), topic?.title ?: current.name)
                            ?.let { BotVoiceCall.Target(bot.id, bot.name, it, message) }
                    }
                }
            },
            isAvailable = { target ->
                val settings = settingsStore.settingsFlow.value
                settings.displaySetting.botChannels.find { it.id == id }
                    ?.takeIf { it.hasTopic(topicId) }?.botMembers(settings)?.any { it.id == target.botId } == true
            },
        )
    }

    internal fun moveNext(roundId: Uuid) = queue.moveNext(id, roundId)

    internal fun remove(roundId: Uuid) = queue.remove(id, roundId)

    /** Open the same persisted topic that channel sends target. */
    fun openMember(row: BotChannelMemberRow, onReady: (Uuid) -> Unit) = viewModelScope.launch {
        val currentChannel = channel.value ?: return@launch
        if (_selectedTopic.value != row.topicId || !currentChannel.hasTopic(row.topicId) ||
            row.bot.id !in currentChannel.memberAssistantIds
        ) return@launch
        val title = currentChannel.topics.find { it.id == row.topicId }?.title ?: currentChannel.name
        val topicId = chatService.openBotChannelTopic(
            row.bot.id, channelConversationId(id, row.topicId, row.bot.id), title,
        ) ?: return@launch
        onReady(topicId)
    }

    fun save(next: BotChannel) = updateChannel { current ->
        current.copy(
            name = next.name,
            description = next.description,
            memberAssistantIds = next.memberAssistantIds,
            instructions = next.instructions,
            workingFolder = next.workingFolder,
            responder = next.responder,
            leadAssistantId = next.leadAssistantId,
            turnTimeoutMinutes = next.turnTimeoutMinutes,
            goal = next.goal,
            goalUpdatedAtMs = if (current.goal == next.goal) current.goalUpdatedAtMs else next.goalUpdatedAtMs,
        )
    }

    fun saveBulletin(text: String) = updateChannel { it.copy(bulletin = text.trim()) }

    private fun updateChannel(transform: (BotChannel) -> BotChannel) = viewModelScope.launch {
        settingsStore.update { current ->
            val display = current.displaySetting
            current.copy(displaySetting = display.copy(botChannels = display.botChannels.map {
                if (it.id == id) transform(it) else it
            }))
        }
    }

    fun selectTopic(topicId: Uuid) {
        if (settings.value.displaySetting.botChannels.any { it.id == id && it.hasTopic(topicId) }) {
            _selectedTopic.value = topicId
        }
    }

    fun createTopic(title: String) = viewModelScope.launch {
        val name = title.trim()
        if (name.isEmpty()) return@launch
        val topic = BotChannelTopic(title = name)
        settingsStore.update { cur ->
            val display = cur.displaySetting
            cur.copy(displaySetting = display.copy(botChannels = display.botChannels.map {
                if (it.id == id) it.copy(topics = it.topics + topic) else it
            }))
        }
        selectTopic(topic.id)
    }

    fun delete(onDone: () -> Unit) = viewModelScope.launch {
        settingsStore.update { cur -> cur.copy(displaySetting = cur.displaySetting.withBotChannelRemoved(id)) }
        queue.clear(id)
        onDone()
    }
}
