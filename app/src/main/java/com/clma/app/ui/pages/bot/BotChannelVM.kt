package com.clma.app.ui.pages.bot

import android.content.Context
import androidx.lifecycle.ViewModel
import com.clma.app.ui.pages.chat.BotVoiceCall
import com.clma.app.ui.pages.chat.VoiceSessionController
import androidx.lifecycle.viewModelScope
import com.clma.app.data.botmode.botMembers
import com.clma.app.data.botmode.botPreviewLine
import com.clma.app.data.botmode.channelMessageText
import com.clma.app.data.botmode.channelTargets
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
import kotlinx.coroutines.CancellationException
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
    val conversationId: Uuid?,
    val preview: String,
    val updatedAt: java.time.Instant?,
    val generating: Boolean,
    val pendingApproval: Boolean,
)

/** Result of the last channel send: which members got it. */
data class BotChannelSendResult(val sentTo: List<String>, val failed: List<String>)

@OptIn(ExperimentalCoroutinesApi::class)
class BotChannelVM(
    channelId: String,
    private val settingsStore: SettingsStore,
    private val conversationRepo: ConversationRepository,
    private val chatService: ChatService,
    private val context: Context,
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

    private val _sending = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = _sending.asStateFlow()

    private val _lastResult = MutableStateFlow<BotChannelSendResult?>(null)
    val lastResult: StateFlow<BotChannelSendResult?> = _lastResult.asStateFlow()

    val voiceSession = VoiceSessionController(viewModelScope, context::getString) {
        error("Channel calls require a Bot turn")
    }

    internal fun createVoiceCall() = BotVoiceCall(
        context, chatService,
        targets = { text ->
            val settings = settingsStore.settingsFlow.value
            val current = settings.displaySetting.botChannels.find { it.id == id }
            if (current == null) {
                emptyList()
            } else {
                val bots = current.botMembers(settings)
                val message = channelMessageText(current, bots.map { it.name }, text)
                val named = bots.filter { bot ->
                    bot.name.isNotBlank() && (
                        text.startsWith(bot.name + " ", ignoreCase = true) ||
                            listOf(',', '，', ':', '：').any { text.startsWith(bot.name + it, ignoreCase = true) }
                        )
                }
                val targets = named.ifEmpty { targetsFor(text, bots) }
                targets.mapNotNull { bot ->
                    chatService.openBotChannelTopic(bot.id, channelConversationId(id, bot.id), current.name)
                        ?.let { BotVoiceCall.Target(bot.id, bot.name, it, message) }
                }
            }
        },
        isAvailable = { target ->
            val settings = settingsStore.settingsFlow.value
            settings.displaySetting.botChannels.find { it.id == id }
                ?.botMembers(settings)?.any { it.id == target.botId } == true
        },
    )

    /** Members [text] would reach right now (@-mentions, or everyone). */
    fun targetsFor(text: String, bots: List<Assistant>): List<Assistant> {
        val ids = channelTargets(text, bots).toSet()
        return bots.filter { it.id in ids }
    }

    /**
     * Sends [text] to each targeted member in its own topic for this channel.
     */
    fun send(text: String) = viewModelScope.launch {
        val s = settingsStore.settingsFlow.value
        val ch = s.displaySetting.botChannels.find { it.id == id } ?: return@launch
        val bots = ch.botMembers(s)
        val targets = targetsFor(text, bots)
        if (text.isBlank() || targets.isEmpty()) return@launch
        _sending.value = true
        val names = bots.map { it.name }
        val message = channelMessageText(ch, names, text)
        val sent = mutableListOf<String>()
        val failed = mutableListOf<String>()
        try {
            targets.forEach { bot ->
                val result = try {
                    chatService.sendToBotConversation(bot.id, message, channelConversationId(id, bot.id), ch.name)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (result != null) sent += bot.name else failed += bot.name
            }
        } finally {
            _sending.value = false
            _lastResult.value = BotChannelSendResult(sent, failed)
        }
    }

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
        onDone()
    }
}
