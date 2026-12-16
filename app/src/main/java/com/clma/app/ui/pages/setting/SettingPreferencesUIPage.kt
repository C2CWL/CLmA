package com.clma.app.ui.pages.setting

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import com.clma.app.ui.theme.SettingsSwitch as Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.data.datastore.LoadingIndicatorStyle
import com.clma.app.data.datastore.MAX_CHAT_LOADING_INDICATOR_PERCENT
import com.clma.app.data.datastore.MIN_CHAT_LOADING_INDICATOR_PERCENT
import com.clma.app.data.datastore.chatLoadingIndicatorSizeDp
import com.clma.app.data.datastore.effectiveLoadingIndicatorStyle
import com.clma.app.data.datastore.withLoadingIndicatorStyle
import com.clma.app.ui.components.ui.LoadingStyleIndicator
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.data.datastore.StreamingPace
import com.clma.app.data.datastore.ToolCallStyle
import com.clma.app.ui.components.message.THINKING_STEPS_VISIBLE_ALL
import com.clma.app.ui.components.message.THINKING_STEPS_VISIBLE_MAX
import com.clma.app.ui.components.message.thinkingStepsVisibleFromSlider
import com.clma.app.ui.components.message.thinkingStepsVisibleToSlider
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.components.ui.Select
import com.clma.app.ui.components.ui.SettingSlider
import com.clma.app.ui.components.ui.parseIntInRange
import com.clma.app.ui.components.ui.snapToInt
import com.clma.app.ui.theme.CustomColors
import org.koin.androidx.compose.koinViewModel
import kotlin.math.roundToInt
import androidx.compose.material3.MaterialTheme
import com.clma.app.ui.components.ui.CardGroupScope

