package com.clma.app.web.dto

import com.clma.app.data.assistant.activeLibraryIsBot
import com.clma.app.data.assistant.isInActiveLibrary
import com.clma.app.data.assistant.withAssistantInLibrary
import com.clma.app.data.datastore.Settings
import com.clma.app.utils.JsonInstant
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** Do not serialize the persisted settings into SSE: it holds credentials and private prompts. */
internal fun Settings.webSettingsSnapshot(): JsonObject {
    val settings = withAssistantInLibrary(activeLibraryIsBot())
    return buildJsonObject {
        put("assistantId", settings.assistantId.toString())
        put("chatModelId", settings.chatModelId.toString())
        put("favoriteModels", JsonInstant.encodeToJsonElement(settings.favoriteModels))
        put("assistantTags", JsonInstant.encodeToJsonElement(settings.assistantTags))
        put("quickMessages", JsonInstant.encodeToJsonElement(settings.quickMessages))
        put("displaySetting", JsonInstant.encodeToJsonElement(settings.displaySetting).only(
            "userNickname", "userAvatar", "showUserAvatar", "showModelIcon", "showModelName", "showTokenUsage",
            "showThinkingContent", "autoCloseThinking", "codeBlockAutoWrap", "codeBlockAutoCollapse",
            "showLineNumbers", "sendOnEnter", "enableAutoScroll", "fontSizeRatio", "pasteLongTextAsFile",
            "pasteLongTextThreshold", "foldProcessNarration", "showDateTimeInMessage", "showMessageEndTime",
        ))
        put("assistants", buildJsonArray {
            for (assistant in settings.assistants.filter { settings.isInActiveLibrary(it.id) }) {
                add(JsonInstant.encodeToJsonElement(assistant).only(
                    "id", "chatModelId", "reasoningLevel", "enableWebSearch", "mcpServers", "modeInjectionIds",
                    "lorebookIds", "allowConversationPromptInjection", "allowConversationSystemPrompt",
                    "name", "avatar", "useAssistantAvatar", "tags", "quickMessageIds",
                ))
            }
        })
        put("providers", buildJsonArray {
            for (provider in settings.providers) add(buildJsonObject {
                put("id", provider.id.toString())
                put("name", provider.name)
                put("enabled", provider.enabled)
                put("models", buildJsonArray {
                    for (model in provider.models) add(JsonInstant.encodeToJsonElement(model).only(
                        "id", "modelId", "displayName", "type", "inputModalities", "outputModalities", "abilities", "tools", "reasoningLevel",
                    ))
                })
            })
        })
        put("mcpServers", buildJsonArray {
            for (server in settings.mcpServers) add(buildJsonObject {
                put("id", server.id.toString())
                putJsonObject("commonOptions") {
                    val common = server.commonOptions
                    put("enable", common.enable)
                    put("name", common.name)
                    put("tools", buildJsonArray {
                        for (tool in common.tools) add(JsonInstant.encodeToJsonElement(tool).only(
                            "enable", "name", "description", "needsApproval",
                        ))
                    })
                }
            })
        })
        put("modeInjections", buildJsonArray {
            for (mode in settings.modeInjections) add(JsonInstant.encodeToJsonElement(mode).only("id", "name", "enabled"))
        })
        put("lorebooks", buildJsonArray {
            for (lorebook in settings.lorebooks) add(JsonInstant.encodeToJsonElement(lorebook).only("id", "name", "description", "enabled"))
        })
        put("searchServices", buildJsonArray {
            for (service in settings.searchServices) {
                // Keep the serialized type used by the existing Web picker, not the provider configuration.
                add(JsonInstant.encodeToJsonElement(service).only("id", "type"))
            }
        })
        put("searchServiceSelected", settings.searchServiceSelected)
    }
}

private fun JsonElement.only(vararg keys: String): JsonObject =
    JsonObject(keys.mapNotNull { key -> jsonObject[key]?.let { key to it } }.toMap())
