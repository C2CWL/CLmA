package com.clma.app.ui.pages.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.clma.ai.provider.Model
import com.clma.app.R
import com.clma.app.data.datastore.ModelCompactionOverride
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.ui.theme.SettingsSegment
import com.clma.app.ui.theme.SettingsSegmentedRow

private enum class TriggerEditorMode { GLOBAL, PERCENT, TOKENS }

@Composable
internal fun ModelCompactionEditor(
    model: Model,
    providerName: String,
    current: ModelCompactionOverride,
    onDismiss: () -> Unit,
    onSave: (ModelCompactionOverride) -> Unit,
) {
    val entry = model.id.toString()
    var mode by rememberSaveable(entry) {
        mutableStateOf(when {
            current.thresholdPercent != null -> TriggerEditorMode.PERCENT
            current.thresholdTokensK != null -> TriggerEditorMode.TOKENS
            else -> TriggerEditorMode.GLOBAL
        })
    }
    var percentText by rememberSaveable(entry) { mutableStateOf(current.thresholdPercent?.toString().orEmpty()) }
    var tokensText by rememberSaveable(entry) { mutableStateOf(current.thresholdTokensK?.toString().orEmpty()) }
    var targetText by rememberSaveable(entry) { mutableStateOf(current.targetTokensK?.toString().orEmpty()) }
    val percent = percentText.toIntOrNull()?.takeIf { it in ModelCompactionOverride.MIN_PERCENT..ModelCompactionOverride.MAX_PERCENT }
    val tokensK = tokensText.toIntOrNull()?.takeIf { it in 1..ModelCompactionOverride.MAX_TOKENS_K }
    val targetK = targetText.toIntOrNull()?.takeIf { it in 1..ModelCompactionOverride.MAX_TOKENS_K }
    val targetValid = (targetText.isEmpty() || targetK != null) &&
        (mode != TriggerEditorMode.TOKENS || targetK == null || tokensK == null || targetK < tokensK)
    val triggerValid = when (mode) {
        TriggerEditorMode.GLOBAL -> true
        TriggerEditorMode.PERCENT -> percent != null
        TriggerEditorMode.TOKENS -> tokensK != null
    }
    val preset = ModelCompactionOverride.recommendedThresholdTokensK(model.modelId)

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(model.displayName.ifBlank { model.modelId }) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(providerName, style = MaterialTheme.typography.labelLarge)
                Text(stringResource(R.string.model_compaction_trigger))
                SettingsSegmentedRow {
                    TriggerEditorMode.entries.forEach { entry ->
                        SettingsSegment(selected = mode == entry, onClick = { mode = entry }) {
                            Text(stringResource(when (entry) {
                                TriggerEditorMode.GLOBAL -> R.string.model_compaction_inherit
                                TriggerEditorMode.PERCENT -> R.string.model_compaction_percent
                                TriggerEditorMode.TOKENS -> R.string.model_compaction_fixed
                            }))
                        }
                    }
                }
                when (mode) {
                    TriggerEditorMode.GLOBAL -> Unit
                    TriggerEditorMode.PERCENT -> ConfigurationNumber(
                        text = percentText,
                        onChange = { percentText = it },
                        label = stringResource(R.string.model_compaction_trigger_percent),
                        hint = stringResource(R.string.model_compaction_percent_hint),
                        suffix = "%",
                        error = percentText.isNotEmpty() && percent == null,
                    )
                    TriggerEditorMode.TOKENS -> ConfigurationNumber(
                        text = tokensText,
                        onChange = { tokensText = it },
                        label = stringResource(R.string.model_compaction_trigger),
                        suffix = "k",
                        error = tokensText.isNotEmpty() && tokensK == null,
                    )
                }
                if (preset != null) {
                    TextButton(onClick = {
                        mode = TriggerEditorMode.TOKENS
                        tokensText = preset.toString()
                    }) {
                        Text(stringResource(R.string.model_compaction_use_preset, preset))
                    }
                }
                ConfigurationNumber(
                    text = targetText,
                    onChange = { targetText = it },
                    label = stringResource(R.string.model_compaction_target),
                    hint = stringResource(if (targetValid) {
                        R.string.model_compaction_inherit_if_blank
                    } else {
                        R.string.model_compaction_target_invalid
                    }),
                    suffix = "k",
                    error = !targetValid,
                )
            }
        },
        dismissButton = { DialogSecondaryButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = {
            DialogPrimaryButton(enabled = triggerValid && targetValid, onClick = {
                onSave(ModelCompactionOverride(
                    thresholdPercent = percent.takeIf { mode == TriggerEditorMode.PERCENT },
                    thresholdTokensK = tokensK.takeIf { mode == TriggerEditorMode.TOKENS },
                    targetTokensK = targetK,
                ))
            }) { Text(stringResource(R.string.common_save)) }
        },
    )
}

@Composable
private fun ConfigurationNumber(
    text: String,
    onChange: (String) -> Unit,
    label: String,
    suffix: String,
    error: Boolean,
    hint: String? = null,
) {
    OutlinedTextField(
        value = text,
        onValueChange = { onChange(it.filter { char -> char in '0'..'9' }.take(7)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        suffix = { Text(suffix) },
        isError = error,
        supportingText = if (hint == null) null else { { Text(hint) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
    )
}
