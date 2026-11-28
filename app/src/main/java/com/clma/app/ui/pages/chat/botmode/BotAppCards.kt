// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/published-apps/LocalAppView.tsx, server/chat-apps-mcp.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0 (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.pages.chat.botmode

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.R
import com.clma.app.data.botmode.apps.*
import com.clma.app.data.datastore.DisplaySetting
import com.clma.app.service.ChatService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.serialization.json.JsonObject
import org.koin.compose.koinInject
import kotlin.uuid.Uuid

@Composable
internal fun BotAppCards(
    message: UIMessage,
    bot: Uuid,
    conversation: Uuid,
    display: DisplaySetting,
) {
    val cards = remember(message.parts, bot, conversation) {
        message.parts.filterIsInstance<UIMessagePart.Tool>().flatMap { tool ->
            tool.output.mapNotNull { part ->
                val metadata = part.metadata ?: return@mapNotNull null
                if (metadata.string("bot") != bot.toString() ||
                    metadata.string("conversation") != conversation.toString()
                ) return@mapNotNull null
                if (metadata.string(LOCAL_APP_CARD) == null && metadata.string(MCP_APP_CARD) == null) {
                    return@mapNotNull null
                }
                Triple(tool, part, metadata)
            }
        }.distinctBy { (tool, _, metadata) -> tool.toolCallId to metadata.string(LOCAL_APP_CARD) }
    }
    if (cards.isEmpty()) return
    val service: ChatService = koinInject()
    val appUpdate by service.botAppStore.updates.collectAsState()
    for ((tool, part, metadata) in cards) {
        key(tool.toolCallId, metadata.string(LOCAL_APP_CARD)) {
            val appId = metadata.string(LOCAL_APP_CARD)
                ?.let { runCatching { Uuid.parse(it) }.getOrNull() }
            if (appId != null && tool.toolName == SAVE_BOT_APP) {
                val app by produceState<BotApp?>(null, bot, appId, part, appUpdate) {
                    value = service.botAppStore.get(bot, appId)?.takeIf { it.conversation == conversation.toString() }
                }
                app?.let { stored ->
                    LocalBotAppCard(stored, display)
                }
            } else if (tool.toolName.startsWith("mcp__")) {
                McpAppCard.from(metadata)?.let { card ->
                    McpBotAppCard(service, bot, conversation, card, tool, metadata, display)
                }
            }
        }
    }
}

@Composable
private fun LocalBotAppCard(app: BotApp, display: DisplaySetting) {
    var expanded by rememberSaveable(app.id) { mutableStateOf(false) }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(8.dp)) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) stringResource(R.string.bot_app_close) else app.title)
            }
            if (expanded) {
                Text(app.title, style = MaterialTheme.typography.titleSmall)
                BotAppPreview(app, display)
            }
        }
    }
}

@Composable
internal fun BotAppPreview(app: BotApp, display: DisplaySetting) {
    var page by rememberSaveable(app.id, app.revision) { mutableIntStateOf(app.pages.lastIndex) }
    if (app.pages.size > 1) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { page-- }, enabled = page > 0) {
                Text(stringResource(R.string.bot_app_previous))
            }
            TextButton(onClick = { page++ }, enabled = page < app.pages.lastIndex) {
                Text(stringResource(R.string.bot_app_next))
            }
        }
    }
    Text(stringResource(R.string.bot_app_version, app.revision - app.pages.lastIndex + page))
    BotAppWebView(app.pages[page], display, callbackError = "")
}

@Composable
private fun McpBotAppCard(
    service: ChatService,
    bot: Uuid,
    conversation: Uuid,
    card: McpAppCard,
    tool: UIMessagePart.Tool,
    metadata: JsonObject,
    display: DisplaySetting,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(8.dp)) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(stringResource(if (expanded) R.string.bot_app_close else R.string.bot_app_open_mcp))
            }
            if (expanded) {
                var html by remember(card, retry) { mutableStateOf<String?>(null) }
                var failed by remember(card, retry) { mutableStateOf(false) }
                LaunchedEffect(bot, conversation, card, retry) {
                    html = try {
                        service.openMcpApp(bot, conversation, card)
                    } catch (_: TimeoutCancellationException) {
                        null
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                    failed = html == null
                }
                val page = html
                when {
                    page != null -> BotAppWebView(
                        page,
                        display,
                        callbackError = stringResource(R.string.bot_app_callback_error),
                        callbacks = AppCallbacks(
                            input = remember(tool.input) { tool.inputAsJsonObject().redactedForApp() },
                            result = (metadata["result"] as? JsonObject) ?: JsonObject(emptyMap()),
                            onCall = { name, args -> service.callMcpApp(bot, conversation, card, name, args) },
                        ),
                    )
                    failed -> {
                        Text(stringResource(R.string.bot_app_mcp_unavailable))
                        TextButton(onClick = { retry++ }) { Text(stringResource(R.string.bot_app_retry)) }
                    }
                    else -> Text(stringResource(R.string.bot_app_loading))
                }
            }
        }
    }
}
