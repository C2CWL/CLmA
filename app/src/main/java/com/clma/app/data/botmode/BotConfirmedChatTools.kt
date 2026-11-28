package com.clma.app.data.botmode

internal object BotConfirmedChatTools {
    fun contains(name: String): Boolean = name == BotBatchTool.NAME || name == BotAppSettingsTool.NAME
}
