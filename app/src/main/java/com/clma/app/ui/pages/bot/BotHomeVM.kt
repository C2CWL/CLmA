package com.clma.app.ui.pages.bot

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clma.app.data.botmode.BotHomeRow
import com.clma.app.data.botmode.BotPlace
import com.clma.app.data.botmode.botAssistants
import com.clma.app.data.botmode.saveBotPlace
import com.clma.app.data.botmode.botPreviewLine
import com.clma.app.data.botmode.botUnreadConversationId
import com.clma.app.data.botmode.botUnreadCount
import com.clma.app.data.botmode.botsForContactList
import com.clma.app.data.botmode.settings.BotActivity
import com.clma.app.data.botmode.settings.BotActivitySnapshot
import com.clma.app.data.botmode.settings.observeBotActivity
import com.clma.app.data.botmode.isBotPinned
import com.clma.app.data.botmode.latestTopLevelConversation
import com.clma.app.data.botmode.resolveBotOpenConversationId
import com.clma.app.data.botmode.sortBotHomeRows
import com.clma.app.data.botmode.withBotHidden
import com.clma.app.data.botmode.withBotPinned
import com.clma.app.data.botmode.withBotUnreadClearedForAssistant
import com.clma.app.data.botmode.withBotUnreadMarked
import com.clma.app.data.botmode.withBotChannelUpserted
import com.clma.app.data.datastore.BotChannel
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.model.Assistant
import com.clma.app.data.botmode.isMainBot
import com.clma.app.data.botmode.mainBot
import com.clma.app.data.botmode.withMainBot
import com.clma.app.data.model.Conversation
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.service.ChatService
import java.io.IOException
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

/** A bot list row plus the assistant it belongs to, ready for the Bot home list. */
data class BotHomeItem(val bot: Assistant, val row: BotHomeRow, val isMain: Boolean = false)

