// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/bot-settings/BotApiCard.tsx, src/components/automations/AppEventEditor.tsx,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.PersistableBundle
import android.text.format.DateFormat
import android.provider.Settings
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.data.ai.tools.ToolDisplayNames
import com.clma.app.data.botmode.local.BOT_LOCAL_MCP_URL
import com.clma.app.data.botmode.local.BOT_LOCAL_PORT
import com.clma.app.data.botmode.local.BotLocalRule
import com.clma.app.data.botmode.local.BotLocalRuntime
import com.clma.app.ui.pages.bot.BotButton
import com.clma.app.ui.pages.bot.BotCollapsibleGroup
import com.clma.app.ui.pages.bot.BotTextField
import java.util.Date
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import top.yukonga.miuix.kmp.basic.Text as MiuixText

@Composable
internal fun BotLocalSettings(botId: String) {
    val runtime = koinInject<BotLocalRuntime>()
    val configs by runtime.config.collectAsStateWithLifecycle()
    val listening by runtime.listenerReady.collectAsStateWithLifecycle()
    val loadFailed by runtime.loadFailed.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val config = configs?.get(botId)
    val apiEnabled = config?.keyDigest != null
    var token by remember(botId) { mutableStateOf<String?>(null) }
    var busy by remember(botId) { mutableStateOf(false) }
    var failed by remember(botId) { mutableStateOf(false) }
    fun update(action: suspend () -> Unit) {
        busy = true
        failed = false
        scope.launch {
            try {
                action()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                failed = true
            } finally {
                busy = false
            }
        }
    }

    BotCollapsibleGroup("bot_local", stringResource(R.string.bot_local_settings), initiallyExpanded = false) {
        if (failed || loadFailed) MiuixText(stringResource(R.string.bot_local_save_failed))
        BotLocalMcpSettings(runtime, listening, busy, setEnabled = { enabled ->
            update { runtime.setMcpEnabled(enabled) }
        })
        if (configs == null) return@BotCollapsibleGroup
        MiuixText(stringResource(R.string.bot_local_api_title))
        MiuixText(stringResource(R.string.bot_local_api_description))
        BotButton(enabled = !busy, onClick = { update { token = runtime.newKey(botId) } }) {
            MiuixText(stringResource(if (apiEnabled) R.string.bot_local_new_key else R.string.bot_local_enable))
        }
        if (apiEnabled) {
            if (!listening) MiuixText(stringResource(R.string.bot_local_bind_failed))
            val url = "http://127.0.0.1:$BOT_LOCAL_PORT/v1/bots/$botId/messages"
            MiuixText(stringResource(R.string.bot_local_api_instructions))
            SelectionContainer { MiuixText(url) }
            token?.let {
                MiuixText(stringResource(R.string.bot_local_key_once))
                SelectionContainer { MiuixText(it) }
                BotButton(onClick = { token = null }) { MiuixText(stringResource(R.string.bot_local_hide_key)) }
            }
            BotButton(enabled = !busy, onClick = {
                update {
                    runtime.disable(botId)
                    token = null
                }
            }) { MiuixText(stringResource(R.string.bot_local_disable)) }
        }

        MiuixText(stringResource(R.string.bot_local_event_title))
        MiuixText(stringResource(R.string.bot_local_event_description))
        BotButton(onClick = {
            failed = runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }.isFailure
        }) { MiuixText(stringResource(R.string.bot_local_notification_access)) }
        NotificationRuleEditor(botId, config?.notificationRule, busy, onSave = { rule ->
            update { runtime.setRule(botId, rule) }
        })
    }
}

