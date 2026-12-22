package com.clma.app.ui.components.ui

import com.clma.app.utils.userMessage
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.dokar.sonner.ToastType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.FileImport
import me.rerere.hugeicons.stroke.Fullscreen
import com.clma.app.R
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.modifier.onClick

@Composable
fun TextArea(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    label: String = "",
    placeholder: String = "",
    minLines: Int = 5,
    maxLines: Int = 10,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    supportedFileTypes: Array<String> = arrayOf("text/*", "application/json"),
    enableFullscreen: Boolean = true,
    onImportError: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val toaster = LocalToaster.current
    var dialog by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            try {
                val imported = withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openInputStream(uri) ?: error(context.getString(R.string.ui_read_file))
                    stream.bufferedReader().use { it.readText() }
                }
                state.setTextAndPlaceCursorAtEnd(imported)
                toaster.show(context.getString(R.string.text_area_import_success), type = ToastType.Success)
            } catch (failure: Exception) {
                failure.printStackTrace()
                val reason = failure.userMessage(context)
                if (onImportError != null) onImportError(reason)
                else toaster.show(message = reason, type = ToastType.Error)
            }
        }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (label.isEmpty()) return@Column
        EditorActions(
            label, enableFullscreen,
            expand = { dialog = true },
            importFile = { picker.launch(supportedFileTypes) },
        )
        OutlinedTextField(
            state = state,
            modifier = Modifier.fillMaxWidth(),
            placeholder = hint(placeholder),
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = minLines, maxHeightInLines = maxLines),
            enabled = enabled,
            readOnly = readOnly,
        )
    }
    if (dialog) DraftDialog(state, placeholder.ifEmpty { label }) { dialog = false }
}

private fun hint(text: String): (@Composable () -> Unit)? =
    if (text.isEmpty()) null else ({ Text(text) })

@Composable
private fun EditorActions(label: String, fullscreen: Boolean, expand: () -> Unit, importFile: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (fullscreen) {
                Icon(
                    HugeIcons.Fullscreen,
                    stringResource(R.string.text_area_fullscreen_edit),
                    Modifier.onClick(onClick = expand).size(24.dp),
                )
            }
            Icon(
                HugeIcons.FileImport,
                stringResource(R.string.text_area_import_from_file),
                Modifier.onClick(onClick = importFile).size(24.dp),
            )
        }
    }
}

@Composable
private fun DraftDialog(state: TextFieldState, prompt: String, close: () -> Unit) {
    var draft by remember(state.text.toString()) { mutableStateOf(state.text.toString()) }
    BasicAlertDialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
            Surface(
                modifier = Modifier.widthIn(max = 800.dp).fillMaxHeight(0.9f),
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
            ) {
                Column(
                    Modifier.padding(8.dp).fillMaxSize(),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row {
                        TextButton(onClick = {
                            state.setTextAndPlaceCursorAtEnd(draft)
                            close()
                        }) { Text(stringResource(R.string.text_area_save)) }
                    }
                    TextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier.imePadding().fillMaxSize(),
                        shape = RoundedCornerShape(16.dp),
                        placeholder = hint(prompt),
                        colors = TextFieldDefaults.colors().copy(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                    )
                }
            }
        }
    }
}
