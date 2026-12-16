package com.clma.app.ui.hooks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.getCurrentAssistant
import com.clma.app.data.model.Assistant

/**
 * Holder for the assistant picker. The assistant shown is the one resolved from [settings] when
 * this holder was created; choosing another one reports new settings with that assistant id.
 */
class AssistantState(
    private val settings: Settings,
    private val onUpdateSettings: (Settings) -> Unit,
) {
    private var shownAssistant by mutableStateOf(settings.getCurrentAssistant())

    val currentAssistant: Assistant get() = shownAssistant

    fun setSelectAssistant(assistant: Assistant) {
        onUpdateSettings(settings.copy(assistantId = assistant.id))
    }
}

@Composable
fun rememberAssistantState(
    settings: Settings,
    onUpdateSettings: (Settings) -> Unit,
): AssistantState = remember(settings, onUpdateSettings) {
    AssistantState(settings, onUpdateSettings)
}
