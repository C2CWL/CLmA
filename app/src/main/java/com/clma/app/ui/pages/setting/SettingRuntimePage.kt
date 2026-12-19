package com.clma.app.ui.pages.setting

import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import com.clma.app.ui.theme.SettingsChoiceMark
import com.clma.app.ui.theme.SettingsSegment
import com.clma.app.ui.theme.SettingsSegmentedRow
import com.clma.app.ui.theme.SettingsSwitch as Switch
import androidx.compose.material3.Text
import me.rerere.hugeicons.stroke.ArrowDown01
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.HugeIcons
import com.clma.app.ui.components.ai.rememberModelListState
import com.clma.app.ui.components.ai.ModelListSheet
import com.clma.app.data.ai.prompts.DEFAULT_COMPRESS_PROMPT
import com.clma.ai.provider.Model
import com.clma.ai.provider.ModelType
import com.clma.app.data.datastore.ModelCompactionOverride
import com.clma.app.data.datastore.findProvider
import com.clma.app.data.datastore.modelCompactionKey
import com.clma.app.data.datastore.withModelCompactionOverride
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.TextButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.AppDropdownMenu
import com.clma.app.ui.components.ui.AppMenuEntry
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.datastore.CompactionEngine
import com.clma.app.data.ai.automaticCompactionPolicy
import com.clma.app.data.datastore.getCurrentAssistant
import com.clma.app.data.datastore.getCurrentChatModel
import com.clma.app.data.datastore.AutoCompactionThresholdMode
import com.clma.app.data.datastore.Settings
import com.clma.app.ui.pages.setting.components.ProviderFilledTextField
import com.clma.app.ui.pages.setting.termux.SettingTermuxViewModel
import com.clma.app.ui.pages.setting.termux.TimeoutInput
import com.clma.app.ui.hooks.rememberSyncedTextField
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.ui.SettingSlider
import com.clma.app.ui.components.ui.parseIntInRange
import com.clma.app.utils.plus
import org.koin.androidx.compose.koinViewModel
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField

/**
 * 运行与上下文: how one turn runs — wall-clock budget, tool-step ceiling, parsing tool calls out of
 * reply text — and automatic context compaction. Everything here moved from 模型设置 and
 * 交互行为 without changing where it is stored: the two limits stay in TermuxPreferences (through
 * [SettingTermuxViewModel]), the rest in [Settings].
 */
@Composable
fun SettingRuntimePage(
    vm: SettingVM = koinViewModel(),
    section: SettingsDetailSection? = null,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()

    SettingSubPageScaffold(title = stringResource(section?.titleRes ?: R.string.setting_hub_runtime)) {
        if (section == null) settingsDetailLinks(Screen.SettingRuntime)
        if (section == SettingsDetailSection.RUNTIME_LIMITS) item {
            TimezoneSettingItem(settings = settings, vm = vm)
        }
        if (section == SettingsDetailSection.RUNTIME_LIMITS) item {
            GenerationLimitsSettingItem(settings = settings, vm = vm)
        }
        if (section == SettingsDetailSection.COMPACTION) item {
            AutoCompactionSettingItem(settings = settings, vm = vm)
        }
        if (section == SettingsDetailSection.REQUEST_DATA) item {
            CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
                item(
                    headlineContent = { Text(stringResource(R.string.attachment_inline_limit_kib)) },
                    trailingContent = {
                        TimeoutInput(
                            currentValue = settings.attachmentInlineLimitKiB.toLong(),
                            unitLabel = "KiB",
                            onCommit = { limit ->
                                vm.updateSettings { it.copy(attachmentInlineLimitKiB = limit.toInt()) }
                            },
                        )
                    },
                )
            }
        }
        if (section == SettingsDetailSection.REQUEST_DATA) item {
            CloudTextMaskingSetting(settings = settings, vm = vm)
        }
    }
}

/**
 * Per-turn generation limits — the wall-clock budget and the tool-step ceiling for one
 * user turn. These are app-wide (they govern every tool family and the model loop itself,
 * see [com.clma.app.data.ai.limits.ToolRuntimeLimits]); they live on 运行与上下文 (they used to be
 * on the model page) because they shape generation behaviour, not Termux specifically. Persistence stays in
 * TermuxPreferences (the pre-existing store), surfaced here through SettingTermuxViewModel.
 */
