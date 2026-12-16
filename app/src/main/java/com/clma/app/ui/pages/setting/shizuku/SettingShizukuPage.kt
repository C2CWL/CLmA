package com.clma.app.ui.pages.setting.shizuku

import android.content.Context
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.clma.app.ui.theme.SettingsTopBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import com.dokar.sonner.ToastType
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.ui.components.ui.CardGroupScope
import com.clma.app.ui.context.LocalNavController
import com.clma.app.shizuku.ShizukuManager
import com.clma.app.shizuku.ShizukuStatus
import com.clma.app.ui.components.nav.BackButton
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.theme.CustomColors
import rikka.shizuku.Shizuku

private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
private const val SHIZUKU_RELEASES_URL = "https://github.com/RikkaApps/Shizuku/releases/latest"

private fun Context.openShizuku() {
    runCatching {
        val target = packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
            ?: Intent(Intent.ACTION_VIEW, Uri.parse(SHIZUKU_RELEASES_URL))
        startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
private fun ObserveShizuku(refresh: () -> Unit, reportPermission: (Boolean) -> Unit) {
    DisposableEffect(Unit) {
        val connected = Shizuku.OnBinderReceivedListener { refresh() }
        val disconnected = Shizuku.OnBinderDeadListener { refresh() }
        val result = Shizuku.OnRequestPermissionResultListener { _, code ->
            refresh()
            reportPermission(code == PackageManager.PERMISSION_GRANTED)
        }
        with(ShizukuManager) {
            addBinderReceivedListener(connected)
            addBinderDeadListener(disconnected)
            addRequestPermissionResultListener(result)
        }
        onDispose {
            with(ShizukuManager) {
                removeBinderReceivedListener(connected)
                removeBinderDeadListener(disconnected)
                removeRequestPermissionResultListener(result)
            }
        }
    }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val listener = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        owner.lifecycle.addObserver(listener)
        onDispose { owner.lifecycle.removeObserver(listener) }
    }
}

private fun CardGroupScope.statusRow(
    title: Int,
    active: Boolean,
    positive: Int,
    negative: Int,
    action: (() -> Unit)? = null,
) {
    val detail = if (active) positive else negative
    item(
        onClick = action,
        headlineContent = { Text(stringResource(title)) },
        supportingContent = { Text(stringResource(detail)) },
        leadingContent = {
            val colors = MaterialTheme.colorScheme
            val tint = if (active) colors.primary else colors.error
            Canvas(Modifier.size(10.dp).padding(end = 4.dp, top = 2.dp)) {
                drawCircle(color = tint)
            }
        },
    )
}

private fun CardGroupScope.shizukuRows(
    status: ShizukuStatus,
    openApp: () -> Unit,
    serviceUnavailable: () -> Unit,
) {
    val running = status == ShizukuStatus.PERMISSION_DENIED || status == ShizukuStatus.READY
    statusRow(
        R.string.setting_shizuku_status_app,
        status != ShizukuStatus.NOT_INSTALLED,
        R.string.setting_shizuku_status_app_installed,
        R.string.setting_shizuku_status_app_missing,
        openApp,
    )
    statusRow(
        R.string.setting_shizuku_status_service,
        running,
        R.string.setting_shizuku_status_service_running,
        R.string.setting_shizuku_status_service_not_running,
    )
    statusRow(
        R.string.setting_shizuku_status_permission,
        status == ShizukuStatus.READY,
        R.string.setting_shizuku_status_permission_granted,
        R.string.setting_shizuku_status_permission_missing,
    ) {
        if (!running) serviceUnavailable() else ShizukuManager.requestPermission()
    }
}

@Composable
fun SettingShizukuPage() {
    val nav = LocalNavController.current
    val context = LocalContext.current
    val toaster = LocalToaster.current
    var status by remember { mutableStateOf(ShizukuManager.status(context)) }

    ObserveShizuku(refresh = { status = ShizukuManager.status(context) }) { granted ->
        if (granted) {
            toaster.show(
                context.getString(R.string.setting_shizuku_toast_permission_granted),
                type = ToastType.Success,
            )
        } else {
            toaster.show(
                context.getString(R.string.setting_shizuku_toast_permission_denied),
                type = ToastType.Error,
            )
        }
    }

    Scaffold(
        containerColor = CustomColors.topBarColors.containerColor,
        topBar = {
            SettingsTopBar(
                navigationIcon = { BackButton() },
                title = { Text(stringResource(R.string.setting_shizuku_title)) },
            )
        },
    ) { insets ->
        val body = Modifier.fillMaxSize().padding(insets).padding(16.dp)
        Column(
            modifier = body.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CardGroup(title = { Text(stringResource(R.string.setting_shizuku_section_status)) }) {
                shizukuRows(status, openApp = { context.openShizuku() }) {
                    toaster.show(
                        context.getString(R.string.setting_shizuku_toast_service_not_running),
                        type = ToastType.Error,
                    )
                }
            }
            CardGroup {
                item(onClick = { nav.navigate(Screen.VirtualDisplays) }) {
                    Text(stringResource(R.string.virtual_display_manage_title))
                }
            }
            CardGroup(title = { Text(stringResource(R.string.setting_shizuku_section_help)) }) {
                item(supportingContent = { Text(stringResource(R.string.setting_shizuku_help_body)) }) {
                    Text(stringResource(R.string.setting_shizuku_help_title))
                }
            }
        }
    }
}
