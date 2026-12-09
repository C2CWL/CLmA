package com.clma.app.ui.pages.setting

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.clma.app.ui.theme.SettingsSwitch as Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Tick01
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.data.datastore.LoadingIndicatorStyle
import com.clma.app.data.datastore.MAX_CHAT_LOADING_INDICATOR_PERCENT
import com.clma.app.data.datastore.MIN_CHAT_LOADING_INDICATOR_PERCENT
import com.clma.app.data.datastore.chatLoadingIndicatorSizeDp
import com.clma.app.data.datastore.PopupMenuStyle
import com.clma.app.data.datastore.effectiveLoadingIndicatorStyle
import com.clma.app.data.datastore.withLoadingIndicatorStyle
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.ui.LoadingStyleIndicator
import com.clma.app.ui.components.ui.Select
import com.clma.app.ui.components.ui.SettingSlider
import com.clma.app.ui.components.ui.parseIntInRange
import com.clma.app.ui.components.ui.snapToInt
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.theme.CustomColors
import com.clma.app.ui.theme.LocalDarkMode
import com.clma.app.ui.theme.SettingsDesign
import com.clma.app.ui.theme.STARTUP_CUSTOM_MAX_MS
import com.clma.app.ui.theme.STARTUP_CUSTOM_MIN_MS
import com.clma.app.ui.theme.StartupMotion
import com.clma.app.ui.theme.StartupPace
import com.clma.app.ui.theme.readStartupCustomMs
import com.clma.app.ui.theme.readStartupPace
import com.clma.app.ui.theme.saveStartupCustomMs
import com.clma.app.ui.theme.saveStartupPace
import com.clma.app.ui.theme.readStartupMotion
import com.clma.app.ui.theme.saveStartupMotion
import com.clma.app.ui.theme.VisualStyle
import com.clma.app.ui.theme.findPresetTheme
import com.clma.app.utils.AppIconStyle
import com.clma.app.utils.applyAppIcon
import com.clma.app.utils.currentAppIcon
import org.koin.androidx.compose.koinViewModel
import java.text.NumberFormat
import kotlin.math.roundToInt

/**
 * 视觉风格 (route kept as [Screen.SettingPreferencesTheme] so old deep links still land here):
 * the Claude / Gemini palette cards, dynamic colour, the preset / custom theme page, and the
 * 「界面细节」 rows that change how the app looks (popup menus, loading animation, input-bar blur,
 * launcher icon). Colour mode moved to its own page ([SettingColorModePage]).
 */
