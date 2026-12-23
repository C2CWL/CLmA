package com.clma.app.ui.pages.chat

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.ai.provider.ModelType
import com.clma.app.R
import com.clma.app.data.ai.canReceiveHandoff
import com.clma.app.data.datastore.Settings
import com.clma.app.data.datastore.findModelById
import com.clma.app.data.datastore.findProvider
import com.clma.app.data.ai.ConversationHandoff
import com.clma.app.data.ai.HandoffDraft
import com.clma.app.ui.components.ai.ModelSelector
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.AppLoadingIndicator
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.utils.tryWriteClipboardText
import kotlin.uuid.Uuid

internal sealed interface HandoffUiState {
    data object Preparing : HandoffUiState
    data class Failed(val modelId: Uuid?) : HandoffUiState
    data class Review(
        val draft: HandoffDraft,
        val modelId: Uuid?,
        val send: Boolean,
        val saving: Boolean = false,
        val saveFailed: Boolean = false,
    ) : HandoffUiState
    data class Created(val id: Uuid) : HandoffUiState
}

@Composable
internal fun HandoffDialog(
    state: HandoffUiState,
    onDismiss: () -> Unit,
    onRetry: (Uuid) -> Unit,
    settings: Settings,
    onCreate: (String, Uuid?, Boolean) -> Unit,
) {
    val review = state as? HandoffUiState.Review
    var body by rememberSaveable(review?.draft?.body) { mutableStateOf(review?.draft?.body.orEmpty()) }
    val initialId = review?.modelId ?: (state as? HandoffUiState.Failed)?.modelId
    var selected by rememberSaveable(initialId) { mutableStateOf(initialId?.toString()) }
    val modelId = selected?.let { Uuid.parse(it) }
    val available = settings.canReceiveHandoff(modelId)
    var send by rememberSaveable(review?.send) { mutableStateOf(review?.send == true) }
    val saving = review?.saving == true
    val valid = body.isNotBlank() && body.trim().length <= ConversationHandoff.MAX_BODY_CHARS
    val context = LocalContext.current
    var copied by remember(body) { mutableStateOf(false) }

    AppAlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.chat_handoff_title)) },
        text = {
            when (state) {
                HandoffUiState.Preparing -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppLoadingIndicator(modifier = Modifier.size(24.dp))
                    Text(stringResource(R.string.chat_handoff_preparing))
                }
                is HandoffUiState.Failed -> Column {
                    Text(stringResource(R.string.chat_handoff_failed))
                    ModelSelector(modelId, settings.providers, ModelType.CHAT) { selected = it.id.toString() }
                }
                is HandoffUiState.Review -> Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val provider = settings.findModelById(modelId)?.findProvider(settings.providers)
                    Text(listOfNotNull(stringResource(R.string.chat_handoff_receiver), provider?.name).joinToString(" · "))
                    if (!saving) {
                        ModelSelector(modelId, settings.providers, ModelType.CHAT) { selected = it.id.toString() }
                    }
                    if (!available) Text(stringResource(R.string.chat_handoff_model_unavailable))
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !saving,
                        minLines = 3,
                        maxLines = 6,
                        isError = body.trim().length > ConversationHandoff.MAX_BODY_CHARS,
                        label = { Text(stringResource(R.string.chat_handoff_draft)) },
                    )
                    if (body.trim().length > ConversationHandoff.MAX_BODY_CHARS) {
                        Text(stringResource(R.string.chat_handoff_max_chars, ConversationHandoff.MAX_BODY_CHARS))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = send, onCheckedChange = { send = it }, enabled = !saving)
                        Text(stringResource(R.string.chat_handoff_review_desc))
                    }
                    if (state.saveFailed) Text(stringResource(R.string.chat_handoff_save_failed))
                    TextButton(onClick = { copied = context.tryWriteClipboardText(body) }, enabled = !saving && valid) {
                        Text(stringResource(if (copied) R.string.copied else R.string.copy))
                    }
                }
                is HandoffUiState.Created -> Unit
            }
        },
        dismissButton = {
            DialogSecondaryButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(R.string.cancel)) }
        },
        confirmButton = when (state) {
            is HandoffUiState.Failed -> ({
                DialogPrimaryButton(onClick = { modelId?.let(onRetry) }, enabled = available) {
                    Text(stringResource(R.string.chat_entry_retry))
                }
            })
            is HandoffUiState.Review -> ({
                DialogPrimaryButton(
                    onClick = { onCreate(body, modelId, send) },
                    enabled = valid && !saving && (!send || available),
                ) {
                    Text(stringResource(if (send) R.string.chat_handoff_send else R.string.chat_handoff_create))
                }
            })
            else -> null
        },
    )
}
