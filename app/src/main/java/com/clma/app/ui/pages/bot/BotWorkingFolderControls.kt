// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/RoomWorkingFolder.tsx, src/components/NewTaskFolderDialog.tsx
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import com.clma.app.R
import com.clma.app.data.datastore.BotWorkingFolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val WorkingFolderSaver = Saver<BotWorkingFolder?, ArrayList<String>>(
    save = { folder -> folder?.let { arrayListOf(it.uri, it.name) } },
    restore = { BotWorkingFolder(it[0], it[1]) },
)

@Composable
internal fun BotWorkingFolderControls(folder: BotWorkingFolder?, onChange: (BotWorkingFolder?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) scope.launch {
            loading = true
            val newFolder = withContext(Dispatchers.IO) {
                runCatching {
                    val document = DocumentFile.fromTreeUri(context, uri)
                    val name = document?.name ?: context.getString(R.string.bot_working_folder)
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    BotWorkingFolder(uri.toString(), name)
                }.getOrNull()
            }
            loading = false
            failed = newFolder == null
            if (newFolder != null) onChange(newFolder)
        }
    }
    Column {
        if (folder != null) MiuixText(stringResource(R.string.bot_working_folder_selected, folder.name))
        MiuixText(
            stringResource(R.string.bot_working_folder_read_access),
            style = MiuixTheme.textStyles.footnote1,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BotButton(enabled = !loading, onClick = {
                failed = false
                try {
                    launcher.launch(null)
                } catch (_: ActivityNotFoundException) {
                    failed = true
                }
            }) { MiuixText(stringResource(R.string.bot_working_folder_choose)) }
            if (folder != null) {
                BotButton(enabled = !loading, onClick = {
                    failed = false
                    onChange(null)
                }) { MiuixText(stringResource(R.string.bot_working_folder_clear)) }
            }
        }
        if (failed) MiuixText(stringResource(R.string.bot_working_folder_error), color = MiuixTheme.colorScheme.error)
    }
}
