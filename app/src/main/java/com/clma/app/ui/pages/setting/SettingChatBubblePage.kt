package com.clma.app.ui.pages.setting

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.data.datastore.AssistantBubbleMode
import com.clma.app.data.datastore.AssistantBubbleStyle
import com.clma.app.data.datastore.BubbleRoleStyle
import com.clma.app.data.datastore.ChatBubbleSetting
import com.clma.app.data.datastore.WallpaperPlateMode
import com.clma.app.data.datastore.withRecentColor
import com.clma.app.ui.components.message.BubbleRole
import com.clma.app.ui.components.message.resolveBubbleStyle
import com.clma.app.ui.components.ui.AppSettingsSlider
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.ui.CardGroupScope
import com.clma.app.ui.pages.chat.PHOTO_TEXT_PLATE_ALPHA
import com.clma.app.ui.theme.LocalDarkMode
import com.clma.app.ui.theme.SettingsSwitch
import com.clma.app.ui.theme.SettingsTopBar
import com.clma.app.ui.theme.appColorScheme
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import top.yukonga.miuix.kmp.basic.Scaffold
import kotlin.math.roundToInt

internal val AssistantBubbleMode.labelRes: Int
    get() = when (this) {
        AssistantBubbleMode.FOLLOW_LAYOUT -> R.string.chat_bubble_follow
        AssistantBubbleMode.ALWAYS -> R.string.chat_bubble_always
        AssistantBubbleMode.NEVER -> R.string.chat_bubble_never
    }

