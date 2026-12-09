package com.clma.app.ui.pages.setting

import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import com.clma.app.ui.theme.SettingsSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.clma.app.BuildConfig
import com.clma.app.R
import com.clma.app.reliability.appupdate.AppUpdatePrefs
import com.clma.app.reliability.appupdate.OfficialUpdates
import com.clma.app.reliability.appupdate.canRequestInstall
import com.clma.app.ui.components.ui.CardGroup

@Composable
internal fun OfficialUpdateSettings() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val prefs = remember(context) { AppUpdatePrefs.get(context) }
    var changed by remember(prefs) { mutableIntStateOf(0) }
    var expanded by remember { mutableStateOf(false) }
    DisposableEffect(prefs, lifecycle) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> changed++ }
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) changed++ }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        lifecycle.addObserver(observer)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener); lifecycle.removeObserver(observer) }
    }
    val options = remember(changed) {
        val check = prefs.getBoolean(AppUpdatePrefs.CHECK, false)
        val download = prefs.getBoolean(AppUpdatePrefs.DOWNLOAD, false)
        val install = prefs.getBoolean(AppUpdatePrefs.INSTALL, false)
        Triple(check, download, install)
    }
    val available = remember(changed) {
        prefs.getString(AppUpdatePrefs.AVAILABLE, null)?.takeIf { OfficialUpdates.isNewer(it, BuildConfig.VERSION_NAME) }
    }
    val cellular = remember(changed) { prefs.getBoolean(AppUpdatePrefs.CELLULAR, false) }
    val hasPermissions = remember(changed) { canRequestInstall(context) }
    val staged = remember(changed) {
        prefs.getString(AppUpdatePrefs.STAGED, null)?.takeIf { OfficialUpdates.isNewer(it, BuildConfig.VERSION_NAME) }
    }
    val pending = remember(changed) {
        prefs.getInt(AppUpdatePrefs.RESULT, Int.MIN_VALUE) == PackageInstaller.STATUS_PENDING_USER_ACTION
    }
    CardGroup(modifier = Modifier.padding(horizontal = 8.dp)) {
        item(
            modifier = Modifier.clickable { expanded = !expanded },
            headlineContent = { Text(stringResource(R.string.app_update_title)) },
            supportingContent = {
                Text(staged?.let { stringResource(R.string.app_update_staged, it) }
                    ?: available?.let { stringResource(R.string.app_update_available, it) }
                    ?: stringResource(if (options.first) R.string.app_update_on else R.string.app_update_off))
            },
        )
        if (expanded) {
            item(
                headlineContent = { Text(stringResource(R.string.app_update_check)) },
                supportingContent = { Text(stringResource(R.string.app_update_check_hint)) },
                trailingContent = { SettingsSwitch(checked = options.first, onCheckedChange = {
                    AppUpdatePrefs.configure(context, AppUpdatePrefs.CHECK, it)
                }) },
            )
            item(
                headlineContent = { Text(stringResource(R.string.app_update_network)) },
                supportingContent = { Text(stringResource(if (cellular) R.string.app_update_network_cellular else R.string.app_update_network_wifi)) },
                trailingContent = { SettingsSwitch(checked = cellular, enabled = options.first, onCheckedChange = {
                    AppUpdatePrefs.configure(context, AppUpdatePrefs.CELLULAR, it)
                }) },
            )
            item(
                headlineContent = { Text(stringResource(R.string.app_update_download)) },
                supportingContent = { Text(stringResource(R.string.app_update_download_hint)) },
                trailingContent = { SettingsSwitch(checked = options.second, enabled = options.first, onCheckedChange = {
                    AppUpdatePrefs.configure(context, AppUpdatePrefs.DOWNLOAD, it)
                }) },
            )
            item(
                headlineContent = { Text(stringResource(R.string.app_update_install)) },
                supportingContent = { Text(stringResource(R.string.app_update_install_hint)) },
                trailingContent = { SettingsSwitch(checked = options.third, enabled = options.second, onCheckedChange = {
                    AppUpdatePrefs.configure(context, AppUpdatePrefs.INSTALL, it)
                }) },
            )
            if (options.third && !hasPermissions) {
                val canInstall = context.packageManager.canRequestPackageInstalls()
                item(
                    modifier = Modifier.clickable {
                        val intent = if (canInstall) {
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        } else {
                            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                        }
                        runCatching { context.startActivity(intent) }
                    },
                    headlineContent = { Text(stringResource(if (canInstall) R.string.app_update_grant_notifications else R.string.app_update_grant_install)) },
                )
            }
            if (options.third && pending) {
                item(headlineContent = { Text(stringResource(R.string.app_update_confirm_text)) })
            }
        }
    }
}
