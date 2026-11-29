// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/published-apps/LocalAppsSection.tsx, src/components/published-apps/LocalAppView.tsx,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.bot

import com.clma.app.data.model.isBot
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.data.botmode.apps.BotApp
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.data.model.Assistant
import com.clma.app.service.ChatService
import com.clma.app.ui.pages.chat.botmode.BotAppPreview
import androidx.compose.ui.Alignment
import com.clma.app.ui.components.miuix.miuixListGroup
import com.composables.icons.lucide.LayoutGrid
import com.composables.icons.lucide.Lucide
import org.koin.compose.koinInject
import kotlin.uuid.Uuid
import top.yukonga.miuix.kmp.basic.Text as MiuixText

@Composable
internal fun BotAppsTab(
    bots: List<Assistant>,
    display: DisplaySetting,
    onConversation: (Assistant, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val service: ChatService = koinInject()
    val appUpdate by service.botAppStore.updates.collectAsState()
    val entries by produceState<List<Pair<Assistant, BotApp>>?>(null, bots, appUpdate) {
        value = bots.filter { it.isBot }.flatMap { bot ->
            service.botAppStore.list(bot.id).map { bot to it }
        }
    }
    var opened by remember { mutableStateOf<Pair<Uuid, String>?>(null) }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        val apps = entries
        when {
            apps == null -> item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            apps.isEmpty() -> item { BotEmptyState(Lucide.LayoutGrid, stringResource(R.string.bot_app_empty)) }
            else -> miuixListGroup(apps, key = { (bot, app) -> "${bot.id}/${app.id}" }, horizontalInset = 0.dp) { (bot, app) ->
                BotInsetRow(
                    title = app.title,
                    summary = bot.name.ifBlank { stringResource(R.string.assistant_page_default_assistant) },
                    icon = Lucide.LayoutGrid,
                    onClick = { opened = bot.id to app.id },
                )
            }
        }
    }
    entries?.firstOrNull { (bot, app) -> opened == (bot.id to app.id) }?.let { (bot, app) ->
        if (bots.none { it.isBot && it.id == bot.id }) return@let
        BotDialog(
            onDismissRequest = { opened = null },
            title = app.title,
            text = { Column { BotAppPreview(app, display) } },
            confirmButton = {
                BotButton(onClick = {
                    opened = null
                    onConversation(bot, app.conversation)
                }) { MiuixText(stringResource(R.string.bot_app_open_conversation)) }
            },
            dismissButton = {
                BotButton(onClick = { opened = null }) {
                    MiuixText(stringResource(R.string.bot_app_close))
                }
            },
        )
    }
}
