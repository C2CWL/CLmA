package com.clma.app.ui.pages.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.data.datastore.KeepScreenOnMode
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.ui.CardGroupScope
import com.clma.app.ui.components.ui.PercentSlider
import com.clma.app.ui.components.ui.Select
import com.clma.app.ui.hooks.rememberSharedPreferenceBoolean
import com.clma.app.ui.hooks.rememberSyncedTextField
import com.clma.app.ui.pages.home.HOME_AS_START_PAGE_PREF_KEY
import com.clma.app.ui.theme.SettingsSwitch as Switch
import org.koin.androidx.compose.koinViewModel

@Composable
fun SettingPreferencesGeneralPage(
    vm: SettingVM = koinViewModel(),
    section: SettingsDetailSection? = null,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var display by remember(settings) { mutableStateOf(settings.displaySetting) }

    fun change(transform: DisplaySetting.() -> DisplaySetting) {
        val next = display.transform()
        display = next
        vm.updateSettings(settings.copy(displaySetting = next))
    }

    val title = section?.titleRes ?: R.string.setting_hub_input
    SettingSubPageScaffold(title = stringResource(title)) {
        when (section) {
            null -> settingsDetailLinks(Screen.SettingPreferencesGeneral)
            SettingsDetailSection.CONVERSATION_INPUT -> {
                item {
                    val fresh = rememberSharedPreferenceBoolean("create_new_conversation_on_start", true)
                    val home = rememberSharedPreferenceBoolean(HOME_AS_START_PAGE_PREF_KEY, false)
                    InputGroup(R.string.setting_page_general_group_conversation) {
                        toggle(
                            R.string.setting_display_page_create_new_conversation_on_start_title,
                            R.string.setting_display_page_create_new_conversation_on_start_desc,
                            { fresh.value },
                        ) { fresh.value = it }
                        toggle(
                            R.string.setting_general_start_page_home_title,
                            R.string.setting_general_start_page_home_desc,
                            { home.value },
                        ) { home.value = it }
                        toggle(
                            R.string.setting_display_page_send_on_enter_title,
                            R.string.setting_display_page_send_on_enter_desc,
                            { display.sendOnEnter },
                        ) { change { copy(sendOnEnter = it) } }
                        toggle(
                            R.string.setting_display_page_enable_interject_title,
                            R.string.setting_display_page_enable_interject_desc,
                            { display.enableInterject },
                        ) { change { copy(enableInterject = it) } }
                    }
                }
                item("chat_composer_appearance") {
                    InputGroup(R.string.setting_hub_subsection_chat_composer) {
                        toggle(
                            R.string.setting_display_page_enable_blur_effect_title,
                            R.string.setting_display_page_enable_blur_effect_desc,
                            { display.enableBlurEffect },
                        ) { change { copy(enableBlurEffect = it) } }
                    }
                }
            }
            SettingsDetailSection.SCROLL_NAVIGATION -> item {
                InputGroup(R.string.setting_page_general_group_navigation) {
                    toggle(
                        R.string.setting_display_page_show_message_jumper_title,
                        R.string.setting_display_page_show_message_jumper_desc,
                        { display.showMessageJumper },
                    ) { change { copy(showMessageJumper = it) } }
                    toggle(
                        R.string.setting_display_page_message_jumper_position_title,
                        R.string.setting_display_page_message_jumper_position_desc,
                        { display.messageJumperOnLeft },
                        visible = display.showMessageJumper,
                    ) { change { copy(messageJumperOnLeft = it) } }
                    toggle(
                        R.string.setting_display_page_enable_auto_scroll_title,
                        R.string.setting_display_page_enable_auto_scroll_desc,
                        { display.enableAutoScroll },
                    ) { change { copy(enableAutoScroll = it) } }
                    toggle(
                        R.string.setting_display_page_volume_key_scroll_title,
                        R.string.setting_display_page_volume_key_scroll_desc,
                        { display.enableVolumeKeyScroll },
                    ) { change { copy(enableVolumeKeyScroll = it) } }
                    val ratio = R.string.setting_display_page_volume_key_scroll_ratio
                    item(
                        visible = display.enableVolumeKeyScroll,
                        headlineContent = { Text(stringResource(ratio)) },
                        supportingContent = {
                            PercentSlider(
                                title = stringResource(ratio),
                                valueRange = 0.25f..1.0f,
                                value = display.volumeKeyScrollRatio,
                                onValueChange = { change { copy(volumeKeyScrollRatio = it) } },
                            )
                        },
                    )
                    toggle(
                        R.string.setting_display_page_bounce_overscroll_title,
                        R.string.setting_display_page_bounce_overscroll_desc,
                        { display.enableBounceOverscroll },
                    ) { change { copy(enableBounceOverscroll = it) } }
                }
            }
            SettingsDetailSection.FEEDBACK -> item {
                InputGroup(R.string.setting_page_general_group_feedback) {
                    toggle(
                        R.string.setting_display_page_enable_message_generation_haptic_effect_title,
                        R.string.setting_display_page_enable_message_generation_haptic_effect_desc,
                        { display.enableMessageGenerationHapticEffect },
                    ) { change { copy(enableMessageGenerationHapticEffect = it) } }
                    item(
                        headlineContent = { Text(stringResource(R.string.setting_display_page_keep_screen_on_title)) },
                        supportingContent = { Text(stringResource(R.string.setting_display_page_keep_screen_on_desc)) },
                        trailingContent = {
                            Select(
                                modifier = Modifier.width(150.dp),
                                options = KeepScreenOnMode.entries,
                                selectedOption = display.keepScreenOnMode,
                                optionToString = { stringResource(it.screenLabel()) },
                                onOptionSelected = { change { copy(keepScreenOnMode = it) } },
                            )
                        },
                    )
                    toggle(
                        R.string.error_auto_dismiss_title,
                        R.string.error_auto_dismiss_desc,
                        { settings.errorCardAutoDismiss },
                    ) { enabled -> vm.updateSettings { it.copy(errorCardAutoDismiss = enabled) } }
                }
            }
            SettingsDetailSection.MEDIA_INPUT -> item {
                InputGroup(R.string.setting_page_general_group_input_media) {
                    toggle(
                        R.string.setting_display_page_skip_crop_image_title,
                        R.string.setting_display_page_skip_crop_image_desc,
                        { display.skipCropImage },
                    ) { change { copy(skipCropImage = it) } }
                    toggle(
                        R.string.setting_display_page_paste_long_text_as_file_title,
                        R.string.setting_display_page_paste_long_text_as_file_desc,
                        { display.pasteLongTextAsFile },
                    ) { change { copy(pasteLongTextAsFile = it) } }
                    item(
                        visible = display.pasteLongTextAsFile,
                        headlineContent = {
                            Text(stringResource(R.string.setting_display_page_paste_long_text_threshold_title))
                        },
                        supportingContent = {
                            PasteThreshold(settings.displaySetting.pasteLongTextThreshold) { limit ->
                                display = display.copy(pasteLongTextThreshold = limit)
                                vm.updateSettings { current ->
                                    val revised = current.displaySetting.copy(pasteLongTextThreshold = limit)
                                    current.copy(displaySetting = revised)
                                }
                            }
                        },
                    )
                }
            }
            else -> Unit
        }
    }
}

