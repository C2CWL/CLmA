package com.clma.app.web.routes

import com.clma.app.data.assistant.activeLibraryIsBot
import com.clma.app.data.assistant.isInActiveLibrary
import com.clma.app.data.assistant.withAssistantInLibrary
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.repository.FolderRepository
import com.clma.app.service.ChatService
import com.clma.app.web.BadRequestException
import com.clma.app.web.ConflictException
import com.clma.app.web.NotFoundException
import com.clma.app.web.dto.CreateFolderRequest
import com.clma.app.web.dto.RenameFolderRequest
import com.clma.app.web.dto.toDto
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.coroutines.flow.first
import kotlin.uuid.Uuid

/**
 * Folder endpoints under /api/folders. Everything is scoped to the currently selected
 * assistant of the active library (classic or Bot); folders of the other library look missing.
 */
fun Route.folderRoutes(
    chatService: ChatService,
    folderRepo: FolderRepository,
    settingsStore: SettingsStore,
) {
    suspend fun activeSettings(): Settings =
        settingsStore.settingsFlow.first { !it.init }.let { it.withAssistantInLibrary(it.activeLibraryIsBot()) }

    suspend fun requireVisibleFolder(id: Uuid) {
        val folder = folderRepo.getFolderById(id)
        if (folder == null || !settingsStore.settingsFlow.value.isInActiveLibrary(folder.assistantId)) {
            throw NotFoundException("Folder not found")
        }
    }

    fun checkedName(raw: String): String =
        raw.trim().ifEmpty { throw BadRequestException("Folder name must not be blank") }

    route("/folders") {
        get {
            val assistantId = activeSettings().assistantId
            call.respond(folderRepo.getFoldersOfAssistant(assistantId).first().map { it.toDto() })
        }

        post {
            val name = checkedName(call.receive<CreateFolderRequest>().name)
            val folder = folderRepo.createFolder(activeSettings().assistantId, name)
            call.respond(HttpStatusCode.Created, folder.toDto())
        }

        post("/{id}/rename") {
            val folderId = call.parameters["id"].toUuid("folder id")
            val name = checkedName(call.receive<RenameFolderRequest>().name)
            requireVisibleFolder(folderId)
            folderRepo.renameFolder(folderId, name)
            call.respond(HttpStatusCode.OK, mapOf("status" to "updated"))
        }

        // Deleting a folder keeps its conversations; they only become unfiled.
        delete("/{id}") {
            val folderId = call.parameters["id"].toUuid("folder id")
            requireVisibleFolder(folderId)
            if (chatService.hasGeneratingConversationInFolder(folderId)) {
                throw ConflictException("Folder has a generating conversation")
            }
            chatService.deleteFolder(folderId)
            call.respond(HttpStatusCode.NoContent)
        }
    }
}
