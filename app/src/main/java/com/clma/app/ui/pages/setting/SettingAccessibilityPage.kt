package com.clma.app.ui.pages.setting

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.clma.app.ui.theme.SettingsTopBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.DisposableEffect
import com.dokar.sonner.ToastType
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import com.clma.app.R
import com.clma.app.data.ai.tools.local.AccessibilityServiceHandle
import com.clma.app.data.ai.tools.local.PermissionHelper
import com.clma.app.data.permissions.KeepAliveVendor
import com.clma.app.data.permissions.keepAliveVendorOf
import com.clma.app.service.ActionLogEntry
import com.clma.app.service.LegacyComponentNames
import com.clma.app.service.RikkaAccessibilityService
import com.clma.app.shizuku.ACCESSIBILITY_REPAIR_TIMEOUT_MS
import com.clma.app.shizuku.ShizukuManager
import com.clma.app.shizuku.ShizukuStatus
import com.clma.app.shizuku.buildAccessibilityRepairCommand
import com.clma.app.ui.components.nav.BackButton
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.context.LocalToaster
import com.clma.app.ui.theme.CustomColors
import java.io.File
import java.io.FileOutputStream
import android.content.Context
import android.graphics.Bitmap
import com.clma.app.service.RikkaAccessibilityService.ScreenshotOutcome
import com.clma.app.ui.components.ui.CardGroupScope

@Composable
fun SettingAccessibilityPage() {
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val scope = rememberCoroutineScope()
    var service by remember { mutableStateOf(RikkaAccessibilityService.instance) }
    var enabled by remember { mutableStateOf(AccessibilityServiceHandle.isEnabledInSettings(context)) }
    var overlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var exempt by remember { mutableStateOf(PermissionHelper.ignoresBatteryOptimizations(context)) }
    val stopped = remember { MutableStateFlow(false) }
    val emptyLog = remember { MutableStateFlow<List<ActionLogEntry>>(emptyList()) }
    val running by (service?.running ?: stopped).collectAsStateWithLifecycle()
    val log by (service?.lastActions ?: emptyLog).collectAsStateWithLifecycle()

    val captureSuccess = stringResource(R.string.setting_page_accessibility_capture_ok_toast)
    val captureError = stringResource(R.string.setting_page_accessibility_capture_fail_toast)
    val repairSuccess = stringResource(R.string.setting_page_accessibility_repair_ok_toast)
    val repairError = stringResource(R.string.setting_page_accessibility_repair_fail_toast)
    val missing = stringResource(R.string.setting_page_accessibility_repair_shizuku_not_installed)
    val offline = stringResource(R.string.setting_page_accessibility_repair_shizuku_not_running)
    val denied = stringResource(R.string.setting_page_accessibility_repair_shizuku_permission_denied)

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val listener = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
            service = RikkaAccessibilityService.instance
            enabled = AccessibilityServiceHandle.isEnabledInSettings(context)
            overlay = Settings.canDrawOverlays(context)
            exempt = PermissionHelper.ignoresBatteryOptimizations(context)
        }
        owner.lifecycle.addObserver(listener)
        onDispose { owner.lifecycle.removeObserver(listener) }
    }
    LaunchedEffect(Unit) {
        while (true) {
            val current = RikkaAccessibilityService.instance
            if (current != service) service = current
            if (current == null) {
                val configured = AccessibilityServiceHandle.isEnabledInSettings(context)
                if (configured != enabled) enabled = configured
            }
            delay(1_000)
        }
    }

    val vendor = remember { keepAliveVendorOf(Build.MANUFACTURER, Build.BRAND) }

    fun repair() {
        scope.launch {
            val problem = when (ShizukuManager.status(context)) {
                ShizukuStatus.NOT_INSTALLED -> missing
                ShizukuStatus.NOT_RUNNING -> offline
                ShizukuStatus.PERMISSION_DENIED -> denied
                ShizukuStatus.READY -> null
            }
            if (problem != null) {
                toaster.show(problem, type = ToastType.Error)
                return@launch
            }

            val output = requestRepair(context)
            val verified = AccessibilityServiceHandle.isEnabledInSettings(context)
            enabled = verified
            service = RikkaAccessibilityService.instance
            if (verified) {
                toaster.show(repairSuccess)
            } else {
                toaster.show(String.format(repairError, output.toString().take(200)), type = ToastType.Error)
            }
        }
    }

    fun capture() {
        scope.launch {
            when (val result = RikkaAccessibilityService.instance?.captureScreenshot(0)) {
                is ScreenshotOutcome.Success -> {
                    val name = saveDiagnostic(context, result.bitmap)
                    toaster.show(String.format(captureSuccess, name))
                }
                is ScreenshotOutcome.Failure ->
                    toaster.show(String.format(captureError, result.reason), type = ToastType.Error)
                null -> toaster.show(String.format(captureError, context.getString(R.string.ui_unavailable)), type = ToastType.Error)
            }
        }
    }

    Scaffold(
        containerColor = CustomColors.topBarColors.containerColor,
        topBar = {
            SettingsTopBar(
                navigationIcon = { BackButton() },
                title = { Text(stringResource(R.string.setting_page_accessibility)) },
            )
        },
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(padding).padding(16.dp).fillMaxSize().verticalScroll(rememberScrollState()),
        ) {
            ServiceStatus(context, running, enabled, ::repair)
            PowerSettings(context, vendor, exempt)
            OverlaySettings(context, overlay)
            SectionLabel(R.string.setting_page_accessibility_diagnostics_section)
            CardGroup { row(R.string.setting_page_accessibility_capture_diag, click = ::capture) }
            SectionLabel(R.string.setting_page_accessibility_recent_section)
            RecentActions(log)
        }
    }
}