@Composable
private fun GenerationLimitsSettingItem(
    settings: Settings,
    vm: SettingVM,
    termuxVm: SettingTermuxViewModel = koinViewModel(),
) {
    val config by termuxVm.config.collectAsStateWithLifecycle()

    CardGroup(
        modifier = Modifier.padding(horizontal = 8.dp),
        title = { Text(stringResource(R.string.setting_model_page_generation_limits)) },
    ) {
        item(
            headlineContent = { Text(stringResource(R.string.setting_model_page_turn_budget)) },
            supportingContent = { Text(stringResource(R.string.setting_model_page_turn_budget_desc)) },
            trailingContent = {
                TimeoutInput(
                    currentValue = config.turnBudgetMs / 60_000L,
                    unitLabel = stringResource(R.string.setting_termux_unit_minutes),
                    onCommit = termuxVm::setTurnBudgetMinutes,
                )
            },
        )
        item(
            headlineContent = { Text(stringResource(R.string.setting_model_page_max_tool_steps)) },
            supportingContent = { Text(stringResource(R.string.setting_model_page_max_tool_steps_desc)) },
            trailingContent = {
                TimeoutInput(
                    currentValue = config.maxToolSteps.toLong(),
                    unitLabel = stringResource(R.string.setting_termux_unit_steps),
                    onCommit = termuxVm::setMaxToolSteps,
                )
            },
        )
        // Moved here from 交互行为 › 高级: it decides whether tool calls written into the reply text
        // are run, so it belongs with the other per-turn limits rather than with chat input.
        item(
            headlineContent = { Text(stringResource(R.string.setting_display_page_parse_text_tool_calls_title)) },
            supportingContent = { Text(stringResource(R.string.setting_display_page_parse_text_tool_calls_desc)) },
            trailingContent = {
                Switch(
                    checked = settings.parseTextToolCalls,
                    onCheckedChange = { enabled ->
                        vm.updateSettings { it.copy(parseTextToolCalls = enabled) }
                    }
                )
            },
        )
    }
}

