package com.clma.app.ui.pages.setting

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.clma.app.R
import com.clma.app.data.permissions.PermissionInventory
import com.clma.app.data.permissions.PermissionInventory.GrantAction
import com.clma.app.data.permissions.PermissionInventory.Group
import com.clma.app.data.permissions.PermissionInventory.Status
import com.clma.app.ui.components.ui.CardGroup

/**
 * Overview of the permissions the app uses. The rows come from [PermissionInventory], which reads
 * the manifest's uses-permission entries plus the accessibility and notification-listener service
 * bindings, so a permission added to the manifest later appears here without page changes.
 * Rows are grouped by how the permission is granted, and a row the user can act on opens the
 * runtime permission dialog or the matching system settings screen.
 */
@Composable
fun SettingPermissionsPage() {
    val context = LocalContext.current
    var rows by remember { mutableStateOf(PermissionInventory.build(context)) }
    fun reload() {
        rows = PermissionInventory.build(context)
    }

    val permissionDialog = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        reload()
    }

    // Returning from system settings can change grants, so re-read on every resume.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) reload()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val rowsByGroup = rows.groupBy { it.group }

    SettingSubPageScaffold(title = stringResource(R.string.setting_hub_permissions)) {
        for (group in Group.values()) {
            val groupRows = rowsByGroup[group] ?: continue
            if (groupRows.isEmpty()) continue
            item(key = group.name) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = groupHeading(group),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(start = 16.dp, top = 4.dp),
                    )
                    CardGroup {
                        groupRows.forEach { row ->
                            item(
                                onClick = grantClick(context, row, permissionDialog::launch),
                                headlineContent = { Text(row.label) },
                                supportingContent = { Text(row.description) },
                                trailingContent = { PermissionStatusLabel(row) },
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun grantClick(
    context: Context,
    row: PermissionInventory.Row,
    requestRuntime: (String) -> Unit,
): (() -> Unit)? = when (val action = row.grant) {
    is GrantAction.Runtime -> if (row.status == Status.GRANTED) null else ({ requestRuntime(action.permission) })
    is GrantAction.SystemSettings -> ({ context.startActivity(action.intent) })
    else -> null
}

@Composable
private fun PermissionStatusLabel(row: PermissionInventory.Row) {
    val canAct = row.grant !is GrantAction.None
    val (text, color) = when {
        row.status == Status.GRANTED ->
            R.string.setting_page_permissions_status_granted to MaterialTheme.colorScheme.primary
        row.status == Status.AUTO_GRANTED ->
            R.string.setting_page_permissions_status_auto_granted to MaterialTheme.colorScheme.outline
        !canAct ->
            R.string.setting_page_permissions_status_not_granted to MaterialTheme.colorScheme.outline
        else ->
            R.string.setting_page_permissions_status_denied to MaterialTheme.colorScheme.error
    }
    Text(text = stringResource(text), color = color, style = MaterialTheme.typography.labelSmall)
}

@Composable
private fun groupHeading(group: Group): String = stringResource(
    when (group) {
        Group.ServicesAndIntegrations -> R.string.setting_page_permissions_group_services
        Group.SpecialAccess -> R.string.setting_page_permissions_group_special
        Group.Runtime -> R.string.setting_page_permissions_group_runtime
        Group.AutoGranted -> R.string.setting_page_permissions_group_auto
    }
)
