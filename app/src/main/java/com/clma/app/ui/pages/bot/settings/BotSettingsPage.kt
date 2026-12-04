// Adapted from the Bot mode upstream project, src/locales/en.json, src/locales/zh.json,
// Copyright 2026 Milind Soni and upstream contributors, Apache License 2.0
// (see the license and attribution in third_party/). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.AppScope
import com.clma.app.R
import com.clma.app.Screen
import com.clma.app.data.botmode.BotBriefStore
import com.clma.app.data.botmode.briefCoordinatorId
import com.clma.app.data.botmode.botsHiddenForManage
import com.clma.app.data.botmode.withBotHidden
import com.clma.app.data.botmode.settings.BotActivity
import com.clma.app.data.botmode.settings.BotApprovalLevel
import com.clma.app.data.botmode.settings.BotModeSettings
import com.clma.app.data.botmode.settings.BotModeSettingsStore
import com.clma.app.data.botmode.settings.BotOutboundPolicy
import com.clma.app.data.botmode.settings.BotProfileStore
import com.clma.app.ui.components.miuix.MiuixPageScaffold
import com.clma.app.ui.context.LocalNavController
import com.clma.app.ui.pages.bot.BotBriefSourceSettings
import com.clma.app.ui.pages.bot.BotButton
import com.clma.app.ui.pages.bot.BotCollapsibleGroup
import com.clma.app.ui.pages.bot.BotInsetGroup
import com.clma.app.ui.pages.bot.BotInsetRow
import com.clma.app.ui.pages.bot.BotDialog
import com.clma.app.ui.pages.bot.BotMenu
import com.clma.app.ui.pages.bot.BotMenuItem
import com.clma.app.ui.pages.bot.DailyBriefSchedule
import com.clma.app.ui.pages.chat.botmode.BotModeExtrasSection
import com.clma.app.ui.pages.setting.SettingVM
import java.io.IOException
import kotlinx.coroutines.launch
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowLeft01
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.Text as MiuixText

@Composable
internal fun approvalLabel(level: BotApprovalLevel): String = stringResource(
    when (level) {
        BotApprovalLevel.ASK -> R.string.bot_settings_ask
        BotApprovalLevel.AUTO -> R.string.bot_settings_auto
        BotApprovalLevel.FULL -> R.string.bot_settings_full
    },
)

@Composable
internal fun outboundLabel(policy: BotOutboundPolicy): String = stringResource(
    when (policy) {
        BotOutboundPolicy.ASK -> R.string.bot_settings_outbound_ask
        BotOutboundPolicy.ALLOW -> R.string.bot_settings_outbound_allow
    },
)

@Composable
internal fun BotActivityLabel(activity: BotActivity) {
    val label = when (activity) {
        BotActivity.WORKING -> R.string.bot_settings_working
        BotActivity.WAITING -> R.string.bot_settings_waiting
        BotActivity.IDLE -> R.string.bot_settings_idle
    }
    val color = when (activity) {
        BotActivity.WORKING -> MaterialTheme.colorScheme.primary
        BotActivity.WAITING -> MaterialTheme.colorScheme.tertiary
        BotActivity.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    MiuixText(stringResource(label), style = MaterialTheme.typography.labelMedium, color = color)
}

@Composable
internal fun rememberBotSettingsSaver(): (suspend () -> Unit) -> Unit {
    val scope = koinInject<AppScope>()
    val context = LocalContext.current.applicationContext
    return { action ->
        scope.launch {
            try {
                action()
            } catch (_: IOException) {
                Toast.makeText(context, R.string.bot_settings_save_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }
}

@Composable
internal fun <T> BotChoiceRow(
    title: String,
    value: String,
    options: List<Pair<T, String>>,
    confirmation: (T) -> Int? = { null },
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pair<T, Int>?>(null) }
    Box {
        BotValueRow(title, value) { expanded = true }
        BotMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (option, label) ->
                BotMenuItem(
                    text = { MiuixText(label) },
                    onClick = {
                        expanded = false
                        val message = confirmation(option)
                        if (message == null) onSelect(option) else pending = option to message
                    },
                )
            }
        }
    }
    pending?.let { (option, message) ->
        BotDialog(
            onDismissRequest = { pending = null },
            title = stringResource(R.string.bot_settings_full),
            text = { MiuixText(stringResource(message)) },
            confirmButton = {
                BotButton(onClick = {
                    pending = null
                    onSelect(option)
                }) { MiuixText(stringResource(R.string.bot_settings_full)) }
            },
            dismissButton = {
                BotButton(onClick = { pending = null }) { MiuixText(stringResource(R.string.bot_home_cancel)) }
            },
        )
    }
}

@Composable
internal fun BotSwitchRow(title: Int, value: Boolean, onChange: (Boolean) -> Unit) {
    val label = stringResource(title)
    BotInsetRow(
        title = label,
        trailing = {
            MiuixSwitch(
                checked = value,
                onCheckedChange = onChange,
                modifier = Modifier.semantics { contentDescription = label },
            )
        },
    )
}

@Composable
private fun BotValueRow(title: String, value: String, onClick: () -> Unit) {
    BotInsetRow(title = title, value = value, onClick = onClick)
}
