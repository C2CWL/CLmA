package com.clma.app.ui.pages.share.handler

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.SettingsStore
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlin.uuid.Uuid

/** Holds the text received through the share sheet and switches the current assistant. */
class ShareHandlerVM(
    text: String,
    private val settingsStore: SettingsStore,
) : ViewModel() {
    // A missing text is a programming error of the caller, not something to show as empty.
    val shareText: String = checkNotNull(text)

    val settings = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, Settings.dummy())

    suspend fun updateAssistant(assistantId: Uuid) {
        settingsStore.updateAssistant(assistantId)
    }
}