private suspend fun requestRepair(context: Context) = ShizukuManager.exec(
    context,
    buildAccessibilityRepairCommand(LegacyComponentNames.accessibilityService(context).flattenToString()),
    ACCESSIBILITY_REPAIR_TIMEOUT_MS,
)

private fun saveDiagnostic(context: Context, bitmap: Bitmap): String {
    val directory = File(context.cacheDir, "screenshots")
    directory.mkdirs()
    val destination = File(directory, "diag-${System.currentTimeMillis()}.png")
    try {
        FileOutputStream(destination).use { stream ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
    } finally {
        bitmap.recycle()
    }
    return destination.name
}

@Composable
private fun SectionLabel(label: Int, first: Boolean = false) {
    Text(
        stringResource(label),
        modifier = if (first) Modifier.padding(start = 16.dp) else Modifier.padding(start = 16.dp, top = 8.dp),
        style = MaterialTheme.typography.titleSmall,
    )
}

private fun CardGroupScope.row(title: Int, help: Int? = null, click: (() -> Unit)? = null) {
    val description: (@Composable () -> Unit)? = if (help == null) null else {
        { Text(stringResource(help)) }
    }
    item(
        onClick = click,
        supportingContent = description,
        headlineContent = { Text(stringResource(title)) },
    )
}

private fun Context.openPackageSettings(action: String) {
    val address = Uri.parse("package:$packageName")
    startActivity(Intent(action, address).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
private fun ServiceStatus(context: Context, running: Boolean, configured: Boolean, repair: () -> Unit) {
    SectionLabel(R.string.setting_page_accessibility_status_section, first = true)
    CardGroup {
        when {
            running -> row(R.string.setting_page_accessibility_status_running)
            configured -> row(R.string.setting_page_accessibility_status_enabled_not_connected, R.string.setting_page_accessibility_status_enabled_help)
            else -> row(R.string.setting_page_accessibility_status_not_running, R.string.setting_page_accessibility_status_help)
        }
        row(R.string.setting_page_accessibility_open_settings) {
            context.startActivity(PermissionHelper.accessibilitySettingsIntent())
        }
        row(R.string.setting_page_accessibility_repair, R.string.setting_page_accessibility_repair_desc, repair)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            row(R.string.setting_page_accessibility_restricted_title, R.string.setting_page_accessibility_restricted_help)
            row(R.string.setting_page_accessibility_open_app_info) { context.openPackageSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS) }
        }
    }
}

@Composable
private fun PowerSettings(context: Context, vendor: KeepAliveVendor, exempt: Boolean) {
    val (title, body) = when (vendor) {
        KeepAliveVendor.VIVO -> R.string.setting_page_accessibility_keepalive_title_vivo to
            R.string.setting_page_accessibility_keepalive_body_vivo
        KeepAliveVendor.XIAOMI -> R.string.setting_page_accessibility_keepalive_title_xiaomi to
            R.string.setting_page_accessibility_keepalive_body_xiaomi
        KeepAliveVendor.HUAWEI -> R.string.setting_page_accessibility_keepalive_title_huawei to
            R.string.setting_page_accessibility_keepalive_body_huawei
        KeepAliveVendor.OPPO -> R.string.setting_page_accessibility_keepalive_title_oppo to
            R.string.setting_page_accessibility_keepalive_body_oppo
        KeepAliveVendor.GENERIC -> R.string.setting_page_accessibility_keepalive_title_generic to
            R.string.setting_page_accessibility_keepalive_body_generic
    }
    val battery = if (exempt) R.string.setting_page_accessibility_keepalive_battery_ok else R.string.setting_page_accessibility_keepalive_battery_needed
    SectionLabel(R.string.setting_page_accessibility_keepalive_section)
    CardGroup {
        row(title, body)
        row(battery) {
            val request = PermissionHelper.requestIgnoreBatteryOptimizationsIntent(context)
            context.startActivity(request.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        row(R.string.setting_page_accessibility_keepalive_open_app_info) {
            context.openPackageSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        }
    }
}

@Composable
private fun OverlaySettings(context: Context, granted: Boolean) {
    SectionLabel(R.string.setting_page_accessibility_overlay_section)
    CardGroup {
        if (granted) {
            row(R.string.setting_page_accessibility_overlay_granted)
        } else {
            row(R.string.setting_page_accessibility_overlay_not_granted, R.string.setting_page_accessibility_overlay_help)
            row(R.string.setting_page_accessibility_overlay_open_settings) {
                context.openPackageSettings(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
            }
        }
    }
}

@Composable
private fun RecentActions(entries: List<ActionLogEntry>) {
    if (entries.isEmpty()) {
        CardGroup { row(R.string.setting_page_accessibility_no_actions) }
        return
    }
    CardGroup {
        for (entry in entries.asReversed()) {
            item(
                headlineContent = { Text("${entry.type}: ${entry.paramsSummary}") },
                supportingContent = { ActionAge(entry.timestampMs) },
                trailingContent = {
                    val colors = MaterialTheme.colorScheme
                    if (entry.success) Text(stringResource(R.string.ui_success), color = colors.primary) else Text(stringResource(R.string.ui_failed), color = colors.error)
                },
            )
        }
    }
}

@Composable
private fun ActionAge(timestamp: Long) {
    val elapsed = (System.currentTimeMillis() - timestamp) / 1000
    val (label, count) = when {
        elapsed < 60 -> R.string.setting_page_accessibility_action_ago_seconds to elapsed.toInt().coerceAtLeast(0)
        elapsed < 3600 -> R.string.setting_page_accessibility_action_ago_minutes to (elapsed / 60).toInt()
        else -> R.string.setting_page_accessibility_action_ago_hours to (elapsed / 3600).toInt()
    }
    Text(stringResource(label, count))
}
