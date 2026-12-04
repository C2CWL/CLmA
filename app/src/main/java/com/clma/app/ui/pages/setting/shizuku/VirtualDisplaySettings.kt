package com.clma.app.ui.pages.setting.shizuku

import android.Manifest
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.clma.app.ui.theme.SettingsDesign
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.data.ai.tools.local.DEFAULT_VIRTUAL_DISPLAY_DENSITY
import com.clma.app.data.ai.tools.local.DEFAULT_VIRTUAL_DISPLAY_HEIGHT
import com.clma.app.data.ai.tools.local.DEFAULT_VIRTUAL_DISPLAY_WIDTH
import com.clma.app.data.ai.tools.local.VirtualDisplayController
import com.clma.app.data.ai.tools.local.findRootOnDisplay
import com.clma.app.data.ai.tools.local.mainDisplayInterruption
import com.clma.app.data.ai.tools.local.validateCreateParams
import com.clma.app.service.RikkaAccessibilityService
import com.clma.app.service.VirtualDisplayNotifications
import com.clma.app.service.VirtualDisplayPreviewWindow
import com.clma.app.ui.components.ui.AppAlertDialog
import com.clma.app.ui.components.ui.CardGroup
import com.clma.app.ui.components.ui.DialogPrimaryButton
import com.clma.app.ui.components.ui.DialogSecondaryButton
import com.clma.app.ui.pages.setting.SettingSubPageScaffold
import com.clma.app.utils.NotificationUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun VirtualDisplaysPage() {
    SettingSubPageScaffold(title = stringResource(R.string.virtual_display_manage_title)) {
        item { VirtualDisplaySettings() }
    }
}

