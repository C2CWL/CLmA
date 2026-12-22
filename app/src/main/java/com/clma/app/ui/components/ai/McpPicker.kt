package com.clma.app.ui.components.ai

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastFilter
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Alert01
import me.rerere.hugeicons.stroke.Icon1stBracket
import me.rerere.hugeicons.stroke.McpServer
import com.clma.app.R
import com.clma.app.data.ai.mcp.McpManager
import com.clma.app.data.ai.mcp.McpServerConfig
import com.clma.app.data.ai.mcp.McpStatus
import com.clma.app.data.model.Assistant
import com.clma.app.ui.components.ui.Tag
import com.clma.app.ui.components.ui.TagType
import com.clma.app.ui.components.ui.ToggleSurface
import kotlin.uuid.Uuid
import org.koin.compose.koinInject

@Composable
fun McpPickerButton(
    assistant: Assistant,
    servers: List<McpServerConfig>,
    mcpManager: McpManager,
    modifier: Modifier = Modifier,
    onUpdateAssistant: (Assistant) -> Unit
) {
    ServerPickerHost(assistant, servers, mcpManager, onUpdateAssistant) { busy, count, open ->
        ToggleSurface(modifier = modifier, checked = assistant.mcpServers.isNotEmpty(), onClick = open) {
            Row(
                modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                    } else {
                        BadgedBox(badge = {
                            if (count > 0) {
                                Badge(containerColor = MaterialTheme.colorScheme.tertiaryContainer) {
                                    Text(count.toString())
                                }
                            }
                        }) { ServerGlyph() }
                    }
                }
            }
        }
    }
}

@Composable
fun McpPickerListItem(
    assistant: Assistant,
    servers: List<McpServerConfig>,
    mcpManager: McpManager,
    modifier: Modifier = Modifier,
    onUpdateAssistant: (Assistant) -> Unit
) {
    ServerPickerHost(assistant, servers, mcpManager, onUpdateAssistant) { busy, count, open ->
        ListItem(
            modifier = modifier.clip(MaterialTheme.shapes.large).clickable(onClick = open),
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            headlineContent = { Text(stringResource(R.string.mcp_picker_title)) },
            leadingContent = {
                if (busy) CircularProgressIndicator(Modifier.size(24.dp)) else ServerGlyph()
            },
            trailingContent = {
                if (count > 0) {
                    Text(count.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            },
        )
    }
}

@Composable
private fun ServerGlyph() {
    Icon(HugeIcons.McpServer, stringResource(R.string.mcp_picker_title))
}

@Composable
private fun ServerPickerHost(
    assistant: Assistant,
    servers: List<McpServerConfig>,
    manager: McpManager,
    update: (Assistant) -> Unit,
    trigger: @Composable (Boolean, Int, () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val states by manager.syncingStatus.collectAsStateWithLifecycle()
    val busy = states.values.any { it == McpStatus.Connecting }
    val count = servers.count { it.commonOptions.enable && it.id in assistant.mcpServers }
    trigger(busy, count) { open = true }
    if (!open) return

    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    ModalBottomSheet(onDismissRequest = { open = false }, sheetState = sheet) {
        Column(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.7f).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(R.string.mcp_picker_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
            AnimatedVisibility(busy) {
                Column(
                    Modifier.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    LinearWavyProgressIndicator()
                    Text(stringResource(R.string.mcp_picker_syncing), style = MaterialTheme.typography.bodyLarge)
                }
            }
            McpPicker(assistant, servers, Modifier.fillMaxWidth().weight(1f), onUpdateAssistant = update)
        }
    }
}

@Composable
fun McpPicker(
    assistant: Assistant,
    servers: List<McpServerConfig>,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onUpdateAssistant: (Assistant) -> Unit
) {
    val mcpManager = koinInject<McpManager>()
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(servers.fastFilter { it.commonOptions.enable }, key = { it.id }) { server ->
            val status by mcpManager.getStatus(server).collectAsStateWithLifecycle(McpStatus.Idle)
            ServerChoice(server, status, server.id in assistant.mcpServers) { enabled ->
                val ids = updatedMcpIds(assistant.mcpServers, server.id, enabled, servers.map { it.id }.toSet())
                onUpdateAssistant(assistant.copy(mcpServers = ids))
            }
        }
    }
}

internal fun updatedMcpIds(
    selected: Set<Uuid>,
    target: Uuid,
    enabled: Boolean,
    configured: Set<Uuid>,
): Set<Uuid> {
    val toggled = if (enabled) selected + target else selected - target
    return toggled.intersect(configured)
}

private fun McpStatus.caption(): String = when (this) {
    McpStatus.Idle -> "Idle"
    McpStatus.Connecting -> "Connecting"
    McpStatus.Connected -> "Connected"
    is McpStatus.Reconnecting -> "Reconnecting ($attempt/$maxAttempts)"
    is McpStatus.Error -> "Error: $message"
    McpStatus.NeedsAuthorization -> "Needs authorization"
    McpStatus.Authorizing -> "Authorizing"
}

@Composable
private fun ServerChoice(server: McpServerConfig, state: McpStatus, checked: Boolean, toggle: (Boolean) -> Unit) {
    Card {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (state) {
                McpStatus.Idle -> Icon(HugeIcons.Icon1stBracket, null)
                McpStatus.Connected -> Icon(HugeIcons.McpServer, null)
                is McpStatus.Error, McpStatus.NeedsAuthorization -> Icon(HugeIcons.Alert01, null)
                McpStatus.Connecting, is McpStatus.Reconnecting, McpStatus.Authorizing ->
                    CircularProgressIndicator(Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(server.commonOptions.name, style = MaterialTheme.typography.titleLarge)
                Text(
                    state.caption(),
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalContentColor.current.copy(alpha = 0.8f),
                    maxLines = 5,
                )
                if (state == McpStatus.Connected) {
                    val tools = server.commonOptions.tools
                    val count = tools.count { it.enable }
                    Tag(type = TagType.INFO) { Text(stringResource(R.string.ui_tool_count, count, tools.size)) }
                }
            }
            Switch(checked = checked, onCheckedChange = toggle)
        }
    }
}