@Composable
private fun InputGroup(title: Int, rows: CardGroupScope.() -> Unit) {
    CardGroup(
        title = { Text(stringResource(title)) },
        modifier = Modifier.padding(horizontal = 8.dp),
        content = rows,
    )
}

private fun CardGroupScope.toggle(
    title: Int,
    description: Int,
    read: () -> Boolean,
    visible: Boolean? = null,
    write: (Boolean) -> Unit,
) {
    item(
        visible = visible,
        headlineContent = { Text(stringResource(title)) },
        supportingContent = { Text(stringResource(description)) },
        trailingContent = { Switch(checked = read(), onCheckedChange = write) },
    )
}

private fun KeepScreenOnMode.screenLabel() = when (this) {
    KeepScreenOnMode.NEVER -> R.string.setting_display_page_keep_screen_on_never
    KeepScreenOnMode.WHILE_GENERATING -> R.string.setting_display_page_keep_screen_on_while_generating
    KeepScreenOnMode.ALWAYS_IN_CHAT -> R.string.setting_display_page_keep_screen_on_always_in_chat
}

internal fun parsePasteLongTextThreshold(text: String): Int? =
    text.toIntOrNull()?.takeIf { it in 100..10000 }

@Composable
private fun PasteThreshold(saved: Int, save: (Int) -> Unit) {
    val field = rememberSyncedTextField(
        externalValue = saved.toString(),
        key = Unit,
        expectedEcho = { parsePasteLongTextThreshold(it)?.toString() ?: it },
    ) { parsePasteLongTextThreshold(it)?.let(save) }
    val digits = field.text
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        TextField(
            modifier = Modifier.width(100.dp),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            value = digits,
            isError = parsePasteLongTextThreshold(digits) == null,
            onValueChange = { field.onTextChange(it.filter(Char::isDigit)) },
        )
    }
}
