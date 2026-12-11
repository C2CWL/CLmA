package com.clma.app.ui.pages.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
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
import com.clma.app.R
import com.clma.app.data.ai.ConversationHandoff
import com.clma.app.data.ai.HandoffDraft
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.AppLoadingIndicator
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.utils.tryWriteClipboardText
import kotlin.uuid.Uuid

internal sealed interface HandoffUiState {
    data object Preparing : HandoffUiState
    data object Failed : HandoffUiState
    data class Review(val draft: HandoffDraft, val saving: Boolean = false, val saveFailed: Boolean = false) : HandoffUiState
    data class Created(val id: Uuid) : HandoffUiState
}

@Composable
internal fun HandoffDialog(
    state: HandoffUiState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onCreate: (String) -> Unit,
) {
    val review = state as? HandoffUiState.Review
    var body by rememberSaveable(review?.draft?.body) { mutableStateOf(review?.draft?.body.orEmpty()) }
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
                HandoffUiState.Failed -> Text(stringResource(R.string.chat_handoff_failed))
                is HandoffUiState.Review -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.chat_handoff_review_desc))
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !saving,
                        minLines = 4,
                        maxLines = 8,
                        isError = body.trim().length > ConversationHandoff.MAX_BODY_CHARS,
                        label = { Text(stringResource(R.string.chat_handoff_draft)) },
                    )
                    if (body.trim().length > ConversationHandoff.MAX_BODY_CHARS) {
                        Text(stringResource(R.string.chat_handoff_max_chars, ConversationHandoff.MAX_BODY_CHARS))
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
            HandoffUiState.Failed -> ({
                DialogPrimaryButton(onClick = onRetry) { Text(stringResource(R.string.chat_entry_retry)) }
            })
            is HandoffUiState.Review -> ({
                DialogPrimaryButton(onClick = { onCreate(body) }, enabled = valid && !saving) {
                    Text(stringResource(R.string.chat_handoff_create))
                }
            })
            else -> null
        },
    )
}
