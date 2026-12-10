package com.clma.app.data.ai.tools

/** Persisted tool identifiers used to render history and block retired calls from running again. */
internal object RetiredChatToolIds {
    const val WORKING_FOLDER = "bot_working_folder"
    const val BATCH = "bot_batch"
    const val APP_SETTINGS = "bot_app_settings"
    const val TEMPORARY_MCP = "mcp_mount_conversation"
    const val FOLLOW_UP = "bot_follow_up"
    val assistantWriteNames: Set<String> = setOf(
        "bot_create", "bot_update_prompt", "bot_memory_write", "bot_memory_delete", "bot_update_settings",
    )
    val peerNames: Set<String> = setOf(
        "peer_bot_list", "ask_bot", "delegate_bot", "start_thread", "coordinate_bots", "peer_task_get", "peer_task_cancel",
    )
    const val EMAIL_SEND = "bot_email_send"
    val xSourceNames = listOf("x_search", "x_user_posts", "x_post", "x_profile")

    fun requiresHistoricalConfirmation(name: String): Boolean = name == BATCH || name == APP_SETTINGS
}
