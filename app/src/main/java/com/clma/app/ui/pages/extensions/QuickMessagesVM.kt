package com.clma.app.ui.pages.extensions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.model.QuickMessage
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

/** Manages the quick message list stored in settings, keeping assistant references consistent. */
class QuickMessagesVM(
    private val settingsStore: SettingsStore,
) : ViewModel() {
    val settings = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Lazily, Settings.dummy())

    fun addQuickMessage(title: String, content: String) {
        save(settings.value.quickMessages + QuickMessage(title = title, content = content))
    }

    fun updateQuickMessage(updated: QuickMessage) {
        save(settings.value.quickMessages.map { if (it.id == updated.id) updated else it })
    }

    fun deleteQuickMessage(id: Uuid) {
        save(settings.value.quickMessages.filter { it.id != id })
    }

    /** Stores [quickMessages] and drops ids of deleted messages from every assistant's selection. */
    private fun save(quickMessages: List<QuickMessage>) {
        val keptIds = quickMessages.mapTo(HashSet()) { it.id }
        viewModelScope.launch {
            settingsStore.update { current ->
                current.copy(
                    quickMessages = quickMessages,
                    assistants = current.assistants.map { assistant ->
                        assistant.copy(quickMessageIds = assistant.quickMessageIds.filterTo(mutableSetOf()) { it in keptIds })
                    },
                )
            }
        }
    }
}
