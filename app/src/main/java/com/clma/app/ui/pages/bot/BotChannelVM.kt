package com.clma.app.ui.pages.bot

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clma.app.data.botmode.botMembers
import com.clma.app.data.botmode.botPreviewLine
import com.clma.app.data.botmode.hasPendingApproval
import com.clma.app.data.botmode.channelConversationId
import com.clma.app.data.botmode.withBotChannelRemoved
import com.clma.app.data.datastore.BotChannel
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.Conversation
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.service.ChatService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
) : ViewModel() {
    private val id = Uuid.parse(channelId)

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

    val rows: StateFlow<List<BotChannelMemberRow>> = members
        .flatMapLatest { bots ->
            if (bots.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(bots.map { bot -> channelTopic(bot.id).map { bot to it } }) { it.toList() }
            }
        }
        .let { latest ->
            combine(latest, generatingIds) { pairs, generating ->
                pairs.map { (bot, conv) ->
                    BotChannelMemberRow(
                        bot = bot,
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

    private fun channelTopic(botId: Uuid): Flow<Conversation?> =
        conversationRepo.getConversationsOfAssistant(botId)
            .map { conversations -> conversations.find { it.id == channelConversationId(id, botId) } }
            .distinctUntilChanged { a, b -> a?.id == b?.id && a?.updateAt == b?.updateAt }
            .mapLatest { summary ->
                summary?.let { runCatching { conversationRepo.getConversationById(it.id) }.getOrNull() ?: it }
            }

    private val queue = chatService.channelDispatch.queue

    internal val rounds = combine(queue.entries, queue.lastRound) { pending, completed ->
        val last = completed[id]
        pending.filter { it.channelId == id && it.id != last?.id } + listOfNotNull(last)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    internal fun send(text: String) {
        val snapshot = settings.value
        val current = snapshot.displaySetting.botChannels.find { it.id == id } ?: return
        if (current.botMembers(snapshot).isNotEmpty()) queue.enqueue(id, text)
    }

    internal fun moveNext(roundId: Uuid) = queue.moveNext(id, roundId)

    internal fun remove(roundId: Uuid) = queue.remove(id, roundId)

    /** Open the same persisted topic that channel sends target. */
    fun openMember(row: BotChannelMemberRow, onReady: (Uuid) -> Unit) = viewModelScope.launch {
        val currentChannel = channel.value ?: return@launch
        val topicId = chatService.openBotChannelTopic(
            row.bot.id, channelConversationId(id, row.bot.id), currentChannel.name,
        ) ?: return@launch
        onReady(topicId)
    }

    fun save(next: BotChannel) = updateChannel { current ->
        current.copy(name = next.name, description = next.description, memberAssistantIds = next.memberAssistantIds)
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

    fun delete(onDone: () -> Unit) = viewModelScope.launch {
        settingsStore.update { cur -> cur.copy(displaySetting = cur.displaySetting.withBotChannelRemoved(id)) }
        queue.clear(id)
        onDone()
    }
}