@Composable
private fun AutoCompactionSettingItem(
    settings: Settings,
    vm: SettingVM,
) {
    var showCompressPromptEditor by remember { mutableStateOf(false) }
    var showEngineMenu by remember { mutableStateOf(false) }
    var activeModelRule by remember { mutableStateOf<Model?>(null) }
    val modelRulePicker = rememberModelListState(
        modelId = null,
        providers = settings.providers,
        type = ModelType.CHAT,
    )
    ModelListSheet(state = modelRulePicker, onSelect = { activeModelRule = it })
    activeModelRule?.let { selected ->
        selected.findProvider(settings.providers, checkOverwrite = false)?.let { provider ->
            ModelCompactionEditor(
                model = selected,
                providerName = provider.name,
                current = settings.modelCompactionOverrides[modelCompactionKey(provider, selected)]
                    ?: ModelCompactionOverride(),
                onDismiss = { activeModelRule = null },
                onSave = { rule ->
                    vm.updateSettings { it.withModelCompactionOverride(provider, selected, rule) }
                    activeModelRule = null
                },
            )
        }
    }
    val compressModelState = rememberModelListState(
        modelId = settings.compressModelId,
        providers = settings.providers,
        type = ModelType.CHAT,
    )
    var threshold by remember(settings.autoCompactionThresholdPercent) {
        mutableFloatStateOf(settings.autoCompactionThresholdPercent.toFloat())
    }
    // Local, IME-safe text state. Previously each was re-keyed on the persisted value, so a late
    // echo of an earlier keystroke reset the field while the user was still typing.
    val tokenThresholdField = rememberSyncedTextField(
        externalValue = settings.autoCompactionThresholdTokensK.toString(),
        key = Unit,
        expectedEcho = { typed ->
            typed.toIntOrNull()?.coerceIn(1, Int.MAX_VALUE / 1_000)?.toString() ?: typed
        },
    ) { typed ->
        typed.toIntOrNull()?.let { parsed ->
            val normalized = parsed.coerceIn(1, Int.MAX_VALUE / 1_000)
            vm.updateSettings { current ->
                if (normalized != current.autoCompactionThresholdTokensK) {
                    current.copy(autoCompactionThresholdTokensK = normalized)
                } else current
            }
        }
    }
    val compactionTargetTokensKField = rememberSyncedTextField(
        externalValue = settings.contextCompactionTargetTokensK?.toString().orEmpty(),
        key = Unit,
        expectedEcho = { typed ->
            typed.toIntOrNull()?.coerceIn(1, Int.MAX_VALUE / 1_000)?.toString().orEmpty()
        },
    ) { typed ->
        val normalized = typed.toIntOrNull()?.coerceIn(1, Int.MAX_VALUE / 1_000)
        vm.updateSettings { current ->
            if (normalized != current.contextCompactionTargetTokensK) {
                current.copy(contextCompactionTargetTokensK = normalized)
            } else current
        }
    }
    val keepRecentToolCallsField = rememberSyncedTextField(
        externalValue = settings.autoCompactionKeepRecentToolCalls.toString(),
        key = Unit,
        expectedEcho = { typed -> typed.toIntOrNull()?.coerceIn(0, 1_000)?.toString() ?: typed },
    ) { typed ->
        typed.toIntOrNull()?.let { parsed ->
            val normalized = parsed.coerceIn(0, 1_000)
            vm.updateSettings { current ->
                if (normalized != current.autoCompactionKeepRecentToolCalls) {
                    current.copy(autoCompactionKeepRecentToolCalls = normalized)
                } else current
            }
        }
    }

    CardGroup(
        modifier = Modifier.padding(horizontal = 8.dp),
        title = { Text(stringResource(R.string.setting_runtime_section_compaction)) },
    ) {
        item(
            headlineContent = {
                Text(stringResource(R.string.setting_model_page_enable_auto_compaction))
            },
            supportingContent = {
                Text(stringResource(R.string.setting_model_page_enable_auto_compaction_desc))
            },
            trailingContent = {
                Switch(
                    checked = settings.enableAutoCompaction,
                    onCheckedChange = {
                        vm.updateSettings { current -> current.copy(enableAutoCompaction = it) }
                    },
                )
            },
        )
        item(
            onClick = { compressModelState.open() },
            headlineContent = { Text(stringResource(R.string.setting_model_page_compress_model)) },
            supportingContent = { Text(stringResource(R.string.setting_model_page_compress_model_desc)) },
            trailingContent = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = compressModelState.currentModel?.displayName
                            ?: stringResource(R.string.model_list_select_model),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(HugeIcons.ArrowRight01, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            },
        )
        item(
            onClick = { showEngineMenu = true },
            headlineContent = { Text(stringResource(R.string.setting_compaction_engine)) },
            supportingContent = {
                val description = when (settings.compactionEngine) {
                    CompactionEngine.FAST -> R.string.setting_compaction_engine_fast_desc
                    CompactionEngine.NATIVE -> R.string.setting_compaction_engine_native_desc
                    CompactionEngine.LOCAL -> R.string.setting_compaction_engine_local_desc
                    else -> R.string.setting_compaction_engine_desc
                }
                Text(stringResource(description))
            },
            trailingContent = {
                Box {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = compactionEngineLabel(settings.compactionEngine),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(HugeIcons.ArrowDown01, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    AppDropdownMenu(
                        expanded = showEngineMenu,
                        onDismissRequest = { showEngineMenu = false },
                        items = CompactionEngine.entries.map { engine ->
                            AppMenuEntry(
                                text = compactionEngineLabel(engine),
                                selected = settings.compactionEngine == engine,
                                onClick = {
                                    showEngineMenu = false
                                    vm.updateSettings { it.copy(compactionEngine = engine) }
                                },
                            )
                        },
                    )
                }
            },
        )
        item(
            headlineContent = {
                Text(stringResource(R.string.setting_precision_compaction))
            },
            supportingContent = {
                Text(stringResource(R.string.setting_precision_compaction_desc))
            },
            trailingContent = {
                Switch(
                    checked = settings.enablePrecisionCompaction,
                    onCheckedChange = {
                        vm.updateSettings { current ->
                            current.copy(enablePrecisionCompaction = it)
                        }
                    },
                )
            },
        )
        item(
            headlineContent = {
                Text(stringResource(R.string.setting_conversation_progress))
            },
            supportingContent = {
                Text(stringResource(R.string.setting_conversation_progress_desc))
            },
            trailingContent = {
                Switch(
                    checked = settings.enableConversationProgress,
                    onCheckedChange = {
                        vm.updateSettings { current ->
                            current.copy(enableConversationProgress = it)
                        }
                    },
                )
            },
        )
        item(
            headlineContent = {
                Text(stringResource(R.string.setting_tomc_compaction_ledger))
            },
            supportingContent = {
                Text(stringResource(R.string.setting_tomc_compaction_ledger_desc))
            },
            trailingContent = {
                Switch(
                    checked = settings.enableTomcCompactionLedger,
                    onCheckedChange = {
                        vm.updateSettings { current ->
                            current.copy(enableTomcCompactionLedger = it)
                        }
                    },
                )
            },
        )
        item(
            onClick = { modelRulePicker.open() },
            headlineContent = { Text(stringResource(R.string.model_compaction_settings)) },
            supportingContent = { Text(stringResource(R.string.model_compaction_settings_desc)) },
            trailingContent = { Icon(HugeIcons.ArrowRight01, contentDescription = null, modifier = Modifier.size(16.dp)) },
        )
        if (settings.enableAutoCompaction) {
            item(
                headlineContent = {
                    Text(stringResource(R.string.setting_model_page_auto_compaction_threshold))
                },
                supportingContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.setting_model_page_auto_compaction_threshold_desc))
                        settings.getCurrentChatModel()?.let { model ->
                            val policy = settings.automaticCompactionPolicy(model, settings.getCurrentAssistant().maxTokens)
                            policy.triggerTokens?.let { tokens ->
                                val label = if (policy.modelThreshold) R.string.compaction_model_threshold
                                    else R.string.compaction_current_threshold
                                Text(stringResource(label, model.displayName.ifBlank { model.modelId }, tokens))
                            }
                            if (policy.fixedTokenFallback) {
                                Text(stringResource(R.string.compaction_unknown_window_fallback))
                            }
                        }
                        SettingsSegmentedRow(modifier = Modifier.fillMaxWidth()) {
                            val modes = listOf(
                                AutoCompactionThresholdMode.PERCENT to
                                    stringResource(R.string.setting_model_page_auto_compaction_mode_percent),
                                AutoCompactionThresholdMode.TOKENS to
                                    stringResource(R.string.setting_model_page_auto_compaction_mode_tokens),
                            )
                            modes.forEachIndexed { index, (mode, label) ->
                                SettingsSegment(

                                    selected = settings.autoCompactionThresholdMode == mode,
                                    onClick = {
                                        if (settings.autoCompactionThresholdMode != mode) {
                                            vm.updateSettings { current ->
                                                current.copy(autoCompactionThresholdMode = mode)
                                            }
                                        }
                                    },
                                ) {
                                    Text(label)
                                }
                            }
                        }
                        if (settings.autoCompactionThresholdMode == AutoCompactionThresholdMode.PERCENT) {
                            SettingSlider(
                                value = threshold,
                                onValueChange = { value ->
                                    val snapped = ((value / 5f).toInt() * 5).toFloat().coerceIn(5f, 95f)
                                    threshold = snapped
                                    vm.updateSettings { current ->
                                        current.copy(autoCompactionThresholdPercent = snapped.toInt())
                                    }
                                },
                                valueRange = 5f..95f,
                                title = stringResource(R.string.setting_model_page_auto_compaction_threshold),
                                valueLabel = { "${it.toInt()}%" },
                                parseInput = { parseIntInRange(it, 5f..95f) },
                                snap = { raw -> ((raw / 5f).toInt() * 5).toFloat().coerceIn(5f, 95f) },
                                rangeHint = "5% – 95%",
                            )
                        } else {
                            RuntimeNumberField(
                                value = tokenThresholdField.text,
                                onValueChange = { value ->
                                    tokenThresholdField.onTextChange(value.filter(Char::isDigit).take(7))
                                },
                                unit = "k",
                                label = stringResource(R.string.setting_model_page_auto_compaction_tokens),
                                supportingText = {
                                    Text(stringResource(R.string.setting_model_page_auto_compaction_tokens_desc))
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { focusState ->
                                        if (!focusState.isFocused) {
                                            val parsed = tokenThresholdField.text.toIntOrNull()
                                            val normalized = parsed?.coerceIn(1, Int.MAX_VALUE / 1_000)
                                                ?: settings.autoCompactionThresholdTokensK
                                            tokenThresholdField.replaceText(normalized.toString())
                                            vm.updateSettings { current ->
                                                if (normalized != current.autoCompactionThresholdTokensK) {
                                                    current.copy(autoCompactionThresholdTokensK = normalized)
                                                } else current
                                            }
                                        }
                                    },
                            )
                        }
                    }
                },
            )
            item(
                headlineContent = {
                    Text(stringResource(R.string.setting_model_page_auto_compaction_keep_tool_calls))
                },
                supportingContent = {
                    RuntimeNumberField(
                        value = keepRecentToolCallsField.text,
                        onValueChange = { value ->
                            keepRecentToolCallsField.onTextChange(value.filter(Char::isDigit).take(4))
                        },
                        supportingText = {
                            Text(
                                stringResource(
                                    R.string.setting_model_page_auto_compaction_keep_tool_calls_desc
                                )
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                if (!focusState.isFocused) {
                                    val normalized = keepRecentToolCallsField.text.toIntOrNull()
                                        ?.coerceIn(0, 1_000)
                                        ?: settings.autoCompactionKeepRecentToolCalls
                                    keepRecentToolCallsField.replaceText(normalized.toString())
                                    vm.updateSettings { current ->
                                        if (normalized != current.autoCompactionKeepRecentToolCalls) {
                                            current.copy(autoCompactionKeepRecentToolCalls = normalized)
                                        } else current
                                    }
                                }
                            },
                    )
                },
            )
        }
        item(
            headlineContent = {
                Text(stringResource(R.string.setting_model_page_context_compaction_target))
            },
            supportingContent = {
                RuntimeNumberField(
                    value = compactionTargetTokensKField.text,
                    onValueChange = { value ->
                        compactionTargetTokensKField.onTextChange(value.filter(Char::isDigit).take(7))
                    },
                    unit = "k",
                    supportingText = {
                        Text(stringResource(R.string.setting_model_page_context_compaction_target_desc))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focusState ->
                            if (!focusState.isFocused) {
                                val normalized = compactionTargetTokensKField.text.toIntOrNull()
                                    ?.coerceIn(1, Int.MAX_VALUE / 1_000)
                                val normalizedValue = normalized?.toString().orEmpty()
                                compactionTargetTokensKField.replaceText(normalizedValue)
                                vm.updateSettings { current ->
                                    if (normalized != current.contextCompactionTargetTokensK) {
                                        current.copy(contextCompactionTargetTokensK = normalized)
                                    } else current
                                }
                            }
                        },
                )
            },
        )
        item(
            onClick = { showCompressPromptEditor = true },
            headlineContent = { Text(stringResource(R.string.setting_model_page_prompt_compress)) },
            supportingContent = { Text(stringResource(R.string.setting_model_page_compress_prompt_vars)) },
            trailingContent = {
                Icon(HugeIcons.ArrowRight01, contentDescription = null, modifier = Modifier.size(16.dp))
            },
        )
    }

    ModelListSheet(
        state = compressModelState,
        onSelect = { model -> vm.updateSettings(settings.copy(compressModelId = model.id)) },
    )

    if (showCompressPromptEditor) {
        ModalBottomSheet(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 0.dp,
            onDismissRequest = { showCompressPromptEditor = false },
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp)
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.setting_model_page_prompt_compress),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.setting_model_page_compress_prompt_vars),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val promptField = rememberSyncedTextField(
                    externalValue = settings.compressPrompt,
                    key = Unit,
                    onValueChange = { text -> vm.updateSettings { it.copy(compressPrompt = text) } },
                )
                MiuixTextField(
                    value = promptField.value,
                    label = stringResource(R.string.setting_model_page_prompt_compress),
                    onValueChange = promptField::onValueChange,
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 15,
                )
                TextButton(
                    onClick = {
                        vm.updateSettings(settings.copy(compressPrompt = DEFAULT_COMPRESS_PROMPT))
                    },
                ) {
                    Text(stringResource(R.string.setting_model_page_reset_to_default))
                }
            }
        }
    }
}

