package com.clma.app.ui.pages.setting

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.hooks.rememberAmoledDarkMode
import com.clma.app.ui.hooks.rememberColorMode
import com.clma.app.ui.theme.ColorMode
import com.clma.app.ui.theme.SettingsSwitch as Switch

/** Settings page for light/dark mode and the AMOLED black option (moved here from the theme page). */
@Composable
fun SettingColorModePage() {
    val navController = LocalNavController.current
    var colorMode by rememberColorMode()
    var amoledDarkMode by rememberAmoledDarkMode()

    SettingSubPageScaffold(title = stringResource(R.string.setting_hub_color_mode)) {
        item {
            CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
                item(
                    headlineContent = { Text(stringResource(R.string.setting_page_color_mode)) },
                    supportingContent = {
                        OptionPreviewRow(
                            options = ColorMode.entries,
                            selected = colorMode,
                            onSelect = { chosen ->
                                colorMode = chosen
                                // Reopen this page so the new colour mode is applied immediately.
                                navController.navigate(Screen.SettingColorMode) {
                                    popUpTo(Screen.SettingColorMode) { inclusive = true }
                                }
                            },
                            label = { colorModeLabel(it) },
                            preview = { ColorModePreview(it) },
                        )
                    },
                )
                item(
                    headlineContent = { Text(stringResource(R.string.setting_display_page_amoled_dark_mode_title)) },
                    supportingContent = { Text(stringResource(R.string.setting_display_page_amoled_dark_mode_desc)) },
                    trailingContent = {
                        Switch(
                            checked = amoledDarkMode,
                            onCheckedChange = { amoledDarkMode = it },
                        )
                    },
                )
            }
        }
    }
}

@Composable
internal fun colorModeLabel(mode: ColorMode): String = stringResource(
    when (mode) {
        ColorMode.SYSTEM -> R.string.setting_page_color_mode_system
        ColorMode.LIGHT -> R.string.setting_page_color_mode_light
        ColorMode.DARK -> R.string.setting_page_color_mode_dark
    }
)
