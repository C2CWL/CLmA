package com.clma.app.ui.pages.setting

import androidx.annotation.StringRes
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.context.LocalNavController
import kotlinx.serialization.Serializable
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01

/** Shared catalog for the section directory, deep link and search breadcrumbs. */
@Serializable
enum class SettingsDetailSection(
    val parent: Screen,
    @param:StringRes val titleRes: Int,
    @param:StringRes val descriptionRes: Int? = null,
) {
    PALETTE(Screen.SettingPreferencesTheme, R.string.setting_visual_style_section_palette, R.string.setting_visual_style_desc),
    INTERFACE_EFFECTS(Screen.SettingPreferencesTheme, R.string.setting_detail_interface_effects),
    STARTUP_IDENTITY(Screen.SettingPreferencesTheme, R.string.setting_detail_startup_icon),
    CHAT_PANELS(Screen.SettingChatLayout, R.string.setting_detail_chat_panels),
    CHAT_DRAWER(Screen.SettingChatLayout, R.string.setting_detail_sidebar, R.string.setting_display_page_drawer_style_desc),
    MESSAGE_CONTENT(Screen.SettingPreferencesUI, R.string.setting_page_message_display_settings),
    THINKING_TOOLS(Screen.SettingPreferencesUI, R.string.setting_page_thinking_tools_settings),
    CODE_DISPLAY(Screen.SettingPreferencesUI, R.string.setting_page_code_display_settings),
    CONVERSATION_INPUT(Screen.SettingPreferencesGeneral, R.string.setting_page_general_group_conversation),
    SCROLL_NAVIGATION(Screen.SettingPreferencesGeneral, R.string.setting_page_general_group_navigation),
    FEEDBACK(Screen.SettingPreferencesGeneral, R.string.setting_page_general_group_feedback),
    MEDIA_INPUT(Screen.SettingPreferencesGeneral, R.string.setting_page_general_group_input_media),
    RUNTIME_LIMITS(Screen.SettingRuntime, R.string.setting_detail_runtime_limits),
    COMPACTION(Screen.SettingRuntime, R.string.setting_runtime_section_compaction),
    REQUEST_DATA(Screen.SettingRuntime, R.string.setting_detail_request_data);

    val route: Screen.SettingsDetail get() = Screen.SettingsDetail(this)
}

internal fun LazyListScope.settingsDetailLinks(parent: Screen) {
    item("detail_sections") {
        val navController = LocalNavController.current
        CardGroup {
            for (section in SettingsDetailSection.entries.filter { it.parent == parent }) {
                val description = section.descriptionRes
                item(
                    onClick = { navController.navigate(section.route) },
                    headlineContent = { Text(stringResource(section.titleRes)) },
                    supportingContent = if (description == null) null else {
                        { Text(stringResource(description)) }
                    },
                    trailingContent = { Icon(HugeIcons.ArrowRight01, contentDescription = null) },
                )
            }
        }
    }
}
