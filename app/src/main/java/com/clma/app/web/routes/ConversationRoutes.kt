package com.clma.app.web.routes

import com.clma.app.data.ai.AssistantResolver
import com.clma.app.data.assistant.activeLibraryIsBot
import com.clma.app.data.assistant.activeLibraryScope
import com.clma.app.data.assistant.isInActiveLibrary
import com.clma.app.data.assistant.withAssistantInLibrary
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.files.FilesManager
import com.clma.app.data.repository.ConversationRepository
import com.clma.app.data.repository.FolderRepository
import com.clma.app.service.ChatService
import com.clma.app.utils.JsonInstant
import com.clma.app.web.BadRequestException
import com.clma.app.web.NotFoundException
import com.clma.app.web.dto.ConversationDto
import com.clma.app.web.dto.ConversationNodeUpdateEvent
import com.clma.app.web.dto.ConversationSnapshotEvent
import com.clma.app.web.dto.EditMessageRequest
import com.clma.app.web.dto.ErrorEvent
import com.clma.app.web.dto.ForkConversationRequest
import com.clma.app.web.dto.ForkConversationResponse
import com.clma.app.web.dto.MessageSearchResultDto
import com.clma.app.web.dto.MoveConversationRequest
import com.clma.app.web.dto.MoveConversationToFolderRequest
import com.clma.app.web.dto.PagedResult
import com.clma.app.web.dto.RegenerateRequest
import com.clma.app.web.dto.SelectMessageNodeRequest
import com.clma.app.web.dto.SendMessageRequest
import com.clma.app.web.dto.UpdateConversationInjectionsRequest
import com.clma.app.web.dto.UpdateConversationTitleRequest
import com.clma.app.web.dto.toDto
import com.clma.app.web.dto.toListDto
import com.clma.app.web.resolveWebInputParts
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.sse.heartbeat
import io.ktor.server.sse.sse
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.takeWhile
import java.io.File
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * Conversation endpoints under /api/conversations.
 *
 * All of them are limited to the active library (classic or Bot): a conversation that belongs
 * to the other library is reported as "Conversation not found".
 */
