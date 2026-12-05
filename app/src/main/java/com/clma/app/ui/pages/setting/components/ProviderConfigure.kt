package com.clma.app.ui.pages.setting.components

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Surface
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.foundation.clickable
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import com.clma.app.ui.theme.SettingsSwitch as Switch
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import com.clma.app.ui.theme.SettingsSegment
import com.clma.app.ui.theme.SettingsSegmentedRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.HorizontalDivider
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.ai.provider.Model
import com.clma.ai.provider.OpenRouterRouting
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.Edit01
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dokar.sonner.ToastType
import com.clma.ai.provider.ClaudePromptCacheTtl
import com.clma.ai.provider.ProviderSetting
import com.clma.llamacpp.LlamaCppCatalog
import com.clma.llamacpp.LlamaCppCatalogEntry
import com.clma.locallm.LocalRuntime
import com.clma.app.R
import com.clma.app.data.api.HuggingFaceModelSearch
import me.rerere.hugeicons.stroke.View
import me.rerere.hugeicons.stroke.ViewOff
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.pages.setting.locallm.SettingLocalLlmViewModel
import com.clma.app.ui.theme.JetbrainsMono
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun ProviderConfigure(
    provider: ProviderSetting,
    modifier: Modifier = Modifier,
    onEdit: (provider: ProviderSetting) -> Unit
) {
    var routeChange by remember(provider.id) { mutableStateOf<ProviderSetting?>(null) }
    val edit: (ProviderSetting) -> Unit = { next ->
        if (provider.credentialDestinationChanged(next)) routeChange = next
        else onEdit(next)
    }
    routeChange?.let { next ->
        AppAlertDialog(
            onDismissRequest = { routeChange = null },
            title = { Text(stringResource(R.string.provider_destination_change)) },
            text = { Text(stringResource(R.string.provider_destination_change_warning)) },
            confirmButton = {
                DialogPrimaryButton(onClick = {
                    onEdit(provider.retargetCredentials(next))
                    routeChange = null
                }) { Text(stringResource(R.string.provider_destination_apply)) }
            },
            dismissButton = {
                DialogSecondaryButton(onClick = { routeChange = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
    ) {
        if (!provider.builtIn) {
            ProviderSoftSegmentedRow(
                options = ProviderSetting.Types.map { it to (it.simpleName ?: "") },
                selected = provider::class,
                onSelect = { edit(provider.convertTo(it)) },
            )
        }

        when (provider) {
            is ProviderSetting.OpenAI -> {
                ProviderConfigureOpenAI(provider, edit)
            }

            is ProviderSetting.Google -> {
                ProviderConfigureGoogle(provider, edit)
            }

            is ProviderSetting.Claude -> {
                ProviderConfigureClaude(provider, edit)
            }

            is ProviderSetting.LlamaCppLocal -> {
                ProviderConfigureLlamaCpp(provider, onEdit)
            }

            is ProviderSetting.Codex -> Unit
            is ProviderSetting.Grok -> Unit
            is ProviderSetting.GeminiOAuth -> Unit
        }
    }
}

@Composable
private fun ProviderBaseAddressField(value: String, onApply: (String) -> Unit) =
    ProviderDraftAddressField(value, R.string.setting_provider_page_api_base_url, { canonicalProviderBase(it) != null }, onApply)

@Composable
private fun ProviderDraftAddressField(
    value: String,
    label: Int,
    validate: (String) -> Boolean = { it.isNotBlank() },
    onApply: (String) -> Unit,
) {
    var draft by remember(value) { mutableStateOf(value) }
    val changed = draft.trim() != value
    val valid = validate(draft.trim())
    ProviderFilledTextField(
        value = draft,
        onValueChange = { draft = it },
        label = stringResource(label),
        maxLines = Int.MAX_VALUE,
        isError = changed && !valid,
    )
    if (changed) {
        TextButton(onClick = { onApply(draft.trim()) }, enabled = valid) {
            Text(stringResource(R.string.provider_destination_apply))
        }
    }
}

@Composable
private fun <T> ProviderSoftSegmentedRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceContainerHighest)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Surface(
                onClick = { onSelect(value) },
                shape = RoundedCornerShape(10.dp),
                color = if (on) colors.surface else Color.Transparent,
                contentColor = if (on) colors.primary else colors.onSurfaceVariant,
                tonalElevation = 0.dp,
                shadowElevation = if (on) 1.dp else 0.dp,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ProviderFilledTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
    maxLines: Int = 1,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        isError = isError,
        maxLines = maxLines,
        singleLine = maxLines == 1,
        label = { Text(label) },
        visualTransformation = visualTransformation,
        trailingIcon = trailingIcon,
        supportingText = supportingText,
        shape = RoundedCornerShape(12.dp),
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            errorIndicatorColor = Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f),
            errorContainerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
        ),
    )
}