@Composable
fun SettingPreferencesThemePage(
    vm: SettingVM = koinViewModel(),
    section: SettingsDetailSection? = null,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var displaySetting by remember(settings) { mutableStateOf(settings.displaySetting) }
    val navController = LocalNavController.current
    val context = LocalContext.current
    var appIcon by remember(context) { mutableStateOf(currentAppIcon(context)) }
    var startupMotion by remember(context) { mutableStateOf(context.readStartupMotion()) }
    var startupPace by remember(context) { mutableStateOf(context.readStartupPace()) }
    var startupCustomMs by remember(context) { mutableStateOf(context.readStartupCustomMs()) }
    val currentStyle = VisualStyle.current(settings.themeId, settings.dynamicColor || settings.randomThemeColor)

    fun updateDisplaySetting(setting: DisplaySetting) {
        displaySetting = setting
        vm.updateSettings(settings.copy(displaySetting = setting))
    }

    SettingSubPageScaffold(title = stringResource(section?.titleRes ?: R.string.setting_visual_style_title)) {
        if (section == null) settingsDetailLinks(Screen.SettingPreferencesTheme)
        if (section == SettingsDetailSection.PALETTE) item {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.setting_visual_style_section_palette),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    VisualStyle.selectable.forEach { style ->
                        PaletteCard(
                            style = style,
                            selected = style == currentStyle,
                            onClick = {
                                style.themeId?.let { themeId ->
                                    // Same rule as #38: a palette is a preset theme, and dynamic
                                    // colour would hide it, so picking one turns dynamic colour off.
                                    vm.updateSettings { it.copy(themeId = themeId, dynamicColor = false, randomThemeColor = false) }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.setting_visual_style_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
            }
        }

        if (section == SettingsDetailSection.PALETTE) item {
            CardGroup {
                item(
                    headlineContent = { Text(stringResource(R.string.setting_page_dynamic_color)) },
                    supportingContent = { Text(stringResource(R.string.setting_page_dynamic_color_desc)) },
                    trailingContent = {
                        Switch(
                            checked = settings.dynamicColor && !settings.randomThemeColor,
                            onCheckedChange = { checked ->
                                vm.updateSettings { it.copy(dynamicColor = checked, randomThemeColor = false) }
                            },
                        )
                    },
                )
                item(
                    headlineContent = { Text(stringResource(R.string.setting_page_random_theme_color)) },
                    supportingContent = { Text(stringResource(R.string.setting_page_random_theme_color_desc)) },
                    trailingContent = {
                        Switch(
                            checked = settings.randomThemeColor,
                            onCheckedChange = { checked -> vm.updateSettings { it.copy(randomThemeColor = checked) } },
                        )
                    },
                )
                item(
                    onClick = { navController.navigate(Screen.SettingTheme) },
                    headlineContent = { Text(stringResource(R.string.setting_page_theme_setting)) },
                    supportingContent = { Text(stringResource(R.string.setting_page_theme_setting_desc)) },
                    trailingContent = { Icon(HugeIcons.ArrowRight01, contentDescription = null) },
                )
            }
        }

        if (section == SettingsDetailSection.INTERFACE_EFFECTS) item {
            CardGroup(
                title = { Text(stringResource(R.string.setting_visual_style_section_details)) },
            ) {
                item(
                    headlineContent = { Text(stringResource(R.string.setting_display_page_popup_menu_style_title)) },
                    supportingContent = { Text(stringResource(R.string.setting_display_page_popup_menu_style_desc)) },
                    trailingContent = {
                        Select(
                            options = PopupMenuStyle.entries,
                            selectedOption = displaySetting.popupMenuStyle,
                            onOptionSelected = {
                                updateDisplaySetting(displaySetting.copy(popupMenuStyle = it))
                            },
                            optionToString = {
                                stringResource(
                                    when (it) {
                                        PopupMenuStyle.CLASSIC -> R.string.setting_display_page_popup_menu_style_classic
                                        PopupMenuStyle.EXPRESSIVE -> R.string.setting_display_page_popup_menu_style_expressive
                                    }
                                )
                            },
                            containerColor = CustomColors.listItemColors.containerColor,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.width(150.dp),
                        )
                    },
                )
                item(
                    headlineContent = { Text(stringResource(R.string.setting_display_page_loading_indicator_style_title)) },
                    supportingContent = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.setting_display_page_loading_indicator_style_desc))
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = if (displaySetting.loadingIndicatorCentered) {
                                    Alignment.Center
                                } else {
                                    Alignment.CenterStart
                                },
                            ) {
                                LoadingStyleIndicator(
                                    style = displaySetting.effectiveLoadingIndicatorStyle,
                                    modifier = Modifier.size(
                                        chatLoadingIndicatorSizeDp(
                                            displaySetting.effectiveLoadingIndicatorStyle,
                                            displaySetting.loadingIndicatorSizePercent,
                                        ).dp,
                                    ),
                                )
                            }
                        }
                    },
                    trailingContent = {
                        Select(
                            options = LoadingIndicatorStyle.entries,
                            selectedOption = displaySetting.effectiveLoadingIndicatorStyle,
                            onOptionSelected = {
                                updateDisplaySetting(displaySetting.withLoadingIndicatorStyle(it))
                            },
                            optionToString = {
                                stringResource(
                                    when (it) {
                                        LoadingIndicatorStyle.APP_ICON -> R.string.setting_display_page_loading_indicator_style_app_icon
                                        LoadingIndicatorStyle.ATOM_DOTS -> R.string.setting_display_page_loading_indicator_style_atom_dots
                                        LoadingIndicatorStyle.TWIN_ORBIT -> R.string.setting_display_page_loading_indicator_style_twin_orbit
                                        LoadingIndicatorStyle.INK_FLOW -> R.string.setting_display_page_loading_indicator_style_ink_flow
                                        LoadingIndicatorStyle.ARC_MEET -> R.string.setting_display_page_loading_indicator_style_arc_meet
                                        LoadingIndicatorStyle.GLINT_SWEEP -> R.string.setting_display_page_loading_indicator_style_glint_sweep
                                        LoadingIndicatorStyle.STATIC -> R.string.setting_display_page_loading_indicator_style_static
                                    }
                                )
                            },
                            containerColor = CustomColors.listItemColors.containerColor,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.width(150.dp),
                        )
                    },
                )
                item(
                    headlineContent = { Text(stringResource(R.string.setting_display_page_loading_indicator_size_title)) },
                    supportingContent = {
                        val range = MIN_CHAT_LOADING_INDICATOR_PERCENT.toFloat()..MAX_CHAT_LOADING_INDICATOR_PERCENT.toFloat()
                        val title = stringResource(R.string.setting_display_page_loading_indicator_size_title)
                        SettingSlider(
                            value = displaySetting.loadingIndicatorSizePercent.toFloat().coerceIn(range),
                            onValueChange = { value ->
                                val percent = value.roundToInt()
                                if (percent != displaySetting.loadingIndicatorSizePercent) {
                                    updateDisplaySetting(displaySetting.copy(loadingIndicatorSizePercent = percent))
                                }
                            },
                            valueRange = range,
                            title = title,
                            valueLabel = { "${it.roundToInt()}%" },
                            parseInput = { parseIntInRange(it, range) },
                            snap = { snapToInt(it, range) },
                            rangeHint = "$MIN_CHAT_LOADING_INDICATOR_PERCENT–$MAX_CHAT_LOADING_INDICATOR_PERCENT%",
                        )
                    },
                )
                item(
                    headlineContent = { Text(stringResource(R.string.setting_display_page_loading_indicator_center_title)) },
                    supportingContent = {
                        Text(stringResource(R.string.setting_display_page_loading_indicator_center_desc))
                    },
                    trailingContent = {
                        Switch(
                            checked = displaySetting.loadingIndicatorCentered,
                            onCheckedChange = { updateDisplaySetting(displaySetting.copy(loadingIndicatorCentered = it)) },
                        )
                    },
                )
                item(
                    headlineContent = { Text(stringResource(R.string.setting_display_page_enable_blur_effect_title)) },
                    supportingContent = { Text(stringResource(R.string.setting_display_page_enable_blur_effect_desc)) },
                    trailingContent = {
                        Switch(
                            checked = displaySetting.enableBlurEffect,
                            onCheckedChange = {
                                updateDisplaySetting(displaySetting.copy(enableBlurEffect = it))
                            },
                        )
                    },
                )
            }
        }

        if (section == SettingsDetailSection.STARTUP_IDENTITY) item {
            CardGroup {
                item(
                    headlineContent = { Text(stringResource(R.string.setting_startup_motion_title)) },
                    supportingContent = { Text(stringResource(R.string.setting_startup_motion_desc)) },
                    trailingContent = {
                        Select(
                            options = StartupMotion.entries,
                            selectedOption = startupMotion,
                            onOptionSelected = { motion ->
                                context.saveStartupMotion(motion)
                                startupMotion = motion
                            },
                            optionToString = {
                                stringResource(
                                    when (it) {
                                        StartupMotion.SYSTEM -> R.string.setting_startup_motion_system
                                        StartupMotion.SILK -> R.string.setting_startup_motion_silk
                                        StartupMotion.ORBIT -> R.string.setting_startup_motion_orbit
                                        StartupMotion.OBSIDIAN -> R.string.setting_startup_motion_obsidian
                                        StartupMotion.OFF -> R.string.setting_startup_motion_off
                                    },
                                )
                            },
                            containerColor = CustomColors.listItemColors.containerColor,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.width(150.dp),
                        )
                    },
                )
                item(
                    headlineContent = { Text(stringResource(R.string.setting_startup_pace_title)) },
                    supportingContent = { Text(stringResource(R.string.setting_startup_pace_desc)) },
                    trailingContent = {
                        Select(
                            options = StartupPace.entries,
                            selectedOption = startupPace,
                            onOptionSelected = { pace ->
                                context.saveStartupPace(pace)
                                startupPace = pace
                            },
                            optionToString = { pace ->
                                val name = stringResource(
                                    when (pace) {
                                        StartupPace.FAST -> R.string.setting_startup_pace_fast
                                        StartupPace.STANDARD -> R.string.setting_startup_pace_standard
                                        StartupPace.SLOW -> R.string.setting_startup_pace_slow
                                        StartupPace.CUSTOM -> R.string.setting_startup_pace_custom
                                        StartupPace.OFF -> R.string.setting_startup_motion_off
                                    },
                                )
                                if (pace.usePlatformExit(startupMotion)) {
                                    stringResource(R.string.setting_startup_pace_system_display, name)
                                } else {
                                    val duration = pace.durationMs(startupMotion, startupCustomMs, animationsEnabled = true)
                                    val seconds = NumberFormat.getNumberInstance().apply {
                                        minimumFractionDigits = 1
                                        maximumFractionDigits = 3
                                    }.format(duration / 1000.0)
                                    stringResource(R.string.setting_startup_pace_seconds_display, name, seconds)
                                }
                            },
                            containerColor = CustomColors.listItemColors.containerColor,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.width(150.dp),
                        )
                    },
                )
                item(
                    visible = startupPace == StartupPace.CUSTOM,
                    headlineContent = { Text(stringResource(R.string.setting_startup_custom_title)) },
                    supportingContent = {
                        val range = STARTUP_CUSTOM_MIN_MS.toFloat()..STARTUP_CUSTOM_MAX_MS.toFloat()
                        val title = stringResource(R.string.setting_startup_custom_title)
                        val unit = stringResource(R.string.setting_startup_custom_unit)
                        SettingSlider(
                            value = startupCustomMs.toFloat(),
                            onValueChange = { value ->
                                startupCustomMs = value.roundToInt()
                                context.saveStartupCustomMs(startupCustomMs)
                            },
                            valueRange = range,
                            title = title,
                            valueLabel = { "${it.roundToInt()} $unit" },
                            parseInput = { parseIntInRange(it, range) },
                            snap = { snapToInt(it, range) },
                            rangeHint = "$STARTUP_CUSTOM_MIN_MS–$STARTUP_CUSTOM_MAX_MS $unit",
                        )
                    },
                )
                item(
                    headlineContent = { Text(stringResource(R.string.setting_display_page_app_icon_title)) },
                    supportingContent = { Text(stringResource(R.string.setting_display_page_app_icon_desc)) },
                    trailingContent = {
                        Select(
                            options = AppIconStyle.entries,
                            selectedOption = appIcon,
                            onOptionSelected = { style ->
                                if (applyAppIcon(context, style)) {
                                    appIcon = style
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.setting_display_page_app_icon_applied),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                            optionToString = {
                                stringResource(
                                    when (it) {
                                        AppIconStyle.DEFAULT -> R.string.setting_display_page_app_icon_default
                                        AppIconStyle.RING -> R.string.setting_display_page_app_icon_ring
                                    }
                                )
                            },
                            containerColor = CustomColors.listItemColors.containerColor,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.width(150.dp),
                        )
                    },
                )
            }
        }
    }
}

/**
 * One palette: four swatches taken from the preset's own colour scheme (light or dark, matching
 * the current mode), its name and a one-line description. The selected card gets a primary border.
 */
@Composable
private fun PaletteCard(
    style: VisualStyle,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val themeId = style.themeId ?: return
    val scheme = findPresetTheme(themeId).getColorScheme(LocalDarkMode.current)
    val shape = SettingsDesign.CardShape
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Surface(
        shape = shape,
        color = SettingsDesign.card(),
        modifier = modifier
            .clip(shape)
            .border(if (selected) 2.dp else 1.dp, borderColor, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(scheme.background, scheme.surfaceContainer, scheme.primary, scheme.onSurface).forEach { swatch ->
                    Spacer(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(swatch)
                            .border(1.dp, Color.Black.copy(alpha = 0.08f), CircleShape),
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(style.nameRes),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (selected) {
                    Icon(
                        HugeIcons.Tick01,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(start = 4.dp)
                            .size(16.dp),
                    )
                }
            }
            Text(
                text = stringResource(
                    when (style) {
                        VisualStyle.GEMINI -> R.string.setting_visual_style_palette_gemini_desc
                        else -> R.string.setting_visual_style_palette_claude_desc
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
