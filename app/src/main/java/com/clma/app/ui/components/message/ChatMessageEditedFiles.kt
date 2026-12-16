package com.clma.app.ui.components.message

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.clma.ai.ui.UIMessagePart
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.File02
import me.rerere.hugeicons.stroke.FileImport
import me.rerere.hugeicons.stroke.Share08
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.model.Assistant
import com.clma.app.data.repository.WorkspaceRepository
import com.clma.app.ui.components.ui.ImagePreviewDialog
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.pages.extensions.workspace.WorkspaceFileType
import com.clma.app.ui.pages.extensions.workspace.detectWorkspaceFileType
import com.clma.app.utils.FileOpenUtil
import com.clma.workspace.WorkspaceStorageArea
import com.dokar.sonner.ToastType
import org.koin.compose.koinInject
import java.io.File
import androidx.compose.ui.graphics.vector.ImageVector

private const val DEFAULT_VISIBLE_COUNT = 3
private val WORKSPACE_FILE_TOOL_NAMES = setOf("workspace_write_file", "workspace_edit_file")

internal fun editedFileLocation(path: String): Pair<WorkspaceStorageArea, String> {
    val clean = path.trimEnd('/')
    if (!clean.startsWith('/')) return WorkspaceStorageArea.FILES to clean
    val inWorkspace = clean == "/workspace" || clean.startsWith("/workspace/")
    val area = if (inWorkspace) WorkspaceStorageArea.FILES else WorkspaceStorageArea.LINUX
    val relative = if (inWorkspace) clean.removePrefix("/workspace") else clean
    return area to relative.trimStart('/')
}

private fun editedPaths(parts: List<UIMessagePart>): List<String> {
    val paths = linkedSetOf<String>()
    for (tool in parts.filterIsInstance<UIMessagePart.Tool>()) {
        if (tool.toolName !in WORKSPACE_FILE_TOOL_NAMES || !tool.isExecuted) continue
        val input = tool.inputAsJson() as? JsonObject ?: continue
        input["path"]?.jsonPrimitive?.contentOrNull?.let { paths.add(it) }
    }
    return paths.toList()
}

@Composable
internal fun EditedFilesList(
    parts: List<UIMessagePart>,
    assistant: Assistant?,
) {
    val workspace = assistant?.workspaceId?.toString() ?: return
    val paths = remember(parts) { editedPaths(parts) }
    if (paths.isEmpty()) return

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = koinInject<WorkspaceRepository>()
    val navigation = LocalNavController.current
    val toaster = LocalToaster.current
    var selected by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<String?>(null) }
    var all by remember { mutableStateOf(false) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { destination ->
        val path = selected
        selected = null
        if (path == null || destination == null) return@rememberLauncherForActivityResult
        val stream = context.contentResolver.openOutputStream(destination) ?: return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                val (area, name) = editedFileLocation(path)
                stream.use { repository.exportFile(workspace, area, name, it) }
            }
        }
    }

    suspend fun cache(folder: String, name: String, area: WorkspaceStorageArea, relative: String): File {
        val directory = File(context.cacheDir, folder).apply { mkdirs() }
        val copy = File(directory, name)
        copy.outputStream().use { repository.exportFile(workspace, area, relative, it) }
        return copy
    }

    fun reportFailure() {
        toaster.show(message = context.getString(R.string.attachment_open_failed), type = ToastType.Error)
    }

    fun open() {
        val path = selected ?: return
        selected = null
        val name = path.substringAfterLast('/')
        val (area, relative) = editedFileLocation(path)
        if (detectWorkspaceFileType(name) == WorkspaceFileType.TEXT) {
            navigation.navigate(Screen.WorkspaceFileEditor(workspace, area.name, relative))
            return
        }
        scope.launch {
            runCatching { cache("workspace_open", name, area, relative) }
                .onSuccess { copy ->
                    if (detectWorkspaceFileType(name) == WorkspaceFileType.IMAGE) {
                        preview = copy.absolutePath
                    } else {
                        FileOpenUtil.open(context, copy).onFailure { reportFailure() }
                    }
                }
                .onFailure { reportFailure() }
        }
    }

    fun share() {
        val path = selected ?: return
        selected = null
        scope.launch {
            runCatching {
                val (area, relative) = editedFileLocation(path)
                val copy = cache("workspace_share", path.substringAfterLast('/'), area, relative)
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", copy)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/octet-stream"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(send, null))
            }
        }
    }

    EditedFileChips(paths, all, expand = { all = true }, select = { selected = it })
    selected?.let { path ->
        EditedFileMenu(
            name = remember(path) { path.substringAfterLast('/') },
            dismiss = { selected = null },
            open = { open() },
            export = { selected?.let { save.launch(it.substringAfterLast('/')) } },
            share = { share() },
        )
    }
    preview?.let { ImagePreviewDialog(images = listOf(it), onDismissRequest = { preview = null }) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditedFileChips(paths: List<String>, showAll: Boolean, expand: () -> Unit, select: (String) -> Unit) {
    val visible = if (showAll) paths else paths.take(DEFAULT_VISIBLE_COUNT)
    val shape = RoundedCornerShape(50)
    val inset = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
    FlowRow(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        visible.forEach { path ->
            val name = remember(path) { path.substringAfterLast('/') }
            Surface(onClick = { select(path) }, color = MaterialTheme.colorScheme.tertiaryContainer, shape = shape) {
                Row(inset, Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                    Icon(HugeIcons.File02, null, Modifier.size(16.dp))
                    Text(
                        name,
                        Modifier.widthIn(max = 200.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
        val remaining = paths.size - visible.size
        if (remaining > 0) {
            Surface(onClick = expand, color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = shape) {
                Text("+$remaining", inset, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun EditedFileMenu(
    name: String,
    dismiss: () -> Unit,
    open: () -> Unit,
    export: () -> Unit,
    share: () -> Unit,
) {
    ModalBottomSheet(
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        onDismissRequest = dismiss,
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            EditedFileAction(HugeIcons.File02, "打开", open)
            EditedFileAction(HugeIcons.FileImport, stringResource(R.string.common_export), export)
            EditedFileAction(HugeIcons.Share08, stringResource(R.string.common_share), share)
        }
    }
}

@Composable
private fun EditedFileAction(icon: ImageVector, label: String, action: () -> Unit) {
    Card(shape = MaterialTheme.shapes.medium, onClick = action) {
        Row(Modifier.padding(16.dp).fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Icon(icon, null, Modifier.padding(4.dp))
            Text(label, style = MaterialTheme.typography.titleMedium)
        }
    }
}