@Composable
private fun ProviderConfigureOpenAI(
    provider: ProviderSetting.OpenAI,
    onEdit: (provider: ProviderSetting.OpenAI) -> Unit
) {
    val toaster = LocalToaster.current

    provider.description()

    ProviderFilledTextField(
        value = provider.name,
        onValueChange = { onEdit(provider.copy(name = it)) },
        label = stringResource(R.string.setting_provider_page_name),
        maxLines = Int.MAX_VALUE,
    )

    ProviderBaseAddressField(provider.baseUrl) { onEdit(provider.copy(baseUrl = it)) }

    var keyVisible by remember { mutableStateOf(false) }
    ProviderFilledTextField(
        value = provider.apiKey,
        onValueChange = { onEdit(provider.copy(apiKey = it.trim())) },
        label = stringResource(R.string.setting_provider_page_api_key),
        maxLines = Int.MAX_VALUE,
        visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { keyVisible = !keyVisible }) {
                Icon(if (keyVisible) HugeIcons.ViewOff else HugeIcons.View, contentDescription = stringResource(if (keyVisible) R.string.accessibility_hide_password else R.string.accessibility_show_password))
            }
        },
    )

    ProviderFilledTextField(
        value = if (provider.useResponseApi) provider.responsesPath else provider.chatCompletionsPath,
        onValueChange = {
            val path = it.trim()
            if (path.isNotEmpty() && !path.startsWith('/')) return@ProviderFilledTextField
            onEdit(
                if (provider.useResponseApi) {
                    provider.copy(responsesPath = it.trim())
                } else {
                    provider.copy(chatCompletionsPath = it.trim())
                }
            )
        },
        label = stringResource(R.string.setting_provider_page_api_path),
        maxLines = Int.MAX_VALUE,
        enabled = !provider.builtIn,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.setting_provider_page_enable))
        Switch(
            checked = provider.enabled,
            onCheckedChange = { onEdit(provider.copy(enabled = it)) }
        )
    }

    val responseAPIWarning = stringResource(R.string.setting_provider_page_response_api_warning)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.setting_provider_page_response_api))
        Switch(
            checked = provider.useResponseApi,
            onCheckedChange = {
                onEdit(provider.copy(useResponseApi = it))
                if (it && provider.baseUrl.toHttpUrlOrNull()?.host != "api.openai.com") {
                    toaster.show(message = responseAPIWarning, type = ToastType.Warning)
                }
            }
        )
    }

    // OpenRouter is the only OpenAI-compatible host where this does anything: it gates
    // the cache_control breakpoints required by Anthropic/Gemini/Qwen models routed
    // through it. Other models on OpenRouter cache automatically regardless.
    if (provider.baseUrl.toHttpUrlOrNull()?.host == "openrouter.ai") {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(id = R.string.setting_provider_page_claude_prompt_caching),
                modifier = Modifier.weight(1f)
            )
            Checkbox(
                checked = provider.promptCaching,
                onCheckedChange = {
                    onEdit(provider.copy(promptCaching = it))
                }
            )
        }
        OpenRouterRoutingSection(
            routing = provider.routing,
            onChange = { onEdit(provider.copy(routing = it)) },
        )
    }
    if (!provider.useResponseApi && provider.baseUrl.toHttpUrlOrNull()?.host != "openrouter.ai") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.setting_provider_page_cache_stable_reference_context))
                Text(
                    stringResource(R.string.setting_provider_page_cache_stable_reference_context_desc),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(
                checked = provider.cacheStableReferenceContext,
                onCheckedChange = { onEdit(provider.copy(cacheStableReferenceContext = it)) },
            )
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.setting_provider_page_include_history_reasoning))
        Switch(
            checked = provider.includeHistoryReasoning,
            onCheckedChange = { onEdit(provider.copy(includeHistoryReasoning = it)) }
        )
    }
}

