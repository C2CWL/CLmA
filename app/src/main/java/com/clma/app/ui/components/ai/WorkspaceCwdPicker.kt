package com.clma.app.ui.components.ai

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.concurrent.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.stringResource
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.ArrowTurnBackward
import me.rerere.hugeicons.stroke.Folder01
import com.clma.app.R
import com.clma.app.data.repository.WorkspaceRepository
import com.clma.workspace.WorkspaceFileEntry
import com.clma.workspace.WorkspaceStorageArea
import org.koin.compose.koinInject

private const val WORKSPACE_PREFIX = "/workspace"

internal fun pickerRelativePath(path: String?): String =
    path?.takeUnless { it.isBlank() }?.removePrefix("$WORKSPACE_PREFIX/")?.removePrefix(WORKSPACE_PREFIX).orEmpty()

internal fun pickerAbsolutePath(path: String): String =
    if (path.isBlank()) WORKSPACE_PREFIX else "$WORKSPACE_PREFIX/$path"

internal fun childDirectory(parent: String, input: String): String? {
    val leaf = input.trim()
    return when {
        leaf.isEmpty() || leaf == "." || leaf == ".." -> null
        '/' in leaf || '\\' in leaf -> null
        parent.isBlank() -> leaf
        else -> "$parent/$leaf"
    }
}

@Composable
fun WorkspaceCwdPickerSheet(
    workspaceId: String,
    currentCwd: String?,
    onSelectCwd: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val repository = koinInject<WorkspaceRepository>()
    var path by remember { mutableStateOf(pickerRelativePath(currentCwd)) }
    var listing by remember { mutableStateOf(emptyList<WorkspaceFileEntry>()) }
    var busy by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    var creating by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(path) {
        busy = true
        try {
            val children = withContext(Dispatchers.IO) {
                repository.listFiles(workspaceId, WorkspaceStorageArea.FILES, path)
            }
            listing = children.sortedWith(compareByDescending<WorkspaceFileEntry> { it.isDirectory }.thenBy { it.name })
            busy = false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            listing = emptyList()
            busy = false
        }
    }

    fun select(value: String?) {
        onSelectCwd(value)
        onDismiss()
    }

    fun create(invalid: String) {
        val target = childDirectory(path, draft)
        if (target == null) {
            error = invalid
            return
        }
        scope.launch {
            runCatching {
                repository.createDirectory(workspaceId, WorkspaceStorageArea.FILES, target)
            }.onSuccess {
                creating = false
                path = it.path
            }.onFailure { error = it.message ?: invalid }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.workspace_cwd_select_directory),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
            DirectoryCaption(stringResource(R.string.workspace_cwd_select_desc))
            DirectoryToolbar(
                path = path,
                up = { path = path.substringBeforeLast('/', "") },
                add = {
                    draft = ""
                    error = null
                    creating = true
                },
            )
            HorizontalDivider()
            DirectoryList(listing, busy) { path = it }
            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                if (currentCwd != null) {
                    TextButton(onClick = { select(null) }) { Text(stringResource(R.string.workspace_cwd_reset)) }
                }
                FilledTonalButton(onClick = { select(pickerAbsolutePath(path)) }) {
                    Text(stringResource(R.string.workspace_cwd_set))
                }
            }
        }
    }

    if (creating) {
        val invalid = stringResource(R.string.workspace_cwd_new_folder_invalid)
        FolderPrompt(
            name = draft,
            error = error,
            change = {
                draft = it
                error = null
            },
            submit = { create(invalid) },
            dismiss = { creating = false },
        )
    }
}

@Composable
private fun DirectoryCaption(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun DirectoryToolbar(path: String, up: () -> Unit, add: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = up, enabled = path.isNotBlank()) {
            Icon(HugeIcons.ArrowTurnBackward, stringResource(R.string.accessibility_navigate_up_directory))
        }
        Text(
            pickerAbsolutePath(path),
            Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        IconButton(onClick = add) { Icon(HugeIcons.Add01, stringResource(R.string.workspace_cwd_new_folder)) }
    }
}

@Composable
private fun DirectoryList(entries: List<WorkspaceFileEntry>, loading: Boolean, enter: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 350.dp)) {
        val folders = entries.filter { it.isDirectory }
        items(folders, key = { it.path }) { folder ->
            ListItem(
                modifier = Modifier.clickable { enter(folder.path) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingContent = {
                    Icon(HugeIcons.Folder01, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                },
            )
        }
        if (folders.isEmpty() && !loading) {
            item { DirectoryCaption(stringResource(R.string.workspace_cwd_no_subdirectories), Modifier.padding(16.dp)) }
        }
    }
}

@Composable
private fun FolderPrompt(
    name: String,
    error: String?,
    change: (String) -> Unit,
    submit: () -> Unit,
    dismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.workspace_cwd_new_folder)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = change,
                    label = { Text(stringResource(R.string.workspace_cwd_new_folder_hint)) },
                    singleLine = true,
                )
                if (error != null) Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = submit) { Text(stringResource(R.string.confirm)) }
        },
    )
}