fun Route.conversationRoutes(
    chatService: ChatService,
    conversationRepo: ConversationRepository,
    folderRepo: FolderRepository,
    settingsStore: SettingsStore,
    filesManager: FilesManager,
    filesDir: File,
) {
    suspend fun readySettings(): Settings = settingsStore.settingsFlow.first { !it.init }

    suspend fun activeSettings(): Settings = readySettings().let { it.withAssistantInLibrary(it.activeLibraryIsBot()) }

    /** allowNew lets a client address an id that has not been saved yet (new chat). */
    suspend fun requireConversationLibrary(id: Uuid, allowNew: Boolean = false) {
        val settings = readySettings()
        val owner = conversationRepo.getAssistantIdOfConversation(id)
        val newInActiveLibrary = owner == null && allowNew && settings.isInActiveLibrary(settings.assistantId)
        if (!newInActiveLibrary && (owner == null || !settings.isInActiveLibrary(owner))) {
            throw NotFoundException("Conversation not found")
        }
    }

    suspend fun generatingIds(): Map<Uuid, kotlinx.coroutines.Job?> = chatService.getConversationJobs().first()

    suspend fun isGenerating(id: Uuid): Boolean = chatService.getGenerationJobStateFlow(id).first() != null

    val access = WebFileAccess(filesManager, filesDir, conversationRepo, settingsStore)

    route("/conversations") {
        get {
            val assistantId = activeSettings().assistantId
            val busy = generatingIds()
            val list = conversationRepo.getConversationsOfAssistant(assistantId).first()
            call.respond(list.map { it.toListDto(isGenerating = busy[it.id] != null) })
        }

        // ?offset=0&limit=20&query=foo&folderId=none|<uuid>
        // folderId missing: every conversation; "none" (or empty): unfiled only; uuid: that folder.
        get("/paged") {
            val settings = activeSettings()
            val params = call.request.queryParameters
            val offset = params["offset"]?.toIntOrNull() ?: 0
            val limit = params["limit"]?.toIntOrNull() ?: 20
            val query = params["query"]?.trim().orEmpty()
            val folderParam = params["folderId"]?.trim()

            if (offset < 0) throw BadRequestException("offset must be >= 0")
            if (limit !in 1..100) throw BadRequestException("limit must be in 1..100")

            val assistantId = settings.assistantId
            val page = when {
                // A text search looks through all conversations of the assistant, ignoring folders.
                query.isNotBlank() -> conversationRepo.searchConversationsOfAssistantPage(
                    assistantId = assistantId, titleKeyword = query, offset = offset, limit = limit,
                )
                folderParam == null -> conversationRepo.getConversationsOfAssistantPage(
                    assistantId = assistantId, offset = offset, limit = limit,
                )
                folderParam.isEmpty() || folderParam == "none" -> conversationRepo.getUnfiledConversationsOfAssistantPage(
                    assistantId = assistantId, offset = offset, limit = limit,
                )
                else -> {
                    val folderId = folderParam.toUuid("folderId")
                    val folder = folderRepo.getFolderById(folderId)
                    if (folder == null || !settings.isInActiveLibrary(folder.assistantId)) {
                        throw NotFoundException("Folder not found")
                    }
                    conversationRepo.getConversationsOfFolderPage(
                        folderId = folderId, scope = settings.activeLibraryScope(), offset = offset, limit = limit,
                    )
                }
            }
            val busy = generatingIds()
            call.respond(
                PagedResult(
                    items = page.items.map { it.toListDto(isGenerating = busy[it.id] != null) },
                    nextOffset = page.nextOffset,
                )
            )
        }

        // Full-text search over message contents, limited to the active library.
        get("/search") {
            val query = call.request.queryParameters["query"]?.trim().orEmpty()
            if (query.isBlank()) {
                call.respond(emptyList<MessageSearchResultDto>())
                return@get
            }
            val hits = conversationRepo.searchMessages(query, scope = readySettings().activeLibraryScope())
            call.respond(
                hits.map {
                    MessageSearchResultDto(
                        nodeId = it.nodeId,
                        messageId = it.messageId,
                        conversationId = it.conversationId,
                        title = it.title,
                        updateAt = it.updateAt.toEpochMilli(),
                        snippet = it.snippet,
                    )
                }
            )
        }

        get("/{id}") {
            val id = call.parameters["id"].toUuid("conversation id")
            requireConversationLibrary(id)
            val conversation = conversationRepo.getConversationById(id) ?: throw NotFoundException("Conversation not found")
            call.respond(conversation.toDto(isGenerating(id)))
        }

        delete("/{id}") {
            val id = call.parameters["id"].toUuid("conversation id")
            requireConversationLibrary(id)
            val conversation = conversationRepo.getConversationById(id) ?: throw NotFoundException("Conversation not found")
            conversationRepo.deleteConversation(conversation)
            call.respond(HttpStatusCode.NoContent)
        }

        post("/{id}/pin") {
            val id = call.parameters["id"].toUuid("conversation id")
            requireConversationLibrary(id)
            val conversation = conversationRepo.getConversationById(id) ?: throw NotFoundException("Conversation not found")
            chatService.saveConversation(id, conversation.copy(isPinned = !conversation.isPinned))
            call.respond(HttpStatusCode.OK, mapOf("status" to "updated"))
        }

        post("/{id}/regenerate-title") {
            val id = call.parameters["id"].toUuid("conversation id")
            requireConversationLibrary(id)
            val conversation = conversationRepo.getConversationById(id) ?: throw NotFoundException("Conversation not found")
            chatService.generateTitle(id, conversation, force = true)
            call.respond(HttpStatusCode.Accepted, mapOf("status" to "accepted"))
        }

        post("/{id}/title") {
            val id = call.parameters["id"].toUuid("conversation id")
            requireConversationLibrary(id)
            val title = call.receive<UpdateConversationTitleRequest>().title.trim()
            if (title.isEmpty()) throw BadRequestException("Title must not be blank")
            val conversation = conversationRepo.getConversationById(id) ?: throw NotFoundException("Conversation not found")
            chatService.saveConversation(id, conversation.copy(title = title))
            call.respond(HttpStatusCode.OK, mapOf("status" to "updated"))
        }

        post("/{id}/injections") {
            val id = call.parameters["id"].toUuid("conversation id")
            requireConversationLibrary(id)
            val body = call.receive<UpdateConversationInjectionsRequest>()
            conversationRepo.getConversationById(id) ?: throw NotFoundException("Conversation not found")

            chatService.initializeConversation(id)
            val conversation = chatService.getConversationFlow(id).first()
            val settings = activeSettings()
            val assistant = AssistantResolver.byId(settings, conversation.assistantId)
                ?: throw NotFoundException("Assistant not found")
            if (!assistant.allowConversationPromptInjection) {
                throw BadRequestException("Conversation prompt injection is not enabled for this assistant")
            }

            val updated = conversation.copy(
                modeInjectionIds = knownInjectionIds(settings, body.modeInjectionIds, lorebook = false),
                lorebookIds = knownInjectionIds(settings, body.lorebookIds, lorebook = true),
            )
            chatService.saveConversation(id, updated)
            call.respond(HttpStatusCode.OK, updated.toDto(isGenerating(id)))
        }

        post("/{id}/move") {
            val id = call.parameters["id"].toUuid("conversation id")
            requireConversationLibrary(id)
            val target = call.receive<MoveConversationRequest>().assistantId.toUuid("assistant id")

            val settings = activeSettings()
            if (!settings.isInActiveLibrary(target) || settings.assistants.none { it.id == target }) {
                throw BadRequestException("Assistant not found")
            }
            val conversation = conversationRepo.getConversationById(id) ?: throw NotFoundException("Conversation not found")

            // Same rationale as ChatVM.moveConversationToAssistant — drop ChatScope grants
            // because they were authorised under the previous assistant's behaviour.
            com.clma.app.data.ai.tools.ToolApprovalAllowList.clearChat(id)
            chatService.saveConversation(id, conversation.copy(assistantId = target))
            call.respond(HttpStatusCode.OK, mapOf("status" to "updated"))
        }

        // folderId null or blank means "move out of any folder".
        post("/{id}/folder") {
            val id = call.parameters["id"].toUuid("conversation id")
            requireConversationLibrary(id)
            val conversation = conversationRepo.getConversationById(id) ?: throw NotFoundException("Conversation not found")

            val folderId = call.receive<MoveConversationToFolderRequest>().folderId?.takeIf { it.isNotBlank() }?.toUuid("folder id")
            if (folderId != null) {
                val folder = folderRepo.getFolderById(folderId) ?: throw NotFoundException("Folder not found")
                if (folder.assistantId != conversation.assistantId) {
                    throw BadRequestException("Folder belongs to another assistant")
                }
            }
            chatService.moveConversationToFolder(id, folderId)
            call.respond(HttpStatusCode.OK, mapOf("status" to "updated"))
        }

        post("/{id}/messages") {
            val id = call.parameters["id"].toUuid("conversation id")
            requireConversationLibrary(id, allowNew = true)
            val body = call.receive<SendMessageRequest>()
            val parts = resolveWebInputParts(body.parts, access::resolveUpload)

            chatService.initializeConversation(id)
            applyInitialInjections(chatService, settingsStore, id, body.modeInjectionIds, body.lorebookIds)
            chatService.sendMessage(id, parts, answer = true)
            call.respond(HttpStatusCode.Accepted, mapOf("status" to "accepted"))
        }

        // Editing creates a new branch version; attachments of the original message may be kept by index.
        post("/{id}/messages/{messageId}/edit") {
            val id = call.parameters["id"].toUuid("conversation id")
            requireConversationLibrary(id)
            val messageId = call.parameters["messageId"].toUuid("message id")
            val body = call.receive<EditMessageRequest>()

            chatService.initializeConversation(id)
            val original = chatService.getConversationFlow(id).value.messageNodes
                .flatMap { it.messages }
                .firstOrNull { it.id == messageId }
                ?: throw NotFoundException("Message not found")
            val parts = resolveWebInputParts(body.parts, access::resolveUpload, original.parts)
            chatService.editMessage(id, messageId, parts)
            call.respond(HttpStatusCode.Accepted, mapOf("status" to "accepted"))
        }

        post("/{id}/fork") {
            val id = call.parameters["id"].toUuid("conversation id")
            requireConversationLibrary(id)
            val messageId = call.receive<ForkConversationRequest>().messageId.toUuid("message id")
            chatService.initializeConversation(id)
            val fork = chatService.forkConversationAtMessage(id, messageId)
            call.respond(HttpStatusCode.Created, ForkConversationResponse(conversationId = fork.id.toString()))
        }

        delete("/{id}/messages/{messageId}") {
            val id = call.parameters["id"].toUuid("conversation id")
            requireConversationLibrary(id)
            val messageId = call.parameters["messageId"].toUuid("message id")
            chatService.initializeConversation(id)
            chatService.deleteMessage(id, messageId)
            call.respond(HttpStatusCode.OK, mapOf("status" to "deleted"))
        }

        post("/{id}/nodes/{nodeId}/select") {
            val id = call.parameters["id"].toUuid("conversation id")
            requireConversationLibrary(id)
            val nodeId = call.parameters["nodeId"].toUuid("node id")
            val index = call.receive<SelectMessageNodeRequest>().selectIndex
            chatService.initializeConversation(id)
            chatService.selectMessageNode(id, nodeId, index)
            call.respond(HttpStatusCode.Accepted, mapOf("status" to "accepted"))
        }

        post("/{id}/regenerate") {
            val id = call.parameters["id"].toUuid("conversation id")
            requireConversationLibrary(id)
            val messageId = call.receive<RegenerateRequest>().messageId.toUuid("message id")
            val conversation = chatService.getConversationFlow(id).first()
            val message = conversation.getMessageNodeByMessageId(messageId)?.messages?.find { it.id == messageId }
                ?: throw NotFoundException("Message not found")
            chatService.regenerateAtMessage(id, message)
            call.respond(HttpStatusCode.Accepted, mapOf("status" to "accepted"))
        }

        post("/{id}/stop") {
            val id = call.parameters["id"].toUuid("conversation id")
            requireConversationLibrary(id)
            chatService.stopGeneration(id)
            call.respond(HttpStatusCode.OK, mapOf("status" to "stopped"))
        }

        // SSE: "snapshot" (full conversation), "node_update" (one changed node) and "error" events.
        sse("/{id}/stream") {
            val id = call.parameters["id"]?.let { Uuid.parseOrNull(it) } ?: return@sse
            requireConversationLibrary(id, allowNew = true)
            chatService.initializeConversation(id)
            chatService.addConversationReference(id)
            heartbeat { period = 1.seconds }

            try {
                var seq = 0L
                var lastSent: ConversationDto? = null
                val errorsSeenBeforeConnect = chatService.errors.value.mapTo(HashSet()) { it.id }

                val conversationUpdates = combine(
                    chatService.getConversationFlow(id),
                    chatService.getGenerationJobStateFlow(id).map { it != null }.distinctUntilChanged(),
                ) { conversation, generating -> StreamItem.Conversation(conversation.toDto(generating)) }

                val newErrors = chatService.errors.map { errors ->
                    StreamItem.Errors(
                        errors.filter { it.conversationId == id && errorsSeenBeforeConnect.add(it.id) }
                            .map { it.error.message?.takeIf(String::isNotBlank) ?: it.error.toString() }
                    )
                }

                combine(merge(conversationUpdates, newErrors), settingsStore.settingsFlow) { item, settings ->
                    item.takeIf { settings.isInActiveLibrary(chatService.getConversationFlow(id).value.assistantId) }
                }.takeWhile { it != null }.distinctUntilChanged().collect { item ->
                    when (item) {
                        null -> Unit
                        is StreamItem.Errors -> item.messages.forEach { text ->
                            send(data = JsonInstant.encodeToString(ErrorEvent(message = text)), event = "error")
                        }
                        is StreamItem.Conversation -> {
                            seq += 1
                            val dto = item.value
                            val diff = lastSent?.singleNodeDiffOrNull(dto)
                            if (diff != null) {
                                send(
                                    data = JsonInstant.encodeToString(
                                        ConversationNodeUpdateEvent(
                                            seq = seq,
                                            conversationId = dto.id,
                                            nodeId = diff.node.id,
                                            nodeIndex = diff.nodeIndex,
                                            node = diff.node,
                                            updateAt = dto.updateAt,
                                            isGenerating = dto.isGenerating,
                                        )
                                    ),
                                    event = "node_update",
                                )
                            } else {
                                send(
                                    data = JsonInstant.encodeToString(ConversationSnapshotEvent(seq = seq, conversation = dto)),
                                    event = "snapshot",
                                )
                            }
                            lastSent = dto
                        }
                    }
                }
            } finally {
                chatService.removeConversationReference(id)
            }
        }
    }
}

