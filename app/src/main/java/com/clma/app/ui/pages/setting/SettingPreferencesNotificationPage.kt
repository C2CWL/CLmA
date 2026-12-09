package com.clma.app.ui.pages.setting

import android.os.Build
import com.clma.app.ui.theme.SettingsSwitch as Switch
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
import org.koin.androidx.compose.koinViewModel

@Composable
fun SettingPreferencesNotificationPage(vm: SettingVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var displaySetting by remember(settings) { mutableStateOf(settings.displaySetting) }

    fun updateDisplaySetting(setting: DisplaySetting) {
        displaySetting = setting
        vm.updateSettings(settings.copy(displaySetting = setting))
    }


    val permissionState = rememberPermissionState(
        permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setOf(
            PermissionNotification
        ) else emptySet(),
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
                            checked = displaySetting.enableNotificationOnMessageGeneration,
                            onCheckedChange = {
                                if (it && !permissionState.allPermissionsGranted) {
                                    permissionState.requestPermissions()
                                }
                                updateDisplaySetting(displaySetting.copy(enableNotificationOnMessageGeneration = it))
                            }
                        )
                    },
                )
                // 子开关随父开关平滑长出 / 收起（不再 if 硬增删）。
                run {
                    item(
                        visible = displaySetting.enableNotificationOnMessageGeneration,
                        headlineContent = { Text(stringResource(R.string.setting_display_page_live_update_notification)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_live_update_notification_desc)) },
                        trailingContent = {
                            Switch(
                                checked = displaySetting.enableLiveUpdateNotification,
                                onCheckedChange = {
                                    updateDisplaySetting(displaySetting.copy(enableLiveUpdateNotification = it))
                                }
                            )
                        },
                    )
                }
            }
        }
    }
}
