// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/locales/zh.json,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.app.R
import com.clma.app.data.botmode.BRIEF_MAIL_KEYWORDS_LIMIT
import com.clma.app.data.botmode.BotBriefSources
import com.clma.app.data.botmode.BotBriefStore
import com.clma.app.service.hasBriefCalendarPermission
import com.clma.app.ui.pages.bot.settings.rememberBotSettingsSaver

@Composable
internal fun BotBriefSourceSettings(store: BotBriefStore) {
    val context = LocalContext.current
    val save = rememberBotSettingsSaver()
    val loaded by store.sources.collectAsStateWithLifecycle(initialValue = null)
    var granted by remember { mutableStateOf(context.hasBriefCalendarPermission()) }
    var denied by rememberSaveable { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        granted = context.hasBriefCalendarPermission()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        granted = allowed
        denied = !allowed
        if (allowed) save { store.setCalendar(true) }
    }
    val sources = loaded ?: return

    BriefSourceSwitch(
        R.string.bot_brief_calendar,
        if (!granted && (denied || sources.calendar)) R.string.bot_brief_calendar_permission
        else R.string.bot_brief_calendar_help,
        sources.calendar,
    ) { enabled ->
        denied = false
        if (enabled && !context.hasBriefCalendarPermission()) {
            permission.launch(Manifest.permission.READ_CALENDAR)
        } else {
            save { store.setCalendar(enabled) }
        }
    }
    if (sources.calendar && granted) {
        BriefSourceSwitch(
            R.string.bot_brief_calendar_reminders,
            R.string.bot_brief_calendar_reminders_help,
            sources.reminders,
        ) { enabled -> save { store.setReminders(enabled) } }
    }
    BriefSourceSwitch(R.string.bot_brief_mail, R.string.bot_brief_mail_help, sources.mail) { enabled ->
        save { store.setMail(enabled) }
    }
    if (sources.mail) {
        BriefMailRuleEditor(sources) { unread, keywords -> save { store.setMailRules(unread, keywords) } }
    }
}

@Composable
private fun BriefSourceSwitch(title: Int, description: Int?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val label = stringResource(title)
    val supporting: (@Composable () -> Unit)? = if (description == null) null else {
        { Text(stringResource(description)) }
    }
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = supporting,
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = onChange,
                modifier = Modifier.semantics { contentDescription = label },
            )
        },
    )
}

@Composable
private fun BriefMailRuleEditor(sources: BotBriefSources, onSave: (Boolean, String) -> Unit) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var unread by rememberSaveable { mutableStateOf(true) }
    var keywords by rememberSaveable { mutableStateOf("") }
    TextButton(onClick = {
        unread = sources.unread
        keywords = sources.mailKeywords
        editing = true
    }) { Text(stringResource(R.string.bot_brief_mail_rules)) }

    if (editing) {
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(stringResource(R.string.bot_brief_mail_rules)) },
            text = {
                Column {
                    Text(stringResource(R.string.bot_brief_mail_rules_help))
                    BriefSourceSwitch(R.string.bot_brief_mail_unread, null, unread) { unread = it }
                    OutlinedTextField(
                        value = keywords,
                        onValueChange = { keywords = it.take(BRIEF_MAIL_KEYWORDS_LIMIT) },
                        label = { Text(stringResource(R.string.bot_brief_mail_keywords)) },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 4,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSave(unread, keywords)
                    editing = false
                }) { Text(stringResource(R.string.bot_mode_channels_save)) }
            },
            dismissButton = {
                TextButton(onClick = { editing = false }) { Text(stringResource(R.string.bot_home_cancel)) }
            },
        )
    }
}
