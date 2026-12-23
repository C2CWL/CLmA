package com.clma.app.ui.components.message

import com.clma.app.data.ai.tools.RetiredChatToolIds
import com.clma.app.data.ai.tools.local.TOOL_GENERATE_IMAGE
import com.clma.app.data.ai.tools.local.TOOL_EDIT_IMAGE
import kotlinx.serialization.json.JsonObject
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.ai.ContextCompactionPresentation
import com.clma.app.data.ai.tools.ToolApprovalPolicy

sealed interface ThinkingStep {
    data class ReasoningStep(
        val reasoning: UIMessagePart.Reasoning,
    ) : ThinkingStep

    data class ToolStep(
        val tool: UIMessagePart.Tool,
    ) : ThinkingStep

    data class ServerToolStep(
        val tool: UIMessagePart.ServerTool,
    ) : ThinkingStep

    data class NarrationStep(
        val text: UIMessagePart.Text,
        val index: Int,
    ) : ThinkingStep
}

// Route only explicit deliveries to the body. Screenshots and other diagnostic
// media stay in the step; never strip output from the original tool record.
internal fun UIMessagePart.Tool.isBodyAttachment(part: UIMessagePart): Boolean = when (toolName) {
    "show_image", TOOL_GENERATE_IMAGE, TOOL_EDIT_IMAGE -> part is UIMessagePart.Image
    "deliver_file" -> part is UIMessagePart.Document
    else -> false
}

sealed interface MessagePartBlock {
    data class ThinkingBlock(val steps: List<ThinkingStep>) : MessagePartBlock {
        val attachments = buildList<UIMessagePart> {
            for (step in steps) {
                if (step is ThinkingStep.ToolStep) {
                    step.tool.output.filterTo(this) { step.tool.isBodyAttachment(it) }
                }
            }
        }
    }
    data class ContentBlock(val part: UIMessagePart, val index: Int) : MessagePartBlock

    data class InteractiveToolBlock(
        val tool: UIMessagePart.Tool,
        val index: Int,
    ) : MessagePartBlock
}

fun UIMessagePart.Tool.isInteractiveInputTool(): Boolean {
    if (RetiredChatToolIds.requiresHistoricalConfirmation(toolName)) return true
    if (toolName == ToolApprovalPolicy.ASK_USER_TOOL_NAME ||
        toolName == ToolApprovalPolicy.REQUEST_SECRET_TOOL_NAME
    ) return true
    if (!isExecuted) return false
    return when (toolName) {
        "secret_show", "secret_generate", "ssh_exec", "ssh_exec_saved" ->
            (parseToolOutputContent(this) as? JsonObject)?.containsKey("secret_name") == true
        else -> false
    }
}

private fun UIMessagePart.endsNarrationRange(): Boolean = when (this) {
    is UIMessagePart.Tool -> !isInteractiveInputTool() && !ContextCompactionPresentation.isDisplayTool(this)
    is UIMessagePart.ServerTool, is UIMessagePart.Reasoning -> true
    else -> false
}

private fun UIMessagePart.stepAt(index: Int, boundary: Int): ThinkingStep? = when (this) {
    is UIMessagePart.Reasoning -> ThinkingStep.ReasoningStep(this)
    is UIMessagePart.ServerTool -> ThinkingStep.ServerToolStep(this)
    is UIMessagePart.Tool -> if (isInteractiveInputTool()) null else ThinkingStep.ToolStep(this)
    is UIMessagePart.Text -> when {
        index >= boundary -> null
        metadata?.containsKey("rikkahub.webview") == true -> null
        metadata?.containsKey("rikkahub.interjection") == true -> null
        else -> ThinkingStep.NarrationStep(this, index)
    }
    else -> null
}

fun List<UIMessagePart>.groupMessageParts(
    foldProcessNarration: Boolean = false,
): List<MessagePartBlock> {
    val boundary = if (foldProcessNarration) indexOfLast { it.endsNarrationRange() } else -1
    val blocks = mutableListOf<MessagePartBlock>()
    val pending = mutableListOf<ThinkingStep>()

    fun commitSteps() {
        if (pending.isEmpty()) return
        blocks += MessagePartBlock.ThinkingBlock(pending.toList())
        pending.clear()
    }

    for (index in indices) {
        val part = this[index]
        if (part is UIMessagePart.Text && part.isVisuallyBlank()) continue
        val step = part.stepAt(index, boundary)
        if (step != null) {
            pending += step
            continue
        }
        commitSteps()
        blocks += when (part) {
            is UIMessagePart.Tool -> MessagePartBlock.InteractiveToolBlock(part, index)
            else -> MessagePartBlock.ContentBlock(part, index)
        }
    }
    commitSteps()
    return blocks
}

fun shellInlineOutputShouldCollapse(parts: List<UIMessagePart>, tool: UIMessagePart.Tool): Boolean {
    if (tool.toolName != "workspace_shell") return false
    val id = tool.toolCallId.takeIf { it.isNotBlank() }
    val position = parts.indexOfFirst { candidate ->
        if (id == null) candidate === tool else candidate is UIMessagePart.Tool && candidate.toolCallId == id
    }
    if (position < 0) return false
    for (index in position + 1 until parts.size) {
        when (val next = parts[index]) {
            is UIMessagePart.Reasoning, is UIMessagePart.Text -> return true
            is UIMessagePart.Tool -> if (next.isInteractiveInputTool()) return true
            else -> Unit
        }
    }
    return false
}
