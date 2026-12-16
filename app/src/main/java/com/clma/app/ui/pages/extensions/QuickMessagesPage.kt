package com.clma.app.ui.pages.extensions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.clma.app.ui.theme.SettingsTopBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.Edit01
import me.rerere.hugeicons.stroke.MoreVertical
import me.rerere.hugeicons.stroke.Zap
import com.clma.app.R
import com.clma.app.ui.components.ui.AppDropdownMenu
import com.clma.app.ui.components.ui.AppDropdownMenuItem
import com.clma.app.data.model.QuickMessage
import com.clma.app.ui.components.nav.BackButton
import com.clma.app.ui.components.ui.RikkaConfirmDialog
import com.clma.app.ui.theme.CustomColors
import com.clma.app.utils.plus
import org.koin.androidx.compose.koinViewModel


@Composable
fun QuickMessagesPage(vm: QuickMessagesVM = koinViewModel()) {
    val messages = vm.settings.collectAsStateWithLifecycle().value.quickMessages
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<QuickMessage?>(null) }
    var removing by remember { mutableStateOf<QuickMessage?>(null) }

    MessageList(
        messages = messages,
        add = { adding = true },
        edit = { editing = it },
        remove = { removing = it },
    )

    if (adding) {
        MessageEditor(null, { adding = false }) { title, body ->
            vm.addQuickMessage(title, body)
            adding = false
        }
    }
    editing?.let { original ->
        MessageEditor(original, { editing = null }) { title, body ->
            vm.updateQuickMessage(original.copy(title = title, content = body))
            editing = null
        }
    }

    RikkaConfirmDialog(
        show = removing != null,
        title = stringResource(R.string.quick_messages_page_delete_title),
        dismissText = stringResource(R.string.cancel),
        confirmText = stringResource(R.string.delete),
        onDismiss = { removing = null },
        onConfirm = {
            removing?.let { vm.deleteQuickMessage(it.id) }
            removing = null
        },
    ) {
        Text(stringResource(R.string.quick_messages_page_delete_message, removing?.title.orEmpty()))
    }
}

@Composable
private fun MessageEditor(
    source: QuickMessage?,
    close: () -> Unit,
    save: (String, String) -> Unit,
) {
    var name by rememberSaveable(source?.id) { mutableStateOf(source?.title.orEmpty()) }
    var body by rememberSaveable(source?.id) { mutableStateOf(source?.content.orEmpty()) }
    val heading = if (source == null) R.string.quick_messages_page_add_title else R.string.quick_messages_page_edit_title
    AlertDialog(
        title = { Text(stringResource(heading)) },
        onDismissRequest = close,
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && body.isNotBlank(),
                onClick = { save(name.trim(), body.trim()) },
            ) { Text(stringResource(R.string.assistant_page_save)) }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.assistant_page_quick_message_title)) },
                    value = name,
                    onValueChange = { name = it },
                )
                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                    maxLines = 8,
                    label = { Text(stringResource(R.string.assistant_page_quick_message_content)) },
                    value = body,
                    onValueChange = { body = it },
                )
            }
        },
    )
}

@Composable
private fun MessageList(
    messages: List<QuickMessage>,
    add: () -> Unit,
    edit: (QuickMessage) -> Unit,
    remove: (QuickMessage) -> Unit,
) {
    Scaffold(
        containerColor = CustomColors.topBarColors.containerColor,
        topBar = {
            SettingsTopBar(
                navigationIcon = { BackButton() },
                title = { Text(stringResource(R.string.assistant_page_quick_messages)) },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = add) {
                Icon(HugeIcons.Add01, stringResource(R.string.accessibility_add_quick_message))
            }
        },
    ) { padding ->
        LazyColumn(
            contentPadding = padding + PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (messages.isEmpty()) item { EmptyMessages() }
            items(messages, key = { it.id }) { message ->
                Card(colors = CustomColors.cardColorsOnSurfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                    ) {
                        Icon(HugeIcons.Zap, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        MessageSummary(message, Modifier.weight(1f).padding(start = 12.dp))
                        MessageActions({ edit(message) }, { remove(message) })
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyMessages() {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val type = MaterialTheme.typography
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
    ) {
        Icon(HugeIcons.Zap, null, Modifier.size(48.dp), tint = muted)
        Text(stringResource(R.string.quick_messages_page_empty_title), color = muted, style = type.bodyLarge)
        Text(stringResource(R.string.quick_messages_page_empty_hint), color = muted, style = type.bodySmall)
    }
}

@Composable
private fun MessageSummary(message: QuickMessage, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val title = message.title.ifBlank { stringResource(R.string.quick_messages_page_untitled) }
        val body = message.content.ifBlank { stringResource(R.string.quick_messages_page_empty_content) }
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmallEmphasized)
        Text(
            body,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MessageActions(edit: () -> Unit, remove: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    fun select(action: () -> Unit) {
        open = false
        action()
    }

    Box {
        IconButton(onClick = { open = true }) {
            Icon(HugeIcons.MoreVertical, stringResource(R.string.skills_page_more_actions))
        }
        AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            AppDropdownMenuItem(
                onClick = { select(edit) },
                leadingIcon = { Icon(HugeIcons.Edit01, null) },
                text = { Text(stringResource(R.string.edit)) },
            )
            AppDropdownMenuItem(
                onClick = { select(remove) },
                leadingIcon = { Icon(HugeIcons.Delete01, null) },
                text = { Text(stringResource(R.string.delete)) },
                destructive = true,
            )
        }
    }
}
