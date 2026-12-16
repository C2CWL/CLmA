package com.clma.app.ui.hooks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.SettingsStore
import org.koin.compose.koinInject

/** Current app settings as Compose state; starts as placeholder settings until the store loads. */
@Composable
fun rememberUserSettingsState(): State<Settings> {
    val store = koinInject<SettingsStore>()
    return store.settingsFlow.collectAsStateWithLifecycle(initialValue = Settings.dummy())
}
