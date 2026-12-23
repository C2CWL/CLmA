package com.clma.app.ui.pages.setting

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import com.clma.app.ui.theme.SettingsSegment
import com.clma.app.ui.theme.SettingsSegmentedRow
import com.clma.app.ui.theme.SettingsSwitch as Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.datastore.ChatLayout
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.data.datastore.DrawerAppearance
import com.clma.app.data.datastore.DrawerOpeningMode
import com.clma.app.data.datastore.DrawerStyle
import com.clma.app.data.datastore.activeDrawerSlot
import com.clma.app.data.datastore.drawerSlots
import com.clma.app.data.datastore.selectDrawerSlot
import com.clma.app.data.datastore.effectiveChatLayout
import com.clma.app.data.datastore.withChatLayout
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.ui.CleanInputPaddingMaxDp
import com.clma.app.ui.components.ui.CleanInputPaddingMinDp
import com.clma.app.ui.components.ui.PercentSlider
import com.clma.app.ui.components.ui.SettingSlider
import com.clma.app.ui.components.ui.parseIntInRange
import com.clma.app.ui.components.ui.snapToInt
import org.koin.androidx.compose.koinViewModel
import kotlin.math.roundToInt
import androidx.compose.material3.MaterialTheme
import com.clma.app.ui.components.ui.CardGroupScope

@Composable
fun SettingChatLayoutPage(
    vm: SettingVM = koinViewModel(),
    section: SettingsDetailSection? = null,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var draft by remember(settings) { mutableStateOf(settings.displaySetting) }

    fun change(transform: DisplaySetting.() -> DisplaySetting) {
        val next = draft.transform()
        draft = next
        vm.updateSettings(settings.copy(displaySetting = next))
    }

    val heading = section?.titleRes ?: R.string.setting_display_page_chat_layout_title
    SettingSubPageScaffold(title = stringResource(heading)) {
        when (section) {
            null -> {
                item {
                    CardGroup(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        title = { Text(stringResource(R.string.setting_page_layout_display_settings)) },
                    ) {
                        previewSetting(R.string.setting_display_page_chat_layout_title, R.string.setting_display_page_chat_layout_desc) {
                            LayoutChoices(draft.effectiveChatLayout) { choice ->
                                change { withChatLayout(choice) }
                            }
                        }
                    }
                }
                settingsDetailLinks(Screen.SettingChatLayout)
            }
            SettingsDetailSection.CHAT_PANELS -> item {
                CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
                    val layout = draft.effectiveChatLayout
                    val dimensions = layout != ChatLayout.ORIGINAL
                    val opacity = dimensions && layout != ChatLayout.GEMINI
                    item(
                        visible = layout == ChatLayout.CLEAN || layout == ChatLayout.MODERN,
                        headlineContent = { Text(stringResource(R.string.setting_display_page_clean_layout_glass_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_clean_layout_glass_desc)) },
                        trailingContent = {
                            Switch(
                                checked = draft.cleanLayoutGlass,
                                onCheckedChange = { change { copy(cleanLayoutGlass = it) } },
                            )
                        },
                    )
                    panelOpacity(opacity, R.string.setting_display_page_clean_layout_top_opacity_title, draft.cleanLayoutTopOpacity) {
                        change { copy(cleanLayoutTopOpacity = it) }
                    }
                    panelDimension(
                        dimensions, R.string.setting_display_page_clean_layout_top_height_title,
                        R.string.setting_display_page_clean_layout_top_height_desc, draft.cleanLayoutTopHeight,
                        40f..72f, "40 – 72 dp",
                    ) { change { copy(cleanLayoutTopHeight = it) } }
                    panelDimension(
                        dimensions, R.string.setting_display_page_clean_layout_bottom_padding_title,
                        R.string.setting_display_page_clean_layout_bottom_padding_desc, draft.cleanLayoutBottomPadding,
                        CleanInputPaddingMinDp..CleanInputPaddingMaxDp, "0 – 24 dp",
                    ) { change { copy(cleanLayoutBottomPadding = it) } }
                    panelOpacity(opacity, R.string.setting_display_page_clean_layout_bottom_opacity_title, draft.cleanLayoutBottomOpacity) {
                        change { copy(cleanLayoutBottomOpacity = it) }
                    }
                }
            }
            SettingsDetailSection.CHAT_DRAWER -> item {
                CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
                    val appearance = draft.drawerAppearance
                    previewSetting(R.string.drawer_profiles_title, R.string.drawer_profiles_desc) {
                        SettingsSegmentedRow(modifier = Modifier.padding(top = 10.dp)) {
                            drawerSlots.forEach { slot ->
                                SettingsSegment(
                                    selected = draft.activeDrawerSlot == slot,
                                    onClick = { change { selectDrawerSlot(slot) } },
                                ) {
                                    Text(stringResource(R.string.drawer_profile_number, slot))
                                }
                            }
                        }
                    }
                    previewSetting(R.string.setting_display_page_drawer_opening_title, R.string.setting_display_page_drawer_opening_desc) {
                        OptionPreviewRow(
                            options = DrawerOpeningMode.entries,
                            selected = draft.drawerOpeningMode,
                            onSelect = { change { copy(drawerOpeningMode = it) } },
                            label = {
                                stringResource(when (it) {
                                    DrawerOpeningMode.OVERLAY -> R.string.drawer_opening_overlay
                                    DrawerOpeningMode.PUSH -> R.string.drawer_opening_push
                                })
                            },
                            preview = { DrawerOpeningModePreview(it) },
                        )
                    }
                    previewSetting(R.string.setting_display_page_drawer_style_title, R.string.setting_display_page_drawer_style_desc) {
                        DrawerStyle.entries.chunked(2).forEach { styles ->
                            OptionPreviewRow(
                                options = styles,
                                selected = draft.drawerStyle,
                                onSelect = { change { copy(drawerStyle = it) } },
                                label = {
                                    stringResource(when (it) {
                                        DrawerStyle.CARD -> R.string.drawer_style_card
                                        DrawerStyle.RAIL -> R.string.drawer_style_rail
                                        DrawerStyle.COMPACT -> R.string.drawer_style_compact
                                        DrawerStyle.DOCK -> R.string.drawer_style_dock
                                    })
                                },
                                preview = { DrawerStylePreview(it) },
                            )
                        }
                    }
                    previewSetting(R.string.drawer_opacity_title, R.string.drawer_opacity_desc) {
                        PercentSlider(
                            value = appearance.panelOpacity,
                            valueRange = DrawerAppearance.OPACITY_RANGE,
                            title = stringResource(R.string.drawer_opacity_title),
                            onValueChange = { change { copy(drawerAppearance = drawerAppearance.copy(opacity = it)) } },
                        )
                    }
                    drawerSwitch(
                        R.string.setting_display_page_drawer_capsules_title,
                        draft.drawerCapsules,
                        R.string.setting_display_page_drawer_capsules_desc,
                    ) { change { copy(drawerCapsules = it) } }
                    drawerSwitch(R.string.drawer_show_model, appearance.showModel) { checked ->
                        change { copy(drawerAppearance = drawerAppearance.copy(showModel = checked)) }
                    }
                    drawerSwitch(R.string.drawer_show_time, appearance.showTime) { checked ->
                        change { copy(drawerAppearance = drawerAppearance.copy(showTime = checked)) }
                    }
                    drawerSwitch(R.string.drawer_two_line_titles, appearance.twoLineTitles) { checked ->
                        change { copy(drawerAppearance = drawerAppearance.copy(twoLineTitles = checked)) }
                    }
                }
            }
            else -> Unit
        }
    }
}

