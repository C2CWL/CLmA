package com.clma.app.web.routes

import com.clma.app.data.assistant.activeLibraryIsBot
import com.clma.app.data.assistant.withAssistantInLibrary
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.data.repository.FolderRepository
import com.clma.app.service.ChatService
import com.clma.app.utils.JsonInstant
import com.clma.app.web.dto.ConversationListInvalidateEvent
import com.clma.app.web.dto.FolderListEvent
import com.clma.app.web.dto.toDto
import com.clma.app.web.dto.webSettingsSnapshot
import io.ktor.server.routing.Route
import io.ktor.server.sse.heartbeat
import io.ktor.server.sse.sse
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * GET /api/events: one server-sent events connection that multiplexes several kinds of updates,
 * told apart by the SSE event name:
 *  - "settings": the web settings snapshot (credentials and private prompts are stripped)
 *  - "conversation_list_invalidate": something affecting the conversation list changed
 *  - "folders": the folder list of the selected assistant
 * Live generation output of one conversation uses /api/conversations/{id}/stream instead.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun Route.eventsRoutes(
    chatService: ChatService,
    conversationRepo: ConversationRepository,
    folderRepo: FolderRepository,
    settingsStore: SettingsStore,
) {
    sse("/events") {
        heartbeat { period = 15.seconds }

        val readySettings = settingsStore.settingsFlow.filter { !it.init }

        val settingsUpdates: Flow<ServerEvent> = readySettings.map { settings ->
            ServerEvent("settings", settings.webSettingsSnapshot().toString())
        }

        val selectedAssistant: Flow<Uuid> = readySettings
            .map { it.withAssistantInLibrary(it.activeLibraryIsBot()).assistantId }
            .distinctUntilChanged()

        val listInvalidations: Flow<ServerEvent> = selectedAssistant
            .flatMapLatest { assistantId ->
                combine(
                    conversationRepo.getConversationsOfAssistant(assistantId),
                    chatService.getConversationJobs(),
                ) { conversations, jobs ->
                    // Generation start/stop and folder moves must refresh other clients too,
                    // even when the conversation content itself was not saved again.
                    conversations.map { c ->
                        listOf(
                            c.id.toString(),
                            c.updateAt.toEpochMilli().toString(),
                            (jobs[c.id] != null).toString(),
                            c.folderId?.toString().orEmpty(),
                        ).joinToString("|")
                    }
                }
                    .distinctUntilChanged()
                    .map { assistantId }
            }
            .map { assistantId ->
                ServerEvent(
                    "conversation_list_invalidate",
                    JsonInstant.encodeToString(
                        ConversationListInvalidateEvent(
                            assistantId = assistantId.toString(),
                            timestamp = System.currentTimeMillis(),
                        )
                    ),
                )
            }

        val folderUpdates: Flow<ServerEvent> = selectedAssistant
            .flatMapLatest { assistantId ->
                folderRepo.getFoldersOfAssistant(assistantId).map { folders ->
                    ServerEvent(
                        "folders",
                        JsonInstant.encodeToString(
                            FolderListEvent(
                                assistantId = assistantId.toString(),
                                folders = folders.map { it.toDto() },
                            )
                        ),
                    )
                }
            }

        merge(settingsUpdates, listInvalidations, folderUpdates).collect { event ->
            send(data = event.json, event = event.name)
        }
    }
}

private class ServerEvent(val name: String, val json: String)