@Composable
fun SettingPreferencesUIPage(
    vm: SettingVM = koinViewModel(),
    section: SettingsDetailSection? = null,
) {
    val nav = LocalNavController.current
    val bubble = settingsHubItems.getValue(SettingsHubItemId.CHAT_BUBBLE)
    val settings by vm.settings.collectAsStateWithLifecycle()
    var draft by remember(settings) { mutableStateOf(settings.displaySetting) }

    fun change(transform: DisplaySetting.() -> DisplaySetting) {
        val next = draft.transform()
        draft = next
        vm.updateSettings(settings.copy(displaySetting = next))
    }

    val heading = section?.titleRes ?: R.string.setting_hub_message_display
    SettingSubPageScaffold(title = stringResource(heading)) {
        when (section) {
            null -> settingsDetailLinks(Screen.SettingPreferencesUI)
            SettingsDetailSection.MESSAGE_CONTENT -> item {
                DisplayGroup(R.string.setting_page_message_display_settings) {
                    choice(
                        R.string.setting_display_page_streaming_pace_title,
                        StreamingPace.entries,
                        draft.streamingPace,
                        { Text(stringResource(R.string.setting_display_page_streaming_pace_desc)) },
                        120.dp,
                        ::paceName,
                    ) { change { copy(streamingPace = it) } }
                    displaySwitch(
                        R.string.setting_display_page_show_user_avatar_title,
                        R.string.setting_display_page_show_user_avatar_desc,
                        draft.showUserAvatar,
                    ) { change { copy(showUserAvatar = it) } }
                    item(
                        onClick = { nav.navigate(Screen.SettingChatBubble) },
                        headlineContent = { Text(stringResource(bubble.titleRes)) },
                        supportingContent = { Text(stringResource(requireNotNull(bubble.descriptionRes))) },
                    )
                    displaySwitch(
                        R.string.setting_display_page_chat_list_model_icon_title,
                        R.string.setting_display_page_chat_list_model_icon_desc,
                        draft.showModelIcon,
                    ) { change { copy(showModelIcon = it) } }
                    displaySwitch(
                        R.string.setting_display_page_show_model_name_title,
                        R.string.setting_display_page_show_model_name_desc,
                        draft.showModelName,
                    ) { change { copy(showModelName = it) } }
                    displaySwitch(
                        R.string.setting_display_page_show_datetime_in_message_title,
                        R.string.setting_display_page_show_datetime_in_message_desc,
                        draft.showDateTimeInMessage,
                    ) { change { copy(showDateTimeInMessage = it) } }
                    displaySwitch(
                        R.string.setting_display_page_show_message_end_time_title,
                        R.string.setting_display_page_show_message_end_time_desc,
                        draft.showMessageEndTime, visible = draft.showDateTimeInMessage,
                    ) { change { copy(showMessageEndTime = it) } }
                    displaySwitch(
                        R.string.setting_display_page_show_token_usage_title,
                        R.string.setting_display_page_show_token_usage_desc,
                        draft.showTokenUsage,
                    ) { change { copy(showTokenUsage = it) } }
                }
            }
            SettingsDetailSection.THINKING_TOOLS -> {
                item {
                    DisplayGroup(R.string.setting_page_thinking_tools_settings) {
                        displaySwitch(
                            R.string.setting_display_page_show_thinking_content_title,
                            R.string.setting_display_page_show_thinking_content_desc,
                            draft.showThinkingContent,
                        ) { change { copy(showThinkingContent = it) } }
                        displaySwitch(
                            R.string.setting_display_page_auto_collapse_thinking_title,
                            R.string.setting_display_page_auto_collapse_thinking_desc,
                            draft.autoCloseThinking,
                        ) { change { copy(autoCloseThinking = it) } }
                        choice(
                            R.string.setting_display_page_fold_process_narration_title,
                            ProcessNarrationMode.entries,
                            ProcessNarrationMode.entries.first { it.fold == draft.foldProcessNarration },
                            { Text(stringResource(R.string.setting_display_page_fold_process_narration_desc)) },
                            150.dp,
                            { it.label },
                        ) { change { copy(foldProcessNarration = it.fold) } }
                        item(
                            headlineContent = { Text(stringResource(R.string.setting_display_page_thinking_steps_visible_title)) },
                            supportingContent = {
                                ThinkingLimit(draft.thinkingStepsVisibleCount) {
                                    change { copy(thinkingStepsVisibleCount = it) }
                                }
                            },
                        )
                        item(
                            headlineContent = { Text(stringResource(R.string.setting_display_page_tool_call_style_title)) },
                            supportingContent = {
                                ToolStyles(draft.toolCallStyle) { change { copy(toolCallStyle = it) } }
                            },
                        )
                    }
                }
                item("chat_loading_indicator") {
                    DisplayGroup(R.string.setting_hub_subsection_loading_indicator) {
                        choice(
                            R.string.setting_display_page_loading_indicator_style_title,
                            LoadingIndicatorStyle.entries,
                            draft.effectiveLoadingIndicatorStyle,
                            { IndicatorSample(draft) },
                            150.dp,
                            ::indicatorName,
                        ) { change { withLoadingIndicatorStyle(it) } }
                        item(
                            headlineContent = { Text(stringResource(R.string.setting_display_page_loading_indicator_size_title)) },
                            supportingContent = {
                                IndicatorSize(draft.loadingIndicatorSizePercent) { percent ->
                                    if (draft.loadingIndicatorSizePercent != percent) {
                                        change { copy(loadingIndicatorSizePercent = percent) }
                                    }
                                }
                            },
                        )
                        displaySwitch(
                            R.string.setting_display_page_loading_indicator_center_title,
                            R.string.setting_display_page_loading_indicator_center_desc,
                            draft.loadingIndicatorCentered,
                        ) { change { copy(loadingIndicatorCentered = it) } }
                    }
                }
            }
            SettingsDetailSection.CODE_DISPLAY -> item {
                DisplayGroup(R.string.setting_page_code_display_settings) {
                    displaySwitch(
                        R.string.setting_display_page_code_block_auto_wrap_title,
                        R.string.setting_display_page_code_block_auto_wrap_desc,
                        draft.codeBlockAutoWrap,
                    ) { change { copy(codeBlockAutoWrap = it) } }
                    displaySwitch(
                        R.string.setting_display_page_code_block_auto_collapse_title,
                        R.string.setting_display_page_code_block_auto_collapse_desc,
                        draft.codeBlockAutoCollapse,
                    ) { change { copy(codeBlockAutoCollapse = it) } }
                    displaySwitch(
                        R.string.setting_display_page_show_line_numbers_title,
                        R.string.setting_display_page_show_line_numbers_desc,
                        draft.showLineNumbers,
                    ) { change { copy(showLineNumbers = it) } }
                }
            }
            else -> Unit
        }
    }
}

@Composable
private fun DisplayGroup(title: Int, rows: CardGroupScope.() -> Unit) {
    CardGroup(
        title = { Text(stringResource(title)) },
        modifier = Modifier.padding(horizontal = 8.dp),
        content = rows,
    )
}

private fun CardGroupScope.displaySwitch(
    title: Int,
    description: Int,
    checked: Boolean,
    visible: Boolean? = null,
    save: (Boolean) -> Unit,
) {
    item(
        visible = visible,
        headlineContent = { Text(stringResource(title)) },
        supportingContent = { Text(stringResource(description)) },
        trailingContent = { Switch(checked = checked, onCheckedChange = save) },
    )
}

private enum class ProcessNarrationMode(val fold: Boolean, val label: Int) {
    FOLD_INTO_THINKING(true, R.string.setting_display_page_fold_process_narration_mode_fold),
    SHOW_AS_MESSAGE(false, R.string.setting_display_page_fold_process_narration_mode_expose),
}

private fun paceName(pace: StreamingPace) = when (pace) {
    StreamingPace.IMMEDIATE -> R.string.setting_display_page_streaming_pace_immediate
    StreamingPace.BALANCED -> R.string.setting_display_page_streaming_pace_balanced
    StreamingPace.SAVER -> R.string.setting_display_page_streaming_pace_saver
}