@Composable
private fun BotLocalMcpSettings(
    runtime: BotLocalRuntime,
    listening: Boolean,
    busy: Boolean,
    setEnabled: (Boolean) -> Unit,
) {
    val token by runtime.mcpToken.collectAsStateWithLifecycle()
    val loadFailed by runtime.mcpLoadFailed.collectAsStateWithLifecycle()
    val connections by runtime.mcp.connections.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val copyLabel = stringResource(R.string.bot_local_mcp_token)
    var reveal by remember(token) { mutableStateOf(false) }
    var copied by remember(token) { mutableStateOf(false) }

    MiuixText(stringResource(R.string.bot_local_mcp_title))
    MiuixText(stringResource(R.string.bot_local_mcp_description))
    if (loadFailed) MiuixText(stringResource(R.string.bot_local_save_failed))
    val key = token
    if (key == null) {
        BotButton(enabled = !busy, onClick = { setEnabled(true) }) {
            MiuixText(stringResource(R.string.bot_local_mcp_enable))
        }
    } else {
        if (!listening) MiuixText(stringResource(R.string.bot_local_mcp_bind_failed))
        SelectionContainer { MiuixText(BOT_LOCAL_MCP_URL) }
        MiuixText(stringResource(R.string.bot_local_mcp_instructions))
        if (reveal) SelectionContainer { MiuixText(key) }
        BotButton(onClick = { reveal = !reveal }) {
            MiuixText(stringResource(if (reveal) R.string.bot_local_hide_key else R.string.bot_local_mcp_show))
        }
        BotButton(onClick = {
            val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return@BotButton
            val clip = ClipData.newPlainText(copyLabel, key)
            clip.description.extras = PersistableBundle().apply {
                putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
            clipboard.setPrimaryClip(clip)
            copied = true
        }) {
            MiuixText(stringResource(if (copied) R.string.bot_local_mcp_copied else R.string.bot_local_mcp_copy))
        }
        BotButton(enabled = !busy, onClick = { setEnabled(true) }) {
            MiuixText(stringResource(R.string.bot_local_mcp_rotate))
        }
        BotButton(enabled = !busy, onClick = { setEnabled(false) }) {
            MiuixText(stringResource(R.string.bot_local_mcp_disable))
        }
    }
    MiuixText(stringResource(R.string.bot_local_mcp_connections))
    if (connections.isEmpty()) MiuixText(stringResource(R.string.bot_local_mcp_no_connections))
    for (entry in connections) {
        val label = ToolDisplayNames.resFor(entry.operation)?.name ?: when (entry.operation) {
            "initialize" -> R.string.bot_local_mcp_connected
            else -> R.string.bot_local_mcp_discovered
        }
        val date = Date(entry.timeMillis)
        val time = DateFormat.getDateFormat(context).format(date) + " " + DateFormat.getTimeFormat(context).format(date)
        MiuixText(stringResource(R.string.bot_local_mcp_log_entry, time, stringResource(label)))
    }
}

@Composable
private fun NotificationRuleEditor(
    botId: String,
    rule: BotLocalRule?,
    busy: Boolean,
    onSave: (BotLocalRule?) -> Unit,
) {
    var source by rememberSaveable(botId, rule?.sourcePackage) { mutableStateOf(rule?.sourcePackage.orEmpty()) }
    var title by rememberSaveable(botId, rule?.titleContains) { mutableStateOf(rule?.titleContains.orEmpty()) }
    var text by rememberSaveable(botId, rule?.textContains) { mutableStateOf(rule?.textContains.orEmpty()) }
    var prompt by rememberSaveable(botId, rule?.prompt) { mutableStateOf(rule?.prompt.orEmpty()) }
    val appPackage = source.trim()
    val valid = appPackage.isNotEmpty() && appPackage.all { it.isLetterOrDigit() || it == '_' || it == '.' } &&
        prompt.isNotBlank()
    LocalField(source, R.string.bot_local_event_package, 255) { source = it }
    LocalField(title, R.string.bot_local_event_title_filter, 250) { title = it }
    LocalField(text, R.string.bot_local_event_text_filter, 250) { text = it }
    LocalField(prompt, R.string.bot_local_event_prompt, 4_000, singleLine = false) { prompt = it }
    BotButton(enabled = !busy && valid, onClick = {
        onSave(BotLocalRule(rule?.id ?: Uuid.random().toString(), appPackage, title.trim(), text.trim(), prompt.trim()))
    }) { MiuixText(stringResource(R.string.bot_local_event_save)) }
    if (rule != null) {
        MiuixText(stringResource(R.string.bot_local_event_active, rule.sourcePackage))
        BotButton(enabled = !busy, onClick = { onSave(null) }) {
            MiuixText(stringResource(R.string.bot_local_event_remove))
        }
    }
}

@Composable
private fun LocalField(value: String, label: Int, limit: Int, singleLine: Boolean = true, onChange: (String) -> Unit) {
    BotTextField(
        value = value,
        onValueChange = { onChange(it.take(limit)) },
        label = stringResource(label),
        singleLine = singleLine,
        modifier = Modifier.fillMaxWidth(),
    )
}
