package com.clma.app.ui.pages.extensions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.SettingsStore
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Backs the prompt extensions page with the current settings. */
class PromptVM(
    private val settingsStore: SettingsStore,
) : ViewModel() {
    val settings = settingsStore.settingsFlow.asStateFlow()

    fun updateSettings(settings: Settings) {
        viewModelScope.launch { settingsStore.update(settings) }
    }
}
