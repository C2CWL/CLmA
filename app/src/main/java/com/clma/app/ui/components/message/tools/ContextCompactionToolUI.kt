package com.clma.app.ui.components.message.tools

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.clma.app.R
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.ai.CompactionOutcomeReason
import com.clma.app.data.ai.ContextCompactionPresentation
import com.clma.app.data.ai.GenerationDiagnostics.CompactionReason
import com.clma.app.data.datastore.CompactionEngine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import com.clma.common.http.jsonObjectOrNull
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.AlertCircle
import me.rerere.hugeicons.stroke.CheckmarkCircle01
import me.rerere.hugeicons.stroke.MagicWand01

/** Presentation cards have a fixed status schema, independent of the model's tool output. */
internal object ContextCompactionToolUI : ToolUIRenderer {
    override val toolName: String = ContextCompactionPresentation.TOOL_NAME

    override fun icon(context: ToolUIContext): ImageVector = when (status(context)) {
        "success" -> HugeIcons.CheckmarkCircle01
        "failure", "cancelled", "skipped" -> HugeIcons.AlertCircle
        else -> HugeIcons.MagicWand01
    }

    @Composable
    override fun title(context: ToolUIContext): String = stringResource(when (status(context)) {
        "skipped" -> R.string.context_compaction_skipped
        "failure" -> R.string.context_compaction_failure
        "cancelled" -> R.string.context_compaction_cancelled
        else -> R.string.context_compaction_success
    })

    override fun hasSummary(context: ToolUIContext): Boolean = true

    @Composable
    override fun Summary(context: ToolUIContext) {
        ContextCompactionDiagnosticText(context.arguments.jsonObjectOrNull, title(context))
    }

    private fun status(context: ToolUIContext): String? =
        context.arguments.jsonObjectOrNull?.get("status")?.jsonPrimitive?.content
}

@Composable
internal fun ContextCompactionUsageDetail(tool: UIMessagePart.Tool) {
    val args = runCatching { Json.parseToJsonElement(tool.input) as? JsonObject }.getOrNull()
    ContextCompactionDiagnosticText(args, stringResource(R.string.context_compaction_usage_header))
}

@Composable
private fun ContextCompactionDiagnosticText(args: JsonObject?, fallback: String) {
    val status = (args?.get("status") as? JsonPrimitive)?.content
    val before = (args?.get("tokensBefore") as? JsonPrimitive)?.intOrNull
    val after = (args?.get("tokensAfter") as? JsonPrimitive)?.intOrNull
    val engine = (args?.get("usedEngine") as? JsonPrimitive)?.content
        ?.let { e -> CompactionEngine.entries.firstOrNull { it.name == e } }
    val trigger = (args?.get("triggerReason") as? JsonPrimitive)?.content
        ?.let { reason -> CompactionReason.entries.firstOrNull { it.name == reason } }
    val outcome = (args?.get("outcomeReason") as? JsonPrimitive)?.content
        ?.let { reason -> CompactionOutcomeReason.entries.firstOrNull { it.name == reason } }
    val method = when (engine) {
        CompactionEngine.MODEL -> R.string.context_compaction_method_model
        CompactionEngine.TOMC -> R.string.context_compaction_method_tomc
        CompactionEngine.HYBRID -> R.string.context_compaction_method_hybrid
        CompactionEngine.LOCAL -> R.string.context_compaction_method_local
        CompactionEngine.FAST -> R.string.context_compaction_method_fast
        CompactionEngine.NATIVE -> R.string.context_compaction_method_native
        null -> null
    }
    val onlineRounds = (args?.get("onlineRounds") as? JsonPrimitive)?.intOrNull
        ?.takeIf { it > 0 }
    val engineText = when {
        method != null -> stringResource(R.string.context_compaction_engine_used, stringResource(method))
        status == "skipped" -> stringResource(R.string.context_compaction_no_engine)
        else -> null
    }
    val triggerText = when (trigger) {
        CompactionReason.MANUAL -> stringResource(R.string.context_compaction_trigger_manual)
        CompactionReason.TOOL_REQUEST -> stringResource(R.string.context_compaction_trigger_tool)
        CompactionReason.TOKEN_THRESHOLD -> stringResource(R.string.context_compaction_trigger_threshold)
        CompactionReason.AFTER_TOOL_THRESHOLD -> stringResource(R.string.context_compaction_trigger_after_tool)
        CompactionReason.IDLE_THRESHOLD -> stringResource(R.string.context_compaction_trigger_idle)
        CompactionReason.CONTEXT_LIMIT -> stringResource(R.string.context_compaction_trigger_context_limit)
        CompactionReason.BYTE_LIMIT -> stringResource(R.string.context_compaction_trigger_byte_limit)
        else -> null
    }
    val outcomeText = when (outcome) {
        CompactionOutcomeReason.NO_OLDER_RAW -> R.string.context_compaction_skip_older
        CompactionOutcomeReason.NO_NEW_GROWTH -> R.string.context_compaction_skip_growth
        CompactionOutcomeReason.NOT_IN_PROJECTED_INPUT -> R.string.context_compaction_skip_not_in_input
        CompactionOutcomeReason.CIRCUIT_OPEN -> R.string.context_compaction_skip_circuit
        CompactionOutcomeReason.IDLE_VIEW_CHANGED -> R.string.context_compaction_skip_idle
        CompactionOutcomeReason.NO_HYBRID_EVIDENCE -> R.string.context_compaction_fallback_model
        null -> null
    }
    val estimates = when {
        status == "skipped" && before != null ->
            stringResource(R.string.context_compaction_skipped_unchanged, before)
        before != null && after != null -> stringResource(R.string.context_compaction_estimates, before, after)
        before != null -> stringResource(R.string.context_compaction_unchanged, before)
        else -> fallback
    }
    Column {
        val style = MaterialTheme.typography.labelSmall
        val meta = listOfNotNull(engineText, triggerText).joinToString(" · ")
        if (meta.isNotEmpty()) Text(text = meta, style = style)
        (args?.get("triggerTokens") as? JsonPrimitive)?.intOrNull?.let { tokens ->
            Text(text = stringResource(R.string.compaction_card_threshold, tokens), style = style)
        }
        if (status == "success" && onlineRounds != null) {
            Text(text = stringResource(R.string.context_compaction_online_rounds, onlineRounds), style = style)
        }
        Text(text = estimates, style = style)
        outcomeText?.let { Text(text = stringResource(it), style = style) }
    }
}
