package com.clma.app.ui.pages.setting

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.theme.SettingsDesign
import kotlinx.serialization.Serializable
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Camera01
import me.rerere.hugeicons.stroke.Clean
import me.rerere.hugeicons.stroke.Code
import me.rerere.hugeicons.stroke.Database02
import me.rerere.hugeicons.stroke.Image02
import me.rerere.hugeicons.stroke.Keyboard
import me.rerere.hugeicons.stroke.LayoutTop
import me.rerere.hugeicons.stroke.LeftToRightListBullet
import me.rerere.hugeicons.stroke.Message02
import me.rerere.hugeicons.stroke.Notification01
import me.rerere.hugeicons.stroke.Palette
import me.rerere.hugeicons.stroke.Rocket01
import me.rerere.hugeicons.stroke.Sorting01
import me.rerere.hugeicons.stroke.Sparkles
import me.rerere.hugeicons.stroke.Timer01
import me.rerere.hugeicons.stroke.Tools

/** Shared catalog for the section directory, deep link and search breadcrumbs. */
@Serializable
enum class SettingsDetailSection(
    val parent: Screen,
    @param:StringRes val titleRes: Int,
    @param:StringRes val descriptionRes: Int? = null,
) {
    PALETTE(Screen.SettingPreferencesTheme, R.string.setting_visual_style_section_palette, R.string.setting_visual_style_desc),
    INTERFACE_EFFECTS(Screen.SettingPreferencesTheme, R.string.setting_detail_interface_effects),
    STARTUP_IDENTITY(Screen.SettingPreferencesTheme, R.string.setting_detail_startup),
    APP_ICON(Screen.SettingPreferencesTheme, R.string.setting_detail_app_icon),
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

    internal val icon: ImageVector
        get() = when (this) {
            PALETTE -> HugeIcons.Palette
            INTERFACE_EFFECTS -> HugeIcons.Sparkles
            STARTUP_IDENTITY -> HugeIcons.Rocket01
            APP_ICON -> HugeIcons.Image02
            CHAT_PANELS -> HugeIcons.LayoutTop
            CHAT_DRAWER -> HugeIcons.LeftToRightListBullet
            MESSAGE_CONTENT -> HugeIcons.Message02
            THINKING_TOOLS -> HugeIcons.Tools
            CODE_DISPLAY -> HugeIcons.Code
            CONVERSATION_INPUT -> HugeIcons.Keyboard
            SCROLL_NAVIGATION -> HugeIcons.Sorting01
            FEEDBACK -> HugeIcons.Notification01
            MEDIA_INPUT -> HugeIcons.Camera01
            RUNTIME_LIMITS -> HugeIcons.Timer01
            COMPACTION -> HugeIcons.Clean
            REQUEST_DATA -> HugeIcons.Database02
        }

    val route: Screen.SettingsDetail get() = Screen.SettingsDetail(this)
}

@Composable
internal fun SettingsLinkBadge(icon: ImageVector, index: Int) {
    val tint = SettingsDesign.badgeTint(index)
    Box(
        Modifier.size(32.dp).clip(SettingsDesign.BadgeShape)
            .background(tint.copy(alpha = 0.15f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = tint)
    }
}

internal fun LazyListScope.settingsDetailLinks(parent: Screen) {
    item("detail_sections") {
        val navController = LocalNavController.current
        CardGroup {
            for ((index, section) in SettingsDetailSection.entries.filter { it.parent == parent }.withIndex()) {
                val description = section.descriptionRes
                item(
                    onClick = { navController.navigate(section.route) },
                    leadingContent = { SettingsLinkBadge(section.icon, index) },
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
