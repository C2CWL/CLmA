package com.clma.app.web.routes

import com.clma.ai.provider.BuiltInTools
import com.clma.ai.provider.ModelType
import com.clma.app.data.assistant.isInActiveLibrary
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.datastore.findModelById
import com.clma.app.web.BadRequestException
import com.clma.app.web.NotFoundException
import com.clma.app.web.dto.UpdateAssistantInjectionsRequest
import com.clma.app.web.dto.UpdateAssistantMcpServersRequest
import com.clma.app.web.dto.UpdateAssistantModelRequest
import com.clma.app.web.dto.UpdateAssistantReasoningLevelRequest
import com.clma.app.web.dto.UpdateAssistantRequest
import com.clma.app.web.dto.UpdateBuiltInToolRequest
import com.clma.app.web.dto.UpdateFavoriteModelsRequest
import com.clma.app.web.dto.UpdateSearchEnabledRequest
import com.clma.app.web.dto.UpdateSearchServiceRequest
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.request.receive
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import java.util.Locale
import kotlin.uuid.Uuid

/**
 * POST /api/settings/... endpoints used by the web UI to change the selected assistant,
 * its model / reasoning level / MCP servers / injections, search options, built-in tools
 * and favourite models. Successful calls answer {"status":"ok"}.
 */
fun Route.settingsRoutes(settingsStore: SettingsStore) {
    fun Settings.requireAssistantInActiveLibrary(id: Uuid) {
        if (assistants.none { it.id == id && isInActiveLibrary(it.id) }) {
            throw NotFoundException("Assistant not found")
        }
    }

    fun Settings.requireChatModel(id: Uuid) {
        val model = findModelById(id) ?: throw NotFoundException("Model not found")
        if (model.type != ModelType.CHAT) throw BadRequestException("modelId must be a chat model")
    }

    fun <T> checkKnownIds(requested: Collection<T>, known: Collection<T>, field: String) {
        if (!known.toSet().containsAll(requested)) {
            throw BadRequestException("$field contains unknown " + when (field) {
                "mcpServerIds" -> "server id"
                "modeInjectionIds" -> "injection id"
                "lorebookIds" -> "lorebook id"
                else -> "quick message id"
            })
        }
    }

    route("/settings") {
        post("/assistant") {
            val assistantId = call.receive<UpdateAssistantRequest>().assistantId.toUuid("assistantId")
            settingsStore.settingsFlow.value.requireAssistantInActiveLibrary(assistantId)
            settingsStore.updateAssistant(assistantId)
            call.respond(HttpStatusCode.OK, mapOf("status" to "ok"))
        }

        post("/assistant/model") {
            val body = call.receive<UpdateAssistantModelRequest>()
            val assistantId = body.assistantId.toUuid("assistantId")
            val modelId = body.modelId.toUuid("modelId")
            settingsStore.settingsFlow.value.let {
                it.requireAssistantInActiveLibrary(assistantId)
                it.requireChatModel(modelId)
            }
            settingsStore.updateAssistantModel(assistantId, modelId)
            call.respond(HttpStatusCode.OK, mapOf("status" to "ok"))
        }

        post("/assistant/thinking-budget") {
            val body = call.receive<UpdateAssistantReasoningLevelRequest>()
            val assistantId = body.assistantId.toUuid("assistantId")
            settingsStore.settingsFlow.value.requireAssistantInActiveLibrary(assistantId)
            settingsStore.updateAssistantReasoningLevel(assistantId, body.reasoningLevel)
            call.respond(HttpStatusCode.OK, mapOf("status" to "ok"))
        }

        post("/assistant/mcp") {
            val body = call.receive<UpdateAssistantMcpServersRequest>()
            val assistantId = body.assistantId.toUuid("assistantId")
            val settings = settingsStore.settingsFlow.value
            settings.requireAssistantInActiveLibrary(assistantId)
            val serverIds = body.mcpServerIds.map { it.toUuid("mcpServerIds") }.toSet()
            checkKnownIds(serverIds, settings.mcpServers.map { it.id }, "mcpServerIds")
            settingsStore.updateAssistantMcpServers(assistantId, serverIds)
            call.respond(HttpStatusCode.OK, mapOf("status" to "ok"))
        }

        post("/assistant/injections") {
            val body = call.receive<UpdateAssistantInjectionsRequest>()
            val assistantId = body.assistantId.toUuid("assistantId")
            val settings = settingsStore.settingsFlow.value
            settings.requireAssistantInActiveLibrary(assistantId)

            val modeIds = body.modeInjectionIds.map { it.toUuid("modeInjectionIds") }.toSet()
            checkKnownIds(modeIds, settings.modeInjections.map { it.id }, "modeInjectionIds")
            val lorebookIds = body.lorebookIds.map { it.toUuid("lorebookIds") }.toSet()
            checkKnownIds(lorebookIds, settings.lorebooks.map { it.id }, "lorebookIds")
            val quickIds = body.quickMessageIds.map { it.toUuid("quickMessageIds") }.toSet()
            checkKnownIds(quickIds, settings.quickMessages.map { it.id }, "quickMessageIds")

            settingsStore.updateAssistantInjections(
                assistantId = assistantId,
                modeInjectionIds = modeIds,
                lorebookIds = lorebookIds,
                quickMessageIds = quickIds,
            )
            call.respond(HttpStatusCode.OK, mapOf("status" to "ok"))
        }

        post("/search/enabled") {
            val body = call.receive<UpdateSearchEnabledRequest>()
            val assistantId = body.assistantId.toUuid("assistantId")
            settingsStore.settingsFlow.value.requireAssistantInActiveLibrary(assistantId)
            settingsStore.updateAssistantWebSearch(assistantId, body.enabled)
            call.respond(HttpStatusCode.OK, mapOf("status" to "ok"))
        }

        post("/search/service") {
            val index = call.receive<UpdateSearchServiceRequest>().index
            settingsStore.update { settings ->
                when {
                    settings.searchServices.isEmpty() ->
                        throw BadRequestException("No search services configured")
                    index !in settings.searchServices.indices ->
                        throw BadRequestException("search service index out of range")
                    else -> settings.copy(searchServiceSelected = index)
                }
            }
            call.respond(HttpStatusCode.OK, mapOf("status" to "ok"))
        }

        post("/model/built-in-tool") {
            val body = call.receive<UpdateBuiltInToolRequest>()
            val modelId = body.modelId.toUuid("modelId")
            val tool = builtInToolFromName(body.tool)

            settingsStore.update { settings ->
                settings.requireChatModel(modelId)
                val model = settings.findModelById(modelId)!!
                val tools = if (body.enabled) model.tools + tool else model.tools - tool
                val updated = model.copy(tools = tools)
                settings.copy(providers = settings.providers.map { it.editModel(updated) })
            }
            call.respond(HttpStatusCode.OK, mapOf("status" to "ok"))
        }

        post("/favorite-models") {
            val ids = call.receive<UpdateFavoriteModelsRequest>().modelIds.map { it.toUuid("modelId") }
            settingsStore.update { it.copy(favoriteModels = ids) }
            call.respond(HttpStatusCode.OK, mapOf("status" to "ok"))
        }
    }
}

internal fun builtInToolFromName(tool: String): BuiltInTools =
    when (tool.trim().lowercase(Locale.ROOT)) {
        "search" -> BuiltInTools.Search
        "url_context", "url-context", "urlcontext" -> BuiltInTools.UrlContext
        "image_generation", "image-generation", "imagegeneration" -> BuiltInTools.ImageGeneration
        else -> throw BadRequestException("Unsupported built-in tool")
    }
