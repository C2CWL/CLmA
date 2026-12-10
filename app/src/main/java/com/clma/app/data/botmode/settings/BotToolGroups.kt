// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), packages/phone-protocol/src/tool-groups.ts, server/tool-list-budget.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.data.botmode.settings

import com.clma.ai.core.Tool
import com.clma.ai.provider.BuiltInTools
import com.clma.ai.provider.Model
import com.clma.app.data.ai.tools.RetiredChatToolIds
import com.clma.app.data.botmode.apps.READ_BOT_APP
import com.clma.app.data.botmode.apps.SAVE_BOT_APP
import com.clma.app.data.chatdata.DataCard
import com.clma.app.data.model.Assistant
import com.clma.app.data.model.isBot

internal enum class BotToolGroup(val key: String) {
    WEB("web"),
    IMAGES("images"),
    WORKSPACE("workspace"),
    APPS("apps"),
    DATA("data"),
}

private val WEB_TOOLS = setOf("search_web", "scrape_web", "web_fetch", "web_extract")
private val IMAGE_TOOLS = setOf("generate_image", "edit_image", "show_image", "conversation_image")
private val APP_TOOLS = setOf(SAVE_BOT_APP, READ_BOT_APP, RetiredChatToolIds.TEMPORARY_MCP)

private fun groupOf(name: String): BotToolGroup? = when {
    name == DataCard.TOOL_NAME -> BotToolGroup.DATA
    name in APP_TOOLS || name.startsWith("mcp__") || name.startsWith("plugin__") -> BotToolGroup.APPS
    name.startsWith("workspace_") -> BotToolGroup.WORKSPACE
    name.startsWith("browser_") || name in WEB_TOOLS -> BotToolGroup.WEB
    name in IMAGE_TOOLS -> BotToolGroup.IMAGES
    else -> null
}

private fun groupOf(tool: BuiltInTools): BotToolGroup = when (tool) {
    BuiltInTools.Search, BuiltInTools.UrlContext -> BotToolGroup.WEB
    BuiltInTools.ImageGeneration -> BotToolGroup.IMAGES
}

internal fun Assistant.allowsBotTool(name: String): Boolean =
    !isBot || groupOf(name)?.key !in botToolGroupsOff

internal fun Assistant.filterBotTools(tools: List<Tool>): List<Tool> =
    if (!isBot || botToolGroupsOff.isEmpty()) tools else tools.filter { allowsBotTool(it.name) }

internal fun Assistant.filterBotBuiltIns(model: Model): Model {
    if (!isBot || botToolGroupsOff.isEmpty()) return model
    return model.copy(tools = model.tools.filterNot { groupOf(it).key in botToolGroupsOff }.toSet())
}