@Composable
private fun OpenRouterRoutingSection(
    routing: OpenRouterRouting,
    onChange: (OpenRouterRouting) -> Unit,
) {
    fun listToText(list: List<String>) = list.joinToString(", ")
    fun textToList(text: String) = text.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
    Text("OpenRouter routing", style = MaterialTheme.typography.titleSmall)

    // Sort
    val sortOptions = listOf(null, "price", "throughput", "latency")
    val sortLabels = listOf("Auto", "Price", "Throughput", "Latency")
    SettingsSegmentedRow(modifier = Modifier.fillMaxWidth()) {
        sortOptions.forEachIndexed { index, option ->
            SettingsSegment(

                selected = routing.sort == option,
                onClick = { onChange(routing.copy(sort = option)) },
                label = {
                    // Equal-width segments are ~1/4 of the row, so the longest label
                    // ("Throughput") would wrap to two lines and break the pill on
                    // narrow screens. Keep it single-line and shrink to fit instead.
                    Text(
                        sortLabels[index],
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        autoSize = TextAutoSize.StepBased(
                            minFontSize = 9.sp,
                            maxFontSize = 14.sp,
                            stepSize = 1.sp,
                        ),
                    )
                },
            )
        }
    }

    OutlinedTextField(
        value = listToText(routing.order),
        onValueChange = { onChange(routing.copy(order = textToList(it))) },
        label = { Text("Provider order (slugs, comma-separated)") },
        placeholder = { Text("anthropic, google-vertex") },
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = listToText(routing.only),
        onValueChange = { onChange(routing.copy(only = textToList(it))) },
        label = { Text("Only these providers") },
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = listToText(routing.ignore),
        onValueChange = { onChange(routing.copy(ignore = textToList(it))) },
        label = { Text("Ignore these providers") },
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = listToText(routing.fallbackModels),
        onValueChange = { onChange(routing.copy(fallbackModels = textToList(it))) },
        label = { Text("Fallback models (ids, comma-separated)") },
        placeholder = { Text("anthropic/claude-sonnet-4.5, deepseek/deepseek-chat") },
        supportingText = { Text("Tried in order when the primary model is down, rate-limited, or refuses") },
        modifier = Modifier.fillMaxWidth(),
    )

    RoutingToggle("Allow fallbacks beyond the list", routing.allowFallbacks) {
        onChange(routing.copy(allowFallbacks = it))
    }
    RoutingToggle("Require providers to support all parameters", routing.requireParameters) {
        onChange(routing.copy(requireParameters = it))
    }
    RoutingToggle("Block data-collecting providers", routing.dataCollection == "deny") {
        onChange(routing.copy(dataCollection = if (it) "deny" else null))
    }
    RoutingToggle("Zero Data Retention only", routing.zdr) {
        onChange(routing.copy(zdr = it))
    }

    Text(
        "Max price (USD per 1M tokens). Leave empty or tap the clear icon for no price limit.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    // Local edit buffers so a partial decimal entry ("0.") isn't snapped away while typing:
    // the parsed Double drives routing, the raw text drives the field.
    var promptPriceText by remember { mutableStateOf(routing.maxPricePrompt?.toString() ?: "") }
    var completionPriceText by remember { mutableStateOf(routing.maxPriceCompletion?.toString() ?: "") }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = promptPriceText,
            onValueChange = {
                promptPriceText = it
                onChange(routing.copy(maxPricePrompt = it.toDoubleOrNull()))
            },
            label = { Text("Max $/1M prompt") },
            singleLine = true,
            trailingIcon = {
                if (promptPriceText.isNotEmpty()) {
                    IconButton(onClick = {
                        promptPriceText = ""
                        onChange(routing.copy(maxPricePrompt = null))
                    }) {
                        Icon(HugeIcons.Cancel01, contentDescription = stringResource(R.string.accessibility_clear_text))
                    }
                }
            },
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = completionPriceText,
            onValueChange = {
                completionPriceText = it
                onChange(routing.copy(maxPriceCompletion = it.toDoubleOrNull()))
            },
            label = { Text("Max $/1M completion") },
            singleLine = true,
            trailingIcon = {
                if (completionPriceText.isNotEmpty()) {
                    IconButton(onClick = {
                        completionPriceText = ""
                        onChange(routing.copy(maxPriceCompletion = null))
                    }) {
                        Icon(HugeIcons.Cancel01, contentDescription = stringResource(R.string.accessibility_clear_text))
                    }
                }
            },
            modifier = Modifier.weight(1f),
        )
    }

    OutlinedTextField(
        value = listToText(routing.quantizations),
        onValueChange = { onChange(routing.copy(quantizations = textToList(it))) },
        label = { Text("Quantizations (e.g. fp8, fp16)") },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun RoutingToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ProviderConfigureClaude(
    provider: ProviderSetting.Claude,
    onEdit: (provider: ProviderSetting.Claude) -> Unit
) {
    provider.description()

    ProviderFilledTextField(
        value = provider.name,
        onValueChange = { onEdit(provider.copy(name = it)) },
        label = stringResource(R.string.setting_provider_page_name),
        maxLines = Int.MAX_VALUE,
    )

    ProviderBaseAddressField(provider.baseUrl) { onEdit(provider.copy(baseUrl = it)) }

    var keyVisible by remember { mutableStateOf(false) }
    ProviderFilledTextField(
        value = provider.apiKey,
        onValueChange = { onEdit(provider.copy(apiKey = it.trim())) },
        label = stringResource(R.string.setting_provider_page_api_key),
        maxLines = Int.MAX_VALUE,
        visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { keyVisible = !keyVisible }) {
                Icon(if (keyVisible) HugeIcons.ViewOff else HugeIcons.View, contentDescription = stringResource(if (keyVisible) R.string.accessibility_hide_password else R.string.accessibility_show_password))
            }
        },
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.setting_provider_page_enable))
        Switch(
            checked = provider.enabled,
            onCheckedChange = { onEdit(provider.copy(enabled = it)) }
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.setting_provider_page_claude_prompt_caching))
        Switch(
            checked = provider.promptCaching,
            onCheckedChange = { onEdit(provider.copy(promptCaching = it)) }
        )
    }

    if (provider.promptCaching) {
        Text(stringResource(R.string.setting_provider_page_claude_prompt_cache_ttl))
        SettingsSegmentedRow(modifier = Modifier.fillMaxWidth()) {
            ClaudePromptCacheTtl.entries.forEachIndexed { index, ttl ->
                SettingsSegment(

                    label = {
                        Text(
                            when (ttl) {
                                ClaudePromptCacheTtl.FIVE_MINUTES -> stringResource(R.string.setting_provider_page_claude_prompt_cache_ttl_5m)
                                ClaudePromptCacheTtl.ONE_HOUR -> stringResource(R.string.setting_provider_page_claude_prompt_cache_ttl_1h)
                            }
                        )
                    },
                    selected = provider.promptCacheTtl == ttl,
                    onClick = { onEdit(provider.copy(promptCacheTtl = ttl)) }
                )
            }
        }
    }
}

