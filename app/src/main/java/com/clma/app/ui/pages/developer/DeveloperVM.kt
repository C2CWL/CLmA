package com.clma.app.ui.pages.developer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import com.clma.app.data.ai.AILoggingManager
import com.clma.app.data.datastore.AiLogLevel

class DeveloperVM(
    private val aiLoggingManager: AILoggingManager,
) : ViewModel() {
    val logs = aiLoggingManager.getLogs()
    val logLevel = aiLoggingManager.getLogLevel()
    val contextInspectionEnabled = aiLoggingManager.getContextInspectionEnabled()

    fun setContextInspectionEnabled(enabled: Boolean) {
        update { setContextInspectionEnabled(enabled) }
    }

    fun setLogLevel(level: AiLogLevel) {
        update { setLogLevel(level) }
    }

    private fun update(change: suspend AILoggingManager.() -> Unit) {
        viewModelScope.launch { aiLoggingManager.change() }
    }
}
