package com.clma.app.service

import com.clma.ai.core.MessageRole
import com.clma.ai.ui.UIMessage
import com.clma.ai.ui.UIMessagePart
import com.clma.app.data.ai.tools.ToolApprovalPolicy
import com.clma.app.connectors.RetiredGitHubConnector
import com.clma.app.data.model.MessageNode

/** Shared selection for dialogs and the edge indicator; historical turns never block a new turn. */
object PendingToolInteractions {
    fun hasPendingTools(messages: List<UIMessage>): Boolean =
        pendingParts(messages).any()

    fun pendingTools(messages: List<UIMessage>): List<UIMessagePart.Tool> =
        pendingParts(messages).toList()

    private fun pendingParts(messages: List<UIMessage>): Sequence<UIMessagePart.Tool> {
        val currentTurnStart = messages.indexOfLast { it.role == MessageRole.USER } + 1
        return pendingInTurn(messages.subList(currentTurnStart, messages.size).asSequence())
    }

    // Read only the selected branch of the current turn, without projecting the entire history.
    internal fun pendingFromNodes(nodes: List<MessageNode>): List<UIMessagePart.Tool> {
        val start = nodes.indexOfLast { it.role == MessageRole.USER } + 1
        return pendingInTurn(nodes.subList(start, nodes.size).asSequence().map { it.currentMessage }).toList()
    }

    private fun pendingInTurn(messages: Sequence<UIMessage>): Sequence<UIMessagePart.Tool> =
        messages
            .flatMap { it.parts.asSequence() }
            .filterIsInstance<UIMessagePart.Tool>()
            .filter { it.isPending && !RetiredGitHubConnector.isTool(it.toolName) }

    fun needsInput(tool: UIMessagePart.Tool): Boolean = tool.toolName == ToolApprovalPolicy.ASK_USER_TOOL_NAME ||
        tool.toolName == ToolApprovalPolicy.REQUEST_SECRET_TOOL_NAME
}
