package com.clma.app.ui.components.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.clma.app.R
import com.clma.app.data.datastore.ModelPickerAppearance
import com.clma.app.data.datastore.PickerCapabilities
import com.clma.app.data.datastore.PickerLayout
import com.clma.app.data.datastore.PickerPreset
import com.clma.app.data.datastore.PickerStyle
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PickerAppearanceDialog(
    initial: ModelPickerAppearance,
    dismiss: () -> Unit,
    onConfirm: (ModelPickerAppearance) -> Unit,
    preview: @Composable (PickerStyle) -> Unit,
) {
    var draft by remember { mutableStateOf(initial) }
    val custom = draft.custom
    fun edit(style: PickerStyle) { draft = draft.copy(custom = style) }

    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.widthIn(max = 520.dp).padding(12.dp).fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MiuixTheme.colorScheme.surfaceContainerHigh,
            contentColor = MiuixTheme.colorScheme.onSurface,
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        stringResource(R.string.model_picker_appearance), Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Choices(PickerPreset.entries, draft.preset, { draft = draft.copy(preset = it) }) {
                        when (it) {
                            PickerPreset.IOS -> R.string.model_picker_ios
                            PickerPreset.MATERIAL -> R.string.model_picker_material
                            PickerPreset.MINIMAL -> R.string.model_picker_minimal
                            PickerPreset.CUSTOM -> R.string.model_picker_custom
                        }
                    }
                    preview(draft.resolve())
                    if (draft.preset == PickerPreset.CUSTOM) {
                        Text(stringResource(R.string.model_picker_layout), style = MaterialTheme.typography.labelLarge)
                        Choices(PickerLayout.entries, custom.layout, { edit(custom.copy(layout = it)) }) {
                            when (it) {
                                PickerLayout.GROUPED -> R.string.model_picker_grouped
                                PickerLayout.CARDS -> R.string.model_picker_cards
                                PickerLayout.PLAIN -> R.string.model_picker_plain
                            }
                        }
                        Text(stringResource(R.string.model_picker_capabilities), style = MaterialTheme.typography.labelLarge)
                        Choices(PickerCapabilities.entries, custom.capabilities, { edit(custom.copy(capabilities = it)) }) {
                            when (it) {
                                PickerCapabilities.HIDDEN -> R.string.model_picker_hidden
                                PickerCapabilities.SUMMARY -> R.string.model_picker_summary
                                PickerCapabilities.FULL -> R.string.model_picker_full
                            }
                        }
                        Column {
                            Toggle(R.string.model_picker_compact, custom.compact) { edit(custom.copy(compact = it)) }
                            Toggle(R.string.model_picker_logo, custom.showLogo) { edit(custom.copy(showLogo = it)) }
                            Toggle(R.string.model_picker_provider_bar, custom.showProviderBar) {
                                edit(custom.copy(showProviderBar = it))
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) }
                    TextButton(onClick = { onConfirm(draft) }) { Text(stringResource(R.string.confirm)) }
                }
            }
        }
    }
}

@Composable
private fun <T> Choices(options: List<T>, selected: T, choose: (T) -> Unit, label: (T) -> Int) {
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().selectableGroup().background(colors.surface, shape).padding(3.dp)) {
        options.forEach { value ->
            val active = selected == value
            Box(
                Modifier.weight(1f).clip(shape)
                    .background(if (active) colors.primary else colors.surface)
                    .selectable(active, role = Role.RadioButton, onClick = { choose(value) })
                    .heightIn(min = 48.dp).padding(horizontal = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(label(value)), style = MaterialTheme.typography.labelMedium,
                    color = if (active) colors.onPrimary else colors.onSurface, textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun Toggle(label: Int, checked: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = null)
    }
}