private sealed interface StreamItem {
    data class Conversation(val value: ConversationDto) : StreamItem
    data class Errors(val messages: List<String>) : StreamItem
}

/** Parses ids and makes sure each one names an existing mode injection or lorebook. */
private fun knownInjectionIds(settings: Settings, raw: List<String>, lorebook: Boolean): Set<Uuid> {
    val field = if (lorebook) "lorebookIds" else "modeInjectionIds"
    val known = if (lorebook) settings.lorebooks.map { it.id } else settings.modeInjections.map { it.id }
    val requested = raw.map { it.toUuid(field) }.toSet()
    if (!known.toSet().containsAll(requested)) {
        throw BadRequestException("$field contains unknown " + if (lorebook) "lorebook id" else "injection id")
    }
    return requested
}

private suspend fun applyInitialInjections(
    chatService: ChatService,
    settingsStore: SettingsStore,
    conversationId: Uuid,
    modeInjectionIds: List<String>?,
    lorebookIds: List<String>?,
) {
    if (modeInjectionIds == null && lorebookIds == null) return

    val conversation = chatService.getConversationFlow(conversationId).first()
    val settings = settingsStore.settingsFlow.first { !it.init }
        .let { it.withAssistantInLibrary(it.activeLibraryIsBot()) }
    val assistant = AssistantResolver.byId(settings, conversation.assistantId)
        ?: throw NotFoundException("Assistant not found")
    if (!assistant.allowConversationPromptInjection) {
        if (modeInjectionIds.orEmpty().isNotEmpty() || lorebookIds.orEmpty().isNotEmpty()) {
            throw BadRequestException("Conversation prompt injection is not enabled for this assistant")
        }
        return
    }

    val modes = knownInjectionIds(
        settings, modeInjectionIds ?: conversation.modeInjectionIds.map { it.toString() }, lorebook = false,
    )
    val lorebooks = knownInjectionIds(
        settings, lorebookIds ?: conversation.lorebookIds.map { it.toString() }, lorebook = true,
    )
    chatService.updateConversationState(conversationId) {
        it.copy(modeInjectionIds = modes, lorebookIds = lorebooks)
    }
}
