package com.clma.app.ui.components.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.clma.ai.ui.UIMessagePart
import com.clma.app.R
import com.clma.app.service.MessageQueueState
import com.clma.app.service.QueuedMessage
import com.clma.app.ui.hooks.ChatInputState
import kotlin.uuid.Uuid

/**
 * Panel listing queued messages with edit/remove actions and, when paused, a resume button.
 * Editing opens a dialog; if the dialog goes away without saving, the queue item is released
 * through [onFinishEdit] with null.
 */
@Composable
internal fun MessageQueuePanel(
    state: MessageQueueState,
    onRemove: (Uuid) -> Unit,
    onBeginEdit: (Uuid) -> QueuedMessage?,
    onFinishEdit: (Uuid, List<UIMessagePart>?) -> Unit,
    onResume: () -> Unit,
) {
    var editing by remember { mutableStateOf<QueuedMessage?>(null) }

    if (state.messages.isNotEmpty()) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("chat_message_queue"),
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                QueueHeader(state, onResume)
                LazyColumn(modifier = Modifier.heightIn(max = 180.dp)) {
                    itemsIndexed(state.messages, key = { _, message -> message.id }) { index, message ->
                        QueueRow(
                            index = index,
                            message = message,
                            onEdit = { editing = onBeginEdit(message.id) },
                            onRemove = { onRemove(message.id) },
                        )
                    }
                }
            }
        }
    }

    val message = editing
    if (message != null) {
        QueueEditDialog(
            message = message,
            onFinishEdit = onFinishEdit,
            onClose = { editing = null },
        )
    }
}

@Composable
private fun QueueHeader(state: MessageQueueState, onResume: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(
                if (state.paused) R.string.chat_page_queue_paused_count else R.string.chat_page_queue_pending_count,
                state.messages.size,
            ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 8.dp),
        )
        if (state.paused) {
            TextButton(onClick = onResume) { Text(stringResource(R.string.chat_page_queue_resume)) }
        }
    }
}

@Composable
private fun QueueRow(
    index: Int,
    message: QueuedMessage,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    val labels = mapOf(
        "image" to stringResource(R.string.chat_page_queue_image),
        "file" to stringResource(R.string.chat_page_queue_file),
        "audio" to stringResource(R.string.chat_page_queue_audio),
        "video" to stringResource(R.string.chat_page_queue_video),
    )
    val summary = message.parts.joinToString(" ") { part ->
        when (part) {
            is UIMessagePart.Text -> part.text
            is UIMessagePart.Image -> labels.getValue("image")
            is UIMessagePart.Document -> labels.getValue("file")
            is UIMessagePart.Audio -> labels.getValue("audio")
            is UIMessagePart.Video -> labels.getValue("video")
            else -> ""
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "${index + 1}. $summary",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        TextButton(enabled = !message.isEditing, onClick = onEdit) {
            Text(
                if (message.isEditing) stringResource(R.string.chat_page_queue_editing)
                else stringResource(R.string.edit)
            )
        }
        TextButton(enabled = !message.isEditing, onClick = onRemove) {
            Text(stringResource(R.string.chat_page_queue_remove))
        }
    }
}

@Composable
private fun QueueEditDialog(
    message: QueuedMessage,
    onFinishEdit: (Uuid, List<UIMessagePart>?) -> Unit,
    onClose: () -> Unit,
) {
    val input = remember(message.id) {
        ChatInputState().apply {
            editingMessage = message.id
            setContents(message.parts)
        }
    }
    val finishEdit by rememberUpdatedState(onFinishEdit)
    // Leaving the page or dismissing the dialog must release the queue item.
    DisposableEffect(message.id) {
        onDispose { finishEdit(message.id, null) }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.chat_page_queue_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (input.messageContent.isNotEmpty()) MediaFileInputRow(input)
                TextField(
                    state = input.textContent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chat_queue_edit_text"),
                    lineLimits = TextFieldLineLimits.MultiLine(
                        minHeightInLines = 3,
                        maxHeightInLines = 8,
                    ),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !input.isEmpty(),
                onClick = {
                    onFinishEdit(message.id, input.getContents())
                    onClose()
                },
            ) { Text(stringResource(R.string.chat_page_save)) }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) }
        },
    )
}
