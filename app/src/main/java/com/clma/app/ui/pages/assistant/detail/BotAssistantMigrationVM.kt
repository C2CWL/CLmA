package com.clma.app.ui.pages.assistant.detail

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clma.ai.ui.UIMessagePart
import com.clma.app.R
import com.clma.app.data.botmode.BotAssistantMigration
import com.clma.app.data.botmode.ensureBotLibrary
import com.clma.app.data.botmode.mainBot
import com.clma.app.data.botmode.withBotMigrationEnabled
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.Conversation
import com.clma.app.data.model.isBot
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.service.ChatService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

private const val TAG = "BotAssistantMigrationVM"

/**
 * Hands a classic assistant's migration brief to the current main Bot in a fresh top-level
 * conversation. A new conversation keeps the task out of any turn already in flight; the
 * main bot's write tools still ask for approval one call at a time.
 *
 * Order matters: the main bot is created and the task is handed over FIRST, and the switch
 * to Bot mode happens last. A classic assistant page is not rendered while Bot mode is
 * active (library isolation), so flipping the switch before the work is done would leave
 * the user on an empty page if anything failed in between.
 */
class BotAssistantMigrationVM(
    private val context: Context,
    private val settingsStore: SettingsStore,
    private val conversationRepo: ConversationRepository,
    private val chatService: ChatService,
) : ViewModel() {
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    fun startMigration(
        assistant: Assistant,
        onReady: (botId: String, conversationId: String) -> Unit,
        onError: (message: String) -> Unit,
    ) {
        if (!_busy.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val settings = settingsStore.settingsFlow.value
                check(!settings.init && settings.assistants.any { it.id == assistant.id && !it.isBot }) {
                    "classic assistant not available"
                }
                // 1. The main bot must exist before the task can be handed over. This only
                // adds a bot to the library; the active library stays classic for now.
                if (settingsStore.settingsFlow.value.mainBot() == null) {
                    settingsStore.update { current -> current.ensureBotLibrary { newMainBot() } }
                }
                val main = settingsStore.settingsFlow.value.mainBot()
                    ?: error("no main bot after Bot library setup")
                val task = BotAssistantMigration.taskPrompt(
                    assistantName = assistant.name,
                    assistantId = assistant.id.toString(),
                    template = context.getString(R.string.assistant_migrate_to_bot_task),
                )
                val conversation = Conversation.ofId(
                    id = Uuid.random(),
                    assistantId = main.id,
                    newConversation = true,
                ).copy(
                    title = BotAssistantMigration.conversationTitle(
                        assistantName = assistant.name,
                        template = context.getString(R.string.assistant_migrate_to_bot_topic),
                    ),
                ).updateCurrentMessages(main.presetMessages)
                conversationRepo.insertConversation(conversation)
                chatService.initializeConversation(conversation.id, selectAssistant = false)
                chatService.sendMessage(conversation.id, listOf(UIMessagePart.Text(task)))
                // 2. The task is on its way; now switch to Bot mode so the user sees the
                // approval cards and the result in the main bot's conversation.
                settingsStore.update { current -> current.withBotMigrationEnabled { newMainBot() } }
                withContext(Dispatchers.Main.immediate) {
                    onReady(main.id.toString(), conversation.id.toString())
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                Log.w(TAG, "startMigration failed", e)
                withContext(Dispatchers.Main.immediate) {
                    onError(context.getString(R.string.assistant_migrate_to_bot_failed))
                }
            } finally {
                _busy.value = false
            }
        }
    }

    private fun newMainBot(): Assistant = Assistant(
        name = context.getString(R.string.bot_main_default_name),
        systemPrompt = context.getString(R.string.bot_main_default_prompt),
        enableMemory = true,
    )
}
