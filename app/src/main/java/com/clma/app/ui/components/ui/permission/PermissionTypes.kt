package com.clma.app.ui.components.ui.permission

import android.Manifest
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.clma.app.R

/**
 * Describes one Android runtime permission for the permission UI.
 *
 * @param permission permission string, e.g. android.permission.CAMERA
 * @param displayName composable showing the permission name
 * @param usage composable explaining why the permission is needed
 * @param required whether the feature cannot work without it
 */
data class PermissionInfo(
    val permission: String,
    val displayName: @Composable () -> Unit,
    val usage: @Composable () -> Unit,
    val required: Boolean = false
)

enum class PermissionStatus {
    /** Not asked yet. */
    NotRequested,
    /** Granted. */
    Granted,
    /** Denied, but can be asked again. */
    Denied,
    /** Denied with "don't ask again". */
    DeniedPermanently
}

data class PermissionResult(
    val permission: String,
    val status: PermissionStatus,
    val isGranted: Boolean = status == PermissionStatus.Granted
)

data class MultiplePermissionResult(
    val results: Map<String, PermissionResult>,
    val allGranted: Boolean = results.values.all { it.isGranted },
    val allRequiredGranted: Boolean
)

private fun requiredPermission(
    permission: String,
    nameRes: Int,
    descRes: Int,
): PermissionInfo = PermissionInfo(
    permission = permission,
    displayName = { Text(stringResource(nameRes)) },
    usage = { Text(stringResource(descRes)) },
    required = true,
)

val PermissionCamera = requiredPermission(
    Manifest.permission.CAMERA,
    R.string.permission_camera,
    R.string.permission_camera_desc,
)

val PermissionRecordAudio = requiredPermission(
    Manifest.permission.RECORD_AUDIO,
    R.string.permission_microphone,
    R.string.permission_microphone_desc,
)

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
val PermissionNotification = requiredPermission(
    Manifest.permission.POST_NOTIFICATIONS,
    R.string.permission_notification,
    R.string.permission_notification_desc,
)

@RequiresApi(37)
val PermissionLocalNetwork = requiredPermission(
    Manifest.permission.ACCESS_LOCAL_NETWORK,
    R.string.permission_local_network,
    R.string.permission_local_network_desc,
)
