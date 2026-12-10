package com.clma.app.data.botmode

import com.clma.app.data.assistant.withAssistantInLibrary
import com.clma.app.data.datastore.Settings
import com.clma.app.data.model.Assistant
import java.util.Locale

/** Helpers for handing a classic assistant's migration over to the current main Bot. */
object BotAssistantMigration {
    private const val TOPIC_NAME_CHARS = 40
    private const val FALLBACK_NAME = "Unnamed"

    /** Build the task text sent to the main Bot. [template] is a localized string resource. */
    fun taskPrompt(assistantName: String, assistantId: String, template: String): String =
        template.format(
            Locale.getDefault(),
            assistantName.trim().ifBlank { FALLBACK_NAME },
            assistantId,
        )

    /** Short conversation title; keeps the migration topic readable in the Bot home list. */
    fun conversationTitle(assistantName: String, template: String): String =
        template.format(
            Locale.getDefault(),
            assistantName.trim().take(TOPIC_NAME_CHARS).ifBlank { FALLBACK_NAME },
        )
}

/**
 * Switch to Bot mode for a migration, creating the main bot only when the library is empty.
 * The classic assistant is never modified or removed.
 */
fun Settings.withBotMigrationEnabled(newMainBot: () -> Assistant): Settings {
    val withLibrary = ensureBotLibrary(newMainBot)
    // Keep the pointer ensureBotLibrary may have just written: copying the ORIGINAL
    // displaySetting here would drop a freshly created main bot's id.
    return withLibrary
        .copy(displaySetting = withLibrary.displaySetting.copy(botModeEnabled = true))
        .withAssistantInLibrary(botMode = true)
}
