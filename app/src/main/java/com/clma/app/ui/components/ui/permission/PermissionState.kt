package com.clma.app.ui.components.ui.permission

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat

/**
 * Tracks a fixed set of permissions and drives the rationale dialog and system requests.
 *
 * Android does not tell "never asked" apart from "permanently denied" directly, so the previous
 * status is remembered: if a permission is not granted, the system would not show a rationale,
 * and it was denied before, it is treated as permanently denied.
 */
@Stable
class PermissionState internal constructor(
    private val permissions: Set<PermissionInfo>,
    private val context: Context,
    private val activity: ComponentActivity
) {
    private val statuses = mutableStateMapOf<String, PermissionStatus>()
    val permissionStates: Map<String, PermissionStatus> = statuses

    var showRationaleDialog by mutableStateOf(false)
        private set

    var currentRationalePermissions by mutableStateOf<List<PermissionInfo>>(emptyList())
        private set

    private var multiLauncher: ActivityResultLauncher<Array<String>>? = null
    private var singleLauncher: ActivityResultLauncher<String>? = null

    init {
        updatePermissionStates()
    }

    internal fun setPermissionLaunchers(
        multiplePermissionLauncher: ActivityResultLauncher<Array<String>>,
        singlePermissionLauncher: ActivityResultLauncher<String>
    ) {
        multiLauncher = multiplePermissionLauncher
        singleLauncher = singlePermissionLauncher
    }

    private fun isGrantedBySystem(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun canShowRationale(permission: String): Boolean =
        activity.shouldShowRequestPermissionRationale(permission)

    fun updatePermissionStates() {
        for (info in permissions) {
            val previous = statuses[info.permission]
            statuses[info.permission] = when {
                isGrantedBySystem(info.permission) -> PermissionStatus.Granted
                canShowRationale(info.permission) -> PermissionStatus.Denied
                previous == PermissionStatus.Denied || previous == PermissionStatus.DeniedPermanently ->
                    PermissionStatus.DeniedPermanently
                else -> PermissionStatus.NotRequested
            }
        }
    }

    private fun statusOf(info: PermissionInfo): PermissionStatus? = statuses[info.permission]

    private fun isGranted(info: PermissionInfo) = statusOf(info) == PermissionStatus.Granted

    val allPermissionsGranted: Boolean
        get() = permissions.all(::isGranted)

    val allRequiredPermissionsGranted: Boolean
        get() = permissions.filter { it.required }.all(::isGranted)

    val deniedPermissions: List<PermissionInfo>
        get() = permissions.filterNot(::isGranted)

    private val permissionsNeedRationale: List<PermissionInfo>
        get() = permissions.filter { info ->
            val status = statusOf(info)
            (status == PermissionStatus.Denied && canShowRationale(info.permission)) ||
                status == PermissionStatus.DeniedPermanently
        }

    val permanentlyDeniedPermissions: List<PermissionInfo>
        get() = permissions.filter { statusOf(it) == PermissionStatus.DeniedPermanently }

    /** Asks for every permission not granted yet, showing the rationale first when needed. */
    fun requestPermissions() {
        val missing = deniedPermissions
        if (missing.isEmpty()) return
        val rationale = permissionsNeedRationale
        if (rationale.isNotEmpty()) {
            showRationale(rationale)
        } else {
            launchPermissionRequest(missing)
        }
    }

    /** Asks for one permission of the set. Unknown permissions are ignored. */
    fun requestPermission(permission: String) {
        val info = permissions.find { it.permission == permission } ?: return
        val status = statuses[permission] ?: return
        when (status) {
            PermissionStatus.Granted -> Unit
            PermissionStatus.Denied ->
                if (canShowRationale(permission)) showRationale(listOf(info))
                else singleLauncher?.launch(permission)
            PermissionStatus.DeniedPermanently -> showRationale(listOf(info))
            PermissionStatus.NotRequested -> singleLauncher?.launch(permission)
        }
    }

    private fun showRationale(list: List<PermissionInfo>) {
        currentRationalePermissions = list
        showRationaleDialog = true
    }

    /**
     * Called when the user accepts the rationale. If any of the shown permissions is permanently
     * denied the app settings page is opened, otherwise the system request is launched.
     */
    fun proceedFromRationale() {
        showRationaleDialog = false
        val shown = currentRationalePermissions
        val blocked = shown.any { statusOf(it) == PermissionStatus.DeniedPermanently }
        if (blocked) openAppSettings() else launchPermissionRequest(shown)
        currentRationalePermissions = emptyList()
    }

    fun cancelPermissionRequest() {
        showRationaleDialog = false
        currentRationalePermissions = emptyList()
    }

    private fun launchPermissionRequest(list: List<PermissionInfo>) {
        val names = list.map { it.permission }
        if (names.size == 1) {
            singleLauncher?.launch(names[0])
        } else {
            multiLauncher?.launch(names.toTypedArray())
        }
    }

    fun openAppSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
        activity.startActivity(intent)
    }

    /**
     * Re-checks every permission, e.g. after returning from the settings page. Unlike
     * [updatePermissionStates], a permission that was granted or denied before and is now neither
     * granted nor eligible for a rationale becomes permanently denied; one never requested stays
     * not requested.
     */
    fun refreshPermissionStates() {
        for (info in permissions) {
            val previous = statuses[info.permission]
            statuses[info.permission] = when {
                isGrantedBySystem(info.permission) -> PermissionStatus.Granted
                canShowRationale(info.permission) -> PermissionStatus.Denied
                previous == null || previous == PermissionStatus.NotRequested -> PermissionStatus.NotRequested
                else -> PermissionStatus.DeniedPermanently
            }
        }
    }

    internal fun handlePermissionResult(results: Map<String, Boolean>) {
        for ((permission, granted) in results) {
            statuses[permission] = when {
                granted -> PermissionStatus.Granted
                canShowRationale(permission) -> PermissionStatus.Denied
                else -> PermissionStatus.DeniedPermanently
            }
        }
    }

    internal fun handleSinglePermissionResult(permission: String, granted: Boolean) {
        handlePermissionResult(mapOf(permission to granted))
    }

    fun getPermissionResults(): MultiplePermissionResult {
        val results = permissions.associate { info ->
            val status = statuses[info.permission] ?: PermissionStatus.NotRequested
            info.permission to PermissionResult(permission = info.permission, status = status)
        }
        return MultiplePermissionResult(
            results = results,
            allRequiredGranted = permissions.filter { it.required }.all(::isGranted),
        )
    }
}
