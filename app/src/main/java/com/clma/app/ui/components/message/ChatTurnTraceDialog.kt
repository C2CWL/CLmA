// Adapted from OpenMausBot (https://github.com/milind-soni/OpenMausBot), src/components/usage/TraceWaterfall.tsx, src/components/usage/TraceView.tsx,
// Copyright 2026 Milind Soni and OpenMausBot contributors, Apache License 2.0
// (third_party/openmausbot/LICENSE). Modified: ported to Kotlin and changed for CLmA.
package com.clma.app.ui.components.message

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.clma.app.R
import com.clma.app.ui.components.ui.ChatActionButton
import com.clma.app.ui.components.ui.ChatActionDialog
import com.clma.app.data.ai.tools.ToolDisplayNames
import com.clma.app.data.usage.ConversationTraceRun
import com.clma.app.data.usage.ConversationTurnTrace
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Date
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator as MiuixCircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ChatTurnTraceDialog(
    botId: String,
    conversationId: String? = null,
    messageId: String? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var runs by remember(botId, conversationId, messageId) { mutableStateOf<List<ConversationTraceRun>?>(null) }
    var selected by remember(botId, conversationId, messageId) { mutableStateOf<ConversationTraceRun?>(null) }
    LaunchedEffect(context, botId, conversationId, messageId) {
        val matches = ConversationTurnTrace.list(context, botId).filter {
            (conversationId == null || it.conversationId == conversationId) &&
                (messageId == null || messageId in it.messageIds)
        }
        runs = matches
        selected = if (messageId == null) null else matches.singleOrNull()
    }
    val run = selected
    val title = stringResource(if (run == null) R.string.bot_doctor_runs else R.string.bot_doctor_trace)
    val fromChat = messageId != null
    val text: @Composable () -> Unit = {
        val entries = runs
        when {
            run != null -> TraceWaterfall(run)
            entries == null -> MiuixCircularProgressIndicator()
            entries.isEmpty() -> MiuixText(stringResource(R.string.bot_doctor_runs_empty))
            else -> LazyColumn(Modifier.heightIn(max = 440.dp)) {
                items(entries) { entry ->
                    val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM)
                        .format(Date(entry.startedAt))
                    TraceAction(stringResource(R.string.bot_doctor_run_summary, date, entry.spans.size)) {
                        selected = entry
                    }
                }
            }
        }
    }
    val close: @Composable () -> Unit = {
        TraceAction(stringResource(R.string.bot_doctor_close), onDismiss)
    }
    val back: @Composable () -> Unit = {
        if (run != null && (!fromChat || (runs?.size ?: 0) > 1)) {
            TraceAction(stringResource(R.string.bot_doctor_runs)) { selected = null }
        }
    }
    ChatActionDialog(
        onDismissRequest = onDismiss,
        title = title,
        text = text,
        confirmButton = close,
        dismissButton = back,
    )
}

@Composable
private fun TraceAction(label: String, onClick: () -> Unit) {
    ChatActionButton(onClick = onClick) { MiuixText(label) }
}

@Composable
private fun TraceWaterfall(run: ConversationTraceRun) {
    val horizon = run.spans.maxOfOrNull { it.offsetMs + it.durationMs }?.coerceAtLeast(1) ?: 1
    val priceFormat = remember {
        NumberFormat.getCurrencyInstance().apply {
            currency = Currency.getInstance("USD")
            maximumFractionDigits = 8
        }
    }
    LazyColumn(
        Modifier.heightIn(max = 440.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(run.spans) { span ->
            val label = if (span.model) span.name else {
                ToolDisplayNames.resFor(span.name)?.let { stringResource(it.name) } ?: span.name
            }
            val color = if (span.model) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.secondary
            val track = MiuixTheme.colorScheme.surfaceContainer
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MiuixText(
                    stringResource(if (span.model) R.string.bot_doctor_model else R.string.bot_doctor_tool, label),
                    style = MiuixTheme.textStyles.headline2,
                )
                MiuixText(stringResource(R.string.bot_doctor_timing, span.offsetMs, span.durationMs))
                Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                    drawRect(track)
                    val start = size.width * (span.offsetMs.toDouble() / horizon).toFloat()
                    val width = size.width * (span.durationMs.toDouble() / horizon).toFloat()
                    val left = start.coerceIn(0f, (size.width - 1f).coerceAtLeast(0f))
                    drawRect(color, Offset(left, 0f), Size(width.coerceAtLeast(1f).coerceAtMost(size.width - left), size.height))
                }
                if (span.model) {
                    val unavailable = stringResource(R.string.chat_message_turn_value_na)
                    val cost = span.costUsd?.let { priceFormat.format(it) } ?: unavailable
                    MiuixText(stringResource(
                        R.string.bot_doctor_usage,
                        span.inputTokens?.toString() ?: unavailable,
                        span.outputTokens?.toString() ?: unavailable,
                        if (span.estimated) stringResource(R.string.bot_doctor_estimated_cost, cost) else cost,
                    ))
                }
                if (span.interrupted) {
                    MiuixText(
                        stringResource(R.string.bot_doctor_interrupted),
                        color = MiuixTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}
