package com.clma.app.web.routes
import com.clma.app.data.assistant.isInActiveLibrary
import com.clma.app.data.assistant.activeLibraryIsBot
import com.clma.app.data.assistant.withAssistantInLibrary


import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.coroutines.flow.first
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.repository.FolderRepository
import com.clma.app.service.ChatService
import com.clma.app.web.BadRequestException
import com.clma.app.web.ConflictException
import com.clma.app.web.NotFoundException
import com.clma.app.web.dto.CreateFolderRequest
import com.clma.app.web.dto.RenameFolderRequest
import com.clma.app.web.dto.toDto

fun Route.folderRoutes(
    chatService: ChatService,
    folderRepo: FolderRepository,
    settingsStore: SettingsStore,
) {
    route("/folders") {
        // GET /api/folders - List folders of current assistant
        get {
            val settings = settingsStore.settingsFlow.first { !it.init }.let { it.withAssistantInLibrary(it.activeLibraryIsBot()) }
            val folders = folderRepo.getFoldersOfAssistant(settings.assistantId).first()
            call.respond(folders.map { it.toDto() })
        }

        // POST /api/folders - Create a folder under current assistant
        post {
            val request = call.receive<CreateFolderRequest>()
            val name = request.name.trim()
            if (name.isEmpty()) {
                throw BadRequestException("Folder name must not be blank")
            }

            val settings = settingsStore.settingsFlow.first { !it.init }.let { it.withAssistantInLibrary(it.activeLibraryIsBot()) }
            val folder = folderRepo.createFolder(settings.assistantId, name)
            call.respond(HttpStatusCode.Created, folder.toDto())
        }

        // POST /api/folders/{id}/rename - Rename a folder
        post("/{id}/rename") {
            val uuid = call.parameters["id"].toUuid("folder id")
            val request = call.receive<RenameFolderRequest>()
            val name = request.name.trim()
            if (name.isEmpty()) {
                throw BadRequestException("Folder name must not be blank")
            }

            folderRepo.getFolderById(uuid)?.takeIf { settingsStore.settingsFlow.value.isInActiveLibrary(it.assistantId) } ?: throw NotFoundException("Folder not found")
            folderRepo.renameFolder(uuid, name)
            call.respond(HttpStatusCode.OK, mapOf("status" to "updated"))
        }

        // DELETE /api/folders/{id} - Delete a folder (conversations are kept, just unfiled)
        delete("/{id}") {
            val uuid = call.parameters["id"].toUuid("folder id")
            folderRepo.getFolderById(uuid)?.takeIf { settingsStore.settingsFlow.value.isInActiveLibrary(it.assistantId) } ?: throw NotFoundException("Folder not found")

            // Refuse to delete while a conversation inside is still generating
            if (chatService.hasGeneratingConversationInFolder(uuid)) {
                throw ConflictException("Folder has a generating conversation")
            }

            chatService.deleteFolder(uuid)
            call.respond(HttpStatusCode.NoContent)
        }
    }
}
