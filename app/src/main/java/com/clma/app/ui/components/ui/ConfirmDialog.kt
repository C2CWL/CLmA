package com.clma.app.ui.components.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

/**
 * Confirmation dialog with a primary confirm button and a secondary dismiss button.
 * Nothing is composed while [show] is false. Closing the dialog any other way (outside tap,
 * back) counts as dismiss.
 */
@Composable
fun RikkaConfirmDialog(
    show: Boolean,
    title: String,
    confirmText: String,
    dismissText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    text: @Composable () -> Unit,
) {
    if (!show) return
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = text,
        confirmButton = {
            DialogPrimaryButton(onClick = onConfirm) { Text(confirmText) }
        },
        dismissButton = {
            DialogSecondaryButton(onClick = onDismiss) { Text(dismissText) }
        },
    )
}
