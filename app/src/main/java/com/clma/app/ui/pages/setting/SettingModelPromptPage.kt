package com.clma.app.ui.pages.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.ai.core.ReasoningLevel
import com.clma.app.R
import com.clma.app.data.ai.prompts.DEFAULT_OCR_PROMPT
import com.clma.app.data.ai.prompts.DEFAULT_TRANSLATION_PROMPT
import com.clma.app.data.datastore.Settings
import com.clma.app.ui.components.ai.ReasoningButton
import com.clma.app.ui.components.ui.AppBottomSheet
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.ui.hooks.rememberSyncedTextField
import com.clma.app.utils.plus
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField

/** Prompt settings for translation (with its reasoning level) and OCR. */
@Composable
internal fun PromptSettingsPage(settings: Settings, vm: SettingVM, contentPadding: PaddingValues) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding + PaddingValues(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            PromptEditorCard(
                title = stringResource(R.string.setting_model_page_prompt_translation),
                description = stringResource(R.string.setting_model_page_translate_prompt_vars),
                prompt = settings.translatePrompt,
                onPromptChange = { text -> vm.updateSettings { it.copy(translatePrompt = text) } },
                onReset = { vm.updateSettings(settings.copy(translatePrompt = DEFAULT_TRANSLATION_PROMPT)) },
                reasoning = ReasoningLevel.fromBudgetTokens(settings.translateThinkingBudget),
                onReasoningChange = { level -> vm.updateSettings(settings.copy(translateThinkingBudget = level.budgetTokens)) },
            )
        }
        item {
            PromptEditorCard(
                title = stringResource(R.string.setting_model_page_prompt_ocr),
                description = stringResource(R.string.setting_model_page_ocr_prompt_vars),
                prompt = settings.ocrPrompt,
                onPromptChange = { text -> vm.updateSettings { it.copy(ocrPrompt = text) } },
                onReset = { vm.updateSettings(settings.copy(ocrPrompt = DEFAULT_OCR_PROMPT)) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PromptEditorCard(
    title: String,
    description: String,
    prompt: String,
    onPromptChange: (String) -> Unit,
    onReset: () -> Unit,
    reasoning: ReasoningLevel? = null,
    onReasoningChange: ((ReasoningLevel) -> Unit)? = null,
) {
    var editorOpen by remember { mutableStateOf(false) }

    CardGroup(title = { Text(title) }) {
        item(
            onClick = { editorOpen = true },
            headlineContent = { Text(stringResource(R.string.setting_model_page_prompt)) },
            trailingContent = {
                Icon(HugeIcons.ArrowRight01, contentDescription = null, modifier = Modifier.size(16.dp))
            },
        )
        if (reasoning != null && onReasoningChange != null) {
            item(
                headlineContent = { Text(stringResource(R.string.assistant_page_thinking_budget)) },
                trailingContent = {
                    ReasoningButton(reasoningLevel = reasoning, onUpdateReasoningLevel = onReasoningChange)
                },
            )
        }
    }

    if (editorOpen) {
        AppBottomSheet(
            onDismissRequest = { editorOpen = false },
            sheetState = rememberModalBottomSheetState(),
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp)
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(text = title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Edits stay local while typing; binding the stored value directly let a late echo
                // of an earlier keystroke overwrite the IME composition.
                val field = rememberSyncedTextField(
                    externalValue = prompt,
                    key = Unit,
                    onValueChange = onPromptChange,
                )
                MiuixTextField(
                    value = field.value,
                    label = stringResource(R.string.setting_model_page_prompt),
                    onValueChange = field::onValueChange,
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 15,
                )
                DialogSecondaryButton(onClick = onReset) {
                    Text(stringResource(R.string.setting_model_page_reset_to_default))
                }
            }
        }
    }
}