@Composable
private fun ProviderConfigureGoogle(
    provider: ProviderSetting.Google,
    onEdit: (provider: ProviderSetting.Google) -> Unit
) {
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val serviceAccountJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        try {
            val content = context.contentResolver.openInputStream(uri)
                ?.bufferedReader()
                ?.readText()
                ?: return@rememberLauncherForActivityResult
            val json = Json.parseToJsonElement(content).jsonObject
            val email = json["client_email"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            val key = json["private_key"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            requireNotNull(email)
            requireNotNull(key)
            // Import only the new account material; choose the project separately.
            onEdit(provider.copy(serviceAccountEmail = email, privateKey = key))
            toaster.show(context.getString(R.string.provider_account_imported), type = ToastType.Success)
        } catch (e: Exception) {
            toaster.show(context.getString(R.string.provider_account_import_failed), type = ToastType.Error)
        }
    }

    provider.description()

    OutlinedTextField(
        value = provider.name,
        onValueChange = { onEdit(provider.copy(name = it)) },
        label = { Text(stringResource(R.string.setting_provider_page_name)) },
        maxLines = Int.MAX_VALUE,
        modifier = Modifier.fillMaxWidth(),
    )

    if (!(provider.vertexAI && provider.useServiceAccount)) {
        var keyVisible by remember { mutableStateOf(false) }
        OutlinedTextField(
            value = provider.apiKey,
            onValueChange = { onEdit(provider.copy(apiKey = it.trim())) },
            label = { Text(stringResource(R.string.setting_provider_page_api_key)) },
            maxLines = Int.MAX_VALUE,
            modifier = Modifier.fillMaxWidth(),
            visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { keyVisible = !keyVisible }) {
                    Icon(if (keyVisible) HugeIcons.ViewOff else HugeIcons.View, contentDescription = stringResource(if (keyVisible) R.string.accessibility_hide_password else R.string.accessibility_show_password))
                }
            },
        )
    }

    if (!provider.vertexAI) {
        ProviderBaseAddressField(provider.baseUrl) { onEdit(provider.copy(baseUrl = it)) }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.setting_provider_page_enable))
        Switch(
            checked = provider.enabled,
            onCheckedChange = { onEdit(provider.copy(enabled = it)) }
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.setting_provider_page_vertex_ai))
        Switch(
            checked = provider.vertexAI,
            onCheckedChange = { onEdit(provider.copy(vertexAI = it)) }
        )
    }

    if (provider.vertexAI) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.setting_provider_page_use_service_account))
            Switch(
                checked = provider.useServiceAccount,
                onCheckedChange = { onEdit(provider.copy(useServiceAccount = it)) }
            )
        }
    }

    if (provider.vertexAI && provider.useServiceAccount) {
        OutlinedButton(
            onClick = { serviceAccountJsonLauncher.launch(arrayOf("application/json", "*/*")) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.setting_provider_page_import_service_account_json))
        }

        OutlinedTextField(
            value = provider.serviceAccountEmail,
            onValueChange = { onEdit(provider.copy(serviceAccountEmail = it.trim())) },
            label = { Text(stringResource(R.string.setting_provider_page_service_account_email)) },
            modifier = Modifier.fillMaxWidth(),
        )

        var privateKeyVisible by remember { mutableStateOf(false) }
        OutlinedTextField(
            value = provider.privateKey,
            onValueChange = { onEdit(provider.copy(privateKey = it.trim())) },
            label = { Text(stringResource(R.string.setting_provider_page_private_key)) },
            modifier = Modifier.fillMaxWidth(),
            maxLines = 6,
            minLines = 3,
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetbrainsMono),
            visualTransformation = if (privateKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { privateKeyVisible = !privateKeyVisible }) {
                    Icon(if (privateKeyVisible) HugeIcons.ViewOff else HugeIcons.View, contentDescription = stringResource(if (privateKeyVisible) R.string.accessibility_hide_password else R.string.accessibility_show_password))
                }
            },
        )

        ProviderDraftAddressField(provider.location, R.string.setting_provider_page_location) {
            onEdit(provider.copy(location = it))
        }
        ProviderDraftAddressField(provider.projectId, R.string.setting_provider_page_project_id) {
            onEdit(provider.copy(projectId = it))
        }
    }
}

