package com.clma.app.data.ai.tools

/** Persisted tool identifiers used to render history and block retired calls from running again. */
internal object RetiredChatToolIds {
    const val WORKING_FOLDER = "bot_working_folder"
    const val BATCH = "bot_batch"
    const val APP_SETTINGS = "bot_app_settings"
    const val EMAIL_SEND = "bot_email_send"
    val xSourceNames = listOf("x_search", "x_user_posts", "x_post", "x_profile")

    fun requiresHistoricalConfirmation(name: String): Boolean = name == BATCH || name == APP_SETTINGS
}
