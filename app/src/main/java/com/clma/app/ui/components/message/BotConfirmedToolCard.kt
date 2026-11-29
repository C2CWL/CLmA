// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/BurstCard.tsx, server/app-settings/cards.ts,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.components.message

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.clma.ai.ui.ToolApprovalState
import com.clma.ai.ui.UIMessagePart
import com.clma.app.R
import com.clma.app.data.botmode.BotAppSettingsTool
import com.clma.app.data.botmode.BotBatchTool
import com.clma.app.data.botmode.BotConfirmedChatTools
import com.clma.app.data.datastore.SettingsStore
import com.clma.app.service.ChatService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import kotlin.uuid.Uuid

internal val LocalBotToolConversation = staticCompositionLocalOf<Uuid?> { null }

@Composable
internal fun BotConfirmedToolCard(
    tool: UIMessagePart.Tool,
    conversationId: Uuid,
    loading: Boolean,
    onDecision: ((Boolean) -> Unit)?,
) {
    val input = remember(tool.input) { tool.inputAsJson() }
    val batch = remember(input, tool.toolName) {
        if (tool.toolName == BotBatchTool.NAME) BotBatchTool.parse(input) else null
    }
    val change = remember(input, tool.toolName) {
        if (tool.toolName == BotAppSettingsTool.NAME) BotAppSettingsTool.parse(input) else null
    }
    val result = remember(tool.output) { BotConfirmedChatTools.result<BotBatchTool.Result>(tool) }
        .takeIf { batch != null }
    val applied = remember(tool.output) { BotConfirmedChatTools.result<BotAppSettingsTool.Applied>(tool) }
        .takeIf { change != null }
    val valid = batch != null || change != null
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = when {
                    batch != null -> stringResource(R.string.bot_batch_title, batch.task)
                    tool.toolName == BotBatchTool.NAME -> stringResource(R.string.tool_display_name_bot_batch)
                    else -> stringResource(R.string.tool_display_name_bot_app_settings)
                },
                style = MaterialTheme.typography.titleSmall,
            )
            if (batch != null) {
                BatchDetails(batch, result)
            }
            if (change != null) {
                Text(stringResource(
                    R.string.bot_setting_card_value,
                    stringResource(change.setting.label),
                    stringResource(if (change.value) R.string.bot_setting_card_on else R.string.bot_setting_card_off),
                ))
            }
            when {
                applied != null && change != null -> SettingReceipt(tool, conversationId, change, applied)
                result != null -> Unit
                tool.approvalState is ToolApprovalState.Denied ->
                    Text(stringResource(R.string.bot_confirmed_cancelled))
                !valid -> Text(stringResource(R.string.bot_confirmed_invalid))
                tool.isExecuted -> Text(stringResource(R.string.bot_confirmed_failed))
                tool.isPending -> Text(stringResource(R.string.bot_confirmed_waiting))
                loading -> Text(stringResource(R.string.bot_confirmed_running))
                else -> Text(stringResource(R.string.bot_confirmed_failed))
            }
            if (tool.isPending && onDecision != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = valid, onClick = { onDecision(true) }) {
                        Text(stringResource(if (batch != null) R.string.bot_batch_run else R.string.bot_setting_confirm))
                    }
                    TextButton(onClick = { onDecision(false) }) {
                        Text(stringResource(R.string.bot_confirmed_cancel))
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchDetails(plan: BotBatchTool.Plan, result: BotBatchTool.Result?) {
    if (result == null) {
        Text(stringResource(R.string.bot_batch_plan, plan.items.size, BotBatchTool.PARALLELISM))
        Text(stringResource(R.string.bot_batch_instructions, plan.instructions))
        plan.items.forEachIndexed { index, item -> Text("${index + 1}. $item") }
        return
    }
    val succeeded = result.items.count { it.failure == null }
    Text(stringResource(R.string.bot_batch_counts, succeeded, result.items.size - succeeded))
    if (result.summary.isNotBlank()) {
        Text(result.summary)
    } else if (succeeded > 0) {
        Text(stringResource(R.string.bot_batch_summary_failed))
    }
    result.items.forEachIndexed { index, item ->
        val status = when (item.failure) {
            null -> R.string.bot_batch_done
            BotBatchTool.Failure.TIMEOUT -> R.string.bot_batch_timeout
            BotBatchTool.Failure.EMPTY -> R.string.bot_batch_empty
            BotBatchTool.Failure.MODEL_ERROR -> R.string.bot_batch_model_error
        }
        Text(
            stringResource(R.string.bot_batch_item, index + 1, plan.items.getOrElse(index) { "" }, stringResource(status)),
            style = MaterialTheme.typography.labelLarge,
        )
        if (item.text.isNotBlank()) Text(item.text)
    }
}

@Composable
private fun SettingReceipt(
    tool: UIMessagePart.Tool,
    conversationId: Uuid,
    change: BotAppSettingsTool.Change,
    applied: BotAppSettingsTool.Applied,
) {
    if (!applied.changed) {
        Text(stringResource(R.string.bot_setting_already_set))
        return
    }
    val store = koinInject<SettingsStore>()
    val service = koinInject<ChatService>()
    val settings by store.settingsFlow.collectAsStateWithLifecycle()
    val receipt = settings.displaySetting.botSettingReceipts[change.setting.id]
        ?.takeIf { it.token == applied.token && applied.token.startsWith("$conversationId:") }
    val scope = rememberCoroutineScope()
    var undoInProgress by remember(applied.token) { mutableStateOf(false) }
    var undoFailed by remember(applied.token) { mutableStateOf(false) }

    @StringRes val status = when {
        receipt?.undone == true -> R.string.bot_setting_undone
        settings.init || receipt != null -> R.string.bot_setting_applied
        else -> R.string.bot_setting_changed_since
    }
    Text(stringResource(status))
    if (receipt != null && !receipt.undone) {
        TextButton(
            enabled = !undoInProgress,
            onClick = {
                undoInProgress = true
                undoFailed = false
                scope.launch {
                    try {
                        service.undoBotSetting(conversationId, tool.toolCallId)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        undoFailed = true
                    } finally {
                        undoInProgress = false
                    }
                }
            },
        ) {
            Text(stringResource(if (undoInProgress) R.string.bot_setting_undoing else R.string.bot_setting_undo))
        }
    }
    if (undoFailed) Text(stringResource(R.string.bot_setting_undo_failed), color = MaterialTheme.colorScheme.error)
}
