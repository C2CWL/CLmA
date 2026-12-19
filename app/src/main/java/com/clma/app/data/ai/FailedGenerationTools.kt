package com.clma.app.data.ai

import com.clma.ai.ui.ToolApprovalState
import com.clma.ai.ui.UIMessagePart

// Keep the existing terminal approval envelope for replay and older transcripts.
private const val FAILURE = "generation_failed:"

internal fun List<UIMessagePart>.finishFailedTools(detail: String): List<UIMessagePart> {
    var recorded = false
    return map { part ->
        if (part !is UIMessagePart.Tool || part.isExecuted ||
            (part.approvalState !is ToolApprovalState.Auto && part.approvalState !is ToolApprovalState.Pending)
        ) return@map part
        val reason = if (recorded) FAILURE else "$FAILURE $detail"
        recorded = true
        part.copy(approvalState = ToolApprovalState.Denied(reason))
    }
}

internal val UIMessagePart.Tool.generationFailure: String?
    get() = (approvalState as? ToolApprovalState.Denied)?.reason
        ?.takeIf { it.startsWith(FAILURE) }?.removePrefix(FAILURE)?.trim()

internal fun UIMessagePart.Tool.interruptionResult(): String = if (executionStartedAt == null) {
    "Generation interrupted before execution. This tool did not run."
} else {
    "Execution started but outcome unknown. Verify target state before retrying; do not blindly repeat."
}

// Replay may already have materialized the denial as a JSON error. Other output is real.
internal val UIMessagePart.Tool.interruptedByGeneration: Boolean
    get() {
        if (generationFailure == null) return false
        if (!isExecuted) return true
        val text = (output.singleOrNull() as? UIMessagePart.Text)?.text ?: return false
        return text.startsWith("{\"error\":\"Tool execution denied. Reason: $FAILURE") ||
            text == "{\"error\":\"${interruptionResult()}\"}"
    }