private fun indicatorName(style: LoadingIndicatorStyle) = when (style) {
    LoadingIndicatorStyle.APP_ICON -> R.string.setting_display_page_loading_indicator_style_app_icon
    LoadingIndicatorStyle.ATOM_DOTS -> R.string.setting_display_page_loading_indicator_style_atom_dots
    LoadingIndicatorStyle.TWIN_ORBIT -> R.string.setting_display_page_loading_indicator_style_twin_orbit
    LoadingIndicatorStyle.INK_FLOW -> R.string.setting_display_page_loading_indicator_style_ink_flow
    LoadingIndicatorStyle.ARC_MEET -> R.string.setting_display_page_loading_indicator_style_arc_meet
    LoadingIndicatorStyle.GLINT_SWEEP -> R.string.setting_display_page_loading_indicator_style_glint_sweep
    LoadingIndicatorStyle.STATIC -> R.string.setting_display_page_loading_indicator_style_static
}

private fun <T> CardGroupScope.choice(
    title: Int,
    options: List<T>,
    current: T,
    description: @Composable () -> Unit,
    width: Dp,
    label: (T) -> Int,
    save: (T) -> Unit,
) {
    item(
        headlineContent = { Text(stringResource(title)) },
        supportingContent = description,
        trailingContent = {
            Select(
                modifier = Modifier.width(width),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                containerColor = CustomColors.listItemColors.containerColor,
                options = options,
                optionToString = { stringResource(label(it)) },
                selectedOption = current,
                onOptionSelected = save,
            )
        },
    )
}

@Composable
private fun ToolStyles(current: ToolCallStyle, choose: (ToolCallStyle) -> Unit) {
    Column {
        Text(stringResource(R.string.setting_display_page_tool_call_style_desc))
        OptionPreviewRow(
            selected = current,
            options = ToolCallStyle.entries,
            preview = { ToolCallStylePreview(it) },
            onSelect = choose,
            label = { style ->
                val name = when (style) {
                    ToolCallStyle.CLASSIC -> R.string.setting_display_page_tool_call_style_classic
                    ToolCallStyle.CAPSULE -> R.string.setting_display_page_tool_call_style_capsule
                }
                stringResource(name)
            },
        )
    }
}

@Composable
private fun ThinkingLimit(count: Int, save: (Int) -> Unit) {
    Column {
        Text(stringResource(R.string.setting_display_page_thinking_steps_visible_desc))
        val all = stringResource(R.string.setting_display_page_thinking_steps_visible_all)
        val limit = THINKING_STEPS_VISIBLE_MAX
        val bounds = 0f..(limit + 1).toFloat()
        SettingSlider(
            title = stringResource(R.string.setting_display_page_thinking_steps_visible_title),
            valueRange = bounds,
            value = thinkingStepsVisibleToSlider(count).toFloat(),
            rangeHint = "0 – $limit / $all",
            snap = { snapToInt(it, bounds) },
            parseInput = {
                val input = it.trim()
                if (all.equals(input, ignoreCase = true)) bounds.endInclusive else parseIntInRange(input, bounds)
            },
            valueLabel = {
                when (val steps = thinkingStepsVisibleFromSlider(it.roundToInt())) {
                    THINKING_STEPS_VISIBLE_ALL -> all
                    else -> steps.coerceIn(0, limit).toString()
                }
            },
            onValueChange = { save(thinkingStepsVisibleFromSlider(it.roundToInt())) },
        )
    }
}

@Composable
private fun IndicatorSample(display: DisplaySetting) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.setting_display_page_loading_indicator_style_desc))
        val position = if (display.loadingIndicatorCentered) Alignment.Center else Alignment.CenterStart
        Box(Modifier.fillMaxWidth(), contentAlignment = position) {
            val style = display.effectiveLoadingIndicatorStyle
            val size = chatLoadingIndicatorSizeDp(style, display.loadingIndicatorSizePercent)
            LoadingStyleIndicator(style = style, modifier = Modifier.size(size.dp))
        }
    }
}

@Composable
private fun IndicatorSize(percent: Int, save: (Int) -> Unit) {
    val min = MIN_CHAT_LOADING_INDICATOR_PERCENT
    val max = MAX_CHAT_LOADING_INDICATOR_PERCENT
    val bounds = min.toFloat()..max.toFloat()
    SettingSlider(
        title = stringResource(R.string.setting_display_page_loading_indicator_size_title),
        valueRange = bounds,
        value = percent.toFloat().coerceIn(bounds),
        rangeHint = "$min–$max%",
        snap = { snapToInt(it, bounds) },
        parseInput = { parseIntInRange(it, bounds) },
        valueLabel = { "${it.roundToInt()}%" },
        onValueChange = { save(it.roundToInt()) },
    )
}