@Composable
private fun ColumnScope.ProviderConfigureLlamaCpp(
    provider: ProviderSetting.LlamaCppLocal,
    onEdit: (ProviderSetting.LlamaCppLocal) -> Unit,
) {
    val vm = koinViewModel<SettingLocalLlmViewModel>(
        key = "configure-${LocalRuntime.LlamaCpp.displayName}",
        parameters = { parametersOf(LocalRuntime.LlamaCpp) },
    )
    val downloadProgress by vm.downloadProgress.collectAsStateWithLifecycle()
    val deleting by vm.deleting.collectAsStateWithLifecycle()
    val filesBusy = downloadProgress != null || deleting
    val errorMessage by vm.errorMessage.collectAsStateWithLifecycle()
    val installedModelFiles by vm.installedModelFiles.collectAsStateWithLifecycle()
    val perfTelemetry by vm.perfTelemetry.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val fileName = context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0) cursor.getString(nameIndex) else null
            } else null
        } ?: uri.lastPathSegment ?: "model.gguf"
        val inputStream = context.contentResolver.openInputStream(uri) ?: return@rememberLauncherForActivityResult
        vm.installPickedFile(inputStream, fileName)
    }

    provider.description()

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(id = R.string.setting_provider_page_enable), modifier = Modifier.weight(1f))
        Checkbox(
            checked = provider.enabled,
            onCheckedChange = { onEdit(provider.copy(enabled = it)) },
        )
    }

    OutlinedTextField(
        value = provider.name,
        onValueChange = { onEdit(provider.copy(name = it.trim())) },
        label = { Text(stringResource(id = R.string.setting_provider_page_name)) },
        modifier = Modifier.fillMaxWidth(),
        maxLines = 3,
    )

    // Installed model count — model management is on the Models tab (page 1).
    Text(
        text = stringResource(R.string.local_llm_installed_models_count, provider.models.size),
        style = MaterialTheme.typography.bodySmall,
    )

    // Install a GGUF the user already has on-device, via the storage file picker.
    OutlinedButton(
        onClick = { filePicker.launch(arrayOf("application/octet-stream")) },
        enabled = !filesBusy,
    ) {
        Text(stringResource(R.string.local_llm_llamacpp_import_action))
    }

    // Manage installed files — rename or delete each downloaded GGUF.
    if (installedModelFiles.isNotEmpty()) {
        Text(
            stringResource(R.string.local_llm_manage_files_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 8.dp),
        )
        installedModelFiles.sorted().forEach { fileName ->
            val registered = provider.models.firstOrNull { it.modelId == fileName }
            val model = registered ?: Model(modelId = fileName, displayName = fileName)
            InstalledModelRow(
                model = model,
                enabled = !filesBusy,
                // Visual GGUFs and projectors are managed as files, not chat models.
                visionUnavailable = false,
                allowVisionRetry = false,
                perfSample = perfTelemetry[model.modelId],
                onRename = { newName -> vm.renameModel(model.modelId, newName) },
                onDelete = { vm.deleteModel(model.modelId) },
                onRetryVision = {},
            )
        }
    }

    val mirrorEnabled by vm.downloadMirrorEnabled.collectAsStateWithLifecycle()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.local_llm_download_mirror),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
        )
        Switch(checked = mirrorEnabled, onCheckedChange = vm::setDownloadMirrorEnabled, enabled = !filesBusy)
    }

    // One card per preset, even when multiple immutable GGUF variants are available.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        Text(
            stringResource(R.string.local_llm_llamacpp_catalog_title),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            stringResource(R.string.local_llm_llamacpp_catalog_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LlamaCppCatalog.PRESET_GROUPS.forEach { variants ->
            LlamaCppCatalogEntryCard(
                variants = variants,
                installedModelFiles = installedModelFiles,
                downloadInProgress = filesBusy,
                onInstall = { vm.startManualDownload(it.resolveUrl()) },
            )
        }
    }

    // HuggingFace search: the public, unauthenticated model API filtered to GGUF repos. A
    // chosen file installs through the same startManualDownload path as the URL field and
    // the curated catalog above, so download/resume/magic-byte behaviour is identical.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        Text(
            stringResource(R.string.local_llm_hf_search_title),
            style = MaterialTheme.typography.titleSmall,
        )

        var hfQuery by remember { mutableStateOf("") }
        val hfSearchResults by vm.hfSearchResults.collectAsStateWithLifecycle()
        val hfSearchInProgress by vm.hfSearchInProgress.collectAsStateWithLifecycle()
        val hfSelectedRepoId by vm.hfSelectedRepoId.collectAsStateWithLifecycle()
        val hfSelectedRepoFiles by vm.hfSelectedRepoFiles.collectAsStateWithLifecycle()

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = hfQuery,
                onValueChange = { hfQuery = it },
                label = { Text(stringResource(R.string.local_llm_hf_search_placeholder)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = { vm.searchHuggingFace(hfQuery) },
                enabled = !hfSearchInProgress && hfQuery.isNotBlank(),
            ) {
                Text(stringResource(R.string.local_llm_hf_search_action))
            }
        }

        if (hfSearchInProgress) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        val selectedRepoId = hfSelectedRepoId
        if (selectedRepoId == null) {
            if (!hfSearchInProgress && hfQuery.isNotBlank() && hfSearchResults.isEmpty()) {
                Text(
                    stringResource(R.string.local_llm_hf_search_no_results),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            hfSearchResults.forEach { repo ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.selectHuggingFaceRepo(repo.id) },
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(repo.id, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(R.string.local_llm_hf_downloads_format, repo.downloads),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            TextButton(onClick = { vm.clearHuggingFaceSelection() }) {
                Text(stringResource(R.string.local_llm_hf_back_to_results))
            }
            when (val filesResult = hfSelectedRepoFiles) {
                null -> Text(
                    stringResource(R.string.local_llm_hf_loading_files),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                is HuggingFaceModelSearch.FilesResult.RequiresAccess -> Text(
                    stringResource(R.string.local_llm_hf_requires_access),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )

                is HuggingFaceModelSearch.FilesResult.Error -> Text(
                    stringResource(R.string.local_llm_hf_files_error_format, filesResult.message),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )

                is HuggingFaceModelSearch.FilesResult.Files -> if (filesResult.entries.isEmpty()) {
                    Text(
                        stringResource(R.string.local_llm_hf_no_gguf_files),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    filesResult.entries.forEach { file ->
                        HuggingFaceFileRow(
                            fileName = file.fileName,
                            sizeBytes = file.sizeBytes,
                            installed = file.fileName in installedModelFiles,
                            downloadInProgress = filesBusy,
                            onInstall = { vm.installFromHuggingFace(selectedRepoId, file.fileName) },
                        )
                    }
                }
            }
        }
    }

    // Download progress indicator.
    downloadProgress?.let { progress ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (progress.totalBytes != null && progress.totalBytes > 0) {
                LinearProgressIndicator(
                    progress = { progress.percent / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Text(
                text = stringResource(R.string.local_llm_download_progress, progress.percent),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }

    // Error text.
    errorMessage?.let { msg ->
        Text(
            text = stringResource(R.string.local_llm_status_error_format, msg),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun HuggingFaceFileRow(
    fileName: String,
    sizeBytes: Long,
    installed: Boolean,
    downloadInProgress: Boolean,
    onInstall: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(fileName, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = String.format(
                        java.util.Locale.US,
                        stringResource(R.string.local_llm_hf_file_size_gb_format),
                        sizeBytes / 1_000_000_000.0,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (installed) {
                Text(
                    text = stringResource(R.string.local_llm_catalog_installed),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Button(
                    onClick = onInstall,
                    enabled = !downloadInProgress,
                ) {
                    Text(stringResource(R.string.local_llm_catalog_install))
                }
            }
        }
    }
}

@Composable
private fun LlamaCppCatalogEntryCard(
    variants: List<LlamaCppCatalogEntry>,
    installedModelFiles: Set<String>,
    downloadInProgress: Boolean,
    onInstall: (LlamaCppCatalogEntry) -> Unit,
) {
    val primary = variants.first()
    var selectedFile by remember(primary.file) { mutableStateOf(primary.file) }
    val entry = variants.firstOrNull { it.file == selectedFile } ?: primary
    val installed = entry.file in installedModelFiles
    val context = LocalContext.current
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            Text(
                primary.presetTitle,
                style = MaterialTheme.typography.titleSmall,
            )
            if (variants.size > 1) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    variants.forEach { variant ->
                        FilterChip(
                            selected = selectedFile == variant.file,
                            enabled = !downloadInProgress,
                            onClick = { selectedFile = variant.file },
                            label = { Text(variant.variantLabel ?: variant.displayName) },
                        )
                    }
                }
            }

            Text(
                listOfNotNull(entry.repo, entry.pin?.license).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (entry.tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    entry.tags.forEach { tag ->
                        val labelRes = when (tag) {
                            "thinking" -> R.string.local_llm_catalog_tag_thinking
                            "tools" -> R.string.local_llm_catalog_tag_tools
                            else -> null
                        }
                        val label = labelRes?.let { stringResource(it) } ?: tag
                        SuggestionChip(
                            onClick = {},
                            enabled = false,
                            label = {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            colors = SuggestionChipDefaults.suggestionChipColors(
                                disabledContainerColor = MaterialTheme.colorScheme.surface,
                                disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }

            Text(
                text = if (entry.pin != null) {
                    android.text.format.Formatter.formatShortFileSize(context, entry.sizeBytes)
                } else String.format(
                    java.util.Locale.US,
                    stringResource(R.string.local_llm_catalog_size_format),
                    (entry.sizeBytes + entry.projectorSizeBytes) / 1_000_000_000.0,
                    entry.minMemGb,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (installed) {
                    Text(
                        text = stringResource(R.string.local_llm_catalog_installed),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Button(
                        onClick = { onInstall(entry) },
                        enabled = !downloadInProgress,
                    ) {
                        Text(stringResource(R.string.local_llm_catalog_install))
                    }
                }
            }
        }
    }
}

@Composable
private fun InstalledModelRow(
    model: Model,
    enabled: Boolean,
    visionUnavailable: Boolean,
    allowVisionRetry: Boolean,
    perfSample: com.clma.locallm.LocalRuntimePreferences.PerfSample?,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onRetryVision: () -> Unit,
) {
    var renaming by remember { mutableStateOf(false) }
    var renameText by remember(model.id) { mutableStateOf(model.displayName) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (renaming) {
        OutlinedTextField(
            value = renameText,
            onValueChange = { renameText = it },
            label = { Text(stringResource(R.string.local_llm_rename_label)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextButton(onClick = { renaming = false }) {
                Text(stringResource(R.string.cancel))
            }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = {
                    onRename(renameText)
                    renaming = false
                },
                enabled = enabled && renameText.isNotBlank() && renameText != model.displayName,
            ) {
                Text(stringResource(R.string.local_llm_rename_save))
            }
        }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(model.displayName, style = MaterialTheme.typography.bodyMedium)
                Text(
                    model.modelId,
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalContentColor.current.copy(alpha = 0.6f),
                )
                if (visionUnavailable) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.local_llm_vision_unavailable_caption),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        if (allowVisionRetry) {
                            TextButton(
                                onClick = onRetryVision,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            ) {
                                Text(
                                    stringResource(R.string.local_llm_vision_retry),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }
                perfSample?.let { sample ->
                    Text(
                        text = stringResource(
                            R.string.local_llm_perf_telemetry_format,
                            sample.prefillTps,
                            sample.decodeTps,
                        ) + if (sample.specDecodingEngaged) " · " +
                            stringResource(R.string.local_llm_spec_decoding_engaged_short)
                        else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalContentColor.current.copy(alpha = 0.7f),
                    )
                }
            }
            IconButton(enabled = enabled, onClick = { renaming = true }) {
                Icon(HugeIcons.Edit01, stringResource(R.string.local_llm_rename))
            }
            IconButton(enabled = enabled, onClick = { confirmDelete = true }) {
                Icon(HugeIcons.Delete01, stringResource(R.string.local_llm_delete))
            }
        }
    }

    if (confirmDelete) {
        AppAlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.local_llm_delete_confirm_title)) },
            text = { Text(stringResource(R.string.local_llm_delete_confirm_message, model.displayName)) },
            confirmButton = {
                DialogPrimaryButton(destructive = true, onClick = {
                    confirmDelete = false
                    onDelete()
                }) {
                    Text(stringResource(R.string.local_llm_delete))
                }
            },
            dismissButton = {
                DialogSecondaryButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}
