package com.clma.app.ui.pages.backup.tabs

import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.ui.components.ui.DialogPrimaryButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.clma.app.R

@Composable
internal fun PlainBackupWarningDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backup_archive_plain_title)) },
        text = { Text(stringResource(R.string.backup_archive_plain_note)) },
        dismissButton = {
            DialogSecondaryButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
        confirmButton = {
            DialogPrimaryButton(onClick = onConfirm) { Text(stringResource(R.string.backup_archive_plain_confirm)) }
        },
    )
}