@OptIn(ExperimentalCoroutinesApi::class)
class BotHomeVM(
    private val settingsStore: SettingsStore,
    private val conversationRepo: ConversationRepository,
    private val chatService: ChatService,
    scheduledJobRepository: com.clma.app.data.repository.ScheduledJobRepository,
) : ViewModel() {

    val settings: StateFlow<Settings> = settingsStore.settingsFlow

    /** Latest top-level conversation of each visible bot, with its messages loaded for the preview. */
    private val latestByBot: Flow<Map<Uuid, Pair<Conversation?, BotActivitySnapshot>>> = settingsStore.settingsFlow
        .map { s -> s.botsForContactList().map { it.id } }
        .distinctUntilChanged()
        .flatMapLatest { ids ->
            if (ids.isEmpty()) {
                flowOf(emptyMap())
            } else {
                combine(ids.map { id ->
                    combine(
                        latestConversationOf(id),
                        observeBotActivity(id, conversationRepo, chatService),
                    ) { latest, activity -> id to (latest to activity) }
                }) { it.toMap() }
            }
        }

    private fun latestConversationOf(assistantId: Uuid): Flow<Conversation?> =
        combine(
            conversationRepo.getConversationsOfAssistant(assistantId),
            chatService.botThreads.observeState(),
        ) { conversations, state -> latestTopLevelConversation(conversations.filterNot(state::isArchived)) }
            .distinctUntilChanged { a, b -> a?.id == b?.id && a?.updateAt == b?.updateAt }
            .mapLatest { summary ->
                // The list flow carries no messages; load them once per change for the preview.
                summary?.let { runCatching { conversationRepo.getConversationById(it.id) }.getOrNull() ?: it }
            }

    private val routineJobs = scheduledJobRepository.observeAll()

    val items: StateFlow<List<BotHomeItem>> = combine(
        settingsStore.settingsFlow,
        latestByBot,
        routineJobs,
    ) { s, latest, jobs ->
        val ds = s.displaySetting
        val bots = s.botsForContactList()
        val rows = bots.map { bot ->
            val (conv, activity) = latest[bot.id] ?: (null to BotActivitySnapshot())
            BotHomeRow(
                assistantId = bot.id,
                latestConversationId = conv?.id,
                preview = botPreviewLine(conv),
                updatedAt = conv?.updateAt,
                unread = ds.botUnreadCount(bot.id),
                pinned = ds.isBotPinned(bot.id),
                pendingApproval = activity.activity == BotActivity.WAITING,
                generating = activity.activity == BotActivity.WORKING,
                waitingConversationId = activity.waitingConversationId,
                routine = com.clma.app.data.botmode.botRoutineRowSummary(jobs, bot.id),
            )
        }
        val byId = bots.associateBy { it.id }
        val mainId = s.mainBot()?.id
        // The main bot always leads, then pinned bots, then the rest by latest activity.
        sortBotHomeRows(rows, listOfNotNull(mainId) + ds.botPinnedAssistantIds.filterNot { it == mainId })
            .mapNotNull { row -> byId[row.assistantId]?.let { BotHomeItem(it, row, isMain = it.id == mainId) } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun savePlace(initial: BotPlace?, draft: BotPlace, onSaved: (Boolean) -> Unit) = viewModelScope.launch {
        var accepted = false
        try {
            settingsStore.update { s ->
                val ds = s.displaySetting
                val places = ds.botPlaces.saveBotPlace(
                    initial, draft,
                    s.botAssistants().map { it.id }.toSet(),
                    ds.botChannels.map { it.id }.toSet(),
                )
                accepted = places !== ds.botPlaces
                if (accepted) s.copy(displaySetting = ds.copy(botPlaces = places)) else s
            }
        } catch (_: IOException) {
            accepted = false
        }
        onSaved(accepted)
    }

    fun removePlace(id: Uuid) = viewModelScope.launch {
        settingsStore.update { s ->
            val ds = s.displaySetting
            s.copy(displaySetting = ds.copy(botPlaces = ds.botPlaces.filterNot { it.id == id }))
        }
    }

    fun createChannel(channel: BotChannel, placeId: Uuid?, onCreated: () -> Unit) = viewModelScope.launch {
        settingsStore.update { s ->
            val ds = s.displaySetting.withBotChannelUpserted(channel)
            s.copy(displaySetting = ds.copy(botPlaces = ds.botPlaces.map { place ->
                if (place.id == placeId) place.copy(channelIds = place.channelIds + channel.id) else place
            }))
        }
        if (settings.value.displaySetting.botChannels.any { it.id == channel.id }) onCreated()
    }

    fun togglePin(bot: Assistant) = viewModelScope.launch {
        settingsStore.update { s ->
            val pinned = !s.displaySetting.isBotPinned(bot.id)
            s.copy(displaySetting = s.displaySetting.withBotPinned(bot.id, pinned))
        }
    }

    fun hide(bot: Assistant) = viewModelScope.launch {
        settingsStore.update { s ->
            if (s.isMainBot(bot.id)) s else s.copy(displaySetting = s.displaySetting.withBotHidden(bot.id, true))
        }
    }

    /** The previous main bot stays as a normal bot. */
    fun setMain(bot: Assistant) = viewModelScope.launch {
        settingsStore.update { s -> s.withMainBot(bot.id) }
    }

    /** New bot in the Bot library; returns its id once stored. */
    fun createBot(
        name: String,
        systemPrompt: String,
        makeMain: Boolean,
        skills: Set<String>,
        placeId: Uuid?,
        onCreated: (Uuid) -> Unit,
    ) = viewModelScope.launch {
        val bot = com.clma.app.data.botmode.BotMainTools.newBot(name = name, systemPrompt = systemPrompt)
            .let { it.copy(enabledSkills = it.enabledSkills + skills) }
        settingsStore.update { s ->
            val ds = s.displaySetting
            val added = s.copy(
                assistants = s.assistants + bot,
                displaySetting = ds.copy(botPlaces = ds.botPlaces.map { place ->
                    if (place.id == placeId) place.copy(botIds = place.botIds + bot.id) else place
                }),
            )
            if (makeMain) added.withMainBot(bot.id) else added
        }
        if (settings.value.assistants.any { it.id == bot.id }) onCreated(bot.id)
    }

    /** Marks the bot unread (its latest conversation); clears it when it already is. */
    fun toggleUnread(row: BotHomeRow) = viewModelScope.launch {
        settingsStore.update { s ->
            val ds = s.displaySetting
            val next = if (row.unread > 0) {
                ds.withBotUnreadClearedForAssistant(row.assistantId)
            } else {
                val convId = row.latestConversationId ?: return@update s
                ds.withBotUnreadMarked(convId, row.assistantId)
            }
            s.copy(displaySetting = next)
        }
    }

    /**
     * Opening a bot: make it the current assistant and clear its unread, then hand back the
     * conversation to show. Prefer a conversation waiting for approval, then the unread conversation,
     * the main chat or a fresh id.
     */
    fun open(row: BotHomeRow, onReady: (conversationId: Uuid) -> Unit) = viewModelScope.launch {
        val mainId = try {
            chatService.botThreads.mainId(row.assistantId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("BotHomeVM", "Could not load the main conversation", e)
            row.latestConversationId
        }
        var openId: Uuid? = null
        settingsStore.update { s ->
            if (s.botAssistants().none { it.id == row.assistantId }) return@update s
            openId = resolveBotOpenConversationId(
                unreadConversationId = row.waitingConversationId ?: s.displaySetting.botUnreadConversationId(row.assistantId),
                latestConversationId = mainId,
            )
            s.copy(
                assistantId = row.assistantId,
                displaySetting = s.displaySetting.withBotUnreadClearedForAssistant(row.assistantId),
            )
        }
        openId?.let(onReady)
    }
}
