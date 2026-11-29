package com.clma.app.data.botmode

import com.clma.ai.ui.UIMessagePart
import com.clma.app.utils.JsonInstant
import kotlinx.serialization.json.decodeFromJsonElement

internal object BotConfirmedChatTools {
    fun contains(name: String): Boolean = name == BotBatchTool.NAME || name == BotAppSettingsTool.NAME

    inline fun <reified T> result(tool: UIMessagePart.Tool): T? {
        val data = tool.output.filterIsInstance<UIMessagePart.Text>()
            .firstNotNullOfOrNull { it.metadata?.get(tool.toolName) } ?: return null
        return runCatching { JsonInstant.decodeFromJsonElement<T>(data) }.getOrNull()
    }
}
