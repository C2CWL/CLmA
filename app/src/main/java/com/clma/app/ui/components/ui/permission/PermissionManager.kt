package com.clma.app.ui.components.ui.permission

import androidx.compose.runtime.Composable

/**
 * Hosts [content] and, while [permissionState] is waiting for the user to read the rationale,
 * shows the rationale dialog above it.
 *
 * Dialog actions:
 * - proceed: continue with the system permission request;
 * - cancel: drop the pending request;
 * - open settings: open the app settings page and then drop the pending request.
 */
@Composable
fun PermissionManager(
    permissionState: PermissionState,
    content: @Composable () -> Unit = {},
) {
    val rationalePermissions = permissionState.currentRationalePermissions
    val showRationale = permissionState.showRationaleDialog && rationalePermissions.isNotEmpty()
    if (showRationale) {
        PermissionRationaleDialog(
            permissions = rationalePermissions,
            permanentlyDeniedPermissions = permissionState.permanentlyDeniedPermissions,
            onProceed = { permissionState.proceedFromRationale() },
            onCancel = { permissionState.cancelPermissionRequest() },
            onOpenSettings = {
                permissionState.openAppSettings()
                permissionState.cancelPermissionRequest()
            },
        )
    }
    content()
}