@Composable
private fun compactionEngineLabel(engine: CompactionEngine): String = when (engine) {
    CompactionEngine.MODEL -> stringResource(R.string.setting_compaction_engine_model)
    CompactionEngine.TOMC -> "TOMC"
    CompactionEngine.HYBRID -> stringResource(R.string.setting_compaction_engine_hybrid)
    CompactionEngine.LOCAL -> stringResource(R.string.setting_compaction_engine_local)
    CompactionEngine.FAST -> stringResource(R.string.setting_compaction_engine_fast)
    CompactionEngine.NATIVE -> stringResource(R.string.setting_compaction_engine_native)
}

@Suppress("DEPRECATION") // String callback keeps the existing preference editing/commit contract.
@Composable
private fun RuntimeNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    supportingText: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
    unit: String? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MiuixTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier.fillMaxWidth(),
            label = label,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            trailingIcon = if (unit == null) null else { { Text(unit) } },
        )
        supportingText()
    }
}

@Composable
private fun TimezoneSettingItem(
    settings: Settings,
    vm: SettingVM,
) {
    var showDialog by remember { mutableStateOf(false) }
    val currentTz = settings.customTimezone ?: stringResource(R.string.setting_runtime_timezone_follow_system)

    CardGroup(
        modifier = Modifier.padding(horizontal = 8.dp),
        title = { Text(stringResource(R.string.setting_runtime_timezone_title)) },
    ) {
        item(
            headlineContent = { Text(stringResource(R.string.setting_runtime_timezone_title)) },
            supportingContent = { Text(stringResource(R.string.setting_runtime_timezone_desc)) },
            trailingContent = {
                Text(
                    text = currentTz,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            },
            modifier = Modifier.clickable { showDialog = true },
        )
    }

    if (showDialog) {
        TimezoneSelectDialog(
            currentValue = settings.customTimezone,
            onDismiss = { showDialog = false },
            onSelect = { tz ->
                vm.updateSettings { it.copy(customTimezone = tz) }
                showDialog = false
            },
        )
    }
}

@Composable
private fun TimezoneSelectDialog(
    currentValue: String?,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit,
) {
    val commonZones = remember {
        listOf(
            null, // 跟随系统
            "Asia/Shanghai",
            "Asia/Hong_Kong",
            "Asia/Taipei",
            "Asia/Tokyo",
            "Asia/Singapore",
            "UTC",
            "America/New_York",
            "America/Los_Angeles",
            "Europe/London",
        )
    }
    var customInput by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.setting_runtime_timezone_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.selectableGroup()) {
                    commonZones.forEach { tz ->
                        val label = tz ?: stringResource(R.string.setting_runtime_timezone_follow_system)
                        val selected = currentValue == tz
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(selected = selected, role = Role.RadioButton, onClick = { onSelect(tz) })
                                .padding(vertical = 10.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SettingsChoiceMark(
                                selected = selected,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                HorizontalDivider()

                ProviderFilledTextField(
                    value = customInput,
                    onValueChange = {
                        customInput = it
                        error = false
                    },
                    label = stringResource(R.string.setting_runtime_timezone_custom_hint),
                    isError = error,
                    supportingText = if (error) {
                        { Text(stringResource(R.string.setting_runtime_timezone_invalid)) }
                    } else null,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            DialogPrimaryButton(
                onClick = {
                    val trimmed = customInput.trim()
                    if (trimmed.isEmpty()) {
                        onDismiss()
                    } else {
                        val valid = runCatching { java.time.ZoneId.of(trimmed) }.isSuccess
                        if (valid) {
                            onSelect(trimmed)
                        } else {
                            error = true
                        }
                    }
                },
            ) {
                Text(stringResource(R.string.assistant_page_confirm))
            }
        },
        dismissButton = {
            DialogSecondaryButton(onClick = onDismiss) {
                Text(stringResource(R.string.assistant_page_cancel))
            }
        },
    )
}
