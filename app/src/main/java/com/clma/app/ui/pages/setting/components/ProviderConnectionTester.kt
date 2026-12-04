package com.clma.app.ui.pages.setting.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.ai.core.Tool
import com.clma.ai.provider.ModelType
import com.clma.ai.provider.ProviderManager
import com.clma.ai.provider.ProviderSetting
import com.clma.ai.provider.TextGenerationParams
import com.clma.ai.ui.StreamChunk
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.R
import com.clma.app.ui.components.ai.ModelSelector
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Connect
import org.koin.compose.koinInject

private enum class ProviderProbe(val label: Int) {
    STREAM(R.string.setting_provider_page_test_streaming),
    SINGLE(R.string.setting_provider_page_test_non_streaming),
    TOOL(R.string.setting_provider_page_test_tool_call),
}

@Composable
fun ProviderConnectionTester(internalProvider: ProviderSetting) {
    var showing by remember { mutableStateOf(false) }
    IconButton(onClick = { showing = true }) {
        Icon(HugeIcons.Connect, stringResource(R.string.provider_chat_readiness))
    }
    if (!showing) return

    val scope = rememberCoroutineScope()
    val manager = koinInject<ProviderManager>()
    var selected by remember(internalProvider) {
        mutableStateOf(internalProvider.models.firstOrNull { it.type == ModelType.CHAT && it.modelId.isNotBlank() })
    }
    var probe by remember { mutableStateOf(ProviderProbe.STREAM) }
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Boolean?>(null) }
    AppAlertDialog(
        onDismissRequest = { showing = false },
        title = { Text(stringResource(R.string.provider_chat_readiness)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.provider_chat_probe_description))
                ModelSelector(
                    modelId = selected?.id,
                    providers = listOf(internalProvider),
                    type = ModelType.CHAT,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (!running) {
                        selected = it
                        result = null
                    }
                }
                TextButton(onClick = {
                    probe = ProviderProbe.entries[(probe.ordinal + 1) % ProviderProbe.entries.size]
                    result = null
                }, enabled = !running) { Text(stringResource(probe.label)) }
                if (running) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                result?.let { success ->
                    Text(
                        stringResource(if (success) R.string.provider_chat_probe_success else R.string.provider_chat_probe_failed),
                        color = if (success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        dismissButton = {
            DialogSecondaryButton(onClick = { showing = false }) { Text(stringResource(R.string.cancel)) }
        },
        confirmButton = {
            DialogPrimaryButton(
                enabled = !running && selected?.modelId?.isNotBlank() == true,
                onClick = {
                    val picked = selected ?: return@DialogPrimaryButton
                    val selectedProbe = probe
                    val target = picked.providerOverwrite ?: internalProvider
                    val query = if (selectedProbe == ProviderProbe.TOOL) "Call the readiness_check tool." else "Reply with OK."
                    val tool = if (selectedProbe == ProviderProbe.TOOL) listOf(
                        Tool(name = "readiness_check", description = "Check whether a tool call can be returned.", execute = { emptyList() }),
                    ) else emptyList()
                    val params = TextGenerationParams(
                        model = picked.copy(tools = emptySet()),
                        maxTokens = 256,
                        tools = tool,
                        textToolCallParsing = false,
                        customHeaders = picked.customHeaders,
                        customBody = picked.customBodies,
                    )
                    running = true
                    result = null
                    scope.launch {
                        try {
                            result = withTimeoutOrNull(30_000) {
                                val provider = manager.getProviderByType(target)
                                if (selectedProbe == ProviderProbe.STREAM) {
                                    var hasText = false
                                    provider.streamText(target, listOf(UIMessage.user(query)), params).collect {
                                        if (it is StreamChunk.TextDelta && it.text.isNotBlank()) hasText = true
                                    }
                                    hasText
                                } else {
                                    provider.generateText(target, listOf(UIMessage.user(query)), params).message.parts.any {
                                        if (selectedProbe == ProviderProbe.TOOL) {
                                            it is UIMessagePart.Tool && it.toolName == "readiness_check"
                                        } else {
                                            it is UIMessagePart.Text && it.text.isNotBlank()
                                        }
                                    }
                                }
                            } ?: false
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            result = false
                        } finally {
                            running = false
                        }
                    }
                },
            ) { Text(stringResource(R.string.setting_provider_page_test)) }
        },
    )
}