@Composable
internal fun VirtualDisplaySettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val displays by VirtualDisplayController.activeDisplays.collectAsStateWithLifecycle()
    val previewId by VirtualDisplayPreviewWindow.previewDisplayId.collectAsStateWithLifecycle()
    val preferences = remember(context) {
        context.getSharedPreferences("virtual_display_defaults", android.content.Context.MODE_PRIVATE)
    }
    var width by rememberSaveable { mutableStateOf(preferences.getInt("width", DEFAULT_VIRTUAL_DISPLAY_WIDTH).toString()) }
    var height by rememberSaveable { mutableStateOf(preferences.getInt("height", DEFAULT_VIRTUAL_DISPLAY_HEIGHT).toString()) }
    var density by rememberSaveable { mutableStateOf(preferences.getInt("density", DEFAULT_VIRTUAL_DISPLAY_DENSITY).toString()) }
    val spec = density.toIntOrNull()?.let { validateCreateParams(width.toIntOrNull(), height.toIntOrNull(), it) }
    var now by remember { mutableStateOf(SystemClock.elapsedRealtime()) }
    var visibleApps by remember { mutableStateOf<Map<Int, String>>(emptyMap()) }
    var mainInterruption by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(displays) {
        mainInterruption = null
        visibleApps = emptyMap()
        if (displays.isEmpty()) return@LaunchedEffect
        while (true) {
            now = SystemClock.elapsedRealtime()
            val service = RikkaAccessibilityService.instance
            mainInterruption = service?.let(::mainDisplayInterruption)
            visibleApps = withContext(Dispatchers.IO) {
                if (service == null) return@withContext emptyMap()
                displays.mapNotNull { display ->
                    val app = findRootOnDisplay(service, display.displayId)?.packageName?.toString()
                    app?.let { display.displayId to it }
                }.toMap()
            }
            delay(1_000)
        }
    }
    var notificationAllowed by remember {
        mutableStateOf(Build.VERSION.SDK_INT < 33 || NotificationUtil.hasNotificationPermission(context))
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationAllowed = it
        if (it) VirtualDisplayNotifications.refresh(context)
    }
    var pendingStopAll by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingStop by remember { mutableStateOf<VirtualDisplayController.DisplayInfo?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        CardGroup(title = { Text(stringResource(R.string.virtual_display_manage_title)) }) {
            item(
                headlineContent = { Text(stringResource(R.string.virtual_display_manage_title)) },
                supportingContent = { Text(stringResource(R.string.virtual_display_manage_description)) },
            )
        }
        if (VirtualDisplayController.interruptedPreviousSession) {
            Text(stringResource(R.string.virtual_display_previous_session_interrupted))
        }
        val interruptionMessage = when (mainInterruption) {
            "permission_controller" -> R.string.virtual_display_main_permission
            "system_window" -> R.string.virtual_display_main_system_window
            "keyboard" -> R.string.virtual_display_main_keyboard
            else -> null
        }
        interruptionMessage?.let { Text(stringResource(it)) }
        if (displays.isNotEmpty()) {
            Button(enabled = !busy, onClick = { pendingStopAll = true }) {
                Text(stringResource(R.string.virtual_display_close_all))
            }
        }
        if (!notificationAllowed && Build.VERSION.SDK_INT >= 33) {
            TextButton(onClick = { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                Text(stringResource(R.string.virtual_display_enable_notifications))
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = SettingsDesign.CardShape,
            color = SettingsDesign.card(),
        ) {
            Column(
                modifier = Modifier.padding(SettingsDesign.RowInset),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DisplaySpecField(width, { width = it }, R.string.virtual_display_width)
                DisplaySpecField(height, { height = it }, R.string.virtual_display_height)
                DisplaySpecField(density, { density = it }, R.string.virtual_display_density)
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy && spec != null,
                    onClick = {
                        val (w, h, dpi) = spec ?: return@Button
                        busy = true
                        error = null
                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    VirtualDisplayController.create(context.applicationContext, w, h, dpi)
                                }
                                if (result is VirtualDisplayController.Result.Error) {
                                    error = result.message
                                } else {
                                    preferences.edit().putInt("width", w).putInt("height", h).putInt("density", dpi).apply()
                                }
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.virtual_display_create_manual))
                }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (displays.isEmpty()) {
            Text(
                stringResource(R.string.virtual_display_none),
                modifier = Modifier.padding(horizontal = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        displays.forEach { display ->
            CardGroup {
                item(
                    headlineContent = {
                        Text(
                            stringResource(
                                R.string.virtual_display_display_info,
                                display.displayId,
                                display.width,
                                display.height,
                                display.densityDpi,
                            ),
                        )
                    },
                    supportingContent = {
                        Column {
                            val mode = if (display.privileged) {
                                R.string.virtual_display_privileged
                            } else {
                                R.string.virtual_display_private
                            }
                            val owner = when (display.owner) {
                                VirtualDisplayController.Owner.MANUAL -> R.string.virtual_display_owner_manual
                                VirtualDisplayController.Owner.TOOL -> R.string.virtual_display_owner_tool
                                VirtualDisplayController.Owner.BOT -> R.string.virtual_display_owner_bot
                                VirtualDisplayController.Owner.BROWSER -> R.string.virtual_display_owner_browser
                            }
                            Text(stringResource(R.string.virtual_display_run_details, stringResource(mode), stringResource(owner)))
                            if (!VirtualDisplayController.canUseFrameCoordinates(display.displayId)) {
                                Text(stringResource(R.string.virtual_display_rotation_changed))
                            }
                            Text(stringResource(R.string.virtual_display_uptime, (now - display.createdAtMs).coerceAtLeast(0) / 1_000))
                            visibleApps[display.displayId]?.let { app ->
                                Text(stringResource(R.string.virtual_display_visible_app, app))
                            }
                            if (display.launchedApps.isNotEmpty()) {
                                Text(stringResource(R.string.virtual_display_launched_apps, display.launchedApps.joinToString()))
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (previewId == display.displayId) {
                                    TextButton(onClick = { VirtualDisplayController.hidePreview(display.displayId) }) {
                                        Text(stringResource(R.string.virtual_display_hide_preview))
                                    }
                                } else {
                                    TextButton(onClick = {
                                        if (Settings.canDrawOverlays(context)) {
                                            error = null
                                            VirtualDisplayController.showPreview(context, display.displayId)
                                        } else {
                                            error = context.getString(R.string.virtual_display_overlay_required)
                                        }
                                    }) {
                                        Text(stringResource(R.string.virtual_display_show_preview))
                                    }
                                }
                                TextButton(enabled = !busy, onClick = { pendingStop = display }) {
                                    Text(stringResource(R.string.virtual_display_stop), color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    },
                )
            }
        }
    }
    if (pendingStopAll || pendingStop != null) {
        val display = pendingStop
        val title = if (pendingStopAll) R.string.virtual_display_close_all else R.string.virtual_display_stop
        val warning = if (display == null) {
            stringResource(R.string.virtual_display_close_all_warning)
        } else {
            stringResource(R.string.virtual_display_stop_warning, display.displayId)
        }
        fun dismiss() {
            pendingStopAll = false
            pendingStop = null
        }
        AppAlertDialog(
            onDismissRequest = ::dismiss,
            title = { Text(stringResource(title)) },
            text = { Text(warning) },
            confirmButton = {
                DialogPrimaryButton(destructive = true, onClick = {
                    dismiss()
                    busy = true
                    scope.launch {
                        try {
                            val released = withContext(Dispatchers.IO) {
                                if (display == null) {
                                    VirtualDisplayController.destroyAll()
                                } else {
                                    VirtualDisplayController.destroy(display.displayId) ||
                                        !VirtualDisplayController.contains(display.displayId)
                                }
                            }
                            error = if (released) null else context.getString(R.string.virtual_display_release_failed)
                        } finally {
                            busy = false
                        }
                    }
                }) { Text(stringResource(title)) }
            },
            dismissButton = {
                DialogSecondaryButton(onClick = ::dismiss) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun DisplaySpecField(value: String, onChange: (String) -> Unit, label: Int) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
    )
}
