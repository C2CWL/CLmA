package com.clma.app.ui.components.ai

import com.clma.app.utils.userMessage
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Deferred
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.R
import com.clma.app.ui.components.ui.MiuixNumberInput
import com.clma.app.ui.components.ui.AppLoadingIndicator
import androidx.compose.runtime.MutableState

private fun tokenThousands(input: String): Int? =
    input.toIntOrNull()?.coerceIn(1, Int.MAX_VALUE / 1_000)

internal fun compressionTokens(input: String, fallback: Int): Int {
    val thousands = tokenThousands(input) ?: return fallback
    return (thousands.toLong() * 1_000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}

@Composable
fun CompressContextDialog(
    defaultTargetTokens: Int,
    onDismiss: () -> Unit,
    onConfirm: (additionalPrompt: String, targetTokens: Int, keepRecentMessages: Int) -> Deferred<Result<Unit>>
) {
    val errorContext = LocalContext.current
    var prompt by remember { mutableStateOf("") }
    val thousands = remember(defaultTargetTokens) { mutableStateOf("") }
    var recent by remember { mutableStateOf(32) }
    var request by remember { mutableStateOf<Deferred<Result<Unit>>?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    val busy = request?.isActive == true

    LaunchedEffect(request) {
        val pending = request ?: return@LaunchedEffect
        // Only failures returned inside Result are displayed.
        val result = runCatching { pending.await() }.getOrNull()
        if (result != null) {
            val cause = result.exceptionOrNull()
            if (cause == null) onDismiss() else failure = cause.userMessage(errorContext, provider = true)
        }
        request = null
    }

    AppAlertDialog(
        title = { Text(stringResource(R.string.chat_page_compress_context_title)) },
        onDismissRequest = { if (!busy) onDismiss() },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (busy) {
                    CompressionProgress()
                } else {
                    Text(stringResource(R.string.chat_page_compress_context_desc))
                    TokenBudgetField(defaultTargetTokens, thousands)
                    MiuixNumberInput(
                        modifier = Modifier.fillMaxWidth(),
                        label = stringResource(R.string.chat_page_compress_keep_recent),
                        value = recent,
                        onValueChange = { recent = it },
                    )
                    CompressionPrompt(prompt) { prompt = it }
                    CompressionWarning(stringResource(R.string.chat_page_compress_warning))
                    failure?.let { CompressionWarning(it) }
                }
            }
        },
        confirmButton = {
            if (busy) {
                CompressionCancel {
                    request?.cancel()
                    request = null
                }
            } else {
                DialogPrimaryButton(onClick = {
                    failure = null
                    val budget = compressionTokens(thousands.value, defaultTargetTokens)
                    request = onConfirm(prompt, budget, recent)
                }) { Text(stringResource(R.string.confirm)) }
            }
        },
        dismissButton = if (busy) null else ({ CompressionCancel(onDismiss) }),
    )
}

@Composable
private fun TokenBudgetField(defaultTokens: Int, input: MutableState<String>) {
    Text(stringResource(R.string.chat_page_compress_target_tokens), style = MaterialTheme.typography.labelMedium)
    MiuixTextField(
        modifier = Modifier.fillMaxWidth().onFocusChanged {
            if (!it.isFocused) input.value = tokenThousands(input.value)?.toString().orEmpty()
        },
        value = input.value,
        onValueChange = { input.value = it.filter(Char::isDigit).take(7) },
        label = ((defaultTokens + 999L) / 1_000L).toString(),
        trailingIcon = { Text("k") },
        useLabelAsPlaceholder = true,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@Composable
private fun CompressionPrompt(text: String, update: (String) -> Unit) {
    MiuixTextField(
        modifier = Modifier.fillMaxWidth(),
        label = stringResource(R.string.chat_page_compress_additional_prompt),
        value = text,
        onValueChange = update,
        maxLines = 4,
    )
    if (text.isEmpty()) {
        Text(
            stringResource(R.string.chat_page_compress_additional_prompt_hint),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun CompressionWarning(message: String) {
    Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun CompressionCancel(cancel: () -> Unit) {
    DialogSecondaryButton(onClick = cancel) { Text(stringResource(R.string.cancel)) }
}

@Composable
private fun CompressionProgress() {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        AppLoadingIndicator(modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.chat_page_compressing))
    }
}
