package com.clma.app.ui.pages.setting

import androidx.lifecycle.ViewModel
import com.clma.app.AppScope
import com.clma.app.data.ai.mcp.McpManager
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.data.datastore.restoreLocalLlamaProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingVM(
    private val settingsStore: SettingsStore,
    // Kept so the dependency-injection binding and existing callers keep the same constructor.
    @Suppress("unused") private val mcpManager: McpManager,
    private val appScope: AppScope,
) : ViewModel() {
    val settings: StateFlow<Settings> = settingsStore.settingsFlow

    fun updateSettings(settings: Settings) = persist { settings }

    fun updateSettings(transform: (Settings) -> Settings) = persist(transform)

    // Writes run in the application scope, not viewModelScope: the user may leave the settings
    // screen right after an edit, and a cancelled ViewModel must not drop that DataStore write.
    private fun persist(transform: (Settings) -> Settings) {
        appScope.launch(Dispatchers.IO) { settingsStore.update(transform) }
    }

    /** Restores the local llama provider in settings, then runs [onReady] on the main thread. */
    fun openLocalLlamaProvider(onReady: () -> Unit) {
        appScope.launch(Dispatchers.IO) {
            settingsStore.update { it.restoreLocalLlamaProvider() }
            withContext(Dispatchers.Main) { onReady() }
        }
    }
}