@Composable
private fun LayoutChoices(current: ChatLayout, choose: (ChatLayout) -> Unit) {
    if (current == ChatLayout.MODERN) {
        Text(
            stringResource(R.string.setting_display_page_chat_layout_modern_desc),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.bodySmall,
        )
    }
    OptionPreviewRow(
        options = ChatLayout.entries.filterNot { it == ChatLayout.ORIGINAL },
        selected = current,
        onSelect = choose,
        preview = { ChatLayoutPreview(it) },
        label = { layout ->
            val name = when (layout) {
                ChatLayout.CLEAN -> R.string.setting_display_page_chat_layout_clean
                ChatLayout.MODERN -> R.string.setting_display_page_chat_layout_modern
                ChatLayout.GEMINI -> R.string.setting_display_page_chat_layout_gemini
                ChatLayout.ORIGINAL -> R.string.setting_display_page_chat_layout_original
            }
            stringResource(name)
        },
    )
}

private fun CardGroupScope.drawerSwitch(
    title: Int,
    checked: Boolean,
    description: Int? = null,
    save: (Boolean) -> Unit,
) {
    item(
        headlineContent = { Text(stringResource(title)) },
        supportingContent = if (description == null) null else ({ Text(stringResource(description)) }),
        trailingContent = { Switch(checked = checked, onCheckedChange = save) },
    )
}

private fun CardGroupScope.previewSetting(
    title: Int,
    description: Int,
    visible: Boolean? = null,
    controls: @Composable () -> Unit,
) {
    item(
        visible = visible,
        headlineContent = { Text(stringResource(title)) },
        supportingContent = {
            Column {
                Text(stringResource(description))
                controls()
            }
        },
    )
}

private fun CardGroupScope.panelOpacity(visible: Boolean, title: Int, value: Float, save: (Float) -> Unit) {
    previewSetting(title, R.string.setting_display_page_clean_layout_opacity_desc, visible) {
        PercentSlider(
            value = value,
            valueRange = 0f..1f,
            title = stringResource(title),
            onValueChange = save,
        )
    }
}

private fun CardGroupScope.panelDimension(
    visible: Boolean,
    title: Int,
    description: Int,
    value: Float,
    bounds: ClosedFloatingPointRange<Float>,
    hint: String,
    save: (Float) -> Unit,
) {
    previewSetting(title, description, visible) {
        SettingSlider(
            title = stringResource(title),
            valueRange = bounds,
            value = value,
            valueLabel = { "${it.roundToInt()} dp" },
            rangeHint = hint,
            snap = { snapToInt(it, bounds) },
            parseInput = { parseIntInRange(it, bounds) },
            onValueChange = save,
        )
    }
}