@Composable
fun SettingChatBubblePage(vm: SettingVM = koinViewModel()) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    if (settings.init) return
    val display = settings.displaySetting
    var draft by remember { mutableStateOf(display.chatBubble) }
    var saved by remember { mutableStateOf(draft) }
    var picker by remember { mutableStateOf<BubblePickerRequest?>(null) }
    // Picker drags update the preview only. Even on disposal, flush just the last confirmed edit.
    fun save() {
        val value = picker?.original ?: draft
        if (value == saved) return
        saved = value
        vm.updateSettings { current ->
            current.copy(displaySetting = current.displaySetting.copy(chatBubble = value))
        }
    }
    LaunchedEffect(picker?.original ?: draft) {
        delay(200)
        save()
    }
    DisposableEffect(vm) { onDispose { save() } }

    val initialDark = LocalDarkMode.current
    var dark by rememberSaveable { mutableStateOf(initialDark) }
    var role by rememberSaveable { mutableStateOf(BubbleRole.ASSISTANT) }
    val colors = appColorScheme(settings, dark)
    val preview = display.copy(chatBubble = draft)
    val theme = if (dark) draft.dark else draft.light
    val style = when (role) {
        BubbleRole.USER -> theme.user
        BubbleRole.ASSISTANT -> theme.assistant
        BubbleRole.THINKING -> theme.thinking
    }
    fun update(value: BubbleRoleStyle) {
        val next = when (role) {
            BubbleRole.USER -> theme.copy(user = value)
            BubbleRole.ASSISTANT -> theme.copy(assistant = value)
            BubbleRole.THINKING -> theme.copy(thinking = value)
        }
        draft = if (dark) draft.copy(dark = next) else draft.copy(light = next)
    }

    val roles = listOf(R.string.chat_bubble_user, R.string.chat_bubble_assistant, R.string.chat_bubble_thinking)
    fun CardGroupScope.bubbleColor(
        title: Int, value: Long?, fallback: Color, opacity: Float? = null,
        change: (Long?, Float?) -> Unit,
    ) {
        val color = value?.let { Color(it.toInt()) } ?: fallback.copy(alpha = 1f)
        item(
            onClick = {
                val target = if (title == R.string.chat_bubble_plate_color) R.string.chat_bubble_plate else roles[role.ordinal]
                picker = BubblePickerRequest(draft, target, title, color, opacity?.coerceIn(0f, 1f), change)
            },
            headlineContent = { Text(stringResource(title)) },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(24.dp).background(color, CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
                    Column {
                        Text(formatBubbleHex(color.toArgb().toLong()))
                        if (value == null) {
                            Text(stringResource(R.string.chat_bubble_default), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            },
        )
    }

    picker?.let { request ->
        BubbleColorPickerSheet(
            request, dark, colors,
            onCancel = {
                draft = request.original
                picker = null
            },
            onConfirm = { color, alpha ->
                request.change(color, alpha)
                if (color != null) draft = draft.withRecentColor(color)
                picker = null
            },
        )
    }

    Scaffold(
        topBar = {
            SettingsTopBar(
                title = { Text(stringResource(R.string.chat_bubble_title)) },
                navigationIcon = { SettingsBackButton() },
                actions = {
                    TextButton(onClick = {
                        draft = ChatBubbleSetting(customPresets = draft.customPresets, recentColors = draft.recentColors)
                    }) {
                        Text(stringResource(R.string.chat_bubble_reset))
                    }
                },
            )
        },
        containerColor = settingsPageContainerColor(),
    ) { insets ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(insets).padding(horizontal = 12.dp)) {
            val previewLimit = maxHeight * 0.46f
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.heightIn(max = previewLimit)) {
                    ChatBubblePreview(preview, dark, colors)
                }
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BubblePresetRow(preview, dark, colors) { draft = it }
                    BubbleSegments(
                        roles,
                        role.ordinal,
                    ) { role = BubbleRole.entries[it] }
                    BubbleSegments(listOf(R.string.chat_bubble_light, R.string.chat_bubble_dark), if (dark) 1 else 0) {
                        dark = it == 1
                    }
                    if (role == BubbleRole.ASSISTANT) {
                        CardGroup {
                            item(
                                headlineContent = { Text(stringResource(R.string.chat_bubble_mode)) },
                                supportingContent = {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        BubbleSegments(AssistantBubbleMode.entries.map { it.labelRes }, draft.assistantBubbleMode.ordinal) {
                                            draft = draft.copy(assistantBubbleMode = AssistantBubbleMode.entries[it])
                                        }
                                        Text(stringResource(R.string.chat_bubble_mode_hint))
                                    }
                                },
                            )
                            item(
                                headlineContent = { Text(stringResource(R.string.chat_bubble_style)) },
                                supportingContent = {
                                    Column {
                                        BubbleSegments(listOf(R.string.chat_bubble_solid, R.string.chat_bubble_frost), draft.assistantBubbleStyle.ordinal) {
                                            draft = draft.copy(assistantBubbleStyle = AssistantBubbleStyle.entries[it])
                                        }
                                        if (draft.assistantBubbleStyle == AssistantBubbleStyle.FROSTED) {
                                            Text(stringResource(R.string.chat_bubble_frost_hint))
                                        }
                                    }
                                },
                            )
                            item(
                                headlineContent = { Text(stringResource(R.string.chat_bubble_fit)) },
                                trailingContent = {
                                    SettingsSwitch(
                                        checked = draft.assistantFitContent,
                                        onCheckedChange = { draft = draft.copy(assistantFitContent = it) },
                                        enabled = draft.assistantBubbleMode == AssistantBubbleMode.ALWAYS,
                                    )
                                },
                            )
                        }
                    }
                    if (role != BubbleRole.USER) {
                        CardGroup {
                            item(
                                headlineContent = { Text(stringResource(R.string.chat_bubble_link)) },
                                trailingContent = {
                                    SettingsSwitch(draft.thinkingFollowsAssistant, { draft = draft.copy(thinkingFollowsAssistant = it) })
                                },
                            )
                        }
                    }
                    if (role != BubbleRole.THINKING || !draft.thinkingFollowsAssistant) {
                        val resolved = resolveBubbleStyle(preview, dark, role, colors)
                        key(role, dark) {
                            CardGroup(title = { Text(stringResource(R.string.chat_bubble_appearance)) }) {
                                bubbleColor(R.string.chat_bubble_background, style.backgroundColor, resolved.background, style.opacity ?: display.bubbleOpacity) { color, alpha ->
                                    update(style.copy(backgroundColor = color, opacity = alpha))
                                }
                                amount(R.string.chat_bubble_opacity, style.opacity, display.bubbleOpacity) { update(style.copy(opacity = it)) }
                                if (role == BubbleRole.ASSISTANT && draft.assistantBubbleStyle == AssistantBubbleStyle.FROSTED) {
                                    amount(R.string.chat_bubble_blur, style.blur, 14f, 40f) { update(style.copy(blur = it)) }
                                }
                                bubbleColor(R.string.chat_bubble_border, style.borderColor, colors.outline, style.borderOpacity ?: 1f) { color, alpha ->
                                    update(style.copy(borderColor = color, borderOpacity = alpha))
                                }
                                amount(R.string.chat_bubble_border_alpha, style.borderOpacity, 1f) { update(style.copy(borderOpacity = it)) }
                                amount(R.string.chat_bubble_width, style.borderWidth, 0f, 8f) { update(style.copy(borderWidth = it)) }
                                amount(R.string.chat_bubble_radius, style.cornerRadius, resolved.defaultRadius.value, 48f) { update(style.copy(cornerRadius = it)) }
                                amount(R.string.chat_bubble_padding, style.padding, resolved.defaultHorizontalPadding.value, 32f) { update(style.copy(padding = it)) }
                                bubbleColor(R.string.chat_bubble_text, style.textColor, colors.onSurface) { color, _ -> update(style.copy(textColor = color)) }
                                amount(R.string.chat_bubble_scale, style.textScale, 1f, min = 0.5f) { update(style.copy(textScale = it)) }
                            }
                        }
                    }
                    CardGroup {
                        item(
                            headlineContent = { Text(stringResource(R.string.chat_bubble_plate)) },
                            supportingContent = {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    BubbleSegments(
                                        listOf(R.string.chat_bubble_auto, R.string.chat_bubble_custom, R.string.chat_bubble_off),
                                        draft.wallpaperPlateMode.ordinal,
                                    ) { draft = draft.copy(wallpaperPlateMode = WallpaperPlateMode.entries[it]) }
                                    Text(stringResource(R.string.chat_bubble_plate_hint))
                                }
                            },
                        )
                        if (draft.wallpaperPlateMode == WallpaperPlateMode.CUSTOM) {
                            bubbleColor(R.string.chat_bubble_plate_color, draft.plateColor, colors.surface, draft.plateOpacity ?: PHOTO_TEXT_PLATE_ALPHA) { color, alpha ->
                                draft = draft.copy(plateColor = color, plateOpacity = alpha)
                            }
                            amount(R.string.chat_bubble_plate_alpha, draft.plateOpacity, PHOTO_TEXT_PLATE_ALPHA) { draft = draft.copy(plateOpacity = it) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BubbleSegments(labels: List<Int>, selected: Int, choose: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Row(Modifier.fillMaxWidth().background(colors.surfaceContainerHigh, shape).padding(3.dp)) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            Box(
                Modifier.weight(1f).clip(shape)
                    .background(if (active) colors.primary else Color.Transparent)
                    .selectable(active, role = Role.Tab) { choose(index) }
                    .heightIn(min = 40.dp).padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(label),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) colors.onPrimary else colors.onSurface,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private fun CardGroupScope.amount(
    title: Int,
    value: Float?,
    fallback: Float,
    maxDp: Float? = null,
    min: Float = 0f,
    change: (Float?) -> Unit,
) {
    item(
        headlineContent = { Text(stringResource(title)) },
        trailingContent = { DefaultButton(value != null) { change(null) } },
        supportingContent = {
            val range = min..(maxDp ?: if (min > 0f) 2f else 1f)
            val shown = (value ?: fallback).coerceIn(range)
            val factor = when (maxDp) {
                null -> 100f
                8f -> 10f
                else -> 1f
            }
            fun snap(raw: Float) = (raw * factor).roundToInt() / factor
            Row(verticalAlignment = Alignment.CenterVertically) {
                // Same control as PercentSlider and SettingSlider, with live updates above the scroll area.
                AppSettingsSlider(
                    label = stringResource(title),
                    value = shown,
                    onValueChange = { change(snap(it)) },
                    onValueChangeFinished = {},
                    valueRange = range,
                    snap = ::snap,
                    modifier = Modifier.weight(1f),
                )
                Text(if (maxDp == null) "${(shown * 100).roundToInt()}%" else "${snap(shown)} dp")
            }
        },
    )
}

@Composable
private fun DefaultButton(enabled: Boolean, reset: () -> Unit) {
    TextButton(onClick = reset, enabled = enabled) { Text(stringResource(R.string.chat_bubble_default)) }
}
