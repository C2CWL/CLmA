package com.clma.app.ui.components.ui.permission

import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Creates and remembers a [PermissionState] for [permissions]. Must be called inside a
 * ComponentActivity. The state is refreshed whenever the lifecycle starts or resumes, so changes
 * made in the system settings are picked up.
 */
@Composable
fun rememberPermissionState(
    permissions: Set<PermissionInfo>
): PermissionState {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
        ?: throw IllegalStateException("rememberPermissionState must be used within a ComponentActivity")

    val state = remember(permissions) { PermissionState(permissions, context, activity) }

    val multiLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = { results -> state.handlePermissionResult(results) },
    )

    // The single-permission callback only reports granted/denied, so the permission is inferred:
    // the first permission shown in the rationale, otherwise the first one not granted.
    val singleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            val requested = state.currentRationalePermissions.firstOrNull()?.permission
                ?: state.deniedPermissions.firstOrNull()?.permission
            if (requested != null) state.handleSinglePermissionResult(requested, granted)
        },
    )

    LaunchedEffect(multiLauncher, singleLauncher) {
        state.setPermissionLaunchers(multiLauncher, singleLauncher)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) {
                state.refreshPermissionStates()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        state.updatePermissionStates()
    }

    return state
}

@Composable
fun rememberPermissionState(
    permission: String,
    displayName: @Composable () -> Unit,
    usage: @Composable () -> Unit,
    required: Boolean = false
): PermissionState = rememberPermissionState(
    permissions = setOf(
        PermissionInfo(
            permission = permission,
            displayName = displayName,
            usage = usage,
            required = required,
        )
    )
)

@Composable
fun rememberPermissionState(
    info: PermissionInfo
): PermissionState = rememberPermissionState(permissions = setOf(info))
