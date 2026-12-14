package com.clma.app.ui.pages.setting

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.datastore.ChatBubbleAppearance
import com.clma.app.data.datastore.ChatBubbleSetting
import com.clma.app.data.datastore.CustomBubblePreset
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.data.datastore.appearance
import com.clma.app.data.datastore.applyPreset
import com.clma.app.data.datastore.builtInBubblePresets
import com.clma.app.data.datastore.matchPreset
import com.clma.app.ui.components.message.BubbleRole
import com.clma.app.ui.components.message.resolveBubbleStyle
import java.util.UUID

private val presetLabels = mapOf(
    "default" to R.string.chat_bubble_preset_default,
    "clear_glass" to R.string.chat_bubble_preset_clear_glass,
    "soft_frost" to R.string.chat_bubble_preset_soft_frost,
    "dark_glass" to R.string.chat_bubble_preset_dark_glass,
    "warm_paper" to R.string.chat_bubble_preset_warm_paper,
    "mint" to R.string.chat_bubble_preset_mint,
    "lavender" to R.string.chat_bubble_preset_lavender,
    "high_contrast" to R.string.chat_bubble_preset_high_contrast,
)

@Composable
internal fun BubblePresetRow(
    display: DisplaySetting, dark: Boolean, colors: ColorScheme, change: (ChatBubbleSetting) -> Unit,
) {
    val setting = display.chatBubble
    val custom = setting.customPresets
    val selected = matchPreset(setting)
    val current = selected?.let { presetLabels[it] }?.let { stringResource(it) }
        ?: custom.firstOrNull { it.id == selected }?.name ?: stringResource(R.string.chat_bubble_custom)
    var saving by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<CustomBubblePreset?>(null) }
    val palette = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.chat_bubble_presets), color = palette.primary, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.weight(1f))
        Text(stringResource(R.string.chat_bubble_current, current), color = palette.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        builtInBubblePresets.forEach { (id, appearance) ->
            PresetCard(stringResource(presetLabels.getValue(id)), selected == id, display, dark, colors, appearance,
                onClick = { change(setting.applyPreset(appearance)) })
        }
        custom.forEach { preset ->
            PresetCard(preset.name, selected == preset.id, display, dark, colors, preset.appearance,
                onClick = { change(setting.applyPreset(preset.appearance)) }, onLongClick = { deleting = preset })
        }
        PresetCard(stringResource(R.string.chat_bubble_save_current), false, display, dark, colors, null,
            onClick = { saving = true })
    }
    if (saving) {
        val initial = stringResource(R.string.chat_bubble_my_preset, custom.size + 1)
        var name by remember { mutableStateOf(initial) }
        AlertDialog(
            onDismissRequest = { saving = false },
            title = { Text(stringResource(R.string.chat_bubble_save_current)) },
            text = {
                OutlinedTextField(name, { name = it }, singleLine = true,
                    label = { Text(stringResource(R.string.chat_bubble_preset_name)) })
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    val preset = CustomBubblePreset(UUID.randomUUID().toString(), name.trim(), setting.appearance())
                    change(setting.copy(customPresets = custom + preset))
                    saving = false
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = { TextButton(onClick = { saving = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    deleting?.let { preset ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.chat_bubble_delete_preset, preset.name)) },
            confirmButton = {
                TextButton(onClick = {
                    change(setting.copy(customPresets = custom.filterNot { it.id == preset.id }))
                    deleting = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun PresetCard(
    name: String, selected: Boolean, display: DisplaySetting, dark: Boolean, colors: ColorScheme,
    appearance: ChatBubbleAppearance?, onClick: () -> Unit, onLongClick: (() -> Unit)? = null,
) {
    val palette = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.width(82.dp).combinedClickable(onClick = onClick, onLongClick = onLongClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val frame = Modifier.fillMaxWidth().height(70.dp)
            .border(2.dp, if (selected) palette.primary else palette.outlineVariant, shape)
        if (appearance == null) {
            Box(frame.background(palette.surface, shape), contentAlignment = Alignment.Center) {
                Text("＋", style = MaterialTheme.typography.titleLarge, color = palette.primary)
            }
        } else {
            val sample = display.copy(chatBubble = display.chatBubble.applyPreset(appearance))
            val gradient = if (dark) listOf(Color(0xFF28435F), Color(0xFF744939))
                else listOf(Color(0xFF9BB7D4), Color(0xFFF0B99A))
            Box(frame.background(Brush.linearGradient(gradient), shape)) {
                // Scale the resolved shape (including asymmetric corners) and stroke together.
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density * 0.5f, density.fontScale)) {
                    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (role in listOf(BubbleRole.USER, BubbleRole.ASSISTANT)) {
                            val style = resolveBubbleStyle(sample, dark, role, colors, photoShown = true)
                            val user = role == BubbleRole.USER
                            Surface(
                                modifier = if (user) Modifier.align(Alignment.End).size(80.dp, 30.dp)
                                    else Modifier.size(116.dp, 48.dp),
                                shape = style.shape,
                                color = if (style.showBubble || style.showPlate) style.background else Color.Transparent,
                                border = style.border,
                            ) {}
                        }
                    }
                }
                if (selected) {
                    Box(Modifier.align(Alignment.TopEnd).size(20.dp).background(palette.primary, CircleShape),
                        contentAlignment = Alignment.Center) {
                        Text("✓", color = palette.onPrimary, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (selected) palette.primary else palette.onSurfaceVariant)
    }
}
