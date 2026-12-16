package com.clma.app.ui.pages.setting

import android.os.Build
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.ui.permission.PermissionManager
import com.clma.app.ui.components.ui.permission.PermissionNotification
import com.clma.app.ui.components.ui.permission.rememberPermissionState
import com.clma.app.ui.theme.SettingsSwitch as Switch
import org.koin.androidx.compose.koinViewModel

/** Settings page for the "message generated" notification and its live-update sub option. */
@Composable
fun SettingPreferencesNotificationPage(vm: SettingVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var display by remember(settings) { mutableStateOf(settings.displaySetting) }

    fun save(next: DisplaySetting) {
        display = next
        vm.updateSettings(settings.copy(displaySetting = next))
    }

    val needsRuntimePermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val permissionState = rememberPermissionState(
        permissions = if (needsRuntimePermission) setOf(PermissionNotification) else emptySet(),
    )
    PermissionManager(permissionState = permissionState)

    SettingSubPageScaffold(title = stringResource(R.string.setting_hub_message_notification)) {
        item {
            CardGroup {
                item(
                    headlineContent = { Text(stringResource(R.string.setting_display_page_notification_message_generated)) },
                    supportingContent = { Text(stringResource(R.string.setting_display_page_notification_message_generated_desc)) },
                    trailingContent = {
                        Switch(
                            checked = display.enableNotificationOnMessageGeneration,
                            onCheckedChange = { enabled ->
                                if (enabled && !permissionState.allPermissionsGranted) {
                                    permissionState.requestPermissions()
                                }
                                save(display.copy(enableNotificationOnMessageGeneration = enabled))
                            },
                        )
                    },
                )
                // The sub switch animates in and out together with the parent switch.
                item(
                    visible = display.enableNotificationOnMessageGeneration,
                    headlineContent = { Text(stringResource(R.string.setting_display_page_live_update_notification)) },
                    supportingContent = { Text(stringResource(R.string.setting_display_page_live_update_notification_desc)) },
                    trailingContent = {
                        Switch(
                            checked = display.enableLiveUpdateNotification,
                            onCheckedChange = { enabled ->
                                save(display.copy(enableLiveUpdateNotification = enabled))
                            },
                        )
                    },
                )
            }
        }
    }
}
